package com.yopos.app.data.local.entities

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.yopos.app.domain.model.CartItem
import com.yopos.app.domain.model.MenuModifier
import com.yopos.app.domain.model.MenuVariant
import com.yopos.app.domain.model.PaymentEntry

@Entity(tableName = "menu_items", indices = [Index("outletId"), Index("category")])
data class MenuItemEntity(
    @PrimaryKey val id: String,
    val outletId: String,
    val name: String,
    val category: String = "General",
    val pricePaise: Long = 0L,
    val imageUrl: String = "",
    val description: String = "",
    val dietaryTag: String = "VEG",
    val isAvailable: Boolean = true,
    val outOfStock: Boolean = false,
    val trackStock: Boolean = false,
    val stockQty: Double = 0.0,
    val gstPercent: Double? = null,
    val variants: List<MenuVariant> = emptyList(),
    val modifiers: List<MenuModifier> = emptyList(),
    val archived: Boolean = false
)

@Entity(tableName = "digital_menus", indices = [Index("outletId")])
data class DigitalMenuEntity(
    @PrimaryKey val id: String,
    val outletId: String,
    val title: String = "",
    val categoriesJson: String = "[]",
    val updatedAtMs: Long = 0L
)

@Entity(tableName = "tables", indices = [Index("outletId")])
data class TableEntity(
    @PrimaryKey val id: String,
    val outletId: String,
    val name: String,
    val section: String = "Main",
    val capacity: Int = 4,
    val status: String = "FREE",
    val billPrinted: Boolean = false,
    val occupiedSinceMs: Long? = null
)

@Entity(tableName = "orders", indices = [Index("outletId")])
data class OrderEntity(
    @PrimaryKey val id: String, // typically "${outletId}_${tableName}" or tableName
    val outletId: String,
    val table: String? = null,
    val status: String = "DRAFT",
    val channel: String = "DINE_IN",
    val deliveryAddress: String = "",
    val deliveryPhone: String = "",
    val deliveryPartner: String = "DIRECT",
    val items: List<CartItem> = emptyList(),
    val discountType: String = "NONE",
    val discountValue: Double = 0.0,
    val discountCode: String = "",
    val manualCouponOverride: Boolean = false,
    val redeemPoints: Int = 0,
    val packagingPaise: Long = 0L,
    val deliveryPaise: Long = 0L,
    val tipPaise: Long = 0L,
    val customerId: String? = null,
    val customerName: String? = null,
    val customerPhone: String? = null,
    val updatedAtMs: Long = 0L
)

@Entity(tableName = "kot_tickets", indices = [Index("outletId"), Index("status")])
data class KotTicketEntity(
    @PrimaryKey val id: String,
    val outletId: String,
    val orderId: String? = null,
    val table: String = "",
    val channel: String = "DINE_IN",
    val items: List<CartItem> = emptyList(),
    val status: String = "NEW",
    val orderState: String = "SENT_TO_KITCHEN",
    val tokenNumber: Int? = null,
    val createdBy: String = "",
    val timestampMs: Long = 0L,
    val updatedAtMs: Long = 0L
)

@Entity(tableName = "invoices", indices = [Index("outletId"), Index("status"), Index("timestampMs")])
data class InvoiceEntity(
    @PrimaryKey val id: String,
    val outletId: String,
    val invoiceNumber: String = "",
    val orderId: String? = null,
    val table: String? = null,
    val channel: String = "DINE_IN",
    val items: List<CartItem> = emptyList(),
    val subtotalPaise: Long = 0L,
    val discountPaise: Long = 0L,
    val taxPaise: Long = 0L,
    val serviceChargePaise: Long = 0L,
    val packagingPaise: Long = 0L,
    val deliveryPaise: Long = 0L,
    val tipPaise: Long = 0L,
    val grandTotalPaise: Long = 0L,
    val paidAmountPaise: Long = 0L,
    val remainingPaise: Long = 0L,
    val status: String = "UNPAID",
    val paymentMethod: String = "",
    val payments: List<PaymentEntry> = emptyList(),
    val customerId: String? = null,
    val customerName: String? = null,
    val customerPhone: String? = null,
    val createdBy: String = "",
    val timestampMs: Long = 0L
)

@Entity(tableName = "credit_notes", indices = [Index("outletId")])
data class CreditNoteEntity(
    @PrimaryKey val id: String,
    val outletId: String,
    val originalInvoiceId: String,
    val originalInvoiceNumber: String,
    val refundAmountPaise: Long,
    val reason: String,
    val issuedBy: String,
    val timestampMs: Long = 0L
)

@Entity(tableName = "customers", indices = [Index("outletId"), Index("phone")])
data class CustomerEntity(
    @PrimaryKey val id: String,
    val outletId: String,
    val name: String,
    val phone: String = "",
    val email: String = "",
    val dob: String = "",
    val visits: Int = 0,
    val totalSpentPaise: Long = 0L,
    val loyaltyPoints: Int = 0,
    val lastVisitMs: Long = 0L
)

@Entity(tableName = "coupons", indices = [Index("outletId"), Index("code")])
data class CouponEntity(
    @PrimaryKey val id: String,
    val outletId: String,
    val code: String,
    val title: String = "",
    val type: String = "PERCENT",
    val value: Double = 0.0,
    val maxDiscountPaise: Long = 0L,
    val minOrder: Double = 0.0,
    val active: Boolean = true,
    val startDate: String = "",
    val endDate: String = "",
    val usageLimit: Int = 0,
    val usedCount: Int = 0,
    val firstOrderOnly: Boolean = false,
    val birthdayOnly: Boolean = false
)

@Entity(tableName = "self_orders", indices = [Index("outletId")])
data class SelfOrderEntity(
    @PrimaryKey val id: String,
    val outletId: String,
    val table: String = "",
    val guestName: String = "",
    val guestPhone: String = "",
    val itemsJson: String = "[]",
    val status: String = "PENDING_POS",
    val createdAtMs: Long = 0L
)
