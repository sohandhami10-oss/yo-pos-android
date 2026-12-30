package com.yopos.app.domain.usecase.billing

import com.yopos.app.data.model.BillSplitState
import com.yopos.app.data.model.OverpaymentAction
import com.yopos.app.data.model.PaymentSplit
import com.yopos.app.data.model.SplitPaymentMethod
import com.yopos.app.data.model.PaymentSplitType
import com.yopos.app.data.model.SplitBillLedger
import com.yopos.app.data.model.SplitItemAllocation
import com.yopos.app.data.model.SplitPaymentTransaction
import com.yopos.app.data.model.SplitReceiptPayload
import com.yopos.app.data.model.SplitShare
import com.yopos.app.data.model.SplitStatus
import com.yopos.app.domain.model.CartItem
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.roundToLong

sealed class SplitEngineResult<out T> {
    data class Success<T>(val value: T) : SplitEngineResult<T>()
    data class Error(val code: String, val message: String) : SplitEngineResult<Nothing>()
}

@Singleton
class SplitPaymentUseCase @Inject constructor() {

    // ========================================================================
    // LEGACY UI HELPERS (Preserved for SplitPaymentSheet compatibility)
    // ========================================================================

    fun buildEqualSplits(remainingPaise: Long, parts: Int): List<SplitShare> {
        val safeParts = parts.coerceIn(2, 12)
        val perPart = remainingPaise / safeParts
        val remainder = remainingPaise - (perPart * safeParts)
        return (1..safeParts).map { idx ->
            SplitShare(
                id = "EQ_$idx",
                label = "Guest $idx",
                baseAmountPaise = if (idx == 1) perPart + remainder else perPart,
                method = if (idx % 2 == 1) "UPI" else "CASH"
            )
        }
    }

    fun buildSeatSplits(remainingPaise: Long, seatCount: Int): List<SplitShare> {
        val safeSeats = seatCount.coerceIn(2, 10)
        val perSeat = remainingPaise / safeSeats
        val remainder = remainingPaise - (perSeat * safeSeats)
        return (1..safeSeats).map { idx ->
            SplitShare(
                id = "SEAT_$idx",
                label = "Seat $idx",
                baseAmountPaise = if (idx == 1) perSeat + remainder else perSeat,
                method = "UPI"
            )
        }
    }

    fun buildItemSplit(
        items: List<CartItem>,
        selectedKeys: Set<String>,
        invoiceSubtotalPaise: Long,
        invoiceRemainingPaise: Long,
        label: String = "Selected Items"
    ): SplitShare {
        val selectedSum = items
            .filter { selectedKeys.contains("${it.itemId}_${it.name}") }
            .sumOf { it.pricePaise * it.qty }
        val ratio = if (invoiceSubtotalPaise > 0L) selectedSum.toDouble() / invoiceSubtotalPaise.toDouble() else 0.0
        val amount = (invoiceRemainingPaise * ratio).toLong().coerceIn(0L, invoiceRemainingPaise)
        return SplitShare(
            id = "ITEM_${System.currentTimeMillis()}",
            label = label,
            baseAmountPaise = amount,
            method = "UPI",
            selectedItemKeys = selectedKeys
        )
    }

    fun validateCustomSplits(splits: List<SplitShare>, remainingPaise: Long): String? {
        if (splits.isEmpty()) return "Add at least one split share"
        val total = splits.sumOf { it.baseAmountPaise }
        if (total <= 0L) return "Split amounts must be greater than 0"
        if (total > remainingPaise) return "Total split exceeds remaining bill balance"
        return null
    }

    // ========================================================================
    // ULTRA-ROBUST LEDGER ENGINE (Rules 1–13 + State Machine + Edge Cases)
    // ========================================================================

    fun computeGrandTotalPaise(
        subtotalPaise: Long,
        taxPaise: Long,
        chargesPaise: Long,
        discountPaise: Long
    ): Long = (subtotalPaise + taxPaise + chargesPaise - discountPaise).coerceAtLeast(0L)

    fun createLedger(
        billId: String,
        invoiceNumber: String,
        subtotalPaise: Long,
        taxPaise: Long,
        chargesPaise: Long = 0L,
        discountPaise: Long = 0L,
        cashRoundingEnabled: Boolean = false,
        cashRoundingStepPaise: Long = 100L
    ): SplitBillLedger {
        val grandTotal = computeGrandTotalPaise(subtotalPaise, taxPaise, chargesPaise, discountPaise)
        return SplitBillLedger(
            billId = billId,
            invoiceNumber = invoiceNumber,
            subtotalPaise = subtotalPaise,
            taxPaise = taxPaise,
            chargesPaise = chargesPaise,
            discountPaise = discountPaise,
            grandTotalPaise = grandTotal,
            billState = BillSplitState.OPEN,
            cashRoundingEnabled = cashRoundingEnabled,
            cashRoundingStepPaise = cashRoundingStepPaise.coerceAtLeast(1L)
        )
    }

