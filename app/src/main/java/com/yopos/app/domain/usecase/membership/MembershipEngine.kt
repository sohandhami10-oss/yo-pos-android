package com.yopos.app.domain.usecase.membership

import com.yopos.app.data.model.BenefitType
import com.yopos.app.data.model.EnterpriseMembershipPlan
import com.yopos.app.data.model.EnterprisePlanType
import com.yopos.app.data.model.LoyaltyBillLine
import com.yopos.app.data.model.Membership
import com.yopos.app.data.model.MembershipBenefit
import com.yopos.app.data.model.MembershipStatus
import com.yopos.app.data.model.MembershipUsage
import com.yopos.app.data.model.RevenueRecognitionMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToLong

sealed class MembershipResult<out T> {
    data class Success<T>(val value: T) : MembershipResult<T>()
    data class Error(val code: String, val message: String) : MembershipResult<Nothing>()
}

data class MembershipPurchaseOutput(
    val membership: Membership,
    val specialBillAmountPaise: Long,
    val recognizedRevenuePaise: Long,
    val deferredRevenuePaise: Long,
    val usageLog: MembershipUsage
)

data class MembershipBenefitEvaluation(
    val membership: Membership,
    val plan: EnterpriseMembershipPlan,
    val benefit: MembershipBenefit,
    val eligible: Boolean,
    val discountPaise: Long = 0L,
    val creditsToDeduct: Int = 0,
    val freeItemName: String? = null,
    val blocksLoyaltyRedeem: Boolean = false,
    val reason: String? = null
)

data class MembershipRedemptionOutput(
    val updatedMembership: Membership,
    val usage: MembershipUsage,
    val amountSavedPaise: Long,
    val creditsUsed: Int
)

data class MembershipReminder(
    val membershipId: String,
    val customerId: String,
    val type: String, // LOW_CREDIT | EXPIRING_SOON
    val message: String
)

data class MembershipUpgradeOutput(
    val updatedMembership: Membership,
    val proratedCreditPaise: Long,
    val netPayableDifferencePaise: Long, // positive = customer pays, negative = refund due
    val usageLog: MembershipUsage
)

data class MembershipAnalyticsReport(
    val totalActiveMembers: Int,
    val totalPausedMembers: Int,
    val totalExpiredOrExhausted: Int,
    val totalPurchaseRevenuePaise: Long,
    val recognizedRevenuePaise: Long,
    val deferredRevenuePaise: Long,
    val overallCreditUtilizationPercent: Double,
    val popularPlanCounts: Map<String, Int>
)

@Singleton
class MembershipEngine @Inject constructor() {

    private val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    private fun dayKey(ms: Long): String = synchronized(dayFmt) { dayFmt.format(Date(ms)) }

    /** Purchase & activate a membership, computing initial revenue recognition. */
    fun purchase(
        plan: EnterpriseMembershipPlan,
        customerId: String,
        customerName: String,
        customerPhone: String,
        activateImmediately: Boolean = true,
        autoRenew: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ): MembershipResult<MembershipPurchaseOutput> {
        if (plan.status != "ACTIVE") {
            return MembershipResult.Error("PLAN_INACTIVE", "Plan '${plan.name}' is not active")
        }
        if (customerId.isBlank()) {
            return MembershipResult.Error("CUSTOMER_REQUIRED", "Customer is required for membership purchase")
        }
        val validityMs = plan.validityDays.coerceAtLeast(1) * 86_400_000L
        val code = "MEM-${UUID.randomUUID().toString().take(6).uppercase()}"
        val recognized = if (plan.revenueRecognitionMode == RevenueRecognitionMode.AT_PURCHASE) plan.pricePaise else 0L
        val deferred = plan.pricePaise - recognized
        val initialCredits = when (plan.type) {
            EnterprisePlanType.MEAL_CREDIT, EnterprisePlanType.HYBRID -> plan.totalCredits.coerceAtLeast(0)
            else -> 0
        }
        val membership = Membership(
            id = "MS_${UUID.randomUUID().toString().take(10).uppercase()}",
            customerId = customerId,
            customerName = customerName.trim(),
            customerPhone = customerPhone.trim(),
            planId = plan.id,
            planName = plan.name,
            planType = plan.type,
            membershipCode = code,
            startDateMs = nowMs,
            endDateMs = nowMs + validityMs,
            status = if (activateImmediately) MembershipStatus.ACTIVE else MembershipStatus.PURCHASED,
            remainingCredits = initialCredits,
            totalCredits = initialCredits,
            autoRenew = autoRenew,
            totalPaidPaise = plan.pricePaise,
            recognizedRevenuePaise = recognized,
            deferredRevenuePaise = deferred
        )
        val usage = MembershipUsage(
            id = "MU_${UUID.randomUUID().toString().take(8).uppercase()}",
            membershipId = membership.id,
            billId = "PURCHASE_${membership.id}",
            customerId = customerId,
            creditsUsed = 0,
            amountSavedPaise = 0L,
            benefitApplied = "PURCHASED_${plan.type.name}",
            timestampMs = nowMs
        )
        return MembershipResult.Success(
            MembershipPurchaseOutput(
                membership = membership,
                specialBillAmountPaise = plan.pricePaise,
                recognizedRevenuePaise = recognized,
                deferredRevenuePaise = deferred,
                usageLog = usage
            )
        )
    }

