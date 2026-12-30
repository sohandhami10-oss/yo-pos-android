package com.yopos.app.domain.usecase.tracking

import com.yopos.app.data.model.CustomerLiveTrackingPayload
import com.yopos.app.data.model.LifecycleItemStatus
import com.yopos.app.data.model.LifecycleOrderItem
import com.yopos.app.data.model.LifecycleOrderStatus
import com.yopos.app.data.model.OrderLifecycleRecord
import com.yopos.app.data.model.OrderStatusAuditEntry
import com.yopos.app.domain.model.OrderChannel
import java.security.SecureRandom
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

sealed class LifecycleResult<out T> {
    data class Success<T>(val value: T) : LifecycleResult<T>()
    data class Rejected(val code: String, val message: String) : LifecycleResult<Nothing>()
}

/**
 * Pure, deterministic, unit-testable Single Source of Truth for YO POS order states.
 * Guarantees:
 * - Forward-only progression (CANCELLED / VOIDED only from allowed early states)
 * - Automatic order status derivation from item statuses + bill/payment state
 * - Permanent lock once PAID or COMPLETED (or CANCELLED / VOIDED)
 * - Accurate isLive / trackingActive / canTrack / closedAt flags (fixes "always LIVE" bug)
 */
@Singleton
class OrderLifecycleStateMachine @Inject constructor() {

    private val rng = SecureRandom()
    private val codeChars = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"

    /** Strict transition table. No jumping backwards. */
    val forwardTransitions: Map<LifecycleOrderStatus, Set<LifecycleOrderStatus>> = mapOf(
        LifecycleOrderStatus.DRAFT to setOf(
            LifecycleOrderStatus.PLACED,
            LifecycleOrderStatus.KOT_SENT,
            LifecycleOrderStatus.CANCELLED,
            LifecycleOrderStatus.VOIDED
        ),
        LifecycleOrderStatus.PLACED to setOf(
            LifecycleOrderStatus.KOT_SENT,
            LifecycleOrderStatus.PREPARING,
            LifecycleOrderStatus.CANCELLED,
            LifecycleOrderStatus.VOIDED
        ),
        LifecycleOrderStatus.KOT_SENT to setOf(
            LifecycleOrderStatus.PREPARING,
            LifecycleOrderStatus.PARTIALLY_READY,
            LifecycleOrderStatus.READY,
            LifecycleOrderStatus.BILL_GENERATED,
            LifecycleOrderStatus.CANCELLED,
            LifecycleOrderStatus.VOIDED
        ),
        LifecycleOrderStatus.PREPARING to setOf(
            LifecycleOrderStatus.PARTIALLY_READY,
            LifecycleOrderStatus.READY,
            LifecycleOrderStatus.SERVED,
            LifecycleOrderStatus.BILL_GENERATED,
            LifecycleOrderStatus.CANCELLED,
            LifecycleOrderStatus.VOIDED
        ),
        LifecycleOrderStatus.PARTIALLY_READY to setOf(
            LifecycleOrderStatus.READY,
            LifecycleOrderStatus.SERVED,
            LifecycleOrderStatus.BILL_GENERATED
        ),
        LifecycleOrderStatus.READY to setOf(
            LifecycleOrderStatus.SERVED,
            LifecycleOrderStatus.BILL_GENERATED,
            LifecycleOrderStatus.PARTIALLY_PAID,
            LifecycleOrderStatus.PAID
        ),
        LifecycleOrderStatus.SERVED to setOf(
            LifecycleOrderStatus.BILL_GENERATED,
            LifecycleOrderStatus.PARTIALLY_PAID,
            LifecycleOrderStatus.PAID,
            LifecycleOrderStatus.COMPLETED
        ),
        LifecycleOrderStatus.BILL_GENERATED to setOf(
            LifecycleOrderStatus.PARTIALLY_PAID,
            LifecycleOrderStatus.PAID
        ),
        LifecycleOrderStatus.PARTIALLY_PAID to setOf(
            LifecycleOrderStatus.PAID
        ),
        LifecycleOrderStatus.PAID to setOf(
            LifecycleOrderStatus.COMPLETED
        ),
        LifecycleOrderStatus.COMPLETED to emptySet(),
        LifecycleOrderStatus.CANCELLED to emptySet(),
        LifecycleOrderStatus.VOIDED to emptySet()
    )

