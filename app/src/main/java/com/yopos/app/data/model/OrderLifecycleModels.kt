package com.yopos.app.data.model

import com.yopos.app.domain.model.OrderChannel

/**
 * Single source of truth for YO POS Order Lifecycle & Live Tracking.
 * Immutable forward-only flow (except CANCELLED / VOIDED from early states).
 */
enum class LifecycleOrderStatus(
    val order: Int,
    val label: String,
    val progressPercentage: Int,
    val isTerminal: Boolean,
    val isClosedOrLocked: Boolean,
    val allowsCancelOrVoid: Boolean
) {
    DRAFT(0, "Draft", 0, false, false, true),
    PLACED(1, "Placed", 10, false, false, true),
    KOT_SENT(2, "KOT Sent", 20, false, false, true),
    PREPARING(3, "Preparing", 35, false, false, true),
    PARTIALLY_READY(4, "Partially Ready", 52, false, false, false),
    READY(5, "Ready", 68, false, false, false),
    SERVED(6, "Served", 78, false, false, false),
    BILL_GENERATED(7, "Bill Generated", 86, false, false, false),
    PARTIALLY_PAID(8, "Partially Paid", 93, false, false, false),
    PAID(9, "Paid", 98, false, true, false),
    COMPLETED(10, "Completed", 100, true, true, false),
    CANCELLED(90, "Cancelled", 0, true, true, false),
    VOIDED(91, "Voided", 0, true, true, false);

    val isLiveOrder: Boolean get() = !isClosedOrLocked

    companion object {
        fun fromKey(raw: String?): LifecycleOrderStatus {
            val clean = raw?.trim()?.uppercase().orEmpty()
            return when (clean) {
                "NEW", "CONFIRMED", "OPEN", "PLACED" -> PLACED
                "SENT_TO_KITCHEN", "KOT_SENT" -> KOT_SENT
                "ACTIVE", "COOKING", "PREPARING" -> PREPARING
                "PARTIALLY_READY" -> PARTIALLY_READY
                "READY" -> READY
                "SERVED" -> SERVED
                "BILLED", "BILL_GENERATED", "UNPAID" -> BILL_GENERATED
                "PARTIALLY_PAID", "PARTIAL" -> PARTIALLY_PAID
                "PAID" -> PAID
                "COMPLETED", "CLOSED", "SETTLED" -> COMPLETED
                "CANCELLED", "CANCELED" -> CANCELLED
                "VOID", "VOIDED" -> VOIDED
                else -> DRAFT
            }
        }
    }
}

enum class LifecycleItemStatus(val label: String) {
    PENDING("Pending"),
    SENT_TO_KITCHEN("Sent to Kitchen"),
    PREPARING("Preparing"),
    READY("Ready"),
    SERVED("Served"),
    CANCELLED("Cancelled");

    companion object {
        fun fromKey(raw: String?): LifecycleItemStatus = when (raw?.trim()?.uppercase().orEmpty()) {
            "SENT_TO_KITCHEN", "KOT_SENT", "NEW" -> SENT_TO_KITCHEN
            "PREPARING", "ACTIVE", "COOKING" -> PREPARING
            "READY" -> READY
            "SERVED", "COMPLETED" -> SERVED
            "CANCELLED", "CANCELED", "VOID", "VOIDED" -> CANCELLED
            else -> PENDING
        }
    }
}

data class LifecycleOrderItem(
    val lineId: String,
    val itemId: String,
    val name: String,
    val qty: Int,
    val pricePaise: Long = 0L,
    val kotBatchId: String? = null,
    val status: LifecycleItemStatus = LifecycleItemStatus.PENDING,
    val prepEtaMins: Int = 12,
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class OrderStatusAuditEntry(
    val id: String,
    val fromStatus: LifecycleOrderStatus,
    val toStatus: LifecycleOrderStatus,
    val timestampMs: Long,
    val changedBy: String,
    val deviceId: String,
    val reason: String
)

/**
 * Single authoritative order lifecycle record persisted under:
 * organizations/{orgId}/outlets/{outletId}/orderTracking/{orderId}
 */
data class OrderLifecycleRecord(
    val orderId: String,
    val orderNumber: String,
    val outletId: String,
    val outletName: String = "",
    val tableNo: String = "COUNTER",
    val channel: OrderChannel = OrderChannel.DINE_IN,
    val guestName: String = "Guest",
    val trackingToken: String = "",
    val shortCode: String = "",
    val currentStatus: LifecycleOrderStatus = LifecycleOrderStatus.PLACED,
    val items: List<LifecycleOrderItem> = emptyList(),
    val billId: String? = null,
    val billStatus: String = "NONE", // NONE | BILL_GENERATED | PARTIALLY_PAID | PAID | VOIDED
    val grandTotalPaise: Long = 0L,
    val paidPaise: Long = 0L,
    val stageTimestamps: Map<String, Long> = emptyMap(),
    val auditTrail: List<OrderStatusAuditEntry> = emptyList(),
    val isLive: Boolean = true,
    val trackingActive: Boolean = true,
    val canTrack: Boolean = true,
    val isLocked: Boolean = false,
    val paidAtMs: Long? = null,
    val closedAtMs: Long? = null,
    val linkExpiryHours: Int = 12,
    val estimatedRemainingMins: Int = 0,
    val version: Long = 1L,
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    val progressPercentage: Int get() = currentStatus.progressPercentage

    val linkValidUntilMs: Long?
        get() = (closedAtMs ?: paidAtMs)?.let { it + (linkExpiryHours.coerceAtLeast(1) * 3_600_000L) }

    fun isExpired(nowMs: Long = System.currentTimeMillis()): Boolean {
        val exp = linkValidUntilMs ?: return false
        return nowMs > exp
    }
}

/**
 * Exact customer-facing live tracking payload (fixes the "always LIVE" bug).
 */
data class CustomerLiveTrackingPayload(
    val orderId: String,
    val orderNumber: String,
    val outletName: String,
    val tableNo: String,
    val channel: OrderChannel,
    val currentStatus: LifecycleOrderStatus,
    val isLive: Boolean,
    val trackingActive: Boolean,
    val canTrack: Boolean,
    val isAlreadyCompleted: Boolean,
    val isExpired: Boolean,
    val progressPercentage: Int,
    val itemStatuses: List<LifecycleOrderItem>,
    val timestamps: Map<String, Long>,
    val closedAt: Long?,
    val linkValidUntilMs: Long?,
    val estimatedRemainingMins: Int,
    val statusBannerMessage: String,
    val version: Long,
    val updatedAtMs: Long
)
