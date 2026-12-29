package com.yopos.app.data.local.entities

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "waitlist", indices = [Index("outletId"), Index("status")])
data class WaitlistEntity(
    @PrimaryKey val id: String,
    val outletId: String,
    val tokenNumber: Int = 0,
    val tokenLabel: String = "",
    val guestName: String = "",
    val phone: String = "",
    val partySize: Int = 2,
    val status: String = "WAITING",
    val tableAssigned: String? = null,
    val createdAtMs: Long = 0L
)

@Entity(tableName = "reservations", indices = [Index("outletId"), Index("date")])
data class ReservationEntity(
    @PrimaryKey val id: String,
    val outletId: String,
    val guestName: String = "",
    val phone: String = "",
    val partySize: Int = 2,
    val date: String = "",
    val time: String = "",
    val status: String = "CONFIRMED",
    val tableAssigned: String? = null,
    val notes: String = "",
    val createdAtMs: Long = 0L
)

@Entity(tableName = "ingredients", indices = [Index("outletId")])
data class IngredientEntity(
    @PrimaryKey val id: String,
    val outletId: String,
    val name: String,
    val unit: String = "kg",
    val stockQty: Double = 0.0,
    val lowStockThreshold: Double = 5.0,
    val costPerUnitPaise: Long = 0L
)

@Entity(tableName = "purchase_logs", indices = [Index("outletId")])
data class PurchaseLogEntity(
    @PrimaryKey val id: String,
    val outletId: String,
    val ingredientId: String,
    val ingredientName: String,
    val unit: String,
    val qty: Double,
    val costPaise: Long,
    val note: String = "",
    val timestampMs: Long = 0L
)

@Entity(tableName = "wastage_logs", indices = [Index("outletId")])
data class WastageLogEntity(
    @PrimaryKey val id: String,
    val outletId: String,
    val ingredientId: String,
    val ingredientName: String,
    val unit: String,
    val qty: Double,
    val costPaise: Long,
    val note: String = "",
    val user: String = "",
    val timestampMs: Long = 0L
)

@Entity(tableName = "shifts", indices = [Index("outletId"), Index("status")])
data class ShiftEntity(
    @PrimaryKey val id: String,
    val outletId: String,
    val openedBy: String,
    val openedAtMs: Long,
    val closedBy: String? = null,
    val closedAtMs: Long? = null,
    val openingCashPaise: Long = 0L,
    val closingCashPaise: Long? = null,
    val status: String = "OPEN"
)

@Entity(tableName = "attendance", indices = [Index("outletId"), Index("date")])
data class AttendanceEntity(
    @PrimaryKey val id: String,
    val outletId: String,
    val staffUid: String,
    val staffName: String,
    val date: String,
    val status: String = "PRESENT",
    val checkInMs: Long? = null,
    val checkOutMs: Long? = null,
    val updatedAtMs: Long = 0L
)

@Entity(tableName = "roster", indices = [Index("outletId"), Index("date")])
data class RosterEntity(
    @PrimaryKey val id: String,
    val outletId: String,
    val staffUid: String,
    val staffName: String,
    val date: String,
    val shiftTemplateId: String,
    val shiftLabel: String
)

@Entity(tableName = "shift_templates", indices = [Index("outletId")])
data class ShiftTemplateEntity(
    @PrimaryKey val id: String,
    val outletId: String,
    val name: String,
    val startTime: String,
    val endTime: String
)

@Entity(tableName = "leave_requests", indices = [Index("outletId"), Index("status")])
data class LeaveRequestEntity(
    @PrimaryKey val id: String,
    val outletId: String,
    val staffUid: String,
    val staffName: String,
    val fromDate: String,
    val toDate: String,
    val reason: String,
    val status: String = "PENDING",
    val createdAtMs: Long = 0L
)

@Entity(tableName = "feedback", indices = [Index("outletId")])
data class FeedbackEntity(
    @PrimaryKey val id: String,
    val outletId: String,
    val invoiceId: String = "",
    val guestName: String = "",
    val rating: Int = 5,
    val comment: String = "",
    val createdAtMs: Long = 0L
)

@Entity(tableName = "audit_logs", indices = [Index("orgId"), Index("timestampMs")])
data class AuditLogEntity(
    @PrimaryKey val id: String,
    val orgId: String,
    val outletId: String? = null,
    val action: String,
    val recordId: String = "",
    val details: String = "",
    val user: String = "",
    val role: String = "",
    val timestampMs: Long = 0L
)

@Entity(tableName = "daily_summaries")
data class DailySummaryEntity(
    @PrimaryKey val compositeKey: String, // "${outletId}_${dateKey}"
    val dateKey: String,
    val outletId: String,
    val grossPaise: Long = 0L,
    val netPaise: Long = 0L,
    val taxPaise: Long = 0L,
    val discountPaise: Long = 0L,
    val refundsPaise: Long = 0L,
    val paidTickets: Int = 0
)
