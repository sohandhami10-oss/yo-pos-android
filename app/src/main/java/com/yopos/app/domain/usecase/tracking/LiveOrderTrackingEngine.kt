package com.yopos.app.domain.usecase.tracking

import com.yopos.app.data.model.CustomerTrackingPayload
import com.yopos.app.data.model.OrderTrackingRecord
import com.yopos.app.data.model.TrackedOrderItem
import com.yopos.app.data.model.TrackingItemStatus
import com.yopos.app.data.model.TrackingState
import com.yopos.app.domain.model.OrderChannel
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

sealed class TrackingResult<out T> {
    data class Success<T>(val value: T) : TrackingResult<T>()
    data class Error(val code: String, val message: String) : TrackingResult<Nothing>()
}

@Singleton
class LiveOrderTrackingEngine @Inject constructor() {

    private val rng = SecureRandom()
    private val shortAlphabet = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"
    private val rateWindowMap = ConcurrentHashMap<String, MutableList<Long>>()

    /**
     * Explicit strict forward-only transition table.
     * CANCELLED / VOIDED are allowed only from early non-finalized states.
     */
    val allowedTransitions: Map<TrackingState, Set<TrackingState>> = mapOf(
        TrackingState.DRAFT to setOf(
            TrackingState.PLACED, TrackingState.KOT_SENT, TrackingState.CANCELLED, TrackingState.VOIDED
        ),
        TrackingState.PLACED to setOf(
            TrackingState.KOT_SENT, TrackingState.PREPARING, TrackingState.CANCELLED, TrackingState.VOIDED
        ),
        TrackingState.KOT_SENT to setOf(
            TrackingState.PREPARING, TrackingState.PARTIALLY_READY, TrackingState.READY,
            TrackingState.BILL_GENERATED, TrackingState.CANCELLED, TrackingState.VOIDED
        ),
        TrackingState.PREPARING to setOf(
            TrackingState.PARTIALLY_READY, TrackingState.READY, TrackingState.SERVED,
            TrackingState.BILL_GENERATED, TrackingState.CANCELLED, TrackingState.VOIDED
        ),
        TrackingState.PARTIALLY_READY to setOf(
            TrackingState.READY, TrackingState.SERVED, TrackingState.BILL_GENERATED, TrackingState.VOIDED
        ),
        TrackingState.READY to setOf(
            TrackingState.SERVED, TrackingState.BILL_GENERATED, TrackingState.PARTIALLY_PAID,
            TrackingState.PAID, TrackingState.VOIDED
        ),
        TrackingState.SERVED to setOf(
            TrackingState.BILL_GENERATED, TrackingState.PARTIALLY_PAID, TrackingState.PAID, TrackingState.COMPLETED
        ),
        TrackingState.BILL_GENERATED to setOf(
            TrackingState.PARTIALLY_PAID, TrackingState.PAID, TrackingState.VOIDED
        ),
        TrackingState.PARTIALLY_PAID to setOf(
            TrackingState.PAID, TrackingState.COMPLETED
        ),
        TrackingState.PAID to setOf(
            TrackingState.COMPLETED
        ),
        TrackingState.COMPLETED to emptySet(),
        TrackingState.CANCELLED to emptySet(),
        TrackingState.VOIDED to emptySet()
    )

    fun generateTrackingToken(): Pair<String, String> {
        val uuid = UUID.randomUUID().toString().replace("-", "")
        val short = buildString(6) {
            repeat(6) { append(shortAlphabet[rng.nextInt(shortAlphabet.length)]) }
        }
        return "${uuid}_$short" to short
    }

