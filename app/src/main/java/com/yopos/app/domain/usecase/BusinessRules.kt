package com.yopos.app.domain.usecase

import com.yopos.app.domain.model.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

data class TaxSlab(
    val rateBps: Int,
    val label: String,
    val taxablePaise: Long,
    val taxPaise: Long,
    val cgstPaise: Long,
    val sgstPaise: Long
)

data class OrderTotals(
    val subtotalPaise: Long = 0L,
    val discountPaise: Long = 0L,
    val loyaltyDiscPaise: Long = 0L,
    val serviceChargePaise: Long = 0L,
    val packagingPaise: Long = 0L,
    val deliveryPaise: Long = 0L,
    val totalTaxPaise: Long = 0L,
    val cgstPaise: Long = 0L,
    val sgstPaise: Long = 0L,
    val tipPaise: Long = 0L,
    val grandTotalPaise: Long = 0L,
    val taxInclusive: Boolean = false,
    val taxBreakdown: List<TaxSlab> = emptyList(),
    val appliedCouponId: String? = null
)

data class CouponEvalResult(
    val eligible: Boolean,
    val reason: String,
    val discountPaise: Long = 0L
)

data class EvaluatedCoupon(
    val coupon: Coupon,
    val eval: CouponEvalResult
)

object BusinessRules {

    fun toPaise(rupees: Double): Long = (rupees * 100.0).roundToLong()

    fun toRupeesString(paise: Long): String {
        val whole = paise / 100
        val frac = kotlin.math.abs(paise % 100)
        return if (frac == 0L) "$whole" else String.format(Locale.US, "%.2f", paise / 100.0)
    }

    fun formatCurrency(paise: Long, symbol: String = "₹"): String =
        "$symbol${String.format(Locale.US, "%.2f", paise / 100.0)}"

    fun isMenuItemOutOfStock(item: MenuItem, config: OutletConfig): Boolean {
        if (item.outOfStock || !item.isAvailable) return true
        if (item.trackStock && item.stockQty <= 0.0 && !config.allowNegativeStock) return true
        return false
    }

    fun hasSufficientStock(item: MenuItem, desiredQty: Int, config: OutletConfig): Boolean {
        if (!item.trackStock || config.allowNegativeStock) return true
        return desiredQty <= item.stockQty
    }

    fun formatInvoiceNumber(prefix: String, seq: Long): String {
        val seqStr = seq.toString().padStart(6, '0')
        return "$prefix/$seqStr"
    }

    fun calcLoyaltyPointsToEarn(grandTotalPaise: Long, config: OutletConfig): Int {
        return floor((grandTotalPaise / 10_000.0) * config.loyaltyEarnRate).toInt().coerceAtLeast(0)
    }

    fun evaluateCoupon(
        coupon: Coupon,
        order: Order,
        customer: Customer? = null,
        config: OutletConfig = OutletConfig(),
        now: Date = Date()
    ): CouponEvalResult {
        if (!coupon.active) return CouponEvalResult(false, "Inactive")
        if (order.items.isEmpty()) return CouponEvalResult(false, "Cart empty")

        val subtotalPaise = order.items.sumOf { it.pricePaise * it.qty }
        val minOrderPaise = toPaise(coupon.minOrder)
        if (subtotalPaise < minOrderPaise) {
            return CouponEvalResult(false, "Min order ${formatCurrency(minOrderPaise, config.currency)}")
        }

        val todayStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(now)
        if (coupon.startDate.isNotBlank() && todayStr < coupon.startDate) {
            return CouponEvalResult(false, "Starts ${coupon.startDate}")
        }
        if (coupon.endDate.isNotBlank() && todayStr > coupon.endDate) {
            return CouponEvalResult(false, "Expired")
        }
        if (coupon.usageLimit > 0 && coupon.usedCount >= coupon.usageLimit) {
            return CouponEvalResult(false, "Usage limit reached")
        }
        if (coupon.firstOrderOnly && customer != null && customer.visits > 0) {
            return CouponEvalResult(false, "First order only")
        }

        var discPaise = when (coupon.type.uppercase()) {
            "PERCENT" -> ((subtotalPaise * coupon.value) / 100.0).roundToLong()
            "FLAT" -> min(subtotalPaise, toPaise(coupon.value))
            else -> 0L
        }
        if (coupon.maxDiscountPaise > 0) {
            discPaise = min(discPaise, coupon.maxDiscountPaise)
        }
        discPaise = discPaise.coerceIn(0L, subtotalPaise)
        return CouponEvalResult(eligible = discPaise > 0, reason = "Eligible", discountPaise = discPaise)
    }