    /** Evaluate a membership's eligibility and exact savings on the current bill. */
    fun evaluateMembershipForBill(
        membership: Membership,
        plan: EnterpriseMembershipPlan,
        billLines: List<LoyaltyBillLine>,
        billSubtotalPaise: Long,
        loyaltyRedeemAlreadyApplied: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ): List<MembershipBenefitEvaluation> {
        fun ineligibleAll(reason: String): List<MembershipBenefitEvaluation> {
            val fallback = plan.benefits.firstOrNull() ?: MembershipBenefit(BenefitType.PRIORITY, plan.name)
            return listOf(MembershipBenefitEvaluation(membership, plan, fallback, false, reason = reason))
        }
        if (membership.status != MembershipStatus.ACTIVE) return ineligibleAll("Membership is ${membership.status.name}")
        if (nowMs > membership.endDateMs) return ineligibleAll("Membership expired")
        if (billSubtotalPaise < plan.minBillPaise) return ineligibleAll("Bill below minimum amount")
        if (loyaltyRedeemAlreadyApplied && !plan.allowStackWithLoyalty) {
            return ineligibleAll("Cannot stack with loyalty redemption")
        }

        val today = dayKey(nowMs)
        val usesToday = if (membership.lastUseDateKey == today) membership.dailyUsesCount else 0

        return plan.benefits.map { benefit ->
            val eligibleSum = if (benefit.qualifyingCategories.isEmpty() || billLines.isEmpty()) {
                billSubtotalPaise
            } else {
                billLines.filter { l ->
                    benefit.qualifyingCategories.any { it.equals(l.category, ignoreCase = true) }
                }.sumOf { it.netAmountPaise }
            }
            if (benefit.dailyLimit != null && usesToday >= benefit.dailyLimit) {
                return@map MembershipBenefitEvaluation(membership, plan, benefit, false, reason = "Daily limit reached")
            }
            if (eligibleSum <= 0L && benefit.type != BenefitType.PRIORITY && benefit.type != BenefitType.FREE_ITEM) {
                return@map MembershipBenefitEvaluation(membership, plan, benefit, false, reason = "No qualifying items")
            }

            when (benefit.type) {
                BenefitType.MEAL_CREDIT -> {
                    val need = benefit.creditsPerUse.coerceAtLeast(1)
                    if (membership.planType != EnterprisePlanType.UNLIMITED && membership.remainingCredits < need) {
                        MembershipBenefitEvaluation(membership, plan, benefit, false, reason = "Insufficient credits")
                    } else {
                        val saved = if (benefit.maxDiscountPaise != null) minOf(eligibleSum, benefit.maxDiscountPaise) else eligibleSum
                        MembershipBenefitEvaluation(
                            membership = membership,
                            plan = plan,
                            benefit = benefit,
                            eligible = true,
                            discountPaise = saved,
                            creditsToDeduct = if (membership.planType == EnterprisePlanType.UNLIMITED) 0 else need,
                            blocksLoyaltyRedeem = !plan.allowStackWithLoyalty
                        )
                    }
                }
                BenefitType.PERCENT_DISCOUNT -> {
                    val raw = (eligibleSum * (benefit.value / 100.0)).roundToLong()
                    val capped = benefit.maxDiscountPaise?.let { minOf(raw, it) } ?: raw
                    MembershipBenefitEvaluation(
                        membership = membership,
                        plan = plan,
                        benefit = benefit,
                        eligible = capped > 0L,
                        discountPaise = capped.coerceAtMost(billSubtotalPaise),
                        blocksLoyaltyRedeem = !plan.allowStackWithLoyalty
                    )
                }
                BenefitType.FIXED_DISCOUNT -> {
                    val flat = minOf(benefit.value.roundToLong(), eligibleSum).coerceAtLeast(0L)
                    MembershipBenefitEvaluation(
                        membership = membership,
                        plan = plan,
                        benefit = benefit,
                        eligible = flat > 0L,
                        discountPaise = flat,
                        blocksLoyaltyRedeem = !plan.allowStackWithLoyalty
                    )
                }
                BenefitType.FREE_ITEM -> {
                    MembershipBenefitEvaluation(
                        membership = membership,
                        plan = plan,
                        benefit = benefit,
                        eligible = !benefit.freeItemName.isNullOrBlank(),
                        discountPaise = benefit.value.roundToLong().coerceAtLeast(0L),
                        freeItemName = benefit.freeItemName,
                        blocksLoyaltyRedeem = !plan.allowStackWithLoyalty
                    )
                }
                BenefitType.PRIORITY -> {
                    MembershipBenefitEvaluation(membership, plan, benefit, true, 0L, 0)
                }
            }
        }
    }

