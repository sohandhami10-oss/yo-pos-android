package com.yopos.app.data.repository

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.yopos.app.data.local.dao.OperationsDao
import com.yopos.app.data.local.entities.KotTicketEntity
import com.yopos.app.data.local.entities.ReservationEntity
import com.yopos.app.data.local.entities.WaitlistEntity
import com.yopos.app.data.remote.FirebasePaths
import com.yopos.app.domain.model.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class CfdDisplayState(
    val mode: String = "IDLE", // IDLE, CART, PAYMENT, PAID
    val table: String = "",
    val channel: String = "DINE_IN",
    val orderRef: String = "",
    val items: List<CartItem> = emptyList(),
    val subtotalPaise: Long = 0L,
    val discountPaise: Long = 0L,
    val taxPaise: Long = 0L,
    val grandTotalPaise: Long = 0L,
    val upiUri: String = "",
    val upiPa: String = "",
    val upiMerchantName: String = "",
    val earnedPoints: Int = 0,
    val customerName: String = "",
    val updatedAtMs: Long = 0L
)

data class SelfOrderEntry(
    val id: String = "",
    val table: String = "",
    val guestName: String = "",
    val guestPhone: String = "",
    val items: List<CartItem> = emptyList(),
    val status: String = "PENDING_POS",
    val createdAtMs: Long = 0L
)

interface OperationsRepository {
    fun startSync(orgId: String, outletId: String)
    fun stopSync()

    fun observeActiveKots(outletId: String): Flow<List<KotTicket>>
    fun observeWaitlist(outletId: String): Flow<List<WaitlistEntry>>
    fun observeReservations(outletId: String): Flow<List<Reservation>>
    fun observeCfdState(orgId: String, outletId: String): Flow<CfdDisplayState>
    suspend fun publishCfdState(orgId: String, outletId: String, state: CfdDisplayState): Result<Unit>

    fun observePendingSelfOrders(orgId: String, outletId: String): Flow<List<SelfOrderEntry>>
    suspend fun approveSelfOrder(orgId: String, outletId: String, selfOrder: SelfOrderEntry, operator: OperatorContext): Result<Unit>
    suspend fun rejectSelfOrder(orgId: String, outletId: String, selfOrderId: String): Result<Unit>

    suspend fun updateKotStatus(orgId: String, outletId: String, kotId: String, nextStatus: KotStatus): Result<Unit>
    suspend fun addWaitlistEntry(orgId: String, outletId: String, guestName: String, phone: String, partySize: Int): Result<WaitlistEntry>
    suspend fun updateWaitlistStatus(orgId: String, outletId: String, id: String, status: String): Result<Unit>
    suspend fun deleteWaitlistEntry(orgId: String, outletId: String, id: String): Result<Unit>
    suspend fun seatEntryToTable(orgId: String, outletId: String, isWaitlist: Boolean, entryId: String, table: TableInfo): Result<Unit>
    suspend fun addReservation(orgId: String, outletId: String, guestName: String, phone: String, partySize: Int, date: String, time: String, notes: String): Result<Unit>
    suspend fun cancelReservation(orgId: String, outletId: String, id: String): Result<Unit>
}

