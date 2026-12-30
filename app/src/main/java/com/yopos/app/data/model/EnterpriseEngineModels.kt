package com.yopos.app.data.model

import com.yopos.app.domain.model.OrderChannel

// ============================================================================
// 1. ULTRA-ROBUST ADVANCED SPLIT & PARTIAL PAYMENT MODELS
// ============================================================================

enum class PaymentSplitType(val label: String) {
    EQUAL("Equal"),
    ITEM_WISE("Item-Wise"),
    CUSTOM("Custom"),
    SEAT("Seat")
}

enum class SplitPaymentMethod(val label: String) {
    CASH("Cash"),
    UPI("UPI"),
    CARD("Card"),
    MIXED("Mixed")
}

enum class SplitStatus {
    PENDING,
    PARTIALLY_PAID,
    PAID
}

enum class BillSplitState {
    OPEN,
    SPLIT_INITIATED,
    PARTIALLY_PAID,
    FULLY_PAID,
    SETTLED
}

data class SplitItemAllocation(
    val itemId: String,
    val name: String = "",
    val qty: Double,
    val originalItemQty: Double = qty,
    val amountPaise: Long
)

data class SplitPaymentTransaction(
    val id: String,
    val splitId: String,
    val method: SplitPaymentMethod,
    val amountPaise: Long,
    val tipPaise: Long = 0L,
    val cashRoundingPaise: Long = 0L,
    val isRefund: Boolean = false,
    val refundOfTxId: String? = null,
    val reference: String = "",
    val deviceId: String = "POS",
    val actorUid: String = "",
    val receiptNumber: String = "",
    val timestampMs: Long = System.currentTimeMillis()
)

data class PaymentSplit(
    val id: String,
    val type: PaymentSplitType,
    val guestName: String? = null,
    val seatNo: Int? = null,
    val items: List<SplitItemAllocation> = emptyList(),
    val targetAmountPaise: Long,
    val paidAmountPaise: Long = 0L,
    val refundedAmountPaise: Long = 0L,
    val paymentMethod: SplitPaymentMethod = SplitPaymentMethod.UPI,
    val payments: List<SplitPaymentTransaction> = emptyList(),
    val status: SplitStatus = SplitStatus.PENDING,
    val tipAmountPaise: Long = 0L,
    val cashRoundingPaise: Long = 0L,
    val locked: Boolean = false,
    val upiQrPayload: String? = null,
    val version: Long = 1L,
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    val netPaidPaise: Long get() = (paidAmountPaise - refundedAmountPaise).coerceAtLeast(0L)
    val remainingAmountPaise: Long get() = (targetAmountPaise - netPaidPaise).coerceAtLeast(0L)
    val totalCollectedWithTipPaise: Long get() = netPaidPaise + tipAmountPaise + cashRoundingPaise
}

data class SplitBillLedger(
    val billId: String,
    val invoiceNumber: String = "",
    val subtotalPaise: Long,
    val taxPaise: Long,
    val chargesPaise: Long = 0L,
    val discountPaise: Long = 0L,
    val grandTotalPaise: Long,
    val billState: BillSplitState = BillSplitState.OPEN,
    val splits: List<PaymentSplit> = emptyList(),
    val cashRoundingEnabled: Boolean = false,
    val cashRoundingStepPaise: Long = 100L, // nearest ₹1
    val unallocatedOverpaymentPaise: Long = 0L,
    val version: Long = 1L,
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    val totalSplitTargetPaise: Long get() = splits.sumOf { it.targetAmountPaise }
    val totalNetPaidPaise: Long get() = splits.sumOf { it.netPaidPaise }
    val totalRemainingPaise: Long get() = (grandTotalPaise - totalNetPaidPaise).coerceAtLeast(0L)
    val totalTipPaise: Long get() = splits.sumOf { it.tipAmountPaise }
    val totalCashRoundingPaise: Long get() = splits.sumOf { it.cashRoundingPaise }
}

