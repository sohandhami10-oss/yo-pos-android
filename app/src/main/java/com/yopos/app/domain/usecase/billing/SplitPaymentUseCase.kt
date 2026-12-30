package com.yopos.app.domain.usecase.billing

import com.yopos.app.data.model.SplitShare
import com.yopos.app.domain.model.CartItem
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SplitPaymentUseCase @Inject constructor() {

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
}