    /** Rule 1: Exact paise balance validation (sum(targetAmountPaise) == grandTotalPaise). */
    fun validateLedgerInvariant(ledger: SplitBillLedger): String? {
        val expectedTotal = computeGrandTotalPaise(
            ledger.subtotalPaise, ledger.taxPaise, ledger.chargesPaise, ledger.discountPaise
        )
        if (ledger.grandTotalPaise != expectedTotal) {
            return "Bill grand total (${ledger.grandTotalPaise}) mismatches components ($expectedTotal)"
        }
        if (ledger.splits.isEmpty()) return null
        if (ledger.splits.any { it.targetAmountPaise < 0L }) {
            return "Split target amount cannot be negative"
        }
        val targetSum = ledger.splits.sumOf { it.targetAmountPaise }
        if (targetSum != ledger.grandTotalPaise) {
            val diff = ledger.grandTotalPaise - targetSum
            return "Split total ($targetSum) must equal Grand Total (${ledger.grandTotalPaise}); delta=$diff paise"
        }
        // Check item-wise fractional qty rule (Rule 7)
        val itemAllocations = ledger.splits.flatMap { it.items }
        for (alloc in itemAllocations) {
            if (alloc.qty <= 0.0) return "Item ${alloc.itemId} split quantity must be > 0"
            val isFractional = abs(alloc.qty - alloc.qty.roundToLong().toDouble()) > 1e-6
            if (isFractional && alloc.originalItemQty <= 1.0) {
                return "Fractional split not allowed for '${alloc.name.ifBlank { alloc.itemId }}' (original qty <= 1)"
            }
        }
        return null
    }

    /** Rule 12: Cash rounding applies ONLY to the cash portion. */
    fun computeCashRoundingPaise(cashAmountPaise: Long, enabled: Boolean, stepPaise: Long = 100L): Long {
        if (!enabled || cashAmountPaise <= 0L || stepPaise <= 1L) return 0L
        val remainder = cashAmountPaise % stepPaise
        if (remainder == 0L) return 0L
        return if (remainder >= (stepPaise / 2L)) stepPaise - remainder else -remainder
    }

    /** Rule 6: Generate UPI QR payload strictly for a split's remaining balance (+ optional tip). */
    fun buildSplitUpiQrPayload(
        ledger: SplitBillLedger,
        split: PaymentSplit,
        vpa: String,
        merchantName: String
    ): String? {
        val cleanVpa = vpa.trim()
        if (cleanVpa.isBlank() || !cleanVpa.contains("@")) return null
        val payable = split.remainingAmountPaise
        if (payable <= 0L) return null
        val amountStr = String.format(Locale.US, "%.2f", payable / 100.0)
        val note = "Bill ${ledger.invoiceNumber.ifBlank { ledger.billId }} / ${split.guestName ?: split.id}"
        fun enc(v: String) = URLEncoder.encode(v, "UTF-8")
        return "upi://pay?pa=${enc(cleanVpa)}&pn=${enc(merchantName.ifBlank { "YO POS" })}&am=${enc(amountStr)}&cu=INR&tn=${enc(note)}&tr=${enc("${ledger.billId}_${split.id}")}"
    }

