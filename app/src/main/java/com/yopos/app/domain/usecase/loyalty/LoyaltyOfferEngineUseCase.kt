package com.yopos.app.domain.usecase.loyalty

import com.yopos.app.data.model.CustomerSegment
import com.yopos.app.data.model.LoyaltyAccount
import com.yopos.app.data.model.LoyaltyAuditEntry
import com.yopos.app.data.model.LoyaltyBillLine
import com.yopos.app.data.model.LoyaltyEarnConfig
import com.yopos.app.data.model.LoyaltyOfferType
import com.yopos.app.data.model.LoyaltyRedeemConfig
import com.yopos.app.data.model.LoyaltySegment
import com.yopos.app.data.model.LoyaltyTierRule
import com.yopos.app.data.model.LoyaltyTransaction
import com.yopos.app.data.model.LoyaltyTxType
import com.yopos.app.data.model.Offer
import com.yopos.app.data.model.OfferRedemption
import com.yopos.app.data.model.OfferStatus
import com.yopos.app.data.model.PersonalizedOffer
import com.yopos.app.domain.model.Customer
import java.util.Calendar
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.roundToLong

data class EarnCalculation(
    val eligibleAmountPaise: Long,
    val basePoints: Int,
    val tierMultiplier: Double,
    val multipliedPoints: Int,
    val birthdayBonusPoints: Int,
    val firstOrderBonusPoints: Int,
    val totalPoints: Int,
    val availableAtMs: Long,
    val isDelayedCredit: Boolean
)

data class RedeemValidation(
    val allowed: Boolean,
    val requestedPoints: Int,
    val approvedPoints: Int,
    val monetaryValuePaise: Long,
    val maxRedeemablePoints: Int,
    val reason: String? = null
)

data class OfferEvaluation(
    val offer: Offer,
    val eligible: Boolean,
    val discountPaise: Long,
    val bonusPoints: Int,
    val freeItemName: String? = null,
    val rejectionReason: String? = null
)

data class OfferSelectionResult(
    val appliedOffers: List<OfferEvaluation>,
    val totalDiscountPaise: Long,
    val totalBonusPoints: Int,
    val freeItems: List<String>
)

data class LoyaltyAtomicSettlement(
    val updatedAccount: LoyaltyAccount,
    val transactions: List<LoyaltyTransaction>,
    val auditEntries: List<LoyaltyAuditEntry>,
    val offerRedemptions: List<OfferRedemption>,
    val tierChanged: Boolean,
    val earnCalculation: EarnCalculation
)

@Singleton
class LoyaltyOfferEngineUseCase @Inject constructor() {

    val defaultTierRules: List<LoyaltyTierRule> = listOf(
        LoyaltyTierRule(
            name = "Silver",
            minPoints = 0,
            pointsMultiplier = 1.0,
            benefits = listOf("Base earn rate", "Birthday greeting"),
            maintenancePointsPerPeriod = 0,
            validityDays = 365
        ),
        LoyaltyTierRule(
            name = "Gold",
            minPoints = 500,
            pointsMultiplier = 1.25,
            benefits = listOf("1.25x points", "Priority waitlist", "Birthday bonus"),
            maintenancePointsPerPeriod = 250,
            validityDays = 365
        ),
        LoyaltyTierRule(
            name = "Platinum",
            minPoints = 2000,
            pointsMultiplier = 1.5,
            benefits = listOf("1.5x points", "VIP offers", "Complimentary dessert"),
            maintenancePointsPerPeriod = 1000,
            validityDays = 365
        )
    )

    // ========================================================================
    // LEGACY UI HELPERS (Preserved for CustomersViewModel compatibility)
    // ========================================================================

    fun tierFor(customer: Customer): String {
        val rupees = customer.totalSpentPaise / 100L
        return when {
            rupees >= 20_000L -> "Platinum"
            rupees >= 5_000L -> "Gold"
            else -> "Silver"
        }
    }