@Singleton
class OperationsRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val operationsDao: OperationsDao
) : OperationsRepository {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val listeners = mutableListOf<ListenerRegistration>()

    override fun startSync(orgId: String, outletId: String) {
        stopSync()
        fun col(name: String) = firestore.collection(FirebasePaths.outletCollection(orgId, outletId, name))

        // KDS active tickets (auto-hide any order/KOT once a bill is generated or paid)
        val hiddenOrderStates = setOf("BILLED", "BILL_GENERATED", "PARTIALLY_PAID", "PAID", "COMPLETED", "SETTLED", "VOID", "VOIDED", "CANCELLED")
        var rawKots = emptyList<KotTicketEntity>()
        var billedOrderIds = emptySet<String>()
        var billedTableLatestMs = emptyMap<String, Long>()

        fun emitActiveKots() {
            val filtered = rawKots.filter { kot ->
                val stateUpper = kot.orderState.uppercase()
                if (stateUpper in hiddenOrderStates) return@filter false
                if (!kot.orderId.isNullOrBlank() && kot.orderId in billedOrderIds) return@filter false
                if (kot.id in billedOrderIds) return@filter false
                if (kot.channel.equals("DINE_IN", ignoreCase = true) && kot.table.isNotBlank()) {
                    val billedTs = billedTableLatestMs[kot.table.trim().uppercase()]
                    if (billedTs != null && billedTs >= (kot.timestampMs - 5_000L)) {
                        return@filter false
                    }
                }
                true
            }
            scope.launch {
                operationsDao.clearKots(outletId)
                operationsDao.upsertKots(filtered)
            }
        }

        listeners += col(FirebasePaths.COL_KOT_TICKETS)
            .whereIn("status", listOf("NEW", "PREPARING", "READY"))
            .addSnapshotListener { snap, _ ->
                snap ?: return@addSnapshotListener
                rawKots = snap.documents.mapNotNull { d ->
                    if (d.getBoolean("billed") == true) return@mapNotNull null
                    val orderState = (d.getString("orderState") ?: "SENT_TO_KITCHEN").uppercase()
                    if (orderState in hiddenOrderStates) return@mapNotNull null
                    @Suppress("UNCHECKED_CAST")
                    val rawItems = d.get("items") as? List<Map<String, Any?>> ?: emptyList()
                    val items = rawItems.map { m ->
                        CartItem(
                            itemId = m["id"] as? String ?: m["itemId"] as? String ?: "",
                            name = m["name"] as? String ?: "",
                            category = m["category"] as? String ?: "",
                            pricePaise = (m["pricePaise"] as? Number)?.toLong() ?: 0L,
                            qty = (m["qty"] as? Number)?.toInt() ?: 1,
                            notes = m["instructions"] as? String ?: m["notes"] as? String ?: ""
                        )
                    }
                    KotTicketEntity(
                        id = d.id,
                        outletId = outletId,
                        orderId = d.getString("orderId"),
                        table = d.getString("table") ?: d.id,
                        channel = d.getString("channel") ?: "DINE_IN",
                        items = items,
                        status = d.getString("status") ?: "NEW",
                        orderState = orderState,
                        tokenNumber = d.getLong("tokenNumber")?.toInt(),
                        createdBy = d.getString("user") ?: "",
                        timestampMs = d.getTimestamp("timestamp")?.toDate()?.time ?: System.currentTimeMillis(),
                        updatedAtMs = d.getTimestamp("updatedAt")?.toDate()?.time ?: System.currentTimeMillis()
                    )
                }
                emitActiveKots()
            }

        // Listen to recent invoices so generated/paid bills immediately remove matching orders from KDS
        listeners += col(FirebasePaths.COL_INVOICES)
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .limit(120)
            .addSnapshotListener { snap, _ ->
                snap ?: return@addSnapshotListener
                val ids = mutableSetOf<String>()
                val tableTs = mutableMapOf<String, Long>()
                snap.documents.forEach { d ->
                    val status = (d.getString("status") ?: "").uppercase()
                    if (status == "VOIDED_REOPENED") return@forEach
                    ids.add(d.id)
                    d.getString("orderId")?.takeIf { it.isNotBlank() }?.let { ids.add(it) }
                    d.getString("invoiceNumber")?.takeIf { it.isNotBlank() }?.let { ids.add(it) }
                    val table = d.getString("table")?.trim()?.uppercase()
                    if (!table.isNullOrBlank()) {
                        val ts = d.getTimestamp("timestamp")?.toDate()?.time
                            ?: d.getTimestamp("updatedAt")?.toDate()?.time
                            ?: System.currentTimeMillis()
                        val prev = tableTs[table]
                        if (prev == null || ts > prev) tableTs[table] = ts
                    }
                }
                billedOrderIds = ids
                billedTableLatestMs = tableTs
                emitActiveKots()
            }

        // Waitlist
        listeners += col(FirebasePaths.COL_WAITLIST)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(120)
            .addSnapshotListener { snap, _ ->
                snap ?: return@addSnapshotListener
                val list = snap.documents.map { d ->
                    WaitlistEntity(
                        id = d.id,
                        outletId = outletId,
                        tokenNumber = (d.getLong("tokenNumber") ?: 0L).toInt(),
                        tokenLabel = d.getString("token")
                            ?: d.getString("tokenLabel")
                            ?: "W-${(d.getLong("tokenNumber") ?: 0L).toString().padStart(2, '0')}",
                        guestName = d.getString("name") ?: d.getString("guestName") ?: "Guest",
                        phone = d.getString("phone") ?: "",
                        partySize = (d.getLong("partySize") ?: d.getLong("pax") ?: 2L).toInt(),
                        status = d.getString("status") ?: "WAITING",
                        tableAssigned = d.getString("tableAssigned"),
                        createdAtMs = d.getLong("createdAtMs")
                            ?: d.getTimestamp("createdAt")?.toDate()?.time
                            ?: System.currentTimeMillis()
                    )
                }
                scope.launch {
                    operationsDao.clearWaitlist(outletId)
                    operationsDao.upsertWaitlist(list)
                }
            }

        // Reservations
        listeners += col(FirebasePaths.COL_RESERVATIONS)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(150)
            .addSnapshotListener { snap, _ ->
                snap ?: return@addSnapshotListener
                val list = snap.documents.map { d ->
                    ReservationEntity(
                        id = d.id,
                        outletId = outletId,
                        guestName = d.getString("name") ?: d.getString("guestName") ?: "Guest",
                        phone = d.getString("phone") ?: "",
                        partySize = (d.getLong("pax") ?: d.getLong("partySize") ?: 2L).toInt(),
                        date = d.getString("date") ?: "",
                        time = d.getString("timeSlot") ?: d.getString("time") ?: "",
                        status = d.getString("status") ?: "CONFIRMED",
                        tableAssigned = d.getString("tableAssigned"),
                        notes = d.getString("notes") ?: "",
                        createdAtMs = d.getTimestamp("createdAt")?.toDate()?.time ?: System.currentTimeMillis()
                    )
                }
                scope.launch {
                    operationsDao.clearReservations(outletId)
                    operationsDao.upsertReservations(list)
                }
            }
    }

    override fun stopSync() {
        listeners.forEach { runCatching { it.remove() } }
        listeners.clear()
    }

    override fun observeActiveKots(outletId: String): Flow<List<KotTicket>> =
        operationsDao.observeActiveKots(outletId).map { list ->
            list.map {
                KotTicket(
                    id = it.id,
                    outletId = it.outletId,
                    orderId = it.orderId,
                    table = it.table,
                    channel = OrderChannel.fromKey(it.channel),
                    items = it.items,
                    status = KotStatus.fromKey(it.status),
                    orderState = OrderState.fromKey(it.orderState),
                    tokenNumber = it.tokenNumber,
                    createdBy = it.createdBy,
                    timestampMs = it.timestampMs,
                    updatedAtMs = it.updatedAtMs
                )
            }
        }

    override fun observeWaitlist(outletId: String): Flow<List<WaitlistEntry>> =
        operationsDao.observeWaitlist(outletId).map { list ->
            list.map {
                WaitlistEntry(
                    id = it.id,
                    outletId = it.outletId,
                    tokenNumber = it.tokenNumber,
                    tokenLabel = it.tokenLabel,
                    guestName = it.guestName,
                    phone = it.phone,
                    partySize = it.partySize,
                    status = it.status,
                    tableAssigned = it.tableAssigned,
                    createdAtMs = it.createdAtMs
                )
            }
        }

    override fun observeReservations(outletId: String): Flow<List<Reservation>> =
        operationsDao.observeReservations(outletId).map { list ->
            list.map {
                Reservation(
                    id = it.id,
                    outletId = it.outletId,
                    guestName = it.guestName,
                    phone = it.phone,
                    partySize = it.partySize,
                    date = it.date,
                    time = it.time,
                    status = it.status,
                    tableAssigned = it.tableAssigned,
                    notes = it.notes,
                    createdAtMs = it.createdAtMs
                )
            }
        }

    override fun observeCfdState(orgId: String, outletId: String): Flow<CfdDisplayState> = callbackFlow {
        val docRef = firestore.collection(
            FirebasePaths.outletCollection(orgId, outletId, FirebasePaths.COL_SETTINGS)
        ).document(FirebasePaths.DOC_ACTIVE_TERMINAL_STATE)

        val reg = docRef.addSnapshotListener { snap, _ ->
            if (snap == null || !snap.exists()) {
                trySend(CfdDisplayState())
                return@addSnapshotListener
            }
            @Suppress("UNCHECKED_CAST")
            val rawItems = snap.get("items") as? List<Map<String, Any?>> ?: emptyList()
            val items = rawItems.map { m ->
                CartItem(
                    name = m["name"] as? String ?: "",
                    pricePaise = (m["pricePaise"] as? Number)?.toLong() ?: 0L,
                    qty = (m["qty"] as? Number)?.toInt() ?: 1
                )
            }
            trySend(
                CfdDisplayState(
                    mode = snap.getString("mode") ?: "IDLE",
                    table = snap.getString("table") ?: "",
                    channel = snap.getString("channel") ?: "DINE_IN",
                    orderRef = snap.getString("orderRef")
                        ?: snap.getString("invoiceNumber")
                        ?: snap.getString("orderId")
                        ?: "",
                    items = items,
                    subtotalPaise = snap.getLong("subtotalPaise") ?: 0L,
                    discountPaise = snap.getLong("discountPaise") ?: 0L,
                    taxPaise = snap.getLong("totalTaxPaise") ?: snap.getLong("taxPaise") ?: 0L,
                    grandTotalPaise = snap.getLong("grandTotalPaise") ?: 0L,
                    upiUri = snap.getString("upiUri") ?: "",
                    upiPa = snap.getString("upiPa") ?: "",
                    upiMerchantName = snap.getString("upiMerchantName") ?: "",
                    earnedPoints = (snap.getLong("earnedPoints") ?: 0L).toInt(),
                    customerName = snap.getString("customerName") ?: "",
                    updatedAtMs = (snap.get("ts") as? Number)?.toLong()
                        ?: snap.getLong("updatedAtMs")
                        ?: (snap.get("updatedAt") as? Number)?.toLong()
                        ?: snap.getTimestamp("updatedAt")?.toDate()?.time
                        ?: System.currentTimeMillis()
                )
            )
        }
        awaitClose { reg.remove() }
    }

    override suspend fun publishCfdState(
        orgId: String,
        outletId: String,
        state: CfdDisplayState
    ): Result<Unit> = runCatching {
        if (outletId.isBlank()) return@runCatching
        val nowMs = System.currentTimeMillis()
        val payload = mapOf(
            "outletId" to outletId,
            "mode" to state.mode,
            "table" to state.table,
            "channel" to state.channel,
            "orderRef" to state.orderRef,
            "invoiceId" to state.orderRef,
            "invoiceNumber" to state.orderRef,
            "items" to state.items.map {
                mapOf(
                    "name" to it.name,
                    "pricePaise" to it.pricePaise,
                    "qty" to it.qty
                )
            },
            "subtotalPaise" to state.subtotalPaise,
            "discountPaise" to state.discountPaise,
            "taxPaise" to state.taxPaise,
            "totalTaxPaise" to state.taxPaise,
            "grandTotalPaise" to state.grandTotalPaise,
            "upiUri" to state.upiUri,
            "upiPa" to state.upiPa,
            "upiMerchantName" to state.upiMerchantName,
            "earnedPoints" to state.earnedPoints,
            "customerName" to state.customerName,
            "ts" to nowMs,
            "updatedAtMs" to nowMs,
            "updatedAt" to nowMs
        )
        firestore.collection(
            FirebasePaths.outletCollection(orgId, outletId, FirebasePaths.COL_SETTINGS)
        ).document(FirebasePaths.DOC_ACTIVE_TERMINAL_STATE)
            .set(payload)
            .await()
        Unit
    }

    override suspend fun updateKotStatus(
        orgId: String,
        outletId: String,
        kotId: String,
        nextStatus: KotStatus
    ): Result<Unit> = runCatching {
        val upd = mutableMapOf<String, Any>(
            "status" to nextStatus.key,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (nextStatus == KotStatus.READY) upd["readyAt"] = FieldValue.serverTimestamp()
        val kotRef = firestore.collection(FirebasePaths.outletCollection(orgId, outletId, FirebasePaths.COL_KOT_TICKETS))
            .document(kotId)
        kotRef.update(upd).await()
        // Mirror into single-source-of-truth orderTracking doc (non-fatal if absent)
        runCatching {
            val mappedOrderStatus = when (nextStatus) {
                KotStatus.NEW -> "KOT_SENT"
                KotStatus.PREPARING -> "PREPARING"
                KotStatus.READY -> "READY"
                KotStatus.COMPLETED -> "SERVED"
                KotStatus.VOID -> "VOIDED"
            }
            val closed = mappedOrderStatus == "VOIDED"
            val trackingRef = firestore.collection(FirebasePaths.outletCollection(orgId, outletId, FirebasePaths.COL_ORDER_TRACKING))
                .document(kotId)
            val trackingUpd = mutableMapOf<String, Any?>(
                "currentStatus" to mappedOrderStatus,
                "isLive" to !closed,
                "trackingActive" to !closed,
                "isLocked" to closed,
                "updatedAtMs" to System.currentTimeMillis()
            )
            if (closed) trackingUpd["closedAtMs"] = System.currentTimeMillis()
            trackingRef.set(trackingUpd, com.google.firebase.firestore.SetOptions.merge()).await()
        }
        Unit
    }

    override suspend fun addWaitlistEntry(
        orgId: String,
        outletId: String,
        guestName: String,
        phone: String,
        partySize: Int
    ): Result<WaitlistEntry> = runCatching {
        val todayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val counterRef = firestore.collection(
            FirebasePaths.outletCollection(orgId, outletId, FirebasePaths.COL_SETTINGS)
        ).document(FirebasePaths.DOC_WAITLIST_COUNTER)

        val seq = firestore.runTransaction { tx ->
            val snap = tx.get(counterRef)
            val cur = if (snap.exists() && snap.getString("date") == todayKey) {
                (snap.getLong("seq") ?: 0L) + 1L
            } else 1L
            tx.set(counterRef, mapOf("date" to todayKey, "seq" to cur))
            cur.toInt()
        }.await()

        val label = "W-${seq.toString().padStart(2, '0')}"
        val nowMs = System.currentTimeMillis()
        val docRef = firestore.collection(
            FirebasePaths.outletCollection(orgId, outletId, FirebasePaths.COL_WAITLIST)
        ).document()

        docRef.set(
            mapOf(
                "outletId" to outletId,
                "tokenNumber" to seq,
                "token" to label,
                "tokenLabel" to label,
                "name" to guestName.trim(),
                "phone" to phone.trim(),
                "partySize" to partySize.coerceAtLeast(1),
                "estWaitMins" to 15,
                "status" to "WAITING",
                "createdAtMs" to nowMs,
                "createdAt" to FieldValue.serverTimestamp()
            )
        ).await()

        WaitlistEntry(
            id = docRef.id,
            outletId = outletId,
            tokenNumber = seq,
            tokenLabel = label,
            guestName = guestName.trim(),
            phone = phone.trim(),
            partySize = partySize.coerceAtLeast(1),
            status = "WAITING",
            createdAtMs = nowMs
        )
    }

    override suspend fun updateWaitlistStatus(
        orgId: String,
        outletId: String,
        id: String,
        status: String
    ): Result<Unit> = runCatching {
        firestore.collection(FirebasePaths.outletCollection(orgId, outletId, FirebasePaths.COL_WAITLIST))
            .document(id)
            .update("status", status)
            .await()
        Unit
    }

    override suspend fun deleteWaitlistEntry(orgId: String, outletId: String, id: String): Result<Unit> =
        runCatching {
            firestore.collection(FirebasePaths.outletCollection(orgId, outletId, FirebasePaths.COL_WAITLIST))
                .document(id)
                .delete()
                .await()
            Unit
        }

    override suspend fun seatEntryToTable(
        orgId: String,
        outletId: String,
        isWaitlist: Boolean,
        entryId: String,
        table: TableInfo
    ): Result<Unit> = runCatching {
        val colName = if (isWaitlist) FirebasePaths.COL_WAITLIST else FirebasePaths.COL_RESERVATIONS
        val batch = firestore.batch()
        batch.update(
            firestore.collection(FirebasePaths.outletCollection(orgId, outletId, colName)).document(entryId),
            mapOf("status" to "SEATED", "tableAssigned" to table.name)
        )
        batch.update(
            firestore.collection(FirebasePaths.outletCollection(orgId, outletId, FirebasePaths.COL_TABLES)).document(table.id),
            mapOf("status" to "OCCUPIED", "occupiedSince" to FieldValue.serverTimestamp(), "billPrinted" to false)
        )
        batch.commit().await()
        Unit
    }

    override suspend fun addReservation(
        orgId: String,
        outletId: String,
        guestName: String,
        phone: String,
        partySize: Int,
        date: String,
        time: String,
        notes: String
    ): Result<Unit> = runCatching {
        firestore.collection(FirebasePaths.outletCollection(orgId, outletId, FirebasePaths.COL_RESERVATIONS))
            .add(
                mapOf(
                    "name" to guestName.trim(),
                    "phone" to phone.trim(),
                    "pax" to partySize.coerceAtLeast(1),
                    "type" to "RESERVATION",
                    "date" to date,
                    "timeSlot" to time,
                    "notes" to notes,
                    "status" to "CONFIRMED",
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
        Unit
    }

    override suspend fun cancelReservation(orgId: String, outletId: String, id: String): Result<Unit> =
        runCatching {
            firestore.collection(FirebasePaths.outletCollection(orgId, outletId, FirebasePaths.COL_RESERVATIONS))
                .document(id)
                .update("status", "CANCELLED")
                .await()
            Unit
        }

    override fun observePendingSelfOrders(orgId: String, outletId: String): Flow<List<SelfOrderEntry>> = callbackFlow {
        val reg = firestore.collection(FirebasePaths.outletCollection(orgId, outletId, FirebasePaths.COL_SELF_ORDERS))
            .whereEqualTo("status", "PENDING_POS")
            .addSnapshotListener { snap, _ ->
                snap ?: return@addSnapshotListener
                val list = snap.documents.map { d ->
                    @Suppress("UNCHECKED_CAST")
                    val rawItems = d.get("items") as? List<Map<String, Any?>> ?: emptyList()
                    val items = rawItems.map { m ->
                        CartItem(
                            itemId = m["id"] as? String ?: m["itemId"] as? String ?: "",
                            name = m["name"] as? String ?: "",
                            category = m["category"] as? String ?: "",
                            pricePaise = (m["pricePaise"] as? Number)?.toLong() ?: 0L,
                            qty = (m["qty"] as? Number)?.toInt() ?: 1,
                            notes = m["instructions"] as? String ?: m["notes"] as? String ?: ""
                        )
                    }
                    SelfOrderEntry(
                        id = d.id,
                        table = d.getString("table") ?: "COUNTER",
                        guestName = d.getString("guestName") ?: "Guest",
                        guestPhone = d.getString("guestPhone") ?: "",
                        items = items,
                        status = d.getString("status") ?: "PENDING_POS",
                        createdAtMs = d.getTimestamp("createdAt")?.toDate()?.time
                            ?: d.getLong("createdAtMs")
                            ?: System.currentTimeMillis()
                    )
                }.sortedByDescending { it.createdAtMs }
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    override suspend fun approveSelfOrder(
        orgId: String,
        outletId: String,
        selfOrder: SelfOrderEntry,
        operator: OperatorContext
    ): Result<Unit> = runCatching {
        fun col(name: String) = firestore.collection(FirebasePaths.outletCollection(orgId, outletId, name))
        val tableKey = selfOrder.table.ifBlank { "COUNTER" }
        val ordRef = col(FirebasePaths.COL_ORDERS).document(tableKey)
        val ordSnap = ordRef.get().await()

        val existingOrderId = ordSnap.getString("orderId") ?: "ORD-${System.currentTimeMillis()}"
        @Suppress("UNCHECKED_CAST")
        val existingItems = (ordSnap.get("items") as? List<Map<String, Any?>>).orEmpty()

        val firedItems = selfOrder.items.map { item ->
            mapOf(
                "id" to item.itemId,
                "name" to item.name,
                "category" to item.category,
                "pricePaise" to item.pricePaise,
                "qty" to item.qty,
                "instructions" to item.notes,
                "isNew" to false,
                "kotStatus" to "SENT"
            )
        }
        val allItems = existingItems + firedItems
        val kotId = "KOT-${System.currentTimeMillis().toString().takeLast(5)}"

        val batch = firestore.batch()
        val orderMap = mutableMapOf<String, Any?>(
            "outletId" to outletId,
            "orderId" to existingOrderId,
            "table" to tableKey,
            "status" to "SENT_TO_KITCHEN",
            "channel" to if (tableKey == "COUNTER") "TAKEAWAY" else "DINE_IN",
            "items" to allItems,
            "updatedAt" to FieldValue.serverTimestamp(),
            "updatedBy" to operator.email
        )
        if (selfOrder.guestName.isNotBlank() || selfOrder.guestPhone.isNotBlank()) {
            orderMap["customer"] = mapOf(
                "id" to null,
                "name" to selfOrder.guestName.ifBlank { "Guest" },
                "phone" to selfOrder.guestPhone
            )
            orderMap["guestName"] = selfOrder.guestName
            orderMap["guestPhone"] = selfOrder.guestPhone
        }
        batch.set(ordRef, orderMap, SetOptions.merge())
        batch.set(
            col(FirebasePaths.COL_KOT_TICKETS).document(kotId),
            mapOf(
                "kotId" to kotId,
                "outletId" to outletId,
                "orderId" to existingOrderId,
                "table" to tableKey,
                "channel" to if (tableKey == "COUNTER") "TAKEAWAY" else "DINE_IN",
                "items" to firedItems,
                "status" to "NEW",
                "orderState" to "SENT_TO_KITCHEN",
                "user" to operator.email,
                "servedBy" to operator.displayName,
                "timestamp" to FieldValue.serverTimestamp()
            )
        )
        batch.update(
            col(FirebasePaths.COL_SELF_ORDERS).document(selfOrder.id),
            mapOf(
                "status" to "APPROVED",
                "approvedBy" to operator.displayName,
                "approvedAt" to FieldValue.serverTimestamp()
            )
        )
        batch.commit().await()
        Unit
    }

    override suspend fun rejectSelfOrder(
        orgId: String,
        outletId: String,
        selfOrderId: String
    ): Result<Unit> = runCatching {
        firestore.collection(FirebasePaths.outletCollection(orgId, outletId, FirebasePaths.COL_SELF_ORDERS))
            .document(selfOrderId)
            .update("status", "REJECTED", "updatedAt", FieldValue.serverTimestamp())
            .await()
        Unit
    }
}