    fun generateTrackingToken(): Pair<String, String> {
        val raw = UUID.randomUUID().toString().replace("-", "")
        val short = buildString(6) { repeat(6) { append(codeChars[rng.nextInt(codeChars.length)]) } }
        return "${raw}_$short" to short
    }

    /** Pure validation check for any transition request. */
    fun validateTransition(
        from: LifecycleOrderStatus,
        to: LifecycleOrderStatus,
        isLocked: Boolean = from.isClosedOrLocked,
        isManager: Boolean = false
    ): String? {
        if (from == to) return null
        if (from == LifecycleOrderStatus.PAID && to == LifecycleOrderStatus.COMPLETED) return null
        if (isLocked || from.isTerminal) {
            return "Order is locked in ${from.label} state and cannot move to ${to.label}."
        }
        if ((to == LifecycleOrderStatus.CANCELLED || to == LifecycleOrderStatus.VOIDED) && !from.allowsCancelOrVoid) {
            return if (isManager) {
                "Use Manager Force-Complete/Credit Note flow instead of ${to.label} after ${from.label}."
            } else {
                "Order cannot be ${to.label} once in ${from.label} state."
            }
        }
        val allowed = forwardTransitions[from].orEmpty()
        if (!allowed.contains(to)) {
            return "Invalid order transition: ${from.label} → ${to.label}."
        }
        return null
    }

    /** Pure derivation of Order status from item-level statuses + bill/payment state. */
    fun deriveOrderStatus(
        current: LifecycleOrderStatus,
        items: List<LifecycleOrderItem>,
        billGenerated: Boolean,
        paidPaise: Long,
        grandTotalPaise: Long
    ): LifecycleOrderStatus {
        if (current == LifecycleOrderStatus.COMPLETED ||
            current == LifecycleOrderStatus.CANCELLED ||
            current == LifecycleOrderStatus.VOIDED
        ) {
            return current
        }
        // Payment / bill statuses always dominate forward
        if (grandTotalPaise > 0L && paidPaise >= grandTotalPaise) return LifecycleOrderStatus.PAID
        if (paidPaise > 0L && paidPaise < grandTotalPaise) return LifecycleOrderStatus.PARTIALLY_PAID
        if (billGenerated) return LifecycleOrderStatus.BILL_GENERATED
        if (current == LifecycleOrderStatus.PAID) return LifecycleOrderStatus.PAID

        val activeItems = items.filter { it.status != LifecycleItemStatus.CANCELLED }
        if (items.isNotEmpty() && activeItems.isEmpty()) {
            return LifecycleOrderStatus.CANCELLED
        }
        if (activeItems.isEmpty()) return current

        val allServed = activeItems.all { it.status == LifecycleItemStatus.SERVED }
        val allReadyOrServed = activeItems.all {
            it.status == LifecycleItemStatus.READY || it.status == LifecycleItemStatus.SERVED
        }
        val anyReadyOrServed = activeItems.any {
            it.status == LifecycleItemStatus.READY || it.status == LifecycleItemStatus.SERVED
        }
        val anyPreparing = activeItems.any { it.status == LifecycleItemStatus.PREPARING }
        val anySent = activeItems.any { it.status == LifecycleItemStatus.SENT_TO_KITCHEN }

        val derived = when {
            allServed -> LifecycleOrderStatus.SERVED
            allReadyOrServed -> LifecycleOrderStatus.READY
            anyReadyOrServed -> LifecycleOrderStatus.PARTIALLY_READY
            anyPreparing -> LifecycleOrderStatus.PREPARING
            anySent -> LifecycleOrderStatus.KOT_SENT
            else -> current
        }
        // Forward-only guarantee (split KOT appending new items never regresses forward state)
        return if (derived.order >= current.order) derived else current
    }