    fun segmentFor(customer: Customer, nowMs: Long = System.currentTimeMillis()): CustomerSegment {
        val daysSinceLast = if (customer.lastVisitMs > 0L) {
            ((nowMs - customer.lastVisitMs) / 86_400_000L).toInt()
        } else 0
        val spentRupees = customer.totalSpentPaise / 100L
        return when {
            daysSinceLast >= 30 && customer.visits >= 1 -> CustomerSegment.AT_RISK
            spentRupees >= 10_000L || customer.visits >= 12 -> CustomerSegment.HIGH_VALUE
            customer.visits <= 1 -> CustomerSegment.NEW
            else -> CustomerSegment.REGULAR
        }
    }

    fun buildSegmentCounts(customers: List<Customer>): Map<CustomerSegment, Int> {
        val counts = linkedMapOf(
            CustomerSegment.NEW to 0,
            CustomerSegment.REGULAR to 0,
            CustomerSegment.HIGH_VALUE to 0,
            CustomerSegment.AT_RISK to 0
        )
        customers.forEach { c ->
            val seg = segmentFor(c)
            counts[seg] = (counts[seg] ?: 0) + 1
        }
        return counts
    }

    fun generatePersonalizedOffers(customers: List<Customer>): List<PersonalizedOffer> {
        val cal = Calendar.getInstance()
        val curMonthDay = String.format("%02d-%02d", cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH))