    /** Edge case: Auto-pick best benefit across multiple active memberships on one customer. */
    fun pickBestMembershipBenefit(
        memberships: List<Membership>,
        plansById: Map<String, EnterpriseMembershipPlan>,
        billLines: List<LoyaltyBillLine>,
        billSubtotalPaise: Long,
        loyaltyRedeemAlreadyApplied: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ): MembershipBenefitEvaluation? {
        return memberships.flatMap { m ->
            val plan = plansById[m.planId] ?: return@flatMap emptyList()
            evaluateMembershipForBill(m, plan, billLines, billSubtotalPaise, loyaltyRedeemAlreadyApplied, nowMs)
        }
            .filter { it.eligible }
            .maxWithOrNull(compareBy<MembershipBenefitEvaluation> { it.discountPaise }.thenBy { if (it.freeItemName != null) 1 else 0 })
    }

    /** Atomically deduct credits and record usage against a bill. */
    fun applyBenefitAtomically(
        evaluation: MembershipBenefitEvaluation,
        billId: String,
        expectedVersion: Long? = null,
        nowMs: Long = System.currentTimeMillis()
    ): MembershipResult<MembershipRedemptionOutput> {
        if (!evaluation.eligible) {
            return MembershipResult.Error("NOT_ELIGIBLE", evaluation.reason ?: "Benefit not eligible")
        }
        val m = evaluation.membership
        if (expectedVersion != null && m.version != expectedVersion) {
            return MembershipResult.Error("CONFLICT", "Membership modified concurrently. Refresh and retry.")
        }
        if (evaluation.creditsToDeduct > 0 && m.remainingCredits < evaluation.creditsToDeduct) {
            return MembershipResult.Error("NO_CREDITS", "Insufficient meal credits remaining")
        }
        val today = dayKey(nowMs)
        val newDailyCount = if (m.lastUseDateKey == today) m.dailyUsesCount + 1 else 1
        val newRemaining = (m.remainingCredits - evaluation.creditsToDeduct).coerceAtLeast(0)
        val exhausted = (m.planType == EnterprisePlanType.MEAL_CREDIT) && newRemaining == 0

        // Deferred revenue recognition proportionally per credit used
        val stepRecognize = if (m.deferredRevenuePaise > 0L && evaluation.creditsToDeduct > 0 && m.totalCredits > 0) {
            ((m.totalPaidPaise.toDouble() / m.totalCredits.toDouble()) * evaluation.creditsToDeduct).roundToLong()
                .coerceAtMost(m.deferredRevenuePaise)
        } else 0L

        val updated = m.copy(
            remainingCredits = newRemaining,
            dailyUsesCount = newDailyCount,
            lastUseDateKey = today,
            status = if (exhausted) MembershipStatus.EXHAUSTED else m.status,
            recognizedRevenuePaise = m.recognizedRevenuePaise + stepRecognize,
            deferredRevenuePaise = (m.deferredRevenuePaise - stepRecognize).coerceAtLeast(0L),
            version = m.version + 1L
        )
        val usage = MembershipUsage(
            id = "MU_${UUID.randomUUID().toString().take(8).uppercase()}",
            membershipId = m.id,
            billId = billId,
            customerId = m.customerId,
            creditsUsed = evaluation.creditsToDeduct,
            amountSavedPaise = evaluation.discountPaise,
            benefitApplied = evaluation.benefit.label,
            timestampMs = nowMs
        )
        return MembershipResult.Success(MembershipRedemptionOutput(updated, usage, evaluation.discountPaise, evaluation.creditsToDeduct))
    }