    /** Initiate Equal or Seat splits with exact paise distribution (Rule 1). */
    fun initiateEqualOrSeatSplit(
        ledger: SplitBillLedger,
        parts: Int,
        type: PaymentSplitType = PaymentSplitType.EQUAL,
        guestNames: List<String> = emptyList(),
        upiVpa: String = "",
        merchantName: String = "YO POS"
    ): SplitEngineResult<SplitBillLedger> {
        if (ledger.billState == BillSplitState.SETTLED) {
            return SplitEngineResult.Error("BILL_SETTLED", "Cannot modify a settled bill")
        }
        // Edge case: changing split type after partial payments already recorded
        val alreadyPaid = ledger.totalNetPaidPaise
        if (alreadyPaid > 0L) {
            return reSplitAfterPartialPayments(
                ledger = ledger,
                newType = type,
                newParts = parts,
                guestNames = guestNames,
                upiVpa = upiVpa,
                merchantName = merchantName
            )
        }
        val safeParts = parts.coerceIn(1, 20)
        val perPart = ledger.grandTotalPaise / safeParts
        val remainder = ledger.grandTotalPaise - (perPart * safeParts)
        val splits = (1..safeParts).map { idx ->
            val target = if (idx == 1) perPart + remainder else perPart
            val label = guestNames.getOrNull(idx - 1)?.takeIf { it.isNotBlank() }
                ?: if (type == PaymentSplitType.SEAT) "Seat $idx" else "Guest $idx"
            val base = PaymentSplit(
                id = "${if (type == PaymentSplitType.SEAT) "SEAT" else "EQ"}_$idx",
                type = type,
                guestName = label,
                seatNo = if (type == PaymentSplitType.SEAT) idx else null,
                targetAmountPaise = target,
                paymentMethod = SplitPaymentMethod.UPI,
                status = SplitStatus.PENDING
            )
            base.copy(upiQrPayload = buildSplitUpiQrPayload(ledger, base, upiVpa, merchantName))
        }
        val updated = ledger.copy(
            splits = splits,
            billState = if (safeParts > 1) BillSplitState.SPLIT_INITIATED else BillSplitState.OPEN,
            version = ledger.version + 1L,
            updatedAtMs = System.currentTimeMillis()
        )
        validateLedgerInvariant(updated)?.let { return SplitEngineResult.Error("INVARIANT_FAILED", it) }
        return SplitEngineResult.Success(updated)
    }

    /** Initiate Custom splits enforcing exact sum == grandTotalPaise. */
    fun initiateCustomSplits(
        ledger: SplitBillLedger,
        requestedTargets: List<Pair<String, Long>>,
        upiVpa: String = "",
        merchantName: String = "YO POS"
    ): SplitEngineResult<SplitBillLedger> {
        if (ledger.totalNetPaidPaise > 0L) {
            return SplitEngineResult.Error(
                "PARTIAL_PAYMENTS_EXIST",
                "Payments already recorded. Use adjustRemainingSplits() to preserve paid splits."
            )
        }
        if (requestedTargets.isEmpty()) {
            return SplitEngineResult.Error("EMPTY_SPLITS", "Provide at least one split")
        }
        if (requestedTargets.any { it.second <= 0L }) {
            return SplitEngineResult.Error("INVALID_AMOUNT", "Each custom split must be > 0 paise")
        }
        val sum = requestedTargets.sumOf { it.second }
        if (sum != ledger.grandTotalPaise) {
            return SplitEngineResult.Error(
                "AMOUNT_MISMATCH",
                "Custom split sum ($sum) must exactly equal Grand Total (${ledger.grandTotalPaise})"
            )
        }
        val splits = requestedTargets.mapIndexed { idx, (name, target) ->
            val s = PaymentSplit(
                id = "CUST_${idx + 1}",
                type = PaymentSplitType.CUSTOM,
                guestName = name.ifBlank { "Guest ${idx + 1}" },
                targetAmountPaise = target,
                status = SplitStatus.PENDING
            )
            s.copy(upiQrPayload = buildSplitUpiQrPayload(ledger, s, upiVpa, merchantName))
        }
        val updated = ledger.copy(
            splits = splits,
            billState = if (splits.size > 1) BillSplitState.SPLIT_INITIATED else BillSplitState.OPEN,
            version = ledger.version + 1L,
            updatedAtMs = System.currentTimeMillis()
        )
        return SplitEngineResult.Success(updated)
    }