enum class OverpaymentAction {
    MOVE_TO_TIP,
    APPLY_TO_OTHER_SPLIT,
    REJECT
}

data class SplitReceiptPayload(
    val billId: String,
    val invoiceNumber: String,
    val isConsolidated: Boolean,
    val splitId: String? = null,
    val guestLabel: String,
    val items: List<SplitItemAllocation>,
    val targetAmountPaise: Long,
    val paidAmountPaise: Long,
    val remainingAmountPaise: Long,
    val tipAmountPaise: Long,
    val cashRoundingPaise: Long,
    val paymentBreakdown: Map<SplitPaymentMethod, Long>,
    val transactions: List<SplitPaymentTransaction>,
    val generatedAtMs: Long = System.currentTimeMillis()
)

// ============================================================================
// 2. PRODUCTION-GRADE LOYALTY & PERSONALIZED OFFER MODELS
// ============================================================================

enum class LoyaltyTxType {
    EARN,
    REDEEM,
    ADJUST,
    EXPIRE,
    BONUS,
    REVERSAL
}

enum class LoyaltySegment {
    NEW,
    REGULAR,
    HIGH_VALUE,
    AT_RISK,
    LAPSED,
    BIRTHDAY
}

enum class LoyaltyOfferType {
    PERCENT_OFF,
    FLAT_OFF,
    FREE_ITEM,
    BONUS_POINTS,
    ITEM_DISCOUNT
}

enum class OfferStatus {
    DRAFT,
    ACTIVE,
    PAUSED,
    EXPIRED
}

data class LoyaltyTierRule(
    val name: String,
    val minPoints: Int,
    val pointsMultiplier: Double,
    val benefits: List<String> = emptyList(),
    val maintenancePointsPerPeriod: Int = 0,
    val validityDays: Int = 365
)

