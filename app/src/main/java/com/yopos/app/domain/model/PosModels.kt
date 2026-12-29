package com.yopos.app.domain.model

data class MenuVariant(
    val name: String = "",
    val pricePaise: Long = 0L
)

data class MenuModifier(
    val name: String = "",
    val pricePaise: Long = 0L
)

data class MenuItem(
    val id: String = "",
    val outletId: String = "",
    val name: String = "",
    val category: String = "General",
    val pricePaise: Long = 0L,
    val imageUrl: String = "",
    val description: String = "",
    val dietaryTag: String = "VEG", // VEG, NON_VEG, EGG, VEGAN
    val isAvailable: Boolean = true,
    val outOfStock: Boolean = false,
    val trackStock: Boolean = false,
    val stockQty: Double = 0.0,
    val lowStockAt: Double? = null,
    val gstPercent: Double? = null,
    val gstRateBps: Int = 0,
    val variants: List<MenuVariant> = emptyList(),
    val modifiers: List<MenuModifier> = emptyList(),
    val archived: Boolean = false
)

data class CartItem(
    val lineKey: String = "",
    val itemId: String = "",
    val name: String = "",
    val category: String = "",
    val variantName: String = "",
    val modifiers: List<MenuModifier> = emptyList(),
    val pricePaise: Long = 0L,
    val qty: Int = 1,
    val kotSentQty: Int = 0,
    val notes: String = "",
    val gstPercent: Double? = null,
    val gstRateBps: Int = 0,
    val isNew: Boolean = true,
    val kotStatus: String = "DRAFT"
)

data class OrderDiscount(
    val type: String = "NONE", // NONE, PERCENT, FLAT, COUPON
    val value: Double = 0.0,
    val code: String = ""
)

data class DeliveryMeta(
    val address: String = "",
    val phone: String = "",
    val partner: String = "DIRECT"
)