    /** Create a fresh authoritative tracking record on order creation. */
    fun createOrder(
        orderId: String,
        orderNumber: String,
        outletId: String,
        outletName: String,
        tableNo: String,
        channel: OrderChannel,
        guestName: String,
        items: List<LifecycleOrderItem>,
        initialStatus: LifecycleOrderStatus = LifecycleOrderStatus.PLACED,
        changedBy: String,
        deviceId: String,
        linkExpiryHours: Int = 18,
        nowMs: Long = System.currentTimeMillis()
    ): OrderLifecycleRecord {
        val (token, shortCode) = generateTrackingToken()
        val total = items.filter { it.status != LifecycleItemStatus.CANCELLED }.sumOf { it.pricePaise * it.qty }
        val closed = initialStatus.isClosedOrLocked
        return OrderLifecycleRecord(
            orderId = orderId,
            orderNumber = orderNumber,
            outletId = outletId,
            outletName = outletName,
            tableNo = tableNo.ifBlank { "COUNTER" },
            channel = channel,
            guestName = guestName.ifBlank { "Guest" },
            trackingToken = token,
            shortCode = shortCode,
            currentStatus = initialStatus,
            items = items,
            grandTotalPaise = total,
            stageTimestamps = mapOf(initialStatus.name to nowMs),
            auditTrail = listOf(
                OrderStatusAuditEntry(
                    id = "AUD_${UUID.randomUUID().toString().take(8)}",
                    fromStatus = LifecycleOrderStatus.DRAFT,
                    toStatus = initialStatus,
                    timestampMs = nowMs,
                    changedBy = changedBy,
                    deviceId = deviceId,
                    reason = "Order created"
                )
            ),
            isLive = !closed,
            trackingActive = !closed,
            canTrack = true,
            isLocked = closed,
            closedAtMs = if (closed) nowMs else null,
            linkExpiryHours = linkExpiryHours.coerceIn(1, 72),
            estimatedRemainingMins = estimateEtaMins(items, initialStatus),
            version = 1L,
            updatedAtMs = nowMs
        )
    }

    /** Apply a validated status transition with full audit entry & lifecycle closure flags. */
    fun applyTransition(
        record: OrderLifecycleRecord,
        target: LifecycleOrderStatus,
        changedBy: String,
        deviceId: String,
        reason: String,
        isManager: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ): LifecycleResult<OrderLifecycleRecord> {
        val err = validateTransition(record.currentStatus, target, record.isLocked, isManager)
        if (err != null) return LifecycleResult.Rejected("INVALID_TRANSITION", err)
        if (record.currentStatus == target) return LifecycleResult.Success(record)

        val nowClosed = target.isClosedOrLocked
        val paidAt = if (target == LifecycleOrderStatus.PAID || target == LifecycleOrderStatus.COMPLETED) {
            record.paidAtMs ?: nowMs
        } else record.paidAtMs
        val closedAt = if (nowClosed) record.closedAtMs ?: nowMs else null

        val nextItems = when (target) {
            LifecycleOrderStatus.KOT_SENT -> record.items.map {
                if (it.status == LifecycleItemStatus.PENDING) it.copy(status = LifecycleItemStatus.SENT_TO_KITCHEN, updatedAtMs = nowMs) else it
            }
            LifecycleOrderStatus.PREPARING -> record.items.map {
                if (it.status == LifecycleItemStatus.PENDING || it.status == LifecycleItemStatus.SENT_TO_KITCHEN) {
                    it.copy(status = LifecycleItemStatus.PREPARING, updatedAtMs = nowMs)
                } else it
            }
            LifecycleOrderStatus.READY -> record.items.map {
                if (it.status != LifecycleItemStatus.CANCELLED && it.status != LifecycleItemStatus.SERVED) {
                    it.copy(status = LifecycleItemStatus.READY, updatedAtMs = nowMs)
                } else it
            }
            LifecycleOrderStatus.SERVED,
            LifecycleOrderStatus.BILL_GENERATED,
            LifecycleOrderStatus.PARTIALLY_PAID,
            LifecycleOrderStatus.PAID,
            LifecycleOrderStatus.COMPLETED -> record.items.map {
                if (it.status != LifecycleItemStatus.CANCELLED) it.copy(status = LifecycleItemStatus.SERVED, updatedAtMs = nowMs) else it
            }
            LifecycleOrderStatus.CANCELLED,
            LifecycleOrderStatus.VOIDED -> record.items.map {
                it.copy(status = LifecycleItemStatus.CANCELLED, updatedAtMs = nowMs)
            }
            else -> record.items
        }

        val audit = OrderStatusAuditEntry(
            id = "AUD_${UUID.randomUUID().toString().take(8)}",
            fromStatus = record.currentStatus,
            toStatus = target,
            timestampMs = nowMs,
            changedBy = changedBy,
            deviceId = deviceId,
            reason = reason.ifBlank { "Status updated to ${target.label}" }
        )
        val timestamps = if (!record.stageTimestamps.containsKey(target.name)) {
            record.stageTimestamps + (target.name to nowMs)
        } else record.stageTimestamps

        return LifecycleResult.Success(
            record.copy(
                currentStatus = target,
                items = nextItems,
                stageTimestamps = timestamps,
                auditTrail = record.auditTrail + audit,
                isLive = !nowClosed,
                trackingActive = !nowClosed,
                isLocked = nowClosed,
                canTrack = !target.isClosedOrLocked || !record.isExpired(nowMs),
                paidAtMs = paidAt,
                closedAtMs = closedAt,
                estimatedRemainingMins = estimateEtaMins(nextItems, target),
                version = record.version + 1L,
                updatedAtMs = nowMs
            )
        )
    }