    /** Pause membership (vacation mode). */
    fun pause(membership: Membership, nowMs: Long = System.currentTimeMillis()): MembershipResult<Membership> {
        if (membership.status != MembershipStatus.ACTIVE) {
            return MembershipResult.Error("INVALID_STATE", "Only ACTIVE memberships can be paused")
        }
        return MembershipResult.Success(
            membership.copy(status = MembershipStatus.PAUSED, pausedAtMs = nowMs, version = membership.version + 1L)
        )
    }

    /** Resume paused membership and extend endDateMs by paused duration. */
    fun resume(membership: Membership, nowMs: Long = System.currentTimeMillis()): MembershipResult<Membership> {
        if (membership.status != MembershipStatus.PAUSED) {
            return MembershipResult.Error("INVALID_STATE", "Only PAUSED memberships can be resumed")
        }
        val pausedDuration = membership.pausedAtMs?.let { (nowMs - it).coerceAtLeast(0L) } ?: 0L
        return MembershipResult.Success(
            membership.copy(
                status = MembershipStatus.ACTIVE,
                endDateMs = membership.endDateMs + pausedDuration,
                pausedAtMs = null,
                totalPausedMs = membership.totalPausedMs + pausedDuration,
                version = membership.version + 1L
            )
        )
    }

    /** Early renewal: extends validity from max(now, current endDate) and adds credits. */
    fun renewEarly(
        membership: Membership,
        plan: EnterpriseMembershipPlan,
        nowMs: Long = System.currentTimeMillis()
    ): Membership {
        val baseEnd = maxOf(nowMs, membership.endDateMs)
        val addMs = plan.validityDays.coerceAtLeast(1) * 86_400_000L
        val addCredits = if (plan.type == EnterprisePlanType.MEAL_CREDIT || plan.type == EnterprisePlanType.HYBRID) {
            plan.totalCredits.coerceAtLeast(0)
        } else 0
        val recognized = if (plan.revenueRecognitionMode == RevenueRecognitionMode.AT_PURCHASE) plan.pricePaise else 0L
        return membership.copy(
            status = MembershipStatus.ACTIVE,
            endDateMs = baseEnd + addMs,
            remainingCredits = membership.remainingCredits + addCredits,
            totalCredits = membership.totalCredits + addCredits,
            totalPaidPaise = membership.totalPaidPaise + plan.pricePaise,
            recognizedRevenuePaise = membership.recognizedRevenuePaise + recognized,
            deferredRevenuePaise = membership.deferredRevenuePaise + (plan.pricePaise - recognized),
            version = membership.version + 1L
        )
    }

    /** Edge case: Transfer membership ownership to another customer. */
    fun transferToCustomer(
        membership: Membership,
        newCustomerId: String,
        newCustomerName: String,
        newCustomerPhone: String
    ): MembershipResult<Membership> {
        if (membership.status != MembershipStatus.ACTIVE && membership.status != MembershipStatus.PAUSED) {
            return MembershipResult.Error("INVALID_STATE", "Cannot transfer a ${membership.status.name} membership")
        }
        return MembershipResult.Success(
            membership.copy(
                customerId = newCustomerId,
                customerName = newCustomerName.trim(),
                customerPhone = newCustomerPhone.trim(),
                version = membership.version + 1L
            )
        )
    }

    /** Edge case: Calculate prorated refund value for unused credits / remaining days. */
    fun calculateUnusedRefundPaise(membership: Membership, nowMs: Long = System.currentTimeMillis()): Long {
        if (membership.status == MembershipStatus.EXPIRED || membership.status == MembershipStatus.CANCELLED) return 0L
        return if (membership.totalCredits > 0) {
            ((membership.totalPaidPaise.toDouble() / membership.totalCredits.toDouble()) * membership.remainingCredits)
                .roundToLong().coerceIn(0L, membership.totalPaidPaise)
        } else {
            val totalDuration = (membership.endDateMs - membership.startDateMs).coerceAtLeast(1L)
            val remaining = (membership.endDateMs - nowMs).coerceAtLeast(0L)
            ((membership.totalPaidPaise.toDouble() * remaining.toDouble()) / totalDuration.toDouble())
                .roundToLong().coerceIn(0L, membership.totalPaidPaise)
        }
    }