    fun createRecord(
        orderId: String,
        orderNumber: String,
        outletId: String,
        outletName: String,
        tableNo: String?,
        channel: OrderChannel,
        items: List<TrackedOrderItem>,
        initialState: TrackingState = TrackingState.PLACED,
        requirePhoneVerify: Boolean = false,
        customerPhone: String? = null,
        linkExpiryHours: Int = 6,
        nowMs: Long = System.currentTimeMillis()
    ): OrderTrackingRecord {
        val (token, shortCode) = generateTrackingToken()
        val last4 = customerPhone?.filter { it.isDigit() }?.takeLast(4)?.takeIf { it.length == 4 }
        return OrderTrackingRecord(
            orderId = orderId,
            orderNumber = orderNumber,
            outletId = outletId,
            outletName = outletName,
            tableNo = tableNo,
            channel = channel,
            trackingToken = token,
            shortCode = shortCode,
            requirePhoneVerify = requirePhoneVerify && last4 != null,
            verifiedPhoneLast4 = last4,
            state = initialState,
            items = items,
            stageTimestamps = mapOf(initialState to nowMs),
            estimatedRemainingMins = estimateRemainingMinutes(items, initialState),
            linkExpiryHours = linkExpiryHours.coerceAtLeast(1),
            updatedAtMs = nowMs
        )
    }

    /** Check if a transition from current → target is valid. */
    fun canTransition(from: TrackingState, to: TrackingState): Boolean {
        if (from == to) return true
        return allowedTransitions[from]?.contains(to) == true
    }

    /**
     * Derive order tracking state from item statuses + bill/payment status.
     * Handles: split KOTs, cancelled items after KOT, partial serve, bill generation & payment.
     */
    fun deriveState(
        current: TrackingState,
        items: List<TrackedOrderItem>,
        billGenerated: Boolean,
        billPaidPaise: Long,
        billGrandTotalPaise: Long
    ): TrackingState {
        if (current == TrackingState.CANCELLED || current == TrackingState.VOIDED || current == TrackingState.COMPLETED) {
            return current
        }
        // Bill & payment states take highest priority forward
        if (billGrandTotalPaise > 0L && billPaidPaise >= billGrandTotalPaise) {
            return TrackingState.PAID
        }
        if (billPaidPaise > 0L && billPaidPaise < billGrandTotalPaise) {
            return TrackingState.PARTIALLY_PAID
        }
        if (billGenerated) {
            return TrackingState.BILL_GENERATED
        }

        val activeItems = items.filter { it.status != TrackingItemStatus.CANCELLED }
        if (activeItems.isEmpty()) {
            return if (items.isNotEmpty()) TrackingState.CANCELLED else current
        }

        val allServed = activeItems.all { it.status == TrackingItemStatus.SERVED }
        val allReadyOrServed = activeItems.all {
            it.status == TrackingItemStatus.READY || it.status == TrackingItemStatus.SERVED
        }
        val anyReadyOrServed = activeItems.any {
            it.status == TrackingItemStatus.READY || it.status == TrackingItemStatus.SERVED
        }
        val anyPreparing = activeItems.any { it.status == TrackingItemStatus.PREPARING }
        val anyKotSent = activeItems.any { it.status == TrackingItemStatus.SENT_TO_KITCHEN || !it.kotBatchId.isNullOrBlank() }

        val derivedFromItems = when {
            allServed -> TrackingState.SERVED
            allReadyOrServed -> TrackingState.READY
            anyReadyOrServed -> TrackingState.PARTIALLY_READY
            anyPreparing -> TrackingState.PREPARING
            anyKotSent -> TrackingState.KOT_SENT
            else -> current
        }

        // Strict forward-only guarantee (except split-KOT adding new items never regresses paid/billed)
        return if (derivedFromItems.stepOrder >= current.stepOrder) derivedFromItems else current
    }