    /** Update one item's status (KDS tap / partial serve / cancel item after send) & re-derive order status. */
    fun updateItemStatus(
        record: OrderLifecycleRecord,
        lineId: String,
        newItemStatus: LifecycleItemStatus,
        changedBy: String,
        deviceId: String,
        reason: String = "Item updated",
        nowMs: Long = System.currentTimeMillis()
    ): LifecycleResult<OrderLifecycleRecord> {
        if (record.isLocked || record.currentStatus.isClosedOrLocked) {
            return LifecycleResult.Rejected("ORDER_LOCKED", "Order is locked in ${record.currentStatus.label} state.")
        }
        val idx = record.items.indexOfFirst { it.lineId == lineId }
        if (idx < 0) return LifecycleResult.Rejected("ITEM_NOT_FOUND", "Item $lineId not found.")
        val prevItem = record.items[idx]
        if (prevItem.status == LifecycleItemStatus.SERVED && newItemStatus != LifecycleItemStatus.SERVED) {
            return LifecycleResult.Rejected("ITEM_ALREADY_SERVED", "Served item cannot move backward.")
        }
        if (prevItem.status == LifecycleItemStatus.CANCELLED) {
            return LifecycleResult.Rejected("ITEM_CANCELLED", "Cancelled item cannot be modified.")
        }

        val nextItems = record.items.toMutableList()
        nextItems[idx] = prevItem.copy(status = newItemStatus, updatedAtMs = nowMs)
        val derived = deriveOrderStatus(
            current = record.currentStatus,
            items = nextItems,
            billGenerated = record.billStatus == "BILL_GENERATED" || record.billStatus == "PARTIALLY_PAID" || record.billStatus == "PAID",
            paidPaise = record.paidPaise,
            grandTotalPaise = record.grandTotalPaise
        )
        val nextAudit = if (derived != record.currentStatus) {
            record.auditTrail + OrderStatusAuditEntry(
                id = "AUD_${UUID.randomUUID().toString().take(8)}",
                fromStatus = record.currentStatus,
                toStatus = derived,
                timestampMs = nowMs,
                changedBy = changedBy,
                deviceId = deviceId,
                reason = "$reason (${prevItem.name} → ${newItemStatus.label})"
            )
        } else record.auditTrail
        val nextTs = if (derived != record.currentStatus && !record.stageTimestamps.containsKey(derived.name)) {
            record.stageTimestamps + (derived.name to nowMs)
        } else record.stageTimestamps
        val nowClosed = derived.isClosedOrLocked

        return LifecycleResult.Success(
            record.copy(
                currentStatus = derived,
                items = nextItems,
                stageTimestamps = nextTs,
                auditTrail = nextAudit,
                isLive = !nowClosed,
                trackingActive = !nowClosed,
                isLocked = nowClosed,
                closedAtMs = if (nowClosed) record.closedAtMs ?: nowMs else null,
                estimatedRemainingMins = estimateEtaMins(nextItems, derived),
                version = record.version + 1L,
                updatedAtMs = nowMs
            )
        )
    }

