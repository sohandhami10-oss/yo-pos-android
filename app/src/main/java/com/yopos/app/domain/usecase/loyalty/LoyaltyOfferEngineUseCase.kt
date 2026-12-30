package com.yopos.app.domain.usecase.loyalty

import com.yopos.app.data.model.CustomerSegment
import com.yopos.app.data.model.PersonalizedOffer
import com.yopos.app.domain.model.Customer
import java.util.Calendar
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LoyaltyOfferEngineUseCase @Inject constructor() {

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
}