    fun getAvailableOffers(
        order: Order,
        coupons: List<Coupon>,
        customer: Customer?,
        config: OutletConfig
    ): List<EvaluatedCoupon> = coupons.map { c ->
        EvaluatedCoupon(c, evaluateCoupon(c, order, customer, config))
    }.sortedWith(
        compareByDescending<EvaluatedCoupon> { it.eval.eligible }
            .thenByDescending { it.eval.discountPaise }
    )

    fun calculateTotals(
        order: Order,
        config: OutletConfig,
        coupons: List<Coupon> = emptyList(),
        customer: Customer? = null
    ): OrderTotals {
        val taxInclusive = config.taxInclusive
        val items = order.items
        if (items.isEmpty()) {
            return OrderTotals(
                packagingPaise = order.packagingPaise.coerceAtLeast(0L),
                deliveryPaise = order.deliveryPaise.coerceAtLeast(0L),
                tipPaise = order.tipPaise.coerceAtLeast(0L),
                taxInclusive = taxInclusive
            )
        }

        val lineGrossList = items.map { item ->
            val unit = item.pricePaise.coerceAtLeast(0L)
            val q = item.qty.coerceAtLeast(0)
            val bps = when {
                item.gstRateBps > 0 -> item.gstRateBps
                item.gstPercent != null && item.gstPercent > 0 -> (item.gstPercent * 100).toInt()
                else -> (config.defaultGstPercent * 100).toInt()
            }
            Triple(item, unit * q, bps)
        }

        val subtotalPaise = lineGrossList.sumOf { it.second }

        var discountPaise = 0L
        var appliedCouponId: String? = null
        when (order.discount.type.uppercase()) {
            "COUPON" -> {
                val cpn = coupons.firstOrNull {
                    it.code.equals(order.discount.code, ignoreCase = true)
                }
                if (cpn != null) {
                    val ev = evaluateCoupon(cpn, order, customer, config)
                    if (ev.eligible) {
                        discountPaise = ev.discountPaise
                        appliedCouponId = cpn.id
                    }
                }
            }
            "PERCENT" -> {
                discountPaise = ((subtotalPaise * order.discount.value) / 100.0).roundToLong()
            }
            "FLAT" -> {
                discountPaise = min(subtotalPaise, toPaise(order.discount.value))
            }
        }
        discountPaise = discountPaise.coerceIn(0L, subtotalPaise)

        val remainingAfterPromo = max(0L, subtotalPaise - discountPaise)
        val rawLoyaltyPaise = toPaise(order.redeemPoints * config.loyaltyPointValue)
        val loyaltyDiscPaise = min(remainingAfterPromo, rawLoyaltyPaise).coerceAtLeast(0L)
        val netItemsTargetPaise = max(0L, subtotalPaise - (discountPaise + loyaltyDiscPaise))

        var distributedNetSum = 0L
        val discountedLines = lineGrossList.mapIndexed { idx, (item, gross, bps) ->
            val netLine = if (subtotalPaise <= 0L) 0L
            else if (idx == lineGrossList.lastIndex) max(0L, netItemsTargetPaise - distributedNetSum)
            else ((gross.toDouble() * netItemsTargetPaise) / subtotalPaise).roundToLong()
            distributedNetSum += netLine
            Triple(item, netLine, bps)
        }

        val slabMap = linkedMapOf<Int, MutableList<Pair<Long, Long>>>()
        var totalTaxPaise = 0L
        discountedLines.forEach { (_, netLine, bps) ->
            var taxable = netLine
            var lineTax = 0L
            if (bps > 0 && netLine > 0L) {
                if (taxInclusive) {
                    taxable = ((netLine * 10000.0) / (10000 + bps)).roundToLong()
                    lineTax = max(0L, netLine - taxable)
                } else {
                    lineTax = ((netLine * bps.toDouble()) / 10000.0).roundToLong()
                }
            }
            totalTaxPaise += lineTax
            slabMap.getOrPut(bps) { mutableListOf() }.add(taxable to lineTax)
        }

        val taxBreakdown = slabMap.entries.sortedBy { it.key }.map { (bps, pairs) ->
            val slabTaxable = pairs.sumOf { it.first }
            val slabTax = pairs.sumOf { it.second }
            val cgst = slabTax / 2L
            val pctStr = if (bps % 100 == 0) "${bps / 100}%" else "${bps / 100.0}%"
            TaxSlab(
                rateBps = bps,
                label = "$pctStr ${config.taxLabel}",
                taxablePaise = slabTaxable,
                taxPaise = slabTax,
                cgstPaise = cgst,
                sgstPaise = slabTax - cgst
            )
        }

        val cgstPaise = totalTaxPaise / 2L
        val sgstPaise = totalTaxPaise - cgstPaise
        val serviceChargePaise = if (config.serviceChargePercent > 0.0) {
            ((netItemsTargetPaise * config.serviceChargePercent) / 100.0).roundToLong()
        } else 0L

        val packagingPaise = order.packagingPaise.coerceAtLeast(0L)
        val deliveryPaise = order.deliveryPaise.coerceAtLeast(0L)
        val tipPaise = order.tipPaise.coerceAtLeast(0L)

        val grandTotalPaise = if (taxInclusive) {
            max(0L, netItemsTargetPaise + serviceChargePaise + packagingPaise + deliveryPaise + tipPaise)
        } else {
            max(0L, netItemsTargetPaise + serviceChargePaise + packagingPaise + deliveryPaise + totalTaxPaise + tipPaise)
        }

        return OrderTotals(
            subtotalPaise = subtotalPaise,
            discountPaise = discountPaise,
            loyaltyDiscPaise = loyaltyDiscPaise,
            serviceChargePaise = serviceChargePaise,
            packagingPaise = packagingPaise,
            deliveryPaise = deliveryPaise,
            totalTaxPaise = totalTaxPaise,
            cgstPaise = cgstPaise,
            sgstPaise = sgstPaise,
            tipPaise = tipPaise,
            grandTotalPaise = grandTotalPaise,
            taxInclusive = taxInclusive,
            taxBreakdown = taxBreakdown,
            appliedCouponId = appliedCouponId
        )
    }