    /** Edge case: Mid-cycle upgrade / downgrade to another plan with prorated settlement. */
    fun switchPlanMidCycle(
        membership: Membership,
        targetPlan: EnterpriseMembershipPlan,
        nowMs: Long = System.currentTimeMillis()
    ): MembershipUpgradeOutput {
        val creditValue = calculateUnusedRefundPaise(membership, nowMs)
        val diff = targetPlan.pricePaise - creditValue
        val newEnd = nowMs + (targetPlan.validityDays.coerceAtLeast(1) * 86_400_000L)
        val newCredits = if (targetPlan.type == EnterprisePlanType.MEAL_CREDIT || targetPlan.type == EnterprisePlanType.HYBRID) {
            targetPlan.totalCredits.coerceAtLeast(0)
        } else 0
        val updated = membership.copy(
            planId = targetPlan.id,
            planName = targetPlan.name,
            planType = targetPlan.type,
            startDateMs = nowMs,
            endDateMs = newEnd,
            status = MembershipStatus.ACTIVE,
            remainingCredits = newCredits,
            totalCredits = newCredits,
            totalPaidPaise = membership.totalPaidPaise + diff.coerceAtLeast(0L),
            version = membership.version + 1L
        )
        val usage = MembershipUsage(
            id = "MU_SW_${UUID.randomUUID().toString().take(6).uppercase()}",
            membershipId = membership.id,
            billId = "SWITCH_${targetPlan.id}",
            customerId = membership.customerId,
            creditsUsed = 0,
            amountSavedPaise = creditValue,
            benefitApplied = "PLAN_SWITCH_TO_${targetPlan.name}",
            timestampMs = nowMs
        )
        return MembershipUpgradeOutput(updated, creditValue, diff, usage)
    }

    /** Scheduled auto-expiry job over a batch of memberships. */
    fun autoExpireBatch(memberships: List<Membership>, nowMs: Long = System.currentTimeMillis()): List<Membership> =
        memberships.map { m ->
            if (m.status == MembershipStatus.ACTIVE && nowMs > m.endDateMs) {
                m.copy(status = MembershipStatus.EXPIRED, version = m.version + 1L)
            } else m
        }

    /** Low-credit and expiring-soon reminder trigger generator. */
    fun generateReminders(
        memberships: List<Membership>,
        lowCreditThreshold: Int = 2,
        expiringDaysThreshold: Int = 5,
        nowMs: Long = System.currentTimeMillis()
    ): List<MembershipReminder> {
        val alerts = mutableListOf<MembershipReminder>()
        memberships.filter { it.status == MembershipStatus.ACTIVE }.forEach { m ->
            val daysLeft = ((m.endDateMs - nowMs) / 86_400_000L).toInt()
            if (daysLeft in 0..expiringDaysThreshold) {
                alerts += MembershipReminder(
                    membershipId = m.id,
                    customerId = m.customerId,
                    type = "EXPIRING_SOON",
                    message = "${m.planName} expires in $daysLeft day(s)."
                )
            }
            if (m.totalCredits > 0 && m.remainingCredits in 1..lowCreditThreshold) {
                alerts += MembershipReminder(
                    membershipId = m.id,
                    customerId = m.customerId,
                    type = "LOW_CREDIT",
                    message = "Only ${m.remainingCredits} meal credit(s) left on ${m.planName}."
                )
            }
        }
        return alerts
    }

    /** Financial & utilization report across all memberships. */
    fun buildAnalyticsReport(memberships: List<Membership>): MembershipAnalyticsReport {
        val totalCreditsIssued = memberships.sumOf { it.totalCredits }
        val totalCreditsUsed = memberships.sumOf { (it.totalCredits - it.remainingCredits).coerceAtLeast(0) }
        val utilization = if (totalCreditsIssued > 0) (totalCreditsUsed * 100.0) / totalCreditsIssued else 0.0
        return MembershipAnalyticsReport(
            totalActiveMembers = memberships.count { it.status == MembershipStatus.ACTIVE },
            totalPausedMembers = memberships.count { it.status == MembershipStatus.PAUSED },
            totalExpiredOrExhausted = memberships.count {
                it.status == MembershipStatus.EXPIRED || it.status == MembershipStatus.EXHAUSTED
            },
            totalPurchaseRevenuePaise = memberships.sumOf { it.totalPaidPaise },
            recognizedRevenuePaise = memberships.sumOf { it.recognizedRevenuePaise },
            deferredRevenuePaise = memberships.sumOf { it.deferredRevenuePaise },
            overallCreditUtilizationPercent = utilization,
            popularPlanCounts = memberships.groupingBy { it.planName }.eachCount()
                .entries.sortedByDescending { it.value }.associate { it.key to it.value }
        )
    }
}