        return customers.take(40).map { c ->
            val seg = segmentFor(c)
            val isBirthday = c.dob.endsWith(curMonthDay) && c.dob.length >= 5
            when {
                isBirthday -> PersonalizedOffer(
                    id = "OFF_BDAY_${c.id}",
                    customerId = c.id,
                    customerName = c.name,
                    segment = seg,
                    headline = "Happy Birthday Bonus!",
                    subtitle = "Complimentary dessert + double loyalty points today.",
                    promoCode = "BDAY25",
                    discountLabel = "25% OFF"
                )
                seg == CustomerSegment.AT_RISK -> PersonalizedOffer(
                    id = "OFF_RISK_${c.id}",
                    customerId = c.id,
                    customerName = c.name,
                    segment = seg,
                    headline = "Welcome back! We miss you",
                    subtitle = "Come back this week and enjoy 15% off your usual order.",
                    promoCode = "MISSYOU15",
                    discountLabel = "15% OFF"
                )
                seg == CustomerSegment.HIGH_VALUE -> PersonalizedOffer(
                    id = "OFF_VIP_${c.id}",
                    customerId = c.id,
                    customerName = c.name,
                    segment = seg,
                    headline = "VIP Exclusive Treat",
                    subtitle = "As a ${tierFor(c)} member, enjoy priority seating + ₹150 off.",
                    promoCode = "VIP150",
                    discountLabel = "₹150 OFF"
                )
                seg == CustomerSegment.NEW -> PersonalizedOffer(
                    id = "OFF_NEW_${c.id}",
                    customerId = c.id,
                    customerName = c.name,
                    segment = seg,
                    headline = "First Repeat Visit Bonus",
                    subtitle = "Visit again within 7 days to unlock 10% off & 50 bonus pts.",
                    promoCode = "SECOND10",
                    discountLabel = "10% OFF"
                )
                else -> {
                    val left = (5 - (c.visits % 5)).coerceIn(1, 4)
                    PersonalizedOffer(
                        id = "OFF_REG_${c.id}",
                        customerId = c.id,
                        customerName = c.name,
                        segment = seg,
                        headline = "Visit $left more time(s) for free dessert",
                        subtitle = "Regular reward active! Your usual order gets 10% off today.",
                        promoCode = "USUAL10",
                        discountLabel = "10% OFF"
                    )
                }
            }
        }
    }

    // ========================================================================
    // PRODUCTION LOYALTY ENGINE (Earn, Redeem, Tiers, Offers, Atomicity)
    // ========================================================================

    fun classifySegment(account: LoyaltyAccount, nowMs: Long = System.currentTimeMillis()): LoyaltySegment {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        val curMonth = String.format("%02d", cal.get(Calendar.MONTH) + 1)
        if (account.dobMonthDay.startsWith(curMonth) && account.dobMonthDay.length >= 2) {
            return LoyaltySegment.BIRTHDAY
        }
        val daysSince = if (account.lastVisitMs > 0L) {
            ((nowMs - account.lastVisitMs) / 86_400_000L).toInt()
        } else 0
        return when {
            daysSince > 45 && account.totalVisits >= 1 -> LoyaltySegment.LAPSED
            daysSince in 15..45 && account.totalVisits >= 1 -> LoyaltySegment.AT_RISK
            account.totalSpentPaise >= 1_000_000L || account.lifetimePoints >= 2000 -> LoyaltySegment.HIGH_VALUE
            account.totalVisits <= 1 -> LoyaltySegment.NEW
            else -> LoyaltySegment.REGULAR
        }
    }

    /** Compute earnable points for a FULLY PAID bill. */
    fun calculateEarnPoints(
        account: LoyaltyAccount,
        billLines: List<LoyaltyBillLine>,
        billNetAmountPaise: Long,
        billFullyPaid: Boolean,
        earnConfig: LoyaltyEarnConfig = LoyaltyEarnConfig(),
        tierRules: List<LoyaltyTierRule> = defaultTierRules,
        nowMs: Long = System.currentTimeMillis()
    ): EarnCalculation {
        if (!billFullyPaid || billNetAmountPaise <= 0L || earnConfig.earnRatePaisePerPoint <= 0L) {
            return EarnCalculation(0L, 0, 1.0, 0, 0, 0, 0, nowMs, false)
        }
        val eligibleAmount = if (billLines.isNotEmpty()) {
            billLines.filter { line ->
                val catExcluded = earnConfig.excludedCategories.any { it.equals(line.category, ignoreCase = true) }
                val discExcluded = earnConfig.excludeDiscountedItems && line.isDiscounted
                !catExcluded && !discExcluded
            }.sumOf { it.netAmountPaise.coerceAtLeast(0L) }
        } else {
            billNetAmountPaise
        }
        val basePoints = floor(eligibleAmount.toDouble() / earnConfig.earnRatePaisePerPoint.toDouble()).toInt().coerceAtLeast(0)
        val tierRule = tierRules.firstOrNull { it.name.equals(account.tier, ignoreCase = true) } ?: tierRules.first()
        val isBirthdayMonth = isInBirthdayMonth(account.dobMonthDay, nowMs)
        val effectiveMultiplier = tierRule.pointsMultiplier * if (isBirthdayMonth) earnConfig.birthdayMultiplier else 1.0
        val multiplied = (basePoints * effectiveMultiplier).roundToInt()
        val bdayBonus = if (isBirthdayMonth) earnConfig.birthdayBonusPoints else 0
        val firstOrderBonus = if (!account.firstOrderCompleted) earnConfig.firstOrderBonusPoints else 0
        val total = (multiplied + bdayBonus + firstOrderBonus).coerceAtLeast(0)
        val delayed = earnConfig.delayedCreditHours > 0
        val availableAt = if (delayed) nowMs + (earnConfig.delayedCreditHours * 3_600_000L) else nowMs
        return EarnCalculation(
            eligibleAmountPaise = eligibleAmount,
            basePoints = basePoints,
            tierMultiplier = effectiveMultiplier,
            multipliedPoints = multiplied,
            birthdayBonusPoints = bdayBonus,
            firstOrderBonusPoints = firstOrderBonus,
            totalPoints = total,
            availableAtMs = availableAt,
            isDelayedCredit = delayed
        )
    }

    /** Validate & calculate points redemption (partial allowed, respects caps and remaining payable). */
    fun validateRedemption(
        account: LoyaltyAccount,
        requestedPoints: Int,
        billPreTaxPaise: Long,
        billGrandTotalPaise: Long,
        remainingPayablePaise: Long,
        config: LoyaltyRedeemConfig = LoyaltyRedeemConfig()
    ): RedeemValidation {
        val baseBill = if (config.redeemBeforeTax) billPreTaxPaise else billGrandTotalPaise
        val cappedBase = baseBill.coerceAtMost(remainingPayablePaise).coerceAtLeast(0L)
        if (config.pointValuePaise <= 0L) {
            return RedeemValidation(false, requestedPoints, 0, 0L, 0, "Invalid point value configuration")
        }
        val maxByPercentPaise = (baseBill * (config.maxRedeemPercentOfBill.coerceIn(0.0, 100.0) / 100.0)).roundToLong()
        val effectiveMaxPaise = minOf(maxByPercentPaise, cappedBase)
        val maxByBillPts = floor(effectiveMaxPaise.toDouble() / config.pointValuePaise.toDouble()).toInt().coerceAtLeast(0)
        val maxRedeemable = minOf(account.pointsBalance.coerceAtLeast(0), maxByBillPts)

        if (requestedPoints <= 0) {
            return RedeemValidation(false, requestedPoints, 0, 0L, maxRedeemable, "Enter points to redeem")
        }
        if (account.pointsBalance < config.minRedeemPoints) {
            return RedeemValidation(
                false, requestedPoints, 0, 0L, maxRedeemable,
                "Minimum ${config.minRedeemPoints} points required to redeem"
            )
        }
        if (requestedPoints < config.minRedeemPoints) {
            return RedeemValidation(
                false, requestedPoints, 0, 0L, maxRedeemable,
                "Minimum redemption is ${config.minRedeemPoints} points"
            )
        }
        if (requestedPoints > maxRedeemable) {
            return RedeemValidation(
                false, requestedPoints, maxRedeemable, maxRedeemable * config.pointValuePaise, maxRedeemable,
                "Requested exceeds max redeemable ($maxRedeemable pts)"
            )
        }
        return RedeemValidation(
            allowed = true,
            requestedPoints = requestedPoints,
            approvedPoints = requestedPoints,
            monetaryValuePaise = requestedPoints * config.pointValuePaise,
            maxRedeemablePoints = maxRedeemable
        )
    }

    /** Automatic tier upgrade / maintenance / downgrade evaluation. */
    fun evaluateTier(
        account: LoyaltyAccount,
        tierRules: List<LoyaltyTierRule> = defaultTierRules,
        useLifetimePoints: Boolean = true,
        nowMs: Long = System.currentTimeMillis()
    ): Pair<String, Long?> {
        val sorted = tierRules.sortedByDescending { it.minPoints }
        val qualifyingScore = if (useLifetimePoints) account.lifetimePoints else account.pointsBalance
        val highestQualified = sorted.firstOrNull { qualifyingScore >= it.minPoints } ?: sorted.last()
        val currentRule = sorted.firstOrNull { it.name.equals(account.tier, ignoreCase = true) } ?: sorted.last()

        // Upgrade immediately if crossed threshold
        if (highestQualified.minPoints > currentRule.minPoints) {
            val exp = nowMs + (highestQualified.validityDays.coerceAtLeast(30) * 86_400_000L)
            return highestQualified.name to exp
        }
        // Check expiry/maintenance requirement for downgrade
        val expiry = account.tierExpiryMs
        if (expiry != null && nowMs > expiry) {
            return if (account.periodEarnedPoints >= currentRule.maintenancePointsPerPeriod) {
                currentRule.name to (nowMs + (currentRule.validityDays.coerceAtLeast(30) * 86_400_000L))
            } else {
                // Step down one tier
                val idx = sorted.indexOfFirst { it.name == currentRule.name }
                val lower = sorted.getOrNull(idx + 1) ?: sorted.last()
                val newExp = if (lower.minPoints > 0) nowMs + (lower.validityDays * 86_400_000L) else null
                lower.name to newExp
            }
        }
        return currentRule.name to expiry
    }

    /** Evaluate a single Offer against customer & bill context. */
    fun evaluateOffer(
        offer: Offer,
        account: LoyaltyAccount,
        billSubtotalPaise: Long,
        billLines: List<LoyaltyBillLine>,
        customerRedemptionCount: Int,
        nowMs: Long = System.currentTimeMillis()
    ): OfferEvaluation {
        fun reject(reason: String) = OfferEvaluation(offer, false, 0L, 0, rejectionReason = reason)

        if (offer.status != OfferStatus.ACTIVE) return reject("Offer is ${offer.status.name}")
        if (nowMs < offer.validFromMs || nowMs > offer.validUntilMs) return reject("Offer outside validity window")
        offer.globalUsageLimit?.let { if (offer.currentGlobalUses >= it) return reject("Global usage limit reached") }
        offer.dailyUsageLimit?.let { if (offer.currentDailyUses >= it) return reject("Daily usage limit reached") }
        offer.perCustomerLimit?.let { if (customerRedemptionCount >= it) return reject("Per-customer limit reached") }

        val segment = classifySegment(account, nowMs)
        if (offer.customerSegment != null && offer.customerSegment != segment) {
            return reject("Not eligible for segment ${segment.name}")
        }
        val cond = offer.conditions
        if (billSubtotalPaise < cond.minBillPaise) return reject("Bill below minimum amount")
        if (account.totalVisits < cond.minVisits) return reject("Insufficient visits")
        if (cond.firstOrderOnly && account.firstOrderCompleted) return reject("First order only")
        if (cond.birthdayMonthOnly && !isInBirthdayMonth(account.dobMonthDay, nowMs)) return reject("Birthday month only")

        val daysSince = if (account.lastVisitMs > 0L) ((nowMs - account.lastVisitMs) / 86_400_000L).toInt() else 0
        cond.minDaysSinceVisit?.let { if (daysSince < it) return reject("Too recent since last visit") }
        cond.maxDaysSinceVisit?.let { if (daysSince > it) return reject("Outside inactive day window") }

        if (!cond.requiredItemId.isNullOrBlank()) {
            val count = account.favoriteItemCounts[cond.requiredItemId] ?: 0
            if (count < cond.requiredItemCount) return reject("Item frequency requirement not met")
        }

        val eligibleLinesSum = if (billLines.isNotEmpty()) {
            billLines.filter { l ->
                !cond.excludedCategories.any { it.equals(l.category, ignoreCase = true) } &&
                    !(cond.excludeDiscountedItems && l.isDiscounted)
            }.sumOf { it.netAmountPaise }
        } else billSubtotalPaise

        val r = offer.reward
        val discount = when (offer.type) {
            LoyaltyOfferType.PERCENT_OFF -> {
                val raw = (eligibleLinesSum * (r.discountPercent / 100.0)).roundToLong()
                r.maxDiscountPaise?.let { minOf(raw, it) } ?: raw
            }
            LoyaltyOfferType.FLAT_OFF -> minOf(r.discountFlatPaise, eligibleLinesSum)
            LoyaltyOfferType.ITEM_DISCOUNT -> {
                val targetSum = billLines.filter { it.itemId == r.targetItemId }.sumOf { it.netAmountPaise }
                val raw = (targetSum * (r.discountPercent / 100.0)).roundToLong() + r.discountFlatPaise
                minOf(raw, targetSum)
            }
            else -> 0L
        }.coerceAtLeast(0L)

        return OfferEvaluation(
            offer = offer,
            eligible = true,
            discountPaise = discount,
            bonusPoints = r.bonusPoints,
            freeItemName = r.freeItemName
        )
    }

    /** Auto-apply best offer (or stackable set) respecting priority and stacking rules. */
    fun selectBestOffers(
        offers: List<Offer>,
        account: LoyaltyAccount,
        billSubtotalPaise: Long,
        billLines: List<LoyaltyBillLine>,
        redemptionCountsByOfferId: Map<String, Int>,
        manualOfferIds: Set<String>? = null,
        nowMs: Long = System.currentTimeMillis()
    ): OfferSelectionResult {
        val evaluated = offers
            .filter { manualOfferIds == null || manualOfferIds.contains(it.id) }
            .map { o ->
                evaluateOffer(
                    offer = o,
                    account = account,
                    billSubtotalPaise = billSubtotalPaise,
                    billLines = billLines,
                    customerRedemptionCount = redemptionCountsByOfferId[o.id] ?: 0,
                    nowMs = nowMs
                )
            }
            .filter { it.eligible }
            .sortedWith(compareByDescending<OfferEvaluation> { it.offer.priority }.thenByDescending { it.discountPaise }.thenByDescending { it.bonusPoints })

        if (evaluated.isEmpty()) return OfferSelectionResult(emptyList(), 0L, 0, emptyList())

        val chosen = mutableListOf<OfferEvaluation>()
        val top = evaluated.first()
        chosen.add(top)
        if (top.offer.stackable) {
            evaluated.drop(1).filter { it.offer.stackable }.forEach { chosen.add(it) }
        }
        val cappedDiscount = chosen.sumOf { it.discountPaise }.coerceAtMost(billSubtotalPaise)
        return OfferSelectionResult(
            appliedOffers = chosen,
            totalDiscountPaise = cappedDiscount,
            totalBonusPoints = chosen.sumOf { it.bonusPoints },
            freeItems = chosen.mapNotNull { it.freeItemName }.filter { it.isNotBlank() }
        )
    }

    /** Credit matured delayed points into spendable balance. */
    fun releaseMaturedPendingPoints(
        account: LoyaltyAccount,
        transactions: List<LoyaltyTransaction>,
        nowMs: Long = System.currentTimeMillis()
    ): Pair<LoyaltyAccount, Int> {
        val matured = transactions.filter { it.type == LoyaltyTxType.EARN && it.pointsDelta > 0 && it.availableAtMs <= nowMs }
        val amount = matured.sumOf { it.pointsDelta }.coerceAtMost(account.pendingPoints)
        if (amount <= 0) return account to 0
        return account.copy(
            pendingPoints = (account.pendingPoints - amount).coerceAtLeast(0),
            pointsBalance = account.pointsBalance + amount,
            updatedAtMs = nowMs
        ) to amount
    }

    /** Atomic settlement: redeem + earn + offer redemptions + tier upgrade + audit entries. */
    fun settleBillAtomically(
        account: LoyaltyAccount,
        billId: String,
        billLines: List<LoyaltyBillLine>,
        billNetAmountPaise: Long,
        redeemPoints: Int,
        redeemValuePaise: Long,
        appliedOffers: List<OfferEvaluation>,
        actorUid: String,
        earnConfig: LoyaltyEarnConfig = LoyaltyEarnConfig(),
        tierRules: List<LoyaltyTierRule> = defaultTierRules,
        nowMs: Long = System.currentTimeMillis()
    ): LoyaltyAtomicSettlement {
        val earn = calculateEarnPoints(account, billLines, billNetAmountPaise, true, earnConfig, tierRules, nowMs)
        val offerBonusPts = appliedOffers.sumOf { it.bonusPoints }
        val txs = mutableListOf<LoyaltyTransaction>()
        val audits = mutableListOf<LoyaltyAuditEntry>()
        val prevBalance = account.pointsBalance
        val prevTier = account.tier

        var bal = account.pointsBalance
        var pending = account.pendingPoints
        if (redeemPoints > 0) {
            val safeRedeem = redeemPoints.coerceAtMost(bal)
            bal -= safeRedeem
            txs += LoyaltyTransaction(
                id = "LTX_RED_${UUID.randomUUID().toString().take(8)}",
                customerId = account.customerId,
                billId = billId,
                type = LoyaltyTxType.REDEEM,
                pointsDelta = -safeRedeem,
                monetaryValuePaise = redeemValuePaise,
                reason = "Redeemed on bill $billId",
                actorUid = actorUid,
                timestampMs = nowMs
            )
        }
        val totalEarnWithOfferBonus = earn.totalPoints + offerBonusPts
        if (totalEarnWithOfferBonus > 0) {
            if (earn.isDelayedCredit) {
                pending += totalEarnWithOfferBonus
            } else {
                bal += totalEarnWithOfferBonus
            }
            txs += LoyaltyTransaction(
                id = "LTX_EARN_${UUID.randomUUID().toString().take(8)}",
                customerId = account.customerId,
                billId = billId,
                type = LoyaltyTxType.EARN,
                pointsDelta = totalEarnWithOfferBonus,
                reason = "Earned on bill $billId${if (earn.isDelayedCredit) " (pending ${earnConfig.delayedCreditHours}h)" else ""}",
                actorUid = actorUid,
                availableAtMs = earn.availableAtMs,
                timestampMs = nowMs
            )
        }

        val updatedFavs = account.favoriteItemCounts.toMutableMap()
        billLines.forEach { line ->
            updatedFavs[line.itemId] = (updatedFavs[line.itemId] ?: 0) + 1
        }
        val preTierAccount = account.copy(
            pointsBalance = bal,
            pendingPoints = pending,
            lifetimePoints = account.lifetimePoints + totalEarnWithOfferBonus,
            periodEarnedPoints = account.periodEarnedPoints + totalEarnWithOfferBonus,
            lastVisitMs = nowMs,
            totalVisits = account.totalVisits + 1,
            totalSpentPaise = account.totalSpentPaise + billNetAmountPaise,
            firstOrderCompleted = true,
            favoriteItemCounts = updatedFavs,
            updatedAtMs = nowMs
        )
        val (newTier, newExpiry) = evaluateTier(preTierAccount, tierRules, useLifetimePoints = true, nowMs = nowMs)
        val finalAccount = preTierAccount.copy(tier = newTier, tierExpiryMs = newExpiry)

        audits += LoyaltyAuditEntry(
            id = "LAUD_${UUID.randomUUID().toString().take(8)}",
            customerId = account.customerId,
            billId = billId,
            action = "BILL_SETTLED",
            previousBalance = prevBalance,
            newBalance = finalAccount.pointsBalance,
            previousTier = prevTier,
            newTier = newTier,
            note = "Redeemed $redeemPoints, earned $totalEarnWithOfferBonus (delayed=${earn.isDelayedCredit})",
            actorUid = actorUid,
            timestampMs = nowMs
        )

        val redemptions = appliedOffers.map { ev ->
            OfferRedemption(
                id = "ORED_${UUID.randomUUID().toString().take(8)}",
                offerId = ev.offer.id,
                offerCode = ev.offer.code,
                customerId = account.customerId,
                billId = billId,
                discountAppliedPaise = ev.discountPaise,
                timestampMs = nowMs
            )
        }
        return LoyaltyAtomicSettlement(
            updatedAccount = finalAccount,
            transactions = txs,
            auditEntries = audits,
            offerRedemptions = redemptions,
            tierChanged = !prevTier.equals(newTier, ignoreCase = true),
            earnCalculation = earn
        )
    }

    /** Reverse all points earned/redeemed when a bill is voided or refunded. */
    fun reverseBillTransactions(
        account: LoyaltyAccount,
        billId: String,
        originalTransactions: List<LoyaltyTransaction>,
        reason: String,
        actorUid: String,
        nowMs: Long = System.currentTimeMillis()
    ): Triple<LoyaltyAccount, List<LoyaltyTransaction>, LoyaltyAuditEntry> {
        var bal = account.pointsBalance
        var pending = account.pendingPoints
        var lifetime = account.lifetimePoints
        val reversals = mutableListOf<LoyaltyTransaction>()

        originalTransactions.filter { it.billId == billId && it.type != LoyaltyTxType.REVERSAL }.forEach { tx ->
            val inverseDelta = -tx.pointsDelta
            if (tx.type == LoyaltyTxType.EARN && tx.isPending) {
                pending = (pending - tx.pointsDelta).coerceAtLeast(0)
            } else {
                bal = (bal + inverseDelta).coerceAtLeast(0)
            }
            if (tx.type == LoyaltyTxType.EARN) {
                lifetime = (lifetime - tx.pointsDelta).coerceAtLeast(0)
            }
            reversals += LoyaltyTransaction(
                id = "LTX_REV_${UUID.randomUUID().toString().take(8)}",
                customerId = account.customerId,
                billId = billId,
                type = LoyaltyTxType.REVERSAL,
                pointsDelta = inverseDelta,
                monetaryValuePaise = tx.monetaryValuePaise,
                reason = "Reversal ($reason) of ${tx.id}",
                actorUid = actorUid,
                reversedTxId = tx.id,
                timestampMs = nowMs
            )
        }
        val updated = account.copy(
            pointsBalance = bal,
            pendingPoints = pending,
            lifetimePoints = lifetime,
            updatedAtMs = nowMs
        )
        val audit = LoyaltyAuditEntry(
            id = "LAUD_REV_${UUID.randomUUID().toString().take(8)}",
            customerId = account.customerId,
            billId = billId,
            action = "BILL_REVERSED",
            previousBalance = account.pointsBalance,
            newBalance = updated.pointsBalance,
            previousTier = account.tier,
            newTier = updated.tier,
            note = reason,
            actorUid = actorUid,
            timestampMs = nowMs
        )
        return Triple(updated, reversals, audit)
    }

    private fun isInBirthdayMonth(dobMonthDay: String, nowMs: Long): Boolean {
        if (dobMonthDay.length < 2) return false
        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        val curMonth = String.format("%02d", cal.get(Calendar.MONTH) + 1)
        return dobMonthDay.startsWith(curMonth)
    }
}