    fun computeEqualSplit(totals: OrderTotals, splitCount: Int): List<OrderTotals> {
        val n = splitCount.coerceIn(2, 8)
        fun div(total: Long, idx: Int): Long = (total / n) + if (idx == 0) (total % n) else 0L
        return (0 until n).map { i ->
            val tax = div(totals.totalTaxPaise, i)
            val cgst = tax / 2L
            OrderTotals(
                subtotalPaise = div(totals.subtotalPaise, i),
                discountPaise = div(totals.discountPaise, i),
                loyaltyDiscPaise = div(totals.loyaltyDiscPaise, i),
                serviceChargePaise = div(totals.serviceChargePaise, i),
                packagingPaise = div(totals.packagingPaise, i),
                deliveryPaise = div(totals.deliveryPaise, i),
                totalTaxPaise = tax,
                cgstPaise = cgst,
                sgstPaise = tax - cgst,
                tipPaise = div(totals.tipPaise, i),
                grandTotalPaise = div(totals.grandTotalPaise, i),
                taxInclusive = totals.taxInclusive
            )
        }
    }
}

object OrderStateMachine {
    private val allowedTransitions = mapOf(
        OrderState.DRAFT to setOf(OrderState.DRAFT, OrderState.SENT_TO_KITCHEN, OrderState.BILLED, OrderState.CANCELLED, OrderState.VOID),
        OrderState.SENT_TO_KITCHEN to setOf(OrderState.SENT_TO_KITCHEN, OrderState.PARTIALLY_READY, OrderState.READY, OrderState.BILLED, OrderState.CANCELLED, OrderState.VOID),
        OrderState.PARTIALLY_READY to setOf(OrderState.SENT_TO_KITCHEN, OrderState.PARTIALLY_READY, OrderState.READY, OrderState.BILLED, OrderState.CANCELLED, OrderState.VOID),
        OrderState.READY to setOf(OrderState.SENT_TO_KITCHEN, OrderState.READY, OrderState.BILLED, OrderState.CANCELLED, OrderState.VOID),
        OrderState.BILLED to setOf(OrderState.DRAFT, OrderState.PARTIALLY_PAID, OrderState.PAID, OrderState.CANCELLED, OrderState.VOID),
        OrderState.PARTIALLY_PAID to setOf(OrderState.PARTIALLY_PAID, OrderState.PAID, OrderState.VOID),
        OrderState.PAID to setOf(OrderState.CLOSED, OrderState.VOID),
        OrderState.CLOSED to emptySet(),
        OrderState.CANCELLED to emptySet(),
        OrderState.VOID to emptySet()
    )

    fun canTransition(from: OrderState, to: OrderState): Boolean =
        allowedTransitions[from]?.contains(to) == true
}