    /** Rule 7: Item-wise splits supporting fractional qty ONLY when original qty > 1. */
    fun initiateItemWiseSplits(
        ledger: SplitBillLedger,
        splitItemGroups: List<Pair<String, List<SplitItemAllocation>>>,
        upiVpa: String = "",
        merchantName: String = "YO POS"
    ): SplitEngineResult<SplitBillLedger> {
        if (ledger.totalNetPaidPaise > 0L) {
            return SplitEngineResult.Error(
                "PARTIAL_PAYMENTS_EXIST",
                "Cannot reset item-wise splits after partial payments. Lock paid splits first."
            )
        }
        if (splitItemGroups.isEmpty()) {
            return SplitEngineResult.Error("EMPTY_SPLITS", "Provide at least one guest item group")
        }
        // Validate fractional quantities per Rule 7
        splitItemGroups.flatMap { it.second }.forEach { alloc ->
            val isFractional = abs(alloc.qty - alloc.qty.roundToLong().toDouble()) > 1e-6
            if (isFractional && alloc.originalItemQty <= 1.0) {
                return SplitEngineResult.Error(
                    "FRACTIONAL_SINGLE_ITEM",
                    "Item '${alloc.name.ifBlank { alloc.itemId }}' has qty ${alloc.originalItemQty}; cannot split fractionally"
                )
            }
            if (alloc.qty <= 0.0) {
                return SplitEngineResult.Error("INVALID_QTY", "Split quantity must be positive")
            }
        }
        // Validate allocated quantities per item do not exceed original item qty
        splitItemGroups.flatMap { it.second }.groupBy { it.itemId }.forEach { (itemId, allocs) ->
            val original = allocs.maxOf { it.originalItemQty }
            val allocated = allocs.sumOf { it.qty }
            if (allocated > original + 1e-5) {
                return SplitEngineResult.Error(
                    "QTY_EXCEEDED",
                    "Item $itemId allocated qty ($allocated) exceeds original qty ($original)"
                )
            }
        }
        // Allocate tax + charges - discount proportionally across groups with exact remainder on last group
        val rawSubtotals = splitItemGroups.map { it.second.sumOf { a -> a.amountPaise } }
        val totalRaw = rawSubtotals.sum().coerceAtLeast(1L)
        var assigned = 0L
        val splits = splitItemGroups.mapIndexed { idx, (guestName, allocs) ->
            val target = if (idx == splitItemGroups.lastIndex) {
                (ledger.grandTotalPaise - assigned).coerceAtLeast(0L)
            } else {
                val share = ((ledger.grandTotalPaise.toDouble() * rawSubtotals[idx].toDouble()) / totalRaw.toDouble()).roundToLong()
                assigned += share
                share
            }
            val s = PaymentSplit(
                id = "ITEM_${idx + 1}",
                type = PaymentSplitType.ITEM_WISE,
                guestName = guestName.ifBlank { "Guest ${idx + 1}" },
                items = allocs,
                targetAmountPaise = target,
                status = SplitStatus.PENDING
            )
            s.copy(upiQrPayload = buildSplitUpiQrPayload(ledger, s, upiVpa, merchantName))
        }
        val updated = ledger.copy(
            splits = splits,
            billState = if (splits.size > 1) BillSplitState.SPLIT_INITIATED else BillSplitState.OPEN,
            version = ledger.version + 1L,
            updatedAtMs = System.currentTimeMillis()
        )
        validateLedgerInvariant(updated)?.let { return SplitEngineResult.Error("INVARIANT_FAILED", it) }
        return SplitEngineResult.Success(updated)
    }

    /** Edge case: Adding/removing items after splitting started (Rules 8 & 9). */
    fun recalculateForUpdatedBillTotal(
        ledger: SplitBillLedger,
        newSubtotalPaise: Long,
        newTaxPaise: Long,
        newChargesPaise: Long = ledger.chargesPaise,
        newDiscountPaise: Long = ledger.discountPaise,
        upiVpa: String = "",
        merchantName: String = "YO POS"
    ): SplitEngineResult<SplitBillLedger> {
        if (ledger.billState == BillSplitState.SETTLED) {
            return SplitEngineResult.Error("BILL_SETTLED", "Cannot alter items on a settled bill")
        }
        val newGrandTotal = computeGrandTotalPaise(newSubtotalPaise, newTaxPaise, newChargesPaise, newDiscountPaise)
        val totalAlreadyPaid = ledger.totalNetPaidPaise
        if (newGrandTotal < totalAlreadyPaid) {
            return SplitEngineResult.Error(
                "BELOW_PAID_AMOUNT",
                "New bill total ($newGrandTotal) is below already collected payments ($totalAlreadyPaid). Issue a refund first."
            )
        }
        val lockedSplits = ledger.splits.filter { it.locked || it.status == SplitStatus.PAID }
        val lockedTargetSum = lockedSplits.sumOf { it.targetAmountPaise }
        val unlockedSplits = ledger.splits.filterNot { it.locked || it.status == SplitStatus.PAID }

        val updatedSplits = when {
            ledger.splits.isEmpty() -> emptyList()
            unlockedSplits.isEmpty() -> {
                // All existing splits are locked/paid; add a delta split for new items
                val delta = newGrandTotal - lockedTargetSum
                if (delta > 0L) {
                    val extra = PaymentSplit(
                        id = "ADD_${UUID.randomUUID().toString().take(6).uppercase()}",
                        type = PaymentSplitType.CUSTOM,
                        guestName = "Additional Items",
                        targetAmountPaise = delta,
                        status = SplitStatus.PENDING
                    )
                    lockedSplits + extra.copy(upiQrPayload = buildSplitUpiQrPayload(ledger, extra, upiVpa, merchantName))
                } else lockedSplits
            }
            else -> {
                val remainingToDistribute = newGrandTotal - lockedTargetSum
                val minRequiredForUnlocked = unlockedSplits.sumOf { it.netPaidPaise }
                if (remainingToDistribute < minRequiredForUnlocked) {
                    return SplitEngineResult.Error(
                        "UNLOCKED_BELOW_PAID",
                        "Updated total leaves insufficient balance for already paid portions."
                    )
                }
                val perSplitExtra = (remainingToDistribute - minRequiredForUnlocked) / unlockedSplits.size
                val remainder = (remainingToDistribute - minRequiredForUnlocked) - (perSplitExtra * unlockedSplits.size)
                var firstAssigned = false
                ledger.splits.map { s ->
                    if (s.locked || s.status == SplitStatus.PAID) s
                    else {
                        val extra = perSplitExtra + if (!firstAssigned) {
                            firstAssigned = true
                            remainder
                        } else 0L
                        val newTarget = s.netPaidPaise + extra
                        val newStatus = resolveSplitStatus(newTarget, s.netPaidPaise)
                        val updatedSplit = s.copy(
                            targetAmountPaise = newTarget,
                            status = newStatus,
                            locked = newStatus == SplitStatus.PAID,
                            version = s.version + 1L,
                            updatedAtMs = System.currentTimeMillis()
                        )
                        updatedSplit.copy(upiQrPayload = buildSplitUpiQrPayload(ledger, updatedSplit, upiVpa, merchantName))
                    }
                }
            }
        }
        val next = ledger.copy(
            subtotalPaise = newSubtotalPaise,
            taxPaise = newTaxPaise,
            chargesPaise = newChargesPaise,
            discountPaise = newDiscountPaise,
            grandTotalPaise = newGrandTotal,
            splits = updatedSplits,
            billState = resolveBillState(newGrandTotal, updatedSplits),
            version = ledger.version + 1L,
            updatedAtMs = System.currentTimeMillis()
        )
        validateLedgerInvariant(next)?.let { return SplitEngineResult.Error("INVARIANT_FAILED", it) }
        return SplitEngineResult.Success(next)
    }

