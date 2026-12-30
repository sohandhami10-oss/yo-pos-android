package com.yopos.app.data.model

import com.yopos.app.domain.model.CartItem
import com.yopos.app.domain.model.OrderChannel

// ==================== ORGANIZATION (SUPER ADMIN) ====================
data class Organization(
    val orgId: String = "default_org",
    val name: String = "YO POS Chain",
    val logoUrl: String = "",
    val defaultGstin: String = "",
    val primaryColor: String = "#DC143C",
    val accentColor: String = "#10B981",
    val currencySymbol: String = "₹",
    val currencyCode: String = "INR",
    val timeZone: String = "Asia/Kolkata",
    val timeFormat: String = "12h", // 12h | 24h
    val taxInclusive: Boolean = false,
    val defaultGstPercent: Double = 5.0,
    val invoicePrefix: String = "YO/26-27",
    val updatedAtMs: Long = 0L
)

data class OutletDetail(
    val outletId: String = "",
    val orgId: String = "default_org",
    val name: String = "",
    val address: String = "",
    val phone: String = "",
    val gstin: String = "",
    val logoUrl: String = "",
    val managerUid: String = "",
    val managerName: String = "",
    val operatingHours: String = "09:00 - 23:00",
    val isActive: Boolean = true,
    val archived: Boolean = false
)

// ==================== 5. ADVANCED PARTIAL + SPLIT PAYMENT ====================
enum class SplitMode(val label: String) {
    EQUAL("Equal"),
    BY_ITEM("By Item"),
    CUSTOM("Custom"),
    BY_SEAT("By Seat")
}

data class SplitShare(
    val id: String,
    val label: String,
    val baseAmountPaise: Long,
    val tipPaise: Long = 0L,
    val method: String = "UPI", // CASH | UPI | CARD
    val paid: Boolean = false,
    val selectedItemKeys: Set<String> = emptySet(),
    val reference: String = ""
) {
    val totalPaise: Long get() = (baseAmountPaise + tipPaise).coerceAtLeast(0L)
}

// ==================== 3. ADVANCED LOYALTY + PERSONALIZED OFFERS ====================
enum class CustomerSegment(val label: String, val colorHex: Long) {
    NEW("New", 0xFF3B82F6),
    REGULAR("Regular", 0xFF10B981),
    HIGH_VALUE("High-Value", 0xFFF59E0B),
    AT_RISK("At-Risk", 0xFFEF4444)
}

data class LoyaltyCampaign(
    val id: String = "",
    val title: String = "",
    val code: String = "",
    val description: String = "",
    val targetSegment: CustomerSegment = CustomerSegment.REGULAR,
    val discountType: String = "PERCENT", // PERCENT | FLAT | FREE_ITEM
    val discountValue: Double = 10.0,
    val minOrderRupees: Double = 0.0,
    val validUntilDate: String = "",
    val active: Boolean = true,
    val redemptions: Int = 0,
    val revenueGeneratedPaise: Long = 0L
)

data class PersonalizedOffer(
    val id: String,
    val customerId: String,
    val customerName: String,
    val segment: CustomerSegment,
    val headline: String,
    val subtitle: String,
    val promoCode: String,
    val discountLabel: String
)

// ==================== 1. QR TABLE ORDERING 2.0 ====================
data class TableServiceAlert(
    val id: String = "",
    val table: String = "",
    val type: String = "CALL_WAITER", // CALL_WAITER | REQUEST_BILL
    val guestName: String = "",
    val note: String = "",
    val status: String = "OPEN", // OPEN | RESOLVED
    val createdAtMs: Long = 0L
)

// ==================== 2. LIVE ORDER TRACKING ====================
enum class OrderTrackingStage(val step: Int, val label: String) {
    RECEIVED(0, "Order Received"),
    PREPARING(1, "Preparing"),
    COOKING(2, "Cooking"),
    READY(3, "Ready"),
    SERVED(4, "Served"),
    BILL_GENERATED(5, "Bill Generated"),
    PAID(6, "Paid")
}

