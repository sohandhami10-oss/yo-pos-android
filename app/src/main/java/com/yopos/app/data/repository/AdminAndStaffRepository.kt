package com.yopos.app.data.repository

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.yopos.app.data.remote.FirebasePaths
import com.yopos.app.domain.model.*
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

interface AdminAndStaffRepository {
    // Shifts & Attendance
    fun observeShifts(orgId: String, outletId: String): Flow<List<Shift>>
    fun observeLeaveRequests(orgId: String, outletId: String): Flow<List<LeaveRequest>>
    fun observeShiftTemplates(orgId: String, outletId: String): Flow<List<ShiftTemplate>>
    suspend fun openShift(orgId: String, outletId: String, openedBy: String, openingCashPaise: Long): Result<Unit>
    suspend fun closeShift(orgId: String, outletId: String, shiftId: String, closedBy: String, closingCashPaise: Long): Result<Unit>
    suspend fun markAttendance(orgId: String, outletId: String, staff: UserStaff, status: String): Result<Unit>
    suspend fun reviewLeaveRequest(orgId: String, outletId: String, id: String, status: String): Result<Unit>
    suspend fun submitLeaveRequest(orgId: String, outletId: String, staff: OperatorContext, fromDate: String, toDate: String, reason: String): Result<Unit>

    // Settings & Menu / Tables / Coupons Management
    suspend fun saveOutletConfig(orgId: String, outletId: String, updates: Map<String, Any?>): Result<Unit>
    suspend fun saveMenuItem(orgId: String, outletId: String, item: MenuItem): Result<Unit>
    suspend fun deleteMenuItem(orgId: String, outletId: String, itemId: String): Result<Unit>
    suspend fun toggleMenuItemAvailability(orgId: String, outletId: String, itemId: String, available: Boolean): Result<Unit>
    suspend fun saveTable(orgId: String, outletId: String, table: TableInfo): Result<Unit>
    suspend fun deleteTable(orgId: String, outletId: String, tableId: String): Result<Unit>
    suspend fun saveCoupon(orgId: String, outletId: String, coupon: Coupon): Result<Unit>
    suspend fun deleteCoupon(orgId: String, outletId: String, couponId: String): Result<Unit>

    // Super Admin
    fun observeAllOrgOutlets(orgId: String): Flow<List<Outlet>>
    fun observeAllOrgUsers(orgId: String): Flow<List<UserStaff>>
    fun observeAuditLogs(orgId: String, outletId: String?): Flow<List<AuditLogEntry>>
    suspend fun createOutlet(orgId: String, name: String, address: String, phone: String): Result<Unit>
    suspend fun toggleOutletActive(orgId: String, outletId: String, active: Boolean): Result<Unit>
    suspend fun updateStaffMeta(orgId: String, uid: String, updates: Map<String, Any?>): Result<Unit>
    suspend fun copyMenuBetweenOutlets(orgId: String, sourceOutletId: String, targetOutletId: String): Result<Int>
    suspend fun saveOrgSettings(orgId: String, name: String, gstin: String, currency: String): Result<Unit>
}