    /** Update a single item status (e.g. from KDS tap) and re-derive order state. */
    fun updateItemStatus(
        record: OrderTrackingRecord,
        lineId: String,
        newStatus: TrackingItemStatus,
        nowMs: Long = System.currentTimeMillis()
    ): TrackingResult<OrderTrackingRecord> {
        val idx = record.items.indexOfFirst { it.lineId == lineId }
        if (idx < 0) return TrackingResult.Error("ITEM_NOT_FOUND", "Order line $lineId not found")
        if (record.state == TrackingState.COMPLETED || record.state == TrackingState.CANCELLED || record.state == TrackingState.VOIDED) {
            return TrackingResult.Error("TERMINAL_STATE", "Order is already ${record.state.name}")
        }
        val list = record.items.toMutableList()
        list[idx] = list[idx].copy(status = newStatus, updatedAtMs = nowMs)

        val derived = deriveState(
            current = record.state,
            items = list,
            billGenerated = record.billGenerated,
            billPaidPaise = record.billPaidPaise,
            billGrandTotalPaise = record.billGrandTotalPaise
        )
        val ts = if (derived != record.state && !record.stageTimestamps.containsKey(derived)) {
            record.stageTimestamps + (derived to nowMs)
        } else record.stageTimestamps

        return TrackingResult.Success(
            record.copy(
                items = list,
                state = derived,
                stageTimestamps = ts,
                estimatedRemainingMins = estimateRemainingMinutes(list, derived),
                version = record.version + 1L,
                updatedAtMs = nowMs
            )
        )
    }

    /** Edge case: Split KOT batch appended to an already active order. */
    fun appendSplitKotBatch(
        record: OrderTrackingRecord,
        kotBatchId: String,
        newItems: List<TrackedOrderItem>,
        nowMs: Long = System.currentTimeMillis()
    ): OrderTrackingRecord {
        val tagged = newItems.map {
            it.copy(kotBatchId = kotBatchId, status = TrackingItemStatus.SENT_TO_KITCHEN, updatedAtMs = nowMs)
        }
        val merged = record.items + tagged
        // If order was already READY/SERVED and customer ordered a new round, keep forward status cleanly
        val derived = deriveState(record.state, merged, record.billGenerated, record.billPaidPaise, record.billGrandTotalPaise)
        return record.copy(
            items = merged,
            state = derived,
            stageTimestamps = if (!record.stageTimestamps.containsKey(TrackingState.KOT_SENT)) {
                record.stageTimestamps + (TrackingState.KOT_SENT to nowMs)
            } else record.stageTimestamps,
            estimatedRemainingMins = estimateRemainingMinutes(merged, derived),
            version = record.version + 1L,
            updatedAtMs = nowMs
        )
    }

    /** Edge case: Order transferred to a different table. */
    fun moveToTable(record: OrderTrackingRecord, newTableNo: String, nowMs: Long = System.currentTimeMillis()): OrderTrackingRecord =
        record.copy(tableNo = newTableNo.trim(), version = record.version + 1L, updatedAtMs = nowMs)

    /** Explicit state transition (e.g. PLACED → CANCELLED, PAID → COMPLETED, BILL_GENERATED). */
    fun transitionTo(
        record: OrderTrackingRecord,
        target: TrackingState,
        billId: String? = record.billId,
        paidPaise: Long = record.billPaidPaise,
        grandTotalPaise: Long = record.billGrandTotalPaise,
        nowMs: Long = System.currentTimeMillis()
    ): TrackingResult<OrderTrackingRecord> {
        if (!canTransition(record.state, target)) {
            return TrackingResult.Error(
                "INVALID_TRANSITION",
                "Cannot move order tracking from ${record.state.name} to ${target.name}"
            )
        }
        val ts = record.stageTimestamps + (target to nowMs)
        val paidAt = if (target == TrackingState.PAID) record.paidAtMs ?: nowMs else record.paidAtMs
        return TrackingResult.Success(
            record.copy(
                state = target,
                billId = billId,
                billGenerated = target == TrackingState.BILL_GENERATED || target == TrackingState.PARTIALLY_PAID || target == TrackingState.PAID || target == TrackingState.COMPLETED || record.billGenerated,
                billPaidPaise = paidPaise,
                billGrandTotalPaise = grandTotalPaise,
                stageTimestamps = ts,
                paidAtMs = paidAt,
                estimatedRemainingMins = estimateRemainingMinutes(record.items, target),
                version = record.version + 1L,
                updatedAtMs = nowMs
            )
        )
    }