data class Order(
    val id: String = "",
    val outletId: String = "",
    val table: String? = null,
    val status: OrderState = OrderState.DRAFT,
    val channel: OrderChannel = OrderChannel.DINE_IN,
    val deliveryMeta: DeliveryMeta = DeliveryMeta(),
    val items: List<CartItem> = emptyList(),
    val discount: OrderDiscount = OrderDiscount(),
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

data class TableInfo(
    val id: String = "",
    val outletId: String = "",
    val name: String = "",
    val section: String = "Main",
    val capacity: Int = 4,
    val status: TableStatus = TableStatus.FREE,
    val billPrinted: Boolean = false,
    val occupiedSinceMs: Long? = null
)

data class KotTicket(
    val id: String = "",
    val outletId: String = "",
    val orderId: String? = null,
    val table: String = "",
    val channel: OrderChannel = OrderChannel.DINE_IN,
    val items: List<CartItem> = emptyList(),
    val status: KotStatus = KotStatus.NEW,
    val orderState: OrderState = OrderState.SENT_TO_KITCHEN,
    val tokenNumber: Int? = null,
    val createdBy: String = "",
    val timestampMs: Long = 0L,
    val updatedAtMs: Long = 0L
)

data class PaymentEntry(
    val id: String = "",
    val method: String = "CASH", // CASH, UPI, CARD, OTHER
    val amountPaise: Long = 0L,
    val reference: String = "",
    val paidBy: String = "",
    val shiftId: String? = null,
    val timestampMs: Long = 0L
)

data class Invoice(
    val id: String = "",
    val outletId: String = "",
    val invoiceNumber: String = "",
    val orderId: String? = null,
    val table: String? = null,
    val channel: OrderChannel = OrderChannel.DINE_IN,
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
    val status: BillStatus = BillStatus.UNPAID,
    val paymentMethod: String = "",
    val payments: List<PaymentEntry> = emptyList(),
    val customerId: String? = null,
    val customerName: String? = null,
    val customerPhone: String? = null,
    val createdBy: String = "",
    val timestampMs: Long = 0L
)

data class CreditNote(
    val id: String = "",
    val outletId: String = "",
    val originalInvoiceId: String = "",
    val originalInvoiceNumber: String = "",
    val refundAmountPaise: Long = 0L,
    val reason: String = "",
    val issuedBy: String = "",
    val timestampMs: Long = 0L
)

data class Customer(
    val id: String = "",
    val outletId: String = "",
    val name: String = "",
    val phone: String = "",
    val email: String = "",
    val dob: String = "",
    val visits: Int = 0,
    val totalSpentPaise: Long = 0L,
    val loyaltyPoints: Int = 0,
    val lastVisitMs: Long = 0L
)

data class Coupon(
    val id: String = "",
    val outletId: String = "",
    val code: String = "",
    val title: String = "",
    val type: String = "PERCENT", // PERCENT, FLAT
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

data class WaitlistEntry(
    val id: String = "",
    val outletId: String = "",
    val tokenNumber: Int = 0,
    val tokenLabel: String = "",
    val guestName: String = "",
    val phone: String = "",
    val partySize: Int = 2,
    val status: String = "WAITING", // WAITING, NOTIFIED, SEATED, CANCELLED
    val tableAssigned: String? = null,
    val createdAtMs: Long = 0L
)

data class Reservation(
    val id: String = "",
    val outletId: String = "",
    val guestName: String = "",
    val phone: String = "",
    val partySize: Int = 2,
    val date: String = "",
    val time: String = "",
    val status: String = "CONFIRMED", // CONFIRMED, SEATED, CANCELLED
    val tableAssigned: String? = null,
    val notes: String = "",
    val createdAtMs: Long = 0L
)

data class Ingredient(
    val id: String = "",
    val outletId: String = "",
    val name: String = "",
    val unit: String = "kg",
    val stockQty: Double = 0.0,
    val lowStockThreshold: Double = 5.0,
    val costPerUnitPaise: Long = 0L
)

data class PurchaseLog(
    val id: String = "",
    val outletId: String = "",
    val ingredientId: String = "",
    val ingredientName: String = "",
    val unit: String = "",
    val qty: Double = 0.0,
    val costPaise: Long = 0L,
    val note: String = "",
    val timestampMs: Long = 0L
)

data class WastageLog(
    val id: String = "",
    val outletId: String = "",
    val ingredientId: String = "",
    val ingredientName: String = "",
    val unit: String = "",
    val qty: Double = 0.0,
    val costPaise: Long = 0L,
    val note: String = "",
    val user: String = "",
    val timestampMs: Long = 0L
)

data class Shift(
    val id: String = "",
    val outletId: String = "",
    val openedBy: String = "",
    val openedAtMs: Long = 0L,
    val closedBy: String? = null,
    val closedAtMs: Long? = null,
    val openingCashPaise: Long = 0L,
    val closingCashPaise: Long? = null,
    val status: String = "OPEN" // OPEN, CLOSED
)

data class AttendanceRecord(
    val id: String = "",
    val outletId: String = "",
    val staffUid: String = "",
    val staffName: String = "",
    val date: String = "",
    val status: String = "PRESENT", // PRESENT, LATE, LEAVE, ABSENT
    val checkInMs: Long? = null,
    val checkOutMs: Long? = null,
    val updatedAtMs: Long = 0L
)

data class RosterRecord(
    val id: String = "",
    val outletId: String = "",
    val staffUid: String = "",
    val staffName: String = "",
    val date: String = "",
    val shiftTemplateId: String = "",
    val shiftLabel: String = ""
)

data class ShiftTemplate(
    val id: String = "",
    val outletId: String = "",
    val name: String = "",
    val startTime: String = "09:00",
    val endTime: String = "17:00"
)

data class LeaveRequest(
    val id: String = "",
    val outletId: String = "",
    val staffUid: String = "",
    val staffName: String = "",
    val fromDate: String = "",
    val toDate: String = "",
    val reason: String = "",
    val status: String = "PENDING", // PENDING, APPROVED, REJECTED
    val createdAtMs: Long = 0L
)

data class FeedbackEntry(
    val id: String = "",
    val outletId: String = "",
    val invoiceId: String = "",
    val guestName: String = "",
    val rating: Int = 5,
    val comment: String = "",
    val createdAtMs: Long = 0L
)

data class AuditLogEntry(
    val id: String = "",
    val orgId: String = "",
    val outletId: String? = null,
    val action: String = "",
    val recordId: String = "",
    val details: String = "",
    val user: String = "",
    val role: String = "",
    val timestampMs: Long = 0L
)

data class DailySummary(
    val dateKey: String = "",
    val outletId: String = "",
    val grossPaise: Long = 0L,
    val netPaise: Long = 0L,
    val taxPaise: Long = 0L,
    val discountPaise: Long = 0L,
    val refundsPaise: Long = 0L,
    val paidTickets: Int = 0
)

data class DigitalMenu(
    val id: String = "",
    val outletId: String = "",
    val title: String = "",
    val categoriesJson: String = "[]",
    val updatedAtMs: Long = 0L
)

data class SelfOrder(
    val id: String = "",
    val outletId: String = "",
    val table: String = "",
    val guestName: String = "",
    val guestPhone: String = "",
    val itemsJson: String = "[]",
    val status: String = "PENDING_POS",
    val createdAtMs: Long = 0L
)

data class OutboxOp(
    val opId: String,
    val orgId: String,
    val outletId: String,
    val type: OutboxOpType,
    val payloadJson: String,
    val status: OutboxStatus = OutboxStatus.PENDING,
    val retries: Int = 0,
    val lastError: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)