data class LoyaltyAccount(
    val customerId: String,
    val pointsBalance: Int = 0,
    val pendingPoints: Int = 0,
    val lifetimePoints: Int = 0,
    val tier: String = "Silver",
    val tierExpiryMs: Long? = null,
    val periodEarnedPoints: Int = 0,
    val lastVisitMs: Long = 0L,
    val totalVisits: Int = 0,
    val totalSpentPaise: Long = 0L,
    val firstOrderCompleted: Boolean = false,
    val dobMonthDay: String = "", // "MM-dd"
    val favoriteItemCounts: Map<String, Int> = emptyMap(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class LoyaltyTransaction(
    val id: String,
    val customerId: String,
    val billId: String? = null,
    val type: LoyaltyTxType,
    val pointsDelta: Int,
    val monetaryValuePaise: Long = 0L,
    val reason: String,
    val actorUid: String = "system",
    val availableAtMs: Long = System.currentTimeMillis(),
    val reversedTxId: String? = null,
    val timestampMs: Long = System.currentTimeMillis()
) {
    val isPending: Boolean get() = type == LoyaltyTxType.EARN && availableAtMs > System.currentTimeMillis()
}

data class OfferConditions(
    val minBillPaise: Long = 0L,
    val minVisits: Int = 0,
    val minDaysSinceVisit: Int? = null,
    val maxDaysSinceVisit: Int? = null,
    val requiredItemId: String? = null,
    val requiredItemCount: Int = 0,
    val excludedCategories: Set<String> = emptySet(),
    val excludeDiscountedItems: Boolean = false,
    val birthdayMonthOnly: Boolean = false,
    val firstOrderOnly: Boolean = false
)

data class OfferReward(
    val discountPercent: Double = 0.0,
    val discountFlatPaise: Long = 0L,
    val maxDiscountPaise: Long? = null,
    val freeItemName: String? = null,
    val bonusPoints: Int = 0,
    val targetItemId: String? = null
)

data class Offer(
    val id: String,
    val title: String,
    val code: String,
    val type: LoyaltyOfferType,
    val conditions: OfferConditions = OfferConditions(),
    val reward: OfferReward = OfferReward(),
    val validFromMs: Long = 0L,
    val validUntilMs: Long = Long.MAX_VALUE,
    val globalUsageLimit: Int? = null,
    val perCustomerLimit: Int? = null,
    val dailyUsageLimit: Int? = null,
    val currentGlobalUses: Int = 0,
    val currentDailyUses: Int = 0,
    val priority: Int = 0,
    val stackable: Boolean = false,
    val customerSegment: LoyaltySegment? = null,
    val status: OfferStatus = OfferStatus.ACTIVE
)

data class OfferRedemption(
    val id: String,
    val offerId: String,
    val offerCode: String,
    val customerId: String,
    val billId: String,
    val discountAppliedPaise: Long,
    val timestampMs: Long = System.currentTimeMillis()
)

data class LoyaltyEarnConfig(
    val earnRatePaisePerPoint: Long = 10_000L, // ₹100 = 1 base pt
    val birthdayBonusPoints: Int = 100,
    val birthdayMultiplier: Double = 1.5,
    val firstOrderBonusPoints: Int = 50,
    val excludedCategories: Set<String> = emptySet(),
    val excludeDiscountedItems: Boolean = false,
    val delayedCreditHours: Int = 0 // e.g., 2 hours fraud prevention
)

data class LoyaltyRedeemConfig(
    val minRedeemPoints: Int = 50,
    val maxRedeemPercentOfBill: Double = 50.0,
    val pointValuePaise: Long = 100L, // 1 point = ₹1
    val redeemBeforeTax: Boolean = true
)

data class LoyaltyBillLine(
    val itemId: String,
    val category: String,
    val netAmountPaise: Long,
    val isDiscounted: Boolean = false
)

data class LoyaltyAuditEntry(
    val id: String,
    val customerId: String,
    val billId: String? = null,
    val action: String,
    val previousBalance: Int,
    val newBalance: Int,
    val previousTier: String,
    val newTier: String,
    val note: String,
    val actorUid: String,
    val timestampMs: Long = System.currentTimeMillis()
)

// ============================================================================
// 3. ROCK-SOLID LIVE ORDER TRACKING MODELS
// ============================================================================

enum class TrackingState(val stepOrder: Int, val label: String, val progressPercent: Int) {
    DRAFT(0, "Draft", 0),
    PLACED(1, "Order Placed", 10),
    KOT_SENT(2, "Sent to Kitchen", 20),
    PREPARING(3, "Preparing", 35),
    PARTIALLY_READY(4, "Partially Ready", 55),
    READY(5, "Ready", 70),
    SERVED(6, "Served", 80),
    BILL_GENERATED(7, "Bill Generated", 88),
    PARTIALLY_PAID(8, "Partially Paid", 94),
    PAID(9, "Paid", 98),
    COMPLETED(10, "Completed", 100),
    CANCELLED(90, "Cancelled", 0),
    VOIDED(91, "Voided", 0)
}

enum class TrackingItemStatus {
    DRAFT,
    PENDING_KOT,
    SENT_TO_KITCHEN,
    PREPARING,
    READY,
    SERVED,
    CANCELLED
}

data class TrackedOrderItem(
    val lineId: String,
    val itemId: String,
    val name: String,
    val qty: Int,
    val kotBatchId: String? = null,
    val status: TrackingItemStatus = TrackingItemStatus.DRAFT,
    val prepEtaMins: Int = 12,
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class OrderTrackingRecord(
    val orderId: String,
    val orderNumber: String,
    val outletId: String,
    val outletName: String,
    val tableNo: String? = null,
    val channel: OrderChannel = OrderChannel.DINE_IN,
    val trackingToken: String,
    val shortCode: String,
    val requirePhoneVerify: Boolean = false,
    val verifiedPhoneLast4: String? = null,
    val billId: String? = null,
    val billGenerated: Boolean = false,
    val billPaidPaise: Long = 0L,
    val billGrandTotalPaise: Long = 0L,
    val state: TrackingState = TrackingState.DRAFT,
    val items: List<TrackedOrderItem> = emptyList(),
    val stageTimestamps: Map<TrackingState, Long> = emptyMap(),
    val estimatedRemainingMins: Int = 0,
    val paidAtMs: Long? = null,
    val linkExpiryHours: Int = 6,
    val waiterCallActive: Boolean = false,
    val version: Long = 1L,
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class CustomerTrackingPayload(
    val orderId: String,
    val orderNumber: String,
    val outletName: String,
    val tableNo: String?,
    val channel: OrderChannel,
    val currentState: TrackingState,
    val progressPercent: Int,
    val items: List<TrackedOrderItem>,
    val timestamps: Map<String, Long>,
    val estimatedRemainingMins: Int,
    val canCallWaiter: Boolean,
    val linkValidUntilMs: Long?,
    val phoneVerificationRequired: Boolean,
    val shortCode: String,
    val updatedAtMs: Long
)

// ============================================================================
// 4. ENTERPRISE MEMBERSHIP & SUBSCRIPTION MODELS
// ============================================================================

enum class EnterprisePlanType(val label: String) {
    MEAL_CREDIT("Meal Credit"),
    UNLIMITED("Unlimited"),
    DISCOUNT_BASED("Discount Based"),
    HYBRID("Hybrid")
}

enum class BenefitType {
    MEAL_CREDIT,
    PERCENT_DISCOUNT,
    FIXED_DISCOUNT,
    FREE_ITEM,
    PRIORITY
}

enum class MembershipStatus {
    PURCHASED,
    ACTIVE,
    PAUSED,
    EXHAUSTED,
    EXPIRED,
    CANCELLED
}

enum class RevenueRecognitionMode {
    AT_PURCHASE,
    DEFERRED_OVER_TERM
}

data class MembershipBenefit(
    val type: BenefitType,
    val label: String,
    val value: Double = 0.0, // percent for PERCENT_DISCOUNT, paise for FIXED_DISCOUNT, credits for MEAL_CREDIT
    val maxDiscountPaise: Long? = null,
    val qualifyingCategories: Set<String> = emptySet(),
    val creditsPerUse: Int = 1,
    val freeItemName: String? = null,
    val dailyLimit: Int? = null
)

data class EnterpriseMembershipPlan(
    val id: String,
    val name: String,
    val type: EnterprisePlanType,
    val pricePaise: Long,
    val validityDays: Int,
    val totalCredits: Int = 0,
    val benefits: List<MembershipBenefit> = emptyList(),
    val minBillPaise: Long = 0L,
    val allowStackWithLoyalty: Boolean = false,
    val revenueRecognitionMode: RevenueRecognitionMode = RevenueRecognitionMode.AT_PURCHASE,
    val status: String = "ACTIVE" // ACTIVE | ARCHIVED
)

data class Membership(
    val id: String,
    val customerId: String,
    val customerName: String = "",
    val customerPhone: String = "",
    val planId: String,
    val planName: String = "",
    val planType: EnterprisePlanType = EnterprisePlanType.MEAL_CREDIT,
    val membershipCode: String,
    val startDateMs: Long,
    val endDateMs: Long,
    val status: MembershipStatus = MembershipStatus.PURCHASED,
    val remainingCredits: Int = 0,
    val totalCredits: Int = 0,
    val autoRenew: Boolean = false,
    val pausedAtMs: Long? = null,
    val totalPausedMs: Long = 0L,
    val dailyUsesCount: Int = 0,
    val lastUseDateKey: String = "", // "yyyy-MM-dd"
    val totalPaidPaise: Long = 0L,
    val recognizedRevenuePaise: Long = 0L,
    val deferredRevenuePaise: Long = 0L,
    val version: Long = 1L
)

data class MembershipUsage(
    val id: String,
    val membershipId: String,
    val billId: String,
    val customerId: String,
    val creditsUsed: Int,
    val amountSavedPaise: Long,
    val benefitApplied: String,
    val timestampMs: Long = System.currentTimeMillis()
)
