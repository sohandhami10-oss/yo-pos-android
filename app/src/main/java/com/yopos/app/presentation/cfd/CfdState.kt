package com.yopos.app.presentation.cfd

import com.yopos.app.data.repository.CfdDisplayState
import com.yopos.app.domain.model.CartItem

enum class CfdDensity(val key: String, val label: String) {
    COMFORT("COMFORT", "Comfort"),
    MEDIUM("MEDIUM", "Medium"),
    COMPACT("COMPACT", "Compact");

    companion object {
        fun fromKey(key: String?): CfdDensity =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: MEDIUM
    }
}

data class CfdPayload(
    val state: String = "IDLE", // IDLE, ACTIVE/CART, PAYMENT, PAID
    val outletId: String = "",
    val orgId: String = "",
    val restaurantName: String = "",
    val logoUrl: String = "",
    val items: List<CartItem> = emptyList(),
    val subtotalPaise: Long = 0L,
    val discountPaise: Long = 0L,
    val taxPaise: Long = 0L,
    val chargesPaise: Long = 0L,
    val grandTotalPaise: Long = 0L,
    val orderType: String = "DINE_IN",
    val tableNo: String = "",
    val guestName: String = "",
    val orderRef: String = "",
    val upiQrData: String = "",
    val upiPa: String = "",
    val upiMerchantName: String = "",
    val loyaltyPointsEarned: Int = 0,
    val currencySymbol: String = "₹",
    val timestampMs: Long = System.currentTimeMillis(),
    val density: CfdDensity = CfdDensity.MEDIUM
) {
    fun toDisplayState(): CfdDisplayState = CfdDisplayState(
        mode = when (state.uppercase()) {
            "ACTIVE" -> "CART"
            else -> state.uppercase()
        },
        table = tableNo,
        channel = orderType,
        orderRef = orderRef,
        items = items,
        subtotalPaise = subtotalPaise,
        discountPaise = discountPaise,
        taxPaise = taxPaise,
        grandTotalPaise = grandTotalPaise,
        upiUri = upiQrData,
        upiPa = upiPa,
        upiMerchantName = upiMerchantName,
        earnedPoints = loyaltyPointsEarned,
        customerName = guestName,
        updatedAtMs = timestampMs
    )
}