    /** Per-token/device sliding window rate limit (default 30 checks / minute). */
    fun checkRateLimit(clientKey: String, maxPerMinute: Int = 30, nowMs: Long = System.currentTimeMillis()): Boolean {
        val windowStart = nowMs - 60_000L
        val bucket = rateWindowMap.computeIfAbsent(clientKey) { mutableListOf() }
        synchronized(bucket) {
            bucket.removeAll { it < windowStart }
            if (bucket.size >= maxPerMinute) return false
            bucket.add(nowMs)
            return true
        }
    }

    /** Build customer-facing live payload with token, expiry, and optional phone check. */
    fun buildCustomerPayload(
        record: OrderTrackingRecord,
        providedToken: String,
        providedPhoneLast4: String? = null,
        clientKey: String = "anonymous",
        nowMs: Long = System.currentTimeMillis()
    ): TrackingResult<CustomerTrackingPayload> {
        if (!checkRateLimit(clientKey, nowMs = nowMs)) {
            return TrackingResult.Error("RATE_LIMITED", "Too many status checks. Please wait a moment.")
        }
        if (providedToken != record.trackingToken && providedToken != record.shortCode) {
            return TrackingResult.Error("INVALID_TOKEN", "Tracking link is invalid.")
        }
        val linkValidUntil = record.paidAtMs?.let { it + (record.linkExpiryHours * 3_600_000L) }
        if (linkValidUntil != null && nowMs > linkValidUntil) {
            return TrackingResult.Error("LINK_EXPIRED", "This tracking link has expired.")
        }
        if (record.requirePhoneVerify && record.verifiedPhoneLast4 != null) {
            val cleanInput = providedPhoneLast4?.filter { it.isDigit() }?.takeLast(4)
            if (cleanInput != record.verifiedPhoneLast4) {
                return TrackingResult.Error("PHONE_VERIFY_REQUIRED", "Verify last 4 digits of your phone number.")
            }
        }
        val canCallWaiter = record.channel == OrderChannel.DINE_IN &&
            record.state.stepOrder in TrackingState.PLACED.stepOrder..TrackingState.BILL_GENERATED.stepOrder
        return TrackingResult.Success(
            CustomerTrackingPayload(
                orderId = record.orderId,
                orderNumber = record.orderNumber,
                outletName = record.outletName,
                tableNo = record.tableNo,
                channel = record.channel,
                currentState = record.state,
                progressPercent = record.state.progressPercent,
                items = record.items,
                timestamps = record.stageTimestamps.mapKeys { it.key.name },
                estimatedRemainingMins = record.estimatedRemainingMins,
                canCallWaiter = canCallWaiter,
                linkValidUntilMs = linkValidUntil,
                phoneVerificationRequired = record.requirePhoneVerify,
                shortCode = record.shortCode,
                updatedAtMs = record.updatedAtMs
            )
        )
    }

    fun estimateRemainingMinutes(items: List<TrackedOrderItem>, state: TrackingState): Int {
        if (state.stepOrder >= TrackingState.SERVED.stepOrder || state == TrackingState.CANCELLED || state == TrackingState.VOIDED) {
            return 0
        }
        if (state == TrackingState.READY) return 1
        val pendingOrPrep = items.filter {
            it.status != TrackingItemStatus.READY &&
                it.status != TrackingItemStatus.SERVED &&
                it.status != TrackingItemStatus.CANCELLED
        }
        if (pendingOrPrep.isEmpty()) return 0
        val maxEta = pendingOrPrep.maxOf { item ->
            when (item.status) {
                TrackingItemStatus.PREPARING -> (item.prepEtaMins * 0.6).toInt().coerceAtLeast(2)
                else -> item.prepEtaMins.coerceAtLeast(4)
            }
        }
        return maxEta
    }
}