    /** Edge case: Changing split type after some partial payments are already made. */
    fun reSplitAfterPartialPayments(
        ledger: SplitBillLedger,
        newType: PaymentSplitType,
        newParts: Int,
        guestNames: List<String> = emptyList(),
        upiVpa: String = "",
        merchantName: String = "YO POS"
    ): SplitEngineResult<SplitBillLedger> {
        val settledSplits = ledger.splits.filter { it.netPaidPaise > 0L }.map { s ->
            // Lock already-paid portion to preserve audit integrity
            s.copy(
                targetAmountPaise = s.netPaidPaise,
                status = SplitStatus.PAID,
                locked = true,
                upiQrPayload = null
            )
        }
        val remainingBalance = (ledger.grandTotalPaise - settledSplits.sumOf { it.targetAmountPaise }).coerceAtLeast(0L)
        val newSplits = if (remainingBalance > 0L) {
            val safeParts = newParts.coerceIn(1, 20)
            val perPart = remainingBalance / safeParts
            val remainder = remainingBalance - (perPart * safeParts)
            (1..safeParts).map { idx ->
                val target = if (idx == 1) perPart + remainder else perPart
                val base = PaymentSplit(
                    id = "RE_${newType.name}_$idx",
                    type = newType,
                    guestName = guestNames.getOrNull(idx - 1)?.takeIf { it.isNotBlank() }
                        ?: "Remaining $idx",
                    seatNo = if (newType == PaymentSplitType.SEAT) idx else null,
                    targetAmountPaise = target,
                    status = SplitStatus.PENDING
                )
                base.copy(upiQrPayload = buildSplitUpiQrPayload(ledger, base, upiVpa, merchantName))
            }
        } else emptyList()

        val all = settledSplits + newSplits
        val next = ledger.copy(
            splits = all,
            billState = resolveBillState(ledger.grandTotalPaise, all),
            version = ledger.version + 1L,
            updatedAtMs = System.currentTimeMillis()
        )
        validateLedgerInvariant(next)?.let { return SplitEngineResult.Error("INVARIANT_FAILED", it) }
        return SplitEngineResult.Success(next)
    }