    /** Edge case: Split KOT batch appended to an active order. */
    fun sendSplitKotBatch(
        record: OrderLifecycleRecord,
        kotBatchId: String,
        newItems: List<LifecycleOrderItem>,
        changedBy: String,
        deviceId: String,
        nowMs: Long = System.currentTimeMillis()
    ): LifecycleResult<OrderLifecycleRecord> {
        if (record.isLocked || record.currentStatus.isClosedOrLocked) {
            return LifecycleResult.Rejected("ORDER_LOCKED", "Cannot send KOT for a closed/locked order.")
        }
        val tagged = newItems.map {
            it.copy(kotBatchId = kotBatchId, status = LifecycleItemStatus.SENT_TO_KITCHEN, updatedAtMs = nowMs)
        }
        val merged = record.items + tagged
        val derived = deriveOrderStatus(record.currentStatus, merged, record.billStatus != "NONE", record.paidPaise, record.grandTotalPaise)
        val newTotal = merged.filter { it.status != LifecycleItemStatus.CANCELLED }.sumOf { it.pricePaise * it.qty }
        val audit = OrderStatusAuditEntry(
            id = "AUD_${UUID.randomUUID().toString().take(8)}",
            fromStatus = record.currentStatus,
            toStatus = derived,
            timestampMs = nowMs,
            changedBy = changedBy,
            deviceId = deviceId,
            reason = "Split KOT batch $kotBatchId (+${tagged.size} items)"
        )
        return LifecycleResult.Success(
            record.copy(
                currentStatus = derived,
                items = merged,
                grandTotalPaise = maxOf(record.grandTotalPaise, newTotal),
                stageTimestamps = record.stageTimestamps + (LifecycleOrderStatus.KOT_SENT.name to (record.stageTimestamps[LifecycleOrderStatus.KOT_SENT.name] ?: nowMs)),
                auditTrail = record.auditTrail + audit,
                estimatedRemainingMins = estimateEtaMins(merged, derived),
                version = record.version + 1L,
                updatedAtMs = nowMs
            )
        )
    }

    /** Manager Force-Complete with mandatory reason (logs full audit trail & locks order). */
    fun forceComplete(
        record: OrderLifecycleRecord,
        changedBy: String,
        deviceId: String,
        reason: String,
        isManager: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ): LifecycleResult<OrderLifecycleRecord> {
        if (!isManager) {
            return LifecycleResult.Rejected("PERMISSION_DENIED", "Only Managers/Admins can force-complete an order.")
        }
        if (reason.isBlank()) {
            return LifecycleResult.Rejected("REASON_REQUIRED", "Provide a reason for force-completing this order.")
        }
        if (record.currentStatus == LifecycleOrderStatus.COMPLETED) return LifecycleResult.Success(record)
        val audit = OrderStatusAuditEntry(
            id = "AUD_FC_${UUID.randomUUID().toString().take(8)}",
            fromStatus = record.currentStatus,
            toStatus = LifecycleOrderStatus.COMPLETED,
            timestampMs = nowMs,
            changedBy = changedBy,
            deviceId = deviceId,
            reason = "FORCE COMPLETE: ${reason.trim()}"
        )
        return LifecycleResult.Success(
            record.copy(
                currentStatus = LifecycleOrderStatus.COMPLETED,
                items = record.items.map {
                    if (it.status != LifecycleItemStatus.CANCELLED) it.copy(status = LifecycleItemStatus.SERVED, updatedAtMs = nowMs) else it
                },
                stageTimestamps = record.stageTimestamps + (LifecycleOrderStatus.COMPLETED.name to nowMs),
                auditTrail = record.auditTrail + audit,
                isLive = false,
                trackingActive = false,
                isLocked = true,
                paidAtMs = record.paidAtMs ?: nowMs,
                closedAtMs = record.closedAtMs ?: nowMs,
                estimatedRemainingMins = 0,
                version = record.version + 1L,
                updatedAtMs = nowMs
            )
        )
    }