data class TrackedItemStatus(
    val name: String,
    val qty: Int,
    val status: String // PENDING | PREPARING | READY | SERVED
)

data class TrackedOrderSnapshot(
    val id: String,
    val orderNumber: String,
    val table: String,
    val channel: OrderChannel,
    val stage: OrderTrackingStage,
    val etaMins: Int,
    val guestName: String,
    val totalPaise: Long,
    val items: List<TrackedItemStatus>,
    val updatedAtMs: Long
)

// ==================== 6. SUBSCRIPTION / MEMBERSHIP PLANS ====================
enum class MembershipPlanType(val label: String) {
    FIXED_MEALS("Fixed Meals"),
    UNLIMITED("Unlimited"),
    DISCOUNT("Discount"),
    FREE_ITEM("Free Item")
}

data class MembershipPlan(
    val id: String = "",
    val name: String = "",
    val type: MembershipPlanType = MembershipPlanType.FIXED_MEALS,
    val pricePaise: Long = 0L,
    val validityDays: Int = 30,
    val totalMeals: Int = 20, // for FIXED_MEALS
    val discountPercent: Double = 15.0, // for DISCOUNT
    val freeItemName: String = "", // for FREE_ITEM
    val description: String = "",
    val active: Boolean = true,
    val memberCount: Int = 0
)

data class MemberSubscription(
    val id: String = "",
    val planId: String = "",
    val planName: String = "",
    val planType: MembershipPlanType = MembershipPlanType.FIXED_MEALS,
    val customerId: String = "",
    val customerName: String = "",
    val customerPhone: String = "",
    val membershipCode: String = "",
    val remainingMeals: Int = 0,
    val totalMeals: Int = 0,
    val discountPercent: Double = 0.0,
    val freeItemName: String = "",
    val amountPaidPaise: Long = 0L,
    val status: String = "ACTIVE", // ACTIVE | PAUSED | CANCELLED | EXPIRED
    val startAtMs: Long = 0L,
    val expiresAtMs: Long = 0L
) {
    val isExpiringSoon: Boolean
        get() = status == "ACTIVE" && expiresAtMs > 0L && (expiresAtMs - System.currentTimeMillis()) in 0..(7L * 86_400_000L)
}

data class MembershipUsageLog(
    val id: String = "",
    val subscriptionId: String = "",
    val customerName: String = "",
    val planName: String = "",
    val action: String = "", // REDEEM_MEAL | DISCOUNT_APPLIED | ENROLLED | RENEWED | PAUSED | CANCELLED
    val note: String = "",
    val timestampMs: Long = 0L
)

// ==================== 4. OUTLET PERFORMANCE SCORECARD ====================
enum class ScoreStatus(val label: String, val colorHex: Long) {
    HEALTHY("Healthy", 0xFF10B981),
    WARNING("Watch", 0xFFF59E0B),
    CRITICAL("Action Needed", 0xFFEF4444)
}

data class OutletTargetConfig(
    val outletId: String = "",
    val dailySalesTargetPaise: Long = 500_000L, // Rs 5,000 default
    val foodCostPercent: Double = 30.0,
    val laborCostPercent: Double = 18.0,
    val stockVariancePercent: Double = 1.8
)

data class ScorecardMetric(
    val name: String,
    val weightPercent: Int,
    val actualLabel: String,
    val scoreOutOf100: Int,
    val status: ScoreStatus
)

data class OutletHealthScorecard(
    val outletId: String,
    val outletName: String,
    val healthScore: Int, // 0-100 weighted
    val status: ScoreStatus,
    val trendDelta: Int, // + improving, - declining
    val rank: Int,
    val revenuePaise: Long,
    val ticketCount: Int,
    val metrics: List<ScorecardMetric>,
    val alertMessage: String? = null
)