    /**
     * Rules 2, 3, 4, 5, 9, 11, 12 + Overpayment & Concurrency (expectedVersion).
     */
    fun recordPayment(
        ledger: SplitBillLedger,
        splitId: String,
        method: SplitPaymentMethod,
        tenderedAmountPaise: Long,
        tipPaise: Long = 0L,
        reference: String = "",
        deviceId: String = "POS",
        actorUid: String = "",
        expectedLedgerVersion: Long? = null,
        overpaymentAction: OverpaymentAction = OverpaymentAction.MOVE_TO_TIP,
        targetExcessSplitId: String? = null,
        upiVpa: String = "",
        merchantName: String = "YO POS"
    ): SplitEngineResult<SplitBillLedger> {
        if (expectedLedgerVersion != null && ledger.version != expectedLedgerVersion) {
            return SplitEngineResult.Error(
                "CONFLICT",
                "Bill updated on another device (expected v$expectedLedgerVersion, found v${ledger.version}). Refresh and retry."
            )
        }
        if (ledger.billState == BillSplitState.SETTLED) {
            return SplitEngineResult.Error("BILL_SETTLED", "Bill is already settled")
        }
        if (tenderedAmountPaise <= 0L) {
            return SplitEngineResult.Error("INVALID_PAYMENT", "Payment amount must be > 0")
        }
        if (method == SplitPaymentMethod.MIXED) {
            return SplitEngineResult.Error("INVALID_METHOD", "Record each method (CASH/UPI/CARD) as a separate transaction")
        }
        val idx = ledger.splits.indexOfFirst { it.id == splitId }
        if (idx < 0) return SplitEngineResult.Error("SPLIT_NOT_FOUND", "Split $splitId not found")

        val split = ledger.splits[idx]
        if (split.locked || split.status == SplitStatus.PAID) {
            return SplitEngineResult.Error("SPLIT_LOCKED", "Split '${split.guestName ?: split.id}' is already PAID and locked")
        }

        val remaining = split.remainingAmountPaise
        val excess = (tenderedAmountPaise - remaining).coerceAtLeast(0L)
        if (excess > 0L && overpaymentAction == OverpaymentAction.REJECT) {
            return SplitEngineResult.Error(
                "OVERPAYMENT",
                "Amount ($tenderedAmountPaise) exceeds split remaining ($remaining)"
            )
        }

        val appliedToSplit = (tenderedAmountPaise - excess).coerceAtLeast(0L)
        val extraTipFromExcess = if (overpaymentAction == OverpaymentAction.MOVE_TO_TIP) excess else 0L
        val cashRounding = if (method == SplitPaymentMethod.CASH) {
            computeCashRoundingPaise(appliedToSplit, ledger.cashRoundingEnabled, ledger.cashRoundingStepPaise)
        } else 0L

        val txId = "TX_${UUID.randomUUID().toString().take(8).uppercase()}"
        val tx = SplitPaymentTransaction(
            id = txId,
            splitId = split.id,
            method = method,
            amountPaise = appliedToSplit,
            tipPaise = tipPaise.coerceAtLeast(0L) + extraTipFromExcess,
            cashRoundingPaise = cashRounding,
            reference = reference,
            deviceId = deviceId,
            actorUid = actorUid,
            receiptNumber = "${ledger.invoiceNumber.ifBlank { ledger.billId }}-${split.id}-${split.payments.size + 1}"
        )
        val newPayments = split.payments + tx
        val newPaid = split.paidAmountPaise + appliedToSplit
        val netPaid = (newPaid - split.refundedAmountPaise).coerceAtLeast(0L)
        val newStatus = resolveSplitStatus(split.targetAmountPaise, netPaid)
        val methodsUsed = newPayments.filter { !it.isRefund }.map { it.method }.toSet()
        val resolvedMethod = if (methodsUsed.size > 1) SplitPaymentMethod.MIXED else method

        val updatedSplit = split.copy(
            paidAmountPaise = newPaid,
            payments = newPayments,
            paymentMethod = resolvedMethod,
            tipAmountPaise = split.tipAmountPaise + tx.tipPaise,
            cashRoundingPaise = split.cashRoundingPaise + cashRounding,
            status = newStatus,
            locked = newStatus == SplitStatus.PAID,
            version = split.version + 1L,
            updatedAtMs = System.currentTimeMillis()
        )
        val refreshedSplit = updatedSplit.copy(
            upiQrPayload = buildSplitUpiQrPayload(ledger, updatedSplit, upiVpa, merchantName)
        )

        var mutableSplits = ledger.splits.toMutableList()
        mutableSplits[idx] = refreshedSplit
        var unallocatedExcess = ledger.unallocatedOverpaymentPaise

        // Redirect overpayment to another open split when requested
        if (excess > 0L && overpaymentAction == OverpaymentAction.APPLY_TO_OTHER_SPLIT) {
            val targetIdx = if (!targetExcessSplitId.isNullOrBlank()) {
                mutableSplits.indexOfFirst { it.id == targetExcessSplitId && !it.locked && it.id != split.id }
            } else {
                mutableSplits.indexOfFirst { !it.locked && it.id != split.id && it.remainingAmountPaise > 0L }
            }
            if (targetIdx >= 0) {
                val other = mutableSplits[targetIdx]
                val transfer = excess.coerceAtMost(other.remainingAmountPaise)
                val leftover = excess - transfer
                val otherTx = SplitPaymentTransaction(
                    id = "TX_XFER_${UUID.randomUUID().toString().take(6).uppercase()}",
                    splitId = other.id,
                    method = method,
                    amountPaise = transfer,
                    reference = "Overpayment transfer from ${split.id}",
                    deviceId = deviceId,
                    actorUid = actorUid,
                    receiptNumber = "${ledger.invoiceNumber.ifBlank { ledger.billId }}-${other.id}-${other.payments.size + 1}"
                )
                val otherNewPaid = other.paidAmountPaise + transfer
                val otherNet = (otherNewPaid - other.refundedAmountPaise).coerceAtLeast(0L)
                val otherStatus = resolveSplitStatus(other.targetAmountPaise, otherNet)
                val updatedOther = other.copy(
                    paidAmountPaise = otherNewPaid,
                    payments = other.payments + otherTx,
                    status = otherStatus,
                    locked = otherStatus == SplitStatus.PAID,
                    version = other.version + 1L,
                    updatedAtMs = System.currentTimeMillis()
                )
                mutableSplits[targetIdx] = updatedOther.copy(
                    upiQrPayload = buildSplitUpiQrPayload(ledger, updatedOther, upiVpa, merchantName)
                )
                unallocatedExcess += leftover
            } else {
                unallocatedExcess += excess
            }
        }

        val updated = ledger.copy(
            splits = mutableSplits,
            unallocatedOverpaymentPaise = unallocatedExcess,
            billState = resolveBillState(ledger.grandTotalPaise, mutableSplits),
            version = ledger.version + 1L,
            updatedAtMs = System.currentTimeMillis()
        )
        return SplitEngineResult.Success(updated)
    }

