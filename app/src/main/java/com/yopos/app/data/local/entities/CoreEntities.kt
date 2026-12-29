package com.yopos.app.data.local.entities

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.yopos.app.domain.model.OutletAssignment

@Entity(tableName = "organizations")
data class OrganizationEntity(
    @PrimaryKey val id: String,
    val name: String,
    val logoUrl: String = "",
    val gstin: String = "",
    val currency: String = "₹",
    val currencyCode: String = "INR"
)

@Entity(tableName = "outlets", indices = [Index("orgId")])
data class OutletEntity(
    @PrimaryKey val outletId: String,
    val orgId: String,
    val name: String,
    val address: String = "",
    val phone: String = "",
    val gstin: String = "",
    val isActive: Boolean = true,
    val archived: Boolean = false,
    val assignedRole: String = "WAITER"
)

@Entity(tableName = "outlet_configs")
data class OutletConfigEntity(
    @PrimaryKey val outletId: String,
    val orgId: String,
    val configJson: String,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "users_staff", indices = [Index("orgId")])
data class UserStaffEntity(
    @PrimaryKey val uid: String,
    val orgId: String,
    val email: String,
    val name: String,
    val phone: String = "",
    val pin: String = "",
    val role: String = "WAITER",
    val isSuperAdmin: Boolean = false,
    val active: Boolean = true,
    val outlets: List<OutletAssignment> = emptyList(),
    val tutorialCompleted: Boolean = false
)

@Entity(tableName = "staff_favorites")
data class StaffFavoriteEntity(
    @PrimaryKey val compositeKey: String, // "${outletId}_${uid}"
    val outletId: String,
    val uid: String,
    val itemIds: List<String> = emptyList()
)

@Entity(
    tableName = "outbox",
    indices = [Index("status"), Index("createdAt")]
)
data class OutboxOpEntity(
    @PrimaryKey val opId: String,
    val orgId: String,
    val outletId: String,
    val type: String, // KOT, INVOICE_SETTLE_BUNDLE, PAYMENT, CREDIT_NOTE, WASTAGE, VOID_ORDER
    val payloadJson: String,
    val status: String = "PENDING", // PENDING, SYNCED, DEAD_LETTER
    val retries: Int = 0,
    val lastError: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)