    /** Early re-open ONLY allowed from CANCELLED / VOIDED early orders when manager permits. */
    fun reopenEarlyOrder(
        record: OrderLifecycleRecord,
        changedBy: String,
        deviceId: String,
        reason: String,
        isManager: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ): LifecycleResult<OrderLifecycleRecord> {
        if (!isManager) {
            return LifecycleResult.Rejected("PERMISSION_DENIED", "Manager permission required to re-open an order.")
        }
        val wasEarlyCancelled = (record.currentStatus == LifecycleOrderStatus.CANCELLED || record.currentStatus == LifecycleOrderStatus.VOIDED) &&
            record.paidPaise == 0L && record.billId.isNullOrBlank()
        if (!wasEarlyCancelled) {
            return LifecycleResult.Rejected(
                "REOPEN_FORBIDDEN",
                "Cannot re-open order after billing or payment (${record.currentStatus.label})."
            )
        }
        val audit = OrderStatusAuditEntry(
            id = "AUD_RO_${UUID.randomUUID().toString().take(8)}",
            fromStatus = record.currentStatus,
            toStatus = LifecycleOrderStatus.PLACED,
            timestampMs = nowMs,
            changedBy = changedBy,
            deviceId = deviceId,
            reason = "REOPENED: ${reason.ifBlank { "Manager reopened early order" }}"
        )
        return LifecycleResult.Success(
            record.copy(
                currentStatus = LifecycleOrderStatus.PLACED,
                items = record.items.map { it.copy(status = LifecycleItemStatus.PENDING, updatedAtMs = nowMs) },
                auditTrail = record.auditTrail + audit,
                isLive = true,
                trackingActive = true,
                isLocked = false,
                canTrack = true,
                closedAtMs = null,
                estimatedRemainingMins = estimateEtaMins(record.items, LifecycleOrderStatus.PLACED),
                version = record.version + 1L,
                updatedAtMs = nowMs
            )
        )
    }

    /**
     * Tells real-time listeners when to stop observing a closed/completed order
     * (default grace period: 45 seconds after closedAtMs so customer sees final animation).
     */
    fun shouldStopRealtimeListener(
        record: OrderLifecycleRecord,
        nowMs: Long = System.currentTimeMillis(),
        graceSeconds: Int = 45
    ): Boolean {
        if (record.isLive && record.trackingActive) return false
        val closedAt = record.closedAtMs ?: return false
        return (nowMs - closedAt) >= (graceSeconds * 1_000L)
    }

    /** Build exact Customer Live Tracking Payload — fixes the "always LIVE" bug. */
    fun toCustomerPayload(
        record: OrderLifecycleRecord,
        nowMs: Long = System.currentTimeMillis()
    ): CustomerLiveTrackingPayload {
        val closed = record.currentStatus.isClosedOrLocked || record.isLocked
        val expired = record.isExpired(nowMs)
        val effectiveIsLive = !closed && record.isLive && record.trackingActive
        val banner = when {
            expired -> "This tracking link has expired."
            record.currentStatus == LifecycleOrderStatus.CANCELLED -> "This order was cancelled."
            record.currentStatus == LifecycleOrderStatus.VOIDED -> "This order was voided."
            closed -> "This order is already completed."
            else -> "${record.currentStatus.label} • Live updates active"
        }
        return CustomerLiveTrackingPayload(
            orderId = record.orderId,
            orderNumber = record.orderNumber,
            outletName = record.outletName,
            tableNo = record.tableNo,
            channel = record.channel,
            currentStatus = record.currentStatus,
            isLive = effectiveIsLive,
            trackingActive = effectiveIsLive,
            canTrack = !expired && !closed,
            isAlreadyCompleted = closed && (record.currentStatus == LifecycleOrderStatus.PAID || record.currentStatus == LifecycleOrderStatus.COMPLETED),
            isExpired = expired,
            progressPercentage = record.currentStatus.progressPercentage,
            itemStatuses = record.items,
            timestamps = record.stageTimestamps,
            closedAt = record.closedAtMs,
            linkValidUntilMs = record.linkValidUntilMs,
            estimatedRemainingMins = if (effectiveIsLive) record.estimatedRemainingMins else 0,
            statusBannerMessage = banner,
            version = record.version,
            updatedAtMs = record.updatedAtMs
        )
    }

    fun estimateEtaMins(items: List<LifecycleOrderItem>, status: LifecycleOrderStatus): Int {
        if (status.isClosedOrLocked || status == LifecycleOrderStatus.SERVED || status == LifecycleOrderStatus.BILL_GENERATED || status == LifecycleOrderStatus.PARTIALLY_PAID) {
            return 0
        }
        if (status == LifecycleOrderStatus.READY) return 1
        val open = items.filter {
            it.status != LifecycleItemStatus.READY &&
                it.status != LifecycleItemStatus.SERVED &&
                it.status != LifecycleItemStatus.CANCELLED
        }
        if (open.isEmpty()) return 0
        return open.maxOf {
            when (it.status) {
                LifecycleItemStatus.PREPARING -> (it.prepEtaMins * 0.6).toInt().coerceAtLeast(2)
                else -> it.prepEtaMins.coerceAtLeast(4)
            }
        }
    }
}