    /** Rule 10: Full or partial refund per split, unlocking split and recalculating remaining. */
    fun refundSplit(
        ledger: SplitBillLedger,
        splitId: String,
        refundAmountPaise: Long,
        refundMethod: SplitPaymentMethod,
        refundOfTxId: String? = null,
        reason: String = "",
        actorUid: String = "",
        upiVpa: String = "",
        merchantName: String = "YO POS"
    ): SplitEngineResult<SplitBillLedger> {
        val idx = ledger.splits.indexOfFirst { it.id == splitId }
        if (idx < 0) return SplitEngineResult.Error("SPLIT_NOT_FOUND", "Split $splitId not found")
        val split = ledger.splits[idx]
        if (refundAmountPaise <= 0L) {
            return SplitEngineResult.Error("INVALID_REFUND", "Refund amount must be > 0")
        }
        if (refundAmountPaise > split.netPaidPaise) {
            return SplitEngineResult.Error(
                "REFUND_EXCEEDS_PAID",
                "Refund ($refundAmountPaise) exceeds net paid amount (${split.netPaidPaise})"
            )
        }
        val refundTx = SplitPaymentTransaction(
            id = "REF_${UUID.randomUUID().toString().take(8).uppercase()}",
            splitId = split.id,
            method = refundMethod,
            amountPaise = refundAmountPaise,
            isRefund = true,
            refundOfTxId = refundOfTxId,
            reference = reason.ifBlank { "Split refund" },
            actorUid = actorUid
        )
        val newRefunded = split.refundedAmountPaise + refundAmountPaise
        val newNetPaid = (split.paidAmountPaise - newRefunded).coerceAtLeast(0L)
        val newStatus = resolveSplitStatus(split.targetAmountPaise, newNetPaid)
        val updatedSplit = split.copy(
            refundedAmountPaise = newRefunded,
            payments = split.payments + refundTx,
            status = newStatus,
            locked = newStatus == SplitStatus.PAID,
            version = split.version + 1L,
            updatedAtMs = System.currentTimeMillis()
        )
        val list = ledger.splits.toMutableList()
        list[idx] = updatedSplit.copy(
            upiQrPayload = buildSplitUpiQrPayload(ledger, updatedSplit, upiVpa, merchantName)
        )
        return SplitEngineResult.Success(
            ledger.copy(
                splits = list,
                billState = resolveBillState(ledger.grandTotalPaise, list),
                version = ledger.version + 1L,
                updatedAtMs = System.currentTimeMillis()
            )
        )
    }