@Singleton
class AdminAndStaffRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore
) : AdminAndStaffRepository {

    private fun outletCol(orgId: String, outletId: String, name: String) =
        firestore.collection(FirebasePaths.outletCollection(orgId, outletId, name))

    private fun orgCol(orgId: String, name: String) =
        firestore.collection(FirebasePaths.orgCollection(orgId, name))

    override fun observeShifts(orgId: String, outletId: String): Flow<List<Shift>> = callbackFlow {
        val reg = outletCol(orgId, outletId, FirebasePaths.COL_SHIFTS)
            .orderBy("openedAt", Query.Direction.DESCENDING)
            .limit(40)
            .addSnapshotListener { snap, _ ->
                snap ?: return@addSnapshotListener
                val list = snap.documents.map { d ->
                    Shift(
                        id = d.id,
                        outletId = outletId,
                        openedBy = d.getString("openedBy") ?: "",
                        openedAtMs = d.getTimestamp("openedAt")?.toDate()?.time ?: 0L,
                        closedBy = d.getString("closedBy"),
                        closedAtMs = d.getTimestamp("closedAt")?.toDate()?.time,
                        openingCashPaise = d.getLong("openingCashPaise") ?: 0L,
                        closingCashPaise = d.getLong("closingCashPaise") ?: d.getLong("actualCashPaise"),
                        status = d.getString("status") ?: "OPEN"
                    )
                }
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    override fun observeLeaveRequests(orgId: String, outletId: String): Flow<List<LeaveRequest>> = callbackFlow {
        val reg = outletCol(orgId, outletId, FirebasePaths.COL_LEAVE_REQUESTS)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(100)
            .addSnapshotListener { snap, _ ->
                snap ?: return@addSnapshotListener
                val list = snap.documents.map { d ->
                    LeaveRequest(
                        id = d.id,
                        outletId = outletId,
                        staffUid = d.getString("uid") ?: d.getString("staffUid") ?: "",
                        staffName = d.getString("name") ?: d.getString("staffName") ?: "Staff",
                        fromDate = d.getString("fromDate") ?: "",
                        toDate = d.getString("toDate") ?: "",
                        reason = d.getString("reason") ?: "",
                        status = d.getString("status") ?: "PENDING",
                        createdAtMs = d.getTimestamp("createdAt")?.toDate()?.time ?: 0L
                    )
                }
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    override fun observeShiftTemplates(orgId: String, outletId: String): Flow<List<ShiftTemplate>> = callbackFlow {
        val reg = outletCol(orgId, outletId, FirebasePaths.COL_SHIFT_TEMPLATES)
            .addSnapshotListener { snap, _ ->
                snap ?: return@addSnapshotListener
                val list = snap.documents.map { d ->
                    ShiftTemplate(
                        id = d.id,
                        outletId = outletId,
                        name = d.getString("name") ?: "Shift",
                        startTime = d.getString("startTime") ?: "09:00",
                        endTime = d.getString("endTime") ?: "17:00"
                    )
                }
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    override suspend fun openShift(
        orgId: String,
        outletId: String,
        openedBy: String,
        openingCashPaise: Long
    ): Result<Unit> = runCatching {
        outletCol(orgId, outletId, FirebasePaths.COL_SHIFTS)
            .add(
                mapOf(
                    "openedBy" to openedBy,
                    "openedAt" to FieldValue.serverTimestamp(),
                    "openingCashPaise" to openingCashPaise,
                    "status" to "OPEN"
                )
            )
            .await()
        Unit
    }

    override suspend fun closeShift(
        orgId: String,
        outletId: String,
        shiftId: String,
        closedBy: String,
        closingCashPaise: Long
    ): Result<Unit> = runCatching {
        outletCol(orgId, outletId, FirebasePaths.COL_SHIFTS)
            .document(shiftId)
            .update(
                mapOf(
                    "closedBy" to closedBy,
                    "closedAt" to FieldValue.serverTimestamp(),
                    "closingCashPaise" to closingCashPaise,
                    "actualCashPaise" to closingCashPaise,
                    "status" to "CLOSED"
                )
            )
            .await()
        Unit
    }

    override suspend fun markAttendance(
        orgId: String,
        outletId: String,
        staff: UserStaff,
        status: String
    ): Result<Unit> = runCatching {
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val docId = "${today}_${staff.uid}"
        val nowMs = System.currentTimeMillis()
        outletCol(orgId, outletId, FirebasePaths.COL_ATTENDANCE)
            .document(docId)
            .set(
                mapOf(
                    "uid" to staff.uid,
                    "name" to staff.name.ifBlank { staff.email },
                    "role" to staff.role.key,
                    "staffUid" to staff.uid,
                    "staffName" to staff.name.ifBlank { staff.email },
                    "date" to today,
                    "clockInMs" to nowMs,
                    "clockOutMs" to 0L,
                    "status" to status,
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                SetOptions.merge()
            )
            .await()
        Unit
    }

    override suspend fun reviewLeaveRequest(
        orgId: String,
        outletId: String,
        id: String,
        status: String
    ): Result<Unit> = runCatching {
        outletCol(orgId, outletId, FirebasePaths.COL_LEAVE_REQUESTS)
            .document(id)
            .update("status", status)
            .await()
        Unit
    }

    override suspend fun submitLeaveRequest(
        orgId: String,
        outletId: String,
        staff: OperatorContext,
        fromDate: String,
        toDate: String,
        reason: String
    ): Result<Unit> = runCatching {
        outletCol(orgId, outletId, FirebasePaths.COL_LEAVE_REQUESTS)
            .add(
                mapOf(
                    "uid" to staff.uid,
                    "name" to staff.displayName,
                    "staffUid" to staff.uid,
                    "staffName" to staff.displayName,
                    "leaveType" to "CASUAL",
                    "fromDate" to fromDate,
                    "toDate" to toDate,
                    "reason" to reason,
                    "status" to "PENDING",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            .await()
        Unit
    }

    override suspend fun saveOutletConfig(
        orgId: String,
        outletId: String,
        updates: Map<String, Any?>
    ): Result<Unit> = runCatching {
        outletCol(orgId, outletId, FirebasePaths.COL_SETTINGS)
            .document(FirebasePaths.DOC_CONFIG)
            .set(updates, SetOptions.merge())
            .await()
        Unit
    }

    override suspend fun saveMenuItem(
        orgId: String,
        outletId: String,
        item: MenuItem
    ): Result<Unit> = runCatching {
        val col = outletCol(orgId, outletId, FirebasePaths.COL_MENU_ITEMS)
        val docRef = if (item.id.isNotBlank()) col.document(item.id) else col.document()
        docRef.set(
            mapOf(
                "name" to item.name.trim(),
                "category" to item.category.ifBlank { "General" },
                "pricePaise" to item.pricePaise,
                "imageUrl" to item.imageUrl,
                "description" to item.description,
                "gstPercent" to item.gstPercent,
                "vegType" to item.dietaryTag,
                "dietaryTag" to item.dietaryTag,
                "isAvailable" to item.isAvailable,
                "outOfStock" to item.outOfStock,
                "trackStock" to item.trackStock,
                "stockQty" to item.stockQty,
                "archived" to false
            ),
            SetOptions.merge()
        ).await()
        Unit
    }

    override suspend fun toggleMenuItemAvailability(
        orgId: String,
        outletId: String,
        itemId: String,
        available: Boolean
    ): Result<Unit> = runCatching {
        outletCol(orgId, outletId, FirebasePaths.COL_MENU_ITEMS)
            .document(itemId)
            .update(mapOf("isAvailable" to available, "outOfStock" to !available))
            .await()
        Unit
    }

    override suspend fun deleteMenuItem(
        orgId: String,
        outletId: String,
        itemId: String
    ): Result<Unit> = runCatching {
        outletCol(orgId, outletId, FirebasePaths.COL_MENU_ITEMS)
            .document(itemId)
            .update("archived", true)
            .await()
        Unit
    }

    override suspend fun saveTable(
        orgId: String,
        outletId: String,
        table: TableInfo
    ): Result<Unit> = runCatching {
        val col = outletCol(orgId, outletId, FirebasePaths.COL_TABLES)
        val docRef = if (table.id.isNotBlank()) col.document(table.id) else col.document()
        val floorName = table.section.ifBlank { "Main Hall" }
        docRef.set(
            mapOf(
                "name" to table.name.trim(),
                "floor" to floorName,
                "zone" to floorName,
                "section" to floorName,
                "capacity" to table.capacity.coerceAtLeast(1),
                "status" to table.status.name
            ),
            SetOptions.merge()
        ).await()
        Unit
    }

    override suspend fun deleteTable(
        orgId: String,
        outletId: String,
        tableId: String
    ): Result<Unit> = runCatching {
        outletCol(orgId, outletId, FirebasePaths.COL_TABLES)
            .document(tableId)
            .delete()
            .await()
        Unit
    }

    override suspend fun saveCoupon(
        orgId: String,
        outletId: String,
        coupon: Coupon
    ): Result<Unit> = runCatching {
        val col = outletCol(orgId, outletId, FirebasePaths.COL_COUPONS)
        val docRef = if (coupon.id.isNotBlank()) col.document(coupon.id) else col.document()
        docRef.set(
            mapOf(
                "code" to coupon.code.trim().uppercase(),
                "title" to coupon.title.trim(),
                "description" to coupon.title.trim(),
                "type" to coupon.type,
                "value" to coupon.value,
                "maxDiscountPaise" to coupon.maxDiscountPaise,
                "maxDiscount" to (coupon.maxDiscountPaise / 100.0),
                "minOrder" to coupon.minOrder,
                "active" to coupon.active,
                "startDate" to coupon.startDate,
                "endDate" to coupon.endDate,
                "usageLimit" to coupon.usageLimit,
                "firstOrderOnly" to coupon.firstOrderOnly,
                "birthdayOnly" to coupon.birthdayOnly
            ),
            SetOptions.merge()
        ).await()
        Unit
    }

    override suspend fun deleteCoupon(
        orgId: String,
        outletId: String,
        couponId: String
    ): Result<Unit> = runCatching {
        outletCol(orgId, outletId, FirebasePaths.COL_COUPONS)
            .document(couponId)
            .delete()
            .await()
        Unit
    }

    override fun observeAllOrgOutlets(orgId: String): Flow<List<Outlet>> = callbackFlow {
        val reg = orgCol(orgId, FirebasePaths.COL_OUTLETS).addSnapshotListener { snap, _ ->
            snap ?: return@addSnapshotListener
            val list = snap.documents.mapNotNull { d ->
                if (d.getBoolean("archived") == true) return@mapNotNull null
                Outlet(
                    outletId = d.id,
                    orgId = orgId,
                    name = d.getString("name") ?: d.id,
                    address = d.getString("address") ?: "",
                    phone = d.getString("phone") ?: "",
                    gstin = d.getString("gstin") ?: "",
                    isActive = d.getBoolean("isActive") ?: true,
                    assignedRole = UserRole.SUPER_ADMIN
                )
            }.sortedBy { it.name.lowercase() }
            trySend(list)
        }
        awaitClose { reg.remove() }
    }

    override fun observeAllOrgUsers(orgId: String): Flow<List<UserStaff>> = callbackFlow {
        val reg = orgCol(orgId, FirebasePaths.COL_USERS).addSnapshotListener { snap, _ ->
            snap ?: return@addSnapshotListener
            val list = snap.documents.map { d ->
                val rawRole = d.getString("role") ?: "WAITER"
                UserStaff(
                    uid = d.id,
                    orgId = orgId,
                    email = d.getString("email") ?: "",
                    name = d.getString("name") ?: (d.getString("email")?.substringBefore("@") ?: "Staff"),
                    phone = d.getString("phone") ?: "",
                    pin = d.getString("pin") ?: "",
                    role = UserRole.fromKey(rawRole),
                    isSuperAdmin = rawRole == "SUPER_ADMIN" || d.getBoolean("isSuperAdmin") == true,
                    active = d.getBoolean("active") ?: true
                )
            }
            trySend(list)
        }
        awaitClose { reg.remove() }
    }

    override fun observeAuditLogs(orgId: String, outletId: String?): Flow<List<AuditLogEntry>> = callbackFlow {
        val ref = if (!outletId.isNullOrBlank()) {
            outletCol(orgId, outletId, FirebasePaths.COL_AUDIT_LOGS)
        } else {
            orgCol(orgId, FirebasePaths.COL_AUDIT_LOGS)
        }
        val reg = ref.orderBy("timestamp", Query.Direction.DESCENDING)
            .limit(200)
            .addSnapshotListener { snap, _ ->
                snap ?: return@addSnapshotListener
                val list = snap.documents.map { d ->
                    AuditLogEntry(
                        id = d.id,
                        orgId = orgId,
                        outletId = outletId,
                        action = d.getString("action") ?: "",
                        recordId = d.getString("recordId") ?: "",
                        details = d.getString("details") ?: "",
                        user = d.getString("user") ?: "",
                        role = d.getString("role") ?: "",
                        timestampMs = d.getTimestamp("timestamp")?.toDate()?.time ?: System.currentTimeMillis()
                    )
                }
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    override suspend fun createOutlet(
        orgId: String,
        name: String,
        address: String,
        phone: String
    ): Result<Unit> = runCatching {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "Outlet name required" }
        orgCol(orgId, FirebasePaths.COL_OUTLETS).add(
            mapOf(
                "name" to cleanName,
                "address" to address.trim(),
                "phone" to phone.trim(),
                "isActive" to true,
                "archived" to false,
                "createdAt" to FieldValue.serverTimestamp()
            )
        ).await()
        Unit
    }

    override suspend fun toggleOutletActive(orgId: String, outletId: String, active: Boolean): Result<Unit> =
        runCatching {
            orgCol(orgId, FirebasePaths.COL_OUTLETS)
                .document(outletId)
                .update("isActive", active)
                .await()
            Unit
        }

    override suspend fun updateStaffMeta(orgId: String, uid: String, updates: Map<String, Any?>): Result<Unit> =
        runCatching {
            orgCol(orgId, FirebasePaths.COL_USERS)
                .document(uid)
                .update(updates)
                .await()
            Unit
        }

    override suspend fun copyMenuBetweenOutlets(
        orgId: String,
        sourceOutletId: String,
        targetOutletId: String
    ): Result<Int> = runCatching {
        require(sourceOutletId != targetOutletId) { "Source and target outlets must differ" }
        val srcSnap = outletCol(orgId, sourceOutletId, FirebasePaths.COL_MENU_ITEMS).get().await()
        val tgtSnap = outletCol(orgId, targetOutletId, FirebasePaths.COL_MENU_ITEMS).get().await()
        val existingNames = tgtSnap.documents
            .mapNotNull { it.getString("name")?.trim()?.lowercase() }
            .toSet()

        val batch = firestore.batch()
        var copied = 0
        srcSnap.documents.forEach { d ->
            if (d.getBoolean("archived") == true) return@forEach
            val itemName = d.getString("name")?.trim() ?: return@forEach
            if (!existingNames.contains(itemName.lowercase())) {
                val newRef = outletCol(orgId, targetOutletId, FirebasePaths.COL_MENU_ITEMS).document()
                batch.set(newRef, d.data.orEmpty())
                copied++
            }
        }
        if (copied > 0) batch.commit().await()
        copied
    }

    override suspend fun saveOrgSettings(
        orgId: String,
        name: String,
        gstin: String,
        currency: String
    ): Result<Unit> = runCatching {
        firestore.document(FirebasePaths.orgDoc(orgId))
            .set(
                mapOf(
                    "name" to name.trim(),
                    "gstin" to gstin.trim(),
                    "currency" to currency.trim().ifBlank { "₹" }
                ),
                SetOptions.merge()
            )
            .await()
        Unit
    }
}