    /** Rule 11: Add tip directly to a split or proportionally on remaining balance. */
    fun addTipToSplit(ledger: SplitBillLedger, splitId: String, tipPaise: Long): SplitEngineResult<SplitBillLedger> {
        if (tipPaise < 0L) return SplitEngineResult.Error("INVALID_TIP", "Tip cannot be negative")
        val idx = ledger.splits.indexOfFirst { it.id == splitId }
        if (idx < 0) return SplitEngineResult.Error("SPLIT_NOT_FOUND", "Split $splitId not found")
        val list = ledger.splits.toMutableList()
        val s = list[idx]
        list[idx] = s.copy(tipAmountPaise = s.tipAmountPaise + tipPaise, version = s.version + 1L)
        return SplitEngineResult.Success(ledger.copy(splits = list, version = ledger.version + 1L))
    }

    /** Transition FULLY_PAID → SETTLED after final receipt/drawer close. */
    fun finalizeSettlement(ledger: SplitBillLedger): SplitEngineResult<SplitBillLedger> {
        if (ledger.totalNetPaidPaise != ledger.grandTotalPaise) {
            return SplitEngineResult.Error(
                "NOT_FULLY_PAID",
                "Cannot settle bill: net paid (${ledger.totalNetPaidPaise}) != grand total (${ledger.grandTotalPaise})"
            )
        }
        return SplitEngineResult.Success(
            ledger.copy(
                billState = BillSplitState.SETTLED,
                splits = ledger.splits.map { it.copy(locked = true, upiQrPayload = null) },
                version = ledger.version + 1L,
                updatedAtMs = System.currentTimeMillis()
            )
        )
    }

    /** Rule 13: Individual split receipt OR consolidated bill receipt. */
    fun buildReceipt(ledger: SplitBillLedger, splitId: String? = null): SplitReceiptPayload? {
        return if (splitId != null) {
            val s = ledger.splits.firstOrNull { it.id == splitId } ?: return null
            val breakdown = s.payments
                .groupBy { it.method }
                .mapValues { (_, txs) -> txs.sumOf { if (it.isRefund) -it.amountPaise else it.amountPaise } }
            SplitReceiptPayload(
                billId = ledger.billId,
                invoiceNumber = ledger.invoiceNumber,
                isConsolidated = false,
                splitId = s.id,
                guestLabel = s.guestName ?: s.id,
                items = s.items,
                targetAmountPaise = s.targetAmountPaise,
                paidAmountPaise = s.netPaidPaise,
                remainingAmountPaise = s.remainingAmountPaise,
                tipAmountPaise = s.tipAmountPaise,
                cashRoundingPaise = s.cashRoundingPaise,
                paymentBreakdown = breakdown,
                transactions = s.payments
            )
        } else {
            val allTxs = ledger.splits.flatMap { it.payments }
            val breakdown = allTxs
                .groupBy { it.method }
                .mapValues { (_, txs) -> txs.sumOf { if (it.isRefund) -it.amountPaise else it.amountPaise } }
            SplitReceiptPayload(
                billId = ledger.billId,
                invoiceNumber = ledger.invoiceNumber,
                isConsolidated = true,
                guestLabel = "Consolidated Bill (${ledger.splits.size} splits)",
                items = ledger.splits.flatMap { it.items },
                targetAmountPaise = ledger.grandTotalPaise,
                paidAmountPaise = ledger.totalNetPaidPaise,
                remainingAmountPaise = ledger.totalRemainingPaise,
                tipAmountPaise = ledger.totalTipPaise,
                cashRoundingPaise = ledger.totalCashRoundingPaise,
                paymentBreakdown = breakdown,
                transactions = allTxs
            )
        }
    }

    private fun resolveSplitStatus(targetPaise: Long, netPaidPaise: Long): SplitStatus = when {
        netPaidPaise <= 0L -> SplitStatus.PENDING
        netPaidPaise >= targetPaise -> SplitStatus.PAID
        else -> SplitStatus.PARTIALLY_PAID
    }

    private fun resolveBillState(grandTotalPaise: Long, splits: List<PaymentSplit>): BillSplitState {
        val totalPaid = splits.sumOf { it.netPaidPaise }
        return when {
            grandTotalPaise > 0L && totalPaid >= grandTotalPaise -> BillSplitState.FULLY_PAID
            totalPaid > 0L -> BillSplitState.PARTIALLY_PAID
            splits.size > 1 -> BillSplitState.SPLIT_INITIATED
            else -> BillSplitState.OPEN
        }
    }
}
