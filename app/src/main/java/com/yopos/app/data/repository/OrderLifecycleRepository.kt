package com.yopos.app.data.repository

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.yopos.app.data.model.CustomerLiveTrackingPayload
import com.yopos.app.data.model.LifecycleItemStatus
import com.yopos.app.data.model.LifecycleOrderItem
import com.yopos.app.data.model.LifecycleOrderStatus
import com.yopos.app.data.model.OrderLifecycleRecord
import com.yopos.app.data.model.OrderStatusAuditEntry
import com.yopos.app.data.remote.FirebasePaths
import com.yopos.app.domain.model.OrderChannel
import com.yopos.app.domain.usecase.tracking.LifecycleResult
import com.yopos.app.domain.usecase.tracking.OrderLifecycleStateMachine
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

interface OrderLifecycleRepository {
    /**
     * Real-time merged view of orderTracking + kotTickets + invoices.
     * Guarantees paid/completed/voided orders ALWAYS show isLive=false even for legacy docs.
     */
    fun observeAllOrders(orgId: String, outletId: String): Flow<List<OrderLifecycleRecord>>

    /**
     * Customer QR/link scan stream.
     * Auto-detaches its real-time Firestore listener 45s after order reaches PAID/COMPLETED.
     */
    fun observeTrackedOrderByTokenOrId(
        orgId: String,
        outletId: String,
        orderOrToken: String,
        graceSecondsAfterClose: Int = 45
    ): Flow<CustomerLiveTrackingPayload?>

    suspend fun upsertOrderRecord(orgId: String, outletId: String, record: OrderLifecycleRecord): Result<OrderLifecycleRecord>

    suspend fun transitionOrderStatus(
        orgId: String,
        outletId: String,
        orderId: String,
        target: LifecycleOrderStatus,
        changedBy: String,
        deviceId: String,
        reason: String,
        isManager: Boolean = false
    ): Result<OrderLifecycleRecord>

    suspend fun updateItemStatus(
        orgId: String,
        outletId: String,
        orderId: String,
        lineId: String,
        newStatus: LifecycleItemStatus,
        changedBy: String,
        deviceId: String,
        reason: String = "KDS update"
    ): Result<OrderLifecycleRecord>

    suspend fun forceCompleteOrder(
        orgId: String,
        outletId: String,
        orderId: String,
        changedBy: String,
        deviceId: String,
        reason: String,
        isManager: Boolean
    ): Result<OrderLifecycleRecord>

    suspend fun reopenEarlyOrder(
        orgId: String,
        outletId: String,
        orderId: String,
        changedBy: String,
        deviceId: String,
        reason: String,
        isManager: Boolean
    ): Result<OrderLifecycleRecord>

    suspend fun lookupOrderForScan(orgId: String, outletId: String, codeOrId: String): CustomerLiveTrackingPayload?
}

@Singleton
class OrderLifecycleRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val stateMachine: OrderLifecycleStateMachine
) : OrderLifecycleRepository {

    private fun outletCol(orgId: String, outletId: String, col: String) =
        firestore.collection(FirebasePaths.outletCollection(orgId, outletId, col))

    override fun observeAllOrders(orgId: String, outletId: String): Flow<List<OrderLifecycleRecord>> = callbackFlow {
        var trackingDocs: Map<String, OrderLifecycleRecord> = emptyMap()
        var kotDocs: List<OrderLifecycleRecord> = emptyList()
        var invoiceStatusMap: Map<String, InvoiceClosureInfo> = emptyMap()

        fun emitMerged() {
            val byId = linkedMapOf<String, OrderLifecycleRecord>()
            // 1. Seed from authoritative orderTracking docs
            trackingDocs.forEach { (id, rec) -> byId[id] = rec }
            // 2. Backfill any legacy KOT tickets not yet in orderTracking
            kotDocs.forEach { kotRec ->
                if (!byId.containsKey(kotRec.orderId)) {
                    byId[kotRec.orderId] = kotRec
                } else {
                    // Keep fresher item statuses if KOT changed more recently
                    val existing = byId[kotRec.orderId]!!
                    if (!existing.isLocked && kotRec.updatedAtMs > existing.updatedAtMs && kotRec.currentStatus.order > existing.currentStatus.order) {
                        byId[kotRec.orderId] = existing.copy(
                            currentStatus = kotRec.currentStatus,
                            items = if (kotRec.items.isNotEmpty()) kotRec.items else existing.items,
                            updatedAtMs = kotRec.updatedAtMs
                        )
                    }
                }
            }
            // 3. CRITICAL FIX: overlay invoice closure / payment state so PAID / COMPLETED / VOID never stays LIVE
            val merged = byId.values.map { rec ->
                val inv = invoiceStatusMap[rec.orderId]
                    ?: invoiceStatusMap[rec.orderNumber]
                    ?: invoiceStatusMap[rec.billId.orEmpty()]
                    ?: invoiceStatusMap["TABLE:${rec.tableNo.uppercase()}"]?.takeIf {
                        rec.channel == OrderChannel.DINE_IN && it.updatedAtMs >= rec.updatedAtMs - 10_000L
                    }
                if (inv == null) {
                    enforceClosureInvariants(rec)
                } else {
                    val derived = when (inv.status) {
                        "PAID", "COMPLETED", "SETTLED" -> LifecycleOrderStatus.COMPLETED
                        "PARTIALLY_PAID", "PARTIAL" -> LifecycleOrderStatus.PARTIALLY_PAID
                        "VOID", "VOIDED" -> LifecycleOrderStatus.VOIDED
                        else -> if (rec.currentStatus.order < LifecycleOrderStatus.BILL_GENERATED.order) {
                            LifecycleOrderStatus.BILL_GENERATED
                        } else rec.currentStatus
                    }
                    val closed = derived.isClosedOrLocked
                    val closedTs = if (closed) rec.closedAtMs ?: inv.paidAtMs ?: inv.updatedAtMs else null
                    val nextItems = if (closed && (derived == LifecycleOrderStatus.PAID || derived == LifecycleOrderStatus.COMPLETED)) {
                        rec.items.map {
                            if (it.status != LifecycleItemStatus.CANCELLED) it.copy(status = LifecycleItemStatus.SERVED) else it
                        }
                    } else rec.items
                    val tsMap = if (!rec.stageTimestamps.containsKey(derived.name)) {
                        rec.stageTimestamps + (derived.name to (inv.paidAtMs ?: inv.updatedAtMs))
                    } else rec.stageTimestamps
                    rec.copy(
                        currentStatus = derived,
                        billId = inv.invoiceId,
                        billStatus = inv.status,
                        grandTotalPaise = maxOf(rec.grandTotalPaise, inv.grandTotalPaise),
                        paidPaise = maxOf(rec.paidPaise, inv.paidPaise),
                        items = nextItems,
                        stageTimestamps = tsMap,
                        isLive = !closed,
                        trackingActive = !closed,
                        isLocked = closed,
                        paidAtMs = inv.paidAtMs ?: rec.paidAtMs,
                        closedAtMs = closedTs,
                        estimatedRemainingMins = if (closed) 0 else rec.estimatedRemainingMins,
                        updatedAtMs = maxOf(rec.updatedAtMs, inv.updatedAtMs)
                    )
                }
            }.sortedWith(compareByDescending<OrderLifecycleRecord> { it.isLive }.thenByDescending { it.updatedAtMs })
            trySend(merged)
        }

        val regTracking = outletCol(orgId, outletId, FirebasePaths.COL_ORDER_TRACKING)
            .orderBy("updatedAtMs", Query.Direction.DESCENDING)
            .limit(80)
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    trackingDocs = snap.documents.mapNotNull { parseLifecycleDoc(it, outletId) }
                        .associateBy { it.orderId }
                    emitMerged()
                }
            }

        val regKots = outletCol(orgId, outletId, FirebasePaths.COL_KOT_TICKETS)
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .limit(60)
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    kotDocs = snap.documents.mapNotNull { parseKotAsLifecycle(it, outletId) }
                    emitMerged()
                }
            }

        val regInvoices = outletCol(orgId, outletId, FirebasePaths.COL_INVOICES)
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .limit(80)
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    val map = mutableMapOf<String, InvoiceClosureInfo>()
                    snap.documents.forEach { d ->
                        val status = (d.getString("status") ?: d.getString("orderState") ?: "UNPAID").uppercase()
                        val ts = d.getTimestamp("updatedAt")?.toDate()?.time
                            ?: d.getTimestamp("paidAt")?.toDate()?.time
                            ?: d.getTimestamp("timestamp")?.toDate()?.time
                            ?: System.currentTimeMillis()
                        val paidAt = d.getTimestamp("paidAt")?.toDate()?.time
                            ?: if (status == "PAID" || status == "COMPLETED") ts else null
                        val info = InvoiceClosureInfo(
                            invoiceId = d.id,
                            invoiceNumber = d.getString("invoiceNumber") ?: d.id,
                            status = status,
                            grandTotalPaise = d.getLong("grandTotalPaise") ?: 0L,
                            paidPaise = d.getLong("paidAmountPaise") ?: 0L,
                            paidAtMs = paidAt,
                            updatedAtMs = ts
                        )
                        map[d.id] = info
                        val orderId = d.getString("orderId")
                        if (!orderId.isNullOrBlank()) map[orderId] = info
                        val invNum = d.getString("invoiceNumber")
                        if (!invNum.isNullOrBlank()) map[invNum] = info
                        val table = d.getString("table")
                        if (!table.isNullOrBlank()) {
                            val key = "TABLE:${table.uppercase()}"
                            val prev = map[key]
                            if (prev == null || info.updatedAtMs > prev.updatedAtMs) map[key] = info
                        }
                    }
                    invoiceStatusMap = map
                    emitMerged()
                }
            }

        awaitClose {
            regTracking.remove()
            regKots.remove()
            regInvoices.remove()
        }
    }

    override fun observeTrackedOrderByTokenOrId(
        orgId: String,
        outletId: String,
        orderOrToken: String,
        graceSecondsAfterClose: Int
    ): Flow<CustomerLiveTrackingPayload?> = callbackFlow {
        val clean = orderOrToken.trim()
        if (clean.isBlank()) {
            trySend(null)
            close()
            return@callbackFlow
        }
        var stopped = false
        var reg = outletCol(orgId, outletId, FirebasePaths.COL_ORDER_TRACKING)
            .document(clean)
            .addSnapshotListener { snap, _ ->
                if (stopped) return@addSnapshotListener
                val rec = snap?.takeIf { it.exists() }?.let { parseLifecycleDoc(it, outletId) }
                if (rec != null) {
                    val payload = stateMachine.toCustomerPayload(rec)
                    trySend(payload)
                    if (!payload.isLive && !payload.trackingActive) {
                        // Detach real-time listener after configurable 30–60s grace window
                        launch {
                            delay(graceSecondsAfterClose.coerceIn(10, 60) * 1_000L)
                            stopped = true
                            close()
                        }
                    }
                }
            }
        // Fallback lookup by trackingToken / shortCode / invoice / KOT if docId doesn't match directly
        launch {
            val found = lookupOrderForScan(orgId, outletId, clean)
            if (found != null && !stopped) {
                trySend(found)
                if (!found.isLive && !found.trackingActive) {
                    delay(graceSecondsAfterClose.coerceIn(10, 60) * 1_000L)
                    stopped = true
                    close()
                }
            }
        }
        awaitClose {
            stopped = true
            reg.remove()
        }
    }

    override suspend fun lookupOrderForScan(
        orgId: String,
        outletId: String,
        codeOrId: String
    ): CustomerLiveTrackingPayload? = runCatching {
        val clean = codeOrId.trim()
        if (clean.isBlank()) return@runCatching null
        val col = outletCol(orgId, outletId, FirebasePaths.COL_ORDER_TRACKING)

        // 1. Direct doc ID match
        val direct = col.document(clean).get().await()
        if (direct.exists()) {
            parseLifecycleDoc(direct, outletId)?.let { return@runCatching stateMachine.toCustomerPayload(it) }
        }
        // 2. Match by trackingToken
        val byTok = col.whereEqualTo("trackingToken", clean).limit(1).get().await()
        byTok.documents.firstOrNull()?.let { d ->
            parseLifecycleDoc(d, outletId)?.let { return@runCatching stateMachine.toCustomerPayload(it) }
        }
        // 3. Match by shortCode
        val byCode = col.whereEqualTo("shortCode", clean.uppercase()).limit(1).get().await()
        byCode.documents.firstOrNull()?.let { d ->
            parseLifecycleDoc(d, outletId)?.let { return@runCatching stateMachine.toCustomerPayload(it) }
        }
        // 4. Match legacy invoice doc (handles QR codes printed for completed bills!)
        val invSnap = outletCol(orgId, outletId, FirebasePaths.COL_INVOICES).document(clean).get().await()
        if (invSnap.exists()) {
            val st = LifecycleOrderStatus.fromKey(invSnap.getString("status") ?: invSnap.getString("orderState"))
            val closed = st.isClosedOrLocked
            val closedAt = invSnap.getTimestamp("paidAt")?.toDate()?.time
                ?: invSnap.getTimestamp("updatedAt")?.toDate()?.time
                ?: invSnap.getTimestamp("timestamp")?.toDate()?.time
            val rec = OrderLifecycleRecord(
                orderId = invSnap.id,
                orderNumber = invSnap.getString("invoiceNumber") ?: invSnap.id,
                outletId = outletId,
                tableNo = invSnap.getString("table") ?: "COUNTER",
                channel = OrderChannel.fromKey(invSnap.getString("channel")),
                currentStatus = if (st == LifecycleOrderStatus.PAID) LifecycleOrderStatus.COMPLETED else st,
                billId = invSnap.id,
                billStatus = st.name,
                grandTotalPaise = invSnap.getLong("grandTotalPaise") ?: 0L,
                paidPaise = invSnap.getLong("paidAmountPaise") ?: 0L,
                isLive = !closed,
                trackingActive = !closed,
                isLocked = closed,
                paidAtMs = closedAt,
                closedAtMs = if (closed) closedAt else null
            )
            return@runCatching stateMachine.toCustomerPayload(rec)
        }
        // 5. Match legacy KOT ticket
        val kotSnap = outletCol(orgId, outletId, FirebasePaths.COL_KOT_TICKETS).document(clean).get().await()
        if (kotSnap.exists()) {
            parseKotAsLifecycle(kotSnap, outletId)?.let { return@runCatching stateMachine.toCustomerPayload(it) }
        }
        null
    }.getOrNull()

    override suspend fun upsertOrderRecord(
        orgId: String,
        outletId: String,
        record: OrderLifecycleRecord
    ): Result<OrderLifecycleRecord> = runCatching {
        val ref = outletCol(orgId, outletId, FirebasePaths.COL_ORDER_TRACKING).document(record.orderId)
        ref.set(recordToMap(record), SetOptions.merge()).await()
        syncCfdSnapshotIfRelevant(orgId, outletId, record)
        record
    }

    override suspend fun transitionOrderStatus(
        orgId: String,
        outletId: String,
        orderId: String,
        target: LifecycleOrderStatus,
        changedBy: String,
        deviceId: String,
        reason: String,
        isManager: Boolean
    ): Result<OrderLifecycleRecord> = runCatching {
        val ref = outletCol(orgId, outletId, FirebasePaths.COL_ORDER_TRACKING).document(orderId)
        val updated = firestore.runTransaction { tx ->
            val snap = tx.get(ref)
            val base = if (snap.exists()) {
                parseLifecycleDoc(snap, outletId) ?: error("Corrupt order record")
            } else {
                val kotSnap = tx.get(outletCol(orgId, outletId, FirebasePaths.COL_KOT_TICKETS).document(orderId))
                if (kotSnap.exists()) parseKotAsLifecycle(kotSnap, outletId)!!
                else error("Order $orderId not found")
            }
            when (val res = stateMachine.applyTransition(base, target, changedBy, deviceId, reason, isManager)) {
                is LifecycleResult.Rejected -> throw IllegalStateException(res.message)
                is LifecycleResult.Success -> {
                    tx.set(ref, recordToMap(res.value), SetOptions.merge())
                    // Mirror to KOT ticket when applicable
                    val kotRef = outletCol(orgId, outletId, FirebasePaths.COL_KOT_TICKETS).document(orderId)
                    val kotStatus = when (res.value.currentStatus) {
                        LifecycleOrderStatus.PREPARING -> "PREPARING"
                        LifecycleOrderStatus.READY -> "READY"
                        LifecycleOrderStatus.SERVED,
                        LifecycleOrderStatus.BILL_GENERATED,
                        LifecycleOrderStatus.PARTIALLY_PAID,
                        LifecycleOrderStatus.PAID,
                        LifecycleOrderStatus.COMPLETED -> "COMPLETED"
                        LifecycleOrderStatus.CANCELLED,
                        LifecycleOrderStatus.VOIDED -> "VOID"
                        else -> null
                    }
                    if (kotStatus != null) {
                        tx.set(
                            kotRef,
                            mapOf(
                                "status" to kotStatus,
                                "orderState" to res.value.currentStatus.name,
                                "isLive" to res.value.isLive,
                                "trackingActive" to res.value.trackingActive,
                                "closedAtMs" to res.value.closedAtMs,
                                "updatedAt" to FieldValue.serverTimestamp()
                            ),
                            SetOptions.merge()
                        )
                    }
                    res.value
                }
            }
        }.await()
        syncCfdSnapshotIfRelevant(orgId, outletId, updated)
        updated
    }

    override suspend fun updateItemStatus(
        orgId: String,
        outletId: String,
        orderId: String,
        lineId: String,
        newStatus: LifecycleItemStatus,
        changedBy: String,
        deviceId: String,
        reason: String
    ): Result<OrderLifecycleRecord> = runCatching {
        val ref = outletCol(orgId, outletId, FirebasePaths.COL_ORDER_TRACKING).document(orderId)
        val updated = firestore.runTransaction { tx ->
            val snap = tx.get(ref)
            val base = if (snap.exists()) {
                parseLifecycleDoc(snap, outletId) ?: error("Corrupt order record")
            } else {
                val kotSnap = tx.get(outletCol(orgId, outletId, FirebasePaths.COL_KOT_TICKETS).document(orderId))
                if (kotSnap.exists()) parseKotAsLifecycle(kotSnap, outletId)!!
                else error("Order $orderId not found")
            }
            when (val res = stateMachine.updateItemStatus(base, lineId, newStatus, changedBy, deviceId, reason)) {
                is LifecycleResult.Rejected -> throw IllegalStateException(res.message)
                is LifecycleResult.Success -> {
                    tx.set(ref, recordToMap(res.value), SetOptions.merge())
                    res.value
                }
            }
        }.await()
        syncCfdSnapshotIfRelevant(orgId, outletId, updated)
        updated
    }

    override suspend fun forceCompleteOrder(
        orgId: String,
        outletId: String,
        orderId: String,
        changedBy: String,
        deviceId: String,
        reason: String,
        isManager: Boolean
    ): Result<OrderLifecycleRecord> = runCatching {
        val ref = outletCol(orgId, outletId, FirebasePaths.COL_ORDER_TRACKING).document(orderId)
        val updated = firestore.runTransaction { tx ->
            val snap = tx.get(ref)
            val base = if (snap.exists()) {
                parseLifecycleDoc(snap, outletId) ?: error("Corrupt order record")
            } else {
                val kotSnap = tx.get(outletCol(orgId, outletId, FirebasePaths.COL_KOT_TICKETS).document(orderId))
                if (kotSnap.exists()) parseKotAsLifecycle(kotSnap, outletId)!!
                else error("Order $orderId not found")
            }
            when (val res = stateMachine.forceComplete(base, changedBy, deviceId, reason, isManager)) {
                is LifecycleResult.Rejected -> throw IllegalStateException(res.message)
                is LifecycleResult.Success -> {
                    tx.set(ref, recordToMap(res.value), SetOptions.merge())
                    tx.set(
                        outletCol(orgId, outletId, FirebasePaths.COL_KOT_TICKETS).document(orderId),
                        mapOf(
                            "status" to "COMPLETED",
                            "orderState" to "COMPLETED",
                            "isLive" to false,
                            "trackingActive" to false,
                            "closedAtMs" to res.value.closedAtMs,
                            "updatedAt" to FieldValue.serverTimestamp()
                        ),
                        SetOptions.merge()
                    )
                    res.value
                }
            }
        }.await()
        syncCfdSnapshotIfRelevant(orgId, outletId, updated)
        updated
    }

    override suspend fun reopenEarlyOrder(
        orgId: String,
        outletId: String,
        orderId: String,
        changedBy: String,
        deviceId: String,
        reason: String,
        isManager: Boolean
    ): Result<OrderLifecycleRecord> = runCatching {
        val ref = outletCol(orgId, outletId, FirebasePaths.COL_ORDER_TRACKING).document(orderId)
        val updated = firestore.runTransaction { tx ->
            val snap = tx.get(ref)
            val base = parseLifecycleDoc(snap, outletId) ?: error("Order $orderId not found")
            when (val res = stateMachine.reopenEarlyOrder(base, changedBy, deviceId, reason, isManager)) {
                is LifecycleResult.Rejected -> throw IllegalStateException(res.message)
                is LifecycleResult.Success -> {
                    tx.set(ref, recordToMap(res.value), SetOptions.merge())
                    res.value
                }
            }
        }.await()
        updated
    }

    private fun syncCfdSnapshotIfRelevant(orgId: String, outletId: String, rec: OrderLifecycleRecord) {
        if (rec.currentStatus == LifecycleOrderStatus.READY ||
            rec.currentStatus == LifecycleOrderStatus.PAID ||
            rec.currentStatus == LifecycleOrderStatus.COMPLETED
        ) {
            runCatching {
                outletCol(orgId, outletId, "CFD").document(FirebasePaths.DOC_ACTIVE_TERMINAL_STATE).set(
                    mapOf(
                        "lastOrderId" to rec.orderId,
                        "lastOrderStatus" to rec.currentStatus.name,
                        "isLive" to rec.isLive,
                        "closedAtMs" to rec.closedAtMs,
                        "updatedAt" to FieldValue.serverTimestamp()
                    ),
                    SetOptions.merge()
                )
            }
        }
    }

    private fun enforceClosureInvariants(rec: OrderLifecycleRecord): OrderLifecycleRecord {
        val closed = rec.currentStatus.isClosedOrLocked || rec.isLocked
        return if (closed) {
            rec.copy(
                isLive = false,
                trackingActive = false,
                isLocked = true,
                closedAtMs = rec.closedAtMs ?: rec.paidAtMs ?: rec.updatedAtMs,
                estimatedRemainingMins = 0
            )
        } else rec
    }

    private fun recordToMap(rec: OrderLifecycleRecord): Map<String, Any?> = mapOf(
        "orderId" to rec.orderId,
        "orderNumber" to rec.orderNumber,
        "outletId" to rec.outletId,
        "outletName" to rec.outletName,
        "tableNo" to rec.tableNo,
        "channel" to rec.channel.name,
        "guestName" to rec.guestName,
        "trackingToken" to rec.trackingToken,
        "shortCode" to rec.shortCode,
        "currentStatus" to rec.currentStatus.name,
        "billId" to rec.billId,
        "billStatus" to rec.billStatus,
        "grandTotalPaise" to rec.grandTotalPaise,
        "paidPaise" to rec.paidPaise,
        "isLive" to rec.isLive,
        "trackingActive" to rec.trackingActive,
        "canTrack" to rec.canTrack,
        "isLocked" to rec.isLocked,
        "paidAtMs" to rec.paidAtMs,
        "closedAtMs" to rec.closedAtMs,
        "linkExpiryHours" to rec.linkExpiryHours,
        "estimatedRemainingMins" to rec.estimatedRemainingMins,
        "progressPercentage" to rec.progressPercentage,
        "version" to rec.version,
        "updatedAtMs" to rec.updatedAtMs,
        "stageTimestamps" to rec.stageTimestamps,
        "items" to rec.items.map {
            mapOf(
                "lineId" to it.lineId,
                "itemId" to it.itemId,
                "name" to it.name,
                "qty" to it.qty,
                "pricePaise" to it.pricePaise,
                "kotBatchId" to it.kotBatchId,
                "status" to it.status.name,
                "prepEtaMins" to it.prepEtaMins,
                "updatedAtMs" to it.updatedAtMs
            )
        },
        "auditTrail" to rec.auditTrail.takeLast(50).map {
            mapOf(
                "id" to it.id,
                "fromStatus" to it.fromStatus.name,
                "toStatus" to it.toStatus.name,
                "timestampMs" to it.timestampMs,
                "changedBy" to it.changedBy,
                "deviceId" to it.deviceId,
                "reason" to it.reason
            )
        }
    )

    @Suppress("UNCHECKED_CAST")
    private fun parseLifecycleDoc(d: DocumentSnapshot, outletId: String): OrderLifecycleRecord? {
        if (!d.exists()) return null
        val st = LifecycleOrderStatus.fromKey(d.getString("currentStatus"))
        val closed = st.isClosedOrLocked || (d.getBoolean("isLocked") == true)
        val rawItems = d.get("items") as? List<Map<String, Any?>> ?: emptyList()
        val items = rawItems.mapIndexed { idx, m ->
            LifecycleOrderItem(
                lineId = (m["lineId"] as? String).orEmpty().ifBlank { "L_${idx}_${m["itemId"]}" },
                itemId = (m["itemId"] as? String).orEmpty(),
                name = (m["name"] as? String).orEmpty(),
                qty = (m["qty"] as? Number)?.toInt() ?: 1,
                pricePaise = (m["pricePaise"] as? Number)?.toLong() ?: 0L,
                kotBatchId = m["kotBatchId"] as? String,
                status = LifecycleItemStatus.fromKey(m["status"] as? String),
                prepEtaMins = (m["prepEtaMins"] as? Number)?.toInt() ?: 12,
                updatedAtMs = (m["updatedAtMs"] as? Number)?.toLong() ?: System.currentTimeMillis()
            )
        }
        val rawAudit = d.get("auditTrail") as? List<Map<String, Any?>> ?: emptyList()
        val audit = rawAudit.mapNotNull { m ->
            OrderStatusAuditEntry(
                id = (m["id"] as? String) ?: UUID.randomUUID().toString().take(8),
                fromStatus = LifecycleOrderStatus.fromKey(m["fromStatus"] as? String),
                toStatus = LifecycleOrderStatus.fromKey(m["toStatus"] as? String),
                timestampMs = (m["timestampMs"] as? Number)?.toLong() ?: 0L,
                changedBy = (m["changedBy"] as? String) ?: "system",
                deviceId = (m["deviceId"] as? String) ?: "POS",
                reason = (m["reason"] as? String).orEmpty()
            )
        }
        val rawTs = d.get("stageTimestamps") as? Map<String, Any?> ?: emptyMap()
        val tsMap = rawTs.mapNotNull { (k, v) -> (v as? Number)?.toLong()?.let { k to it } }.toMap()
        val updMs = d.getLong("updatedAtMs") ?: System.currentTimeMillis()
        return OrderLifecycleRecord(
            orderId = d.getString("orderId") ?: d.id,
            orderNumber = d.getString("orderNumber") ?: d.id,
            outletId = d.getString("outletId") ?: outletId,
            outletName = d.getString("outletName").orEmpty(),
            tableNo = d.getString("tableNo") ?: "COUNTER",
            channel = OrderChannel.fromKey(d.getString("channel")),
            guestName = d.getString("guestName") ?: "Guest",
            trackingToken = d.getString("trackingToken").orEmpty(),
            shortCode = d.getString("shortCode").orEmpty(),
            currentStatus = st,
            items = items,
            billId = d.getString("billId"),
            billStatus = d.getString("billStatus") ?: "NONE",
            grandTotalPaise = d.getLong("grandTotalPaise") ?: 0L,
            paidPaise = d.getLong("paidPaise") ?: 0L,
            stageTimestamps = tsMap,
            auditTrail = audit,
            isLive = !closed && (d.getBoolean("isLive") ?: true),
            trackingActive = !closed && (d.getBoolean("trackingActive") ?: true),
            canTrack = d.getBoolean("canTrack") ?: true,
            isLocked = closed,
            paidAtMs = d.getLong("paidAtMs"),
            closedAtMs = d.getLong("closedAtMs") ?: if (closed) updMs else null,
            linkExpiryHours = (d.getLong("linkExpiryHours") ?: 18L).toInt(),
            estimatedRemainingMins = if (closed) 0 else (d.getLong("estimatedRemainingMins") ?: 0L).toInt(),
            version = d.getLong("version") ?: 1L,
            updatedAtMs = updMs
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseKotAsLifecycle(d: DocumentSnapshot, outletId: String): OrderLifecycleRecord? {
        if (!d.exists()) return null
        val kotStatusStr = (d.getString("status") ?: "NEW").uppercase()
        val orderStateStr = (d.getString("orderState") ?: "").uppercase()
        val st = when {
            orderStateStr == "COMPLETED" || orderStateStr == "SETTLED" -> LifecycleOrderStatus.COMPLETED
            orderStateStr == "PAID" -> LifecycleOrderStatus.PAID
            orderStateStr == "PARTIALLY_PAID" -> LifecycleOrderStatus.PARTIALLY_PAID
            orderStateStr == "BILLED" || orderStateStr == "BILL_GENERATED" -> LifecycleOrderStatus.BILL_GENERATED
            kotStatusStr == "VOID" || kotStatusStr == "VOIDED" -> LifecycleOrderStatus.VOIDED
            kotStatusStr == "CANCELLED" -> LifecycleOrderStatus.CANCELLED
            kotStatusStr == "COMPLETED" || kotStatusStr == "SERVED" -> LifecycleOrderStatus.SERVED
            kotStatusStr == "READY" -> LifecycleOrderStatus.READY
            kotStatusStr == "PREPARING" || kotStatusStr == "ACTIVE" -> LifecycleOrderStatus.PREPARING
            else -> LifecycleOrderStatus.KOT_SENT
        }
        val closed = st.isClosedOrLocked
        val updMs = d.getTimestamp("updatedAt")?.toDate()?.time
            ?: d.getTimestamp("timestamp")?.toDate()?.time
            ?: System.currentTimeMillis()
        val rawItems = d.get("items") as? List<Map<String, Any?>> ?: emptyList()
        val items = rawItems.mapIndexed { idx, m ->
            val explicitItemSt = m["status"] as? String
            val itemSt = if (!explicitItemSt.isNullOrBlank()) {
                LifecycleItemStatus.fromKey(explicitItemSt)
            } else {
                when {
                    st.order >= LifecycleOrderStatus.SERVED.order && !closed -> LifecycleItemStatus.SERVED
                    st == LifecycleOrderStatus.COMPLETED || st == LifecycleOrderStatus.PAID -> LifecycleItemStatus.SERVED
                    st == LifecycleOrderStatus.CANCELLED || st == LifecycleOrderStatus.VOIDED -> LifecycleItemStatus.CANCELLED
                    st == LifecycleOrderStatus.READY -> LifecycleItemStatus.READY
                    st == LifecycleOrderStatus.PREPARING -> LifecycleItemStatus.PREPARING
                    else -> LifecycleItemStatus.SENT_TO_KITCHEN
                }
            }
            LifecycleOrderItem(
                lineId = (m["lineKey"] as? String)?.takeIf { it.isNotBlank() } ?: "K_${d.id}_$idx",
                itemId = (m["itemId"] as? String).orEmpty(),
                name = (m["name"] as? String).orEmpty(),
                qty = (m["qty"] as? Number)?.toInt() ?: 1,
                pricePaise = (m["pricePaise"] as? Number)?.toLong() ?: 0L,
                kotBatchId = d.id,
                status = itemSt,
                updatedAtMs = updMs
            )
        }
        val total = items.filter { it.status != LifecycleItemStatus.CANCELLED }.sumOf { it.pricePaise * it.qty }
        val orderId = d.getString("orderId")?.takeIf { it.isNotBlank() } ?: d.id
        return OrderLifecycleRecord(
            orderId = orderId,
            orderNumber = orderId,
            outletId = outletId,
            tableNo = d.getString("table") ?: "COUNTER",
            channel = OrderChannel.fromKey(d.getString("channel")),
            guestName = d.getString("servedBy") ?: "Guest",
            trackingToken = d.getString("trackingToken").orEmpty(),
            shortCode = orderId.takeLast(6).uppercase(),
            currentStatus = st,
            items = items,
            grandTotalPaise = total,
            isLive = !closed,
            trackingActive = !closed,
            isLocked = closed,
            closedAtMs = d.getLong("closedAtMs") ?: if (closed) updMs else null,
            stageTimestamps = mapOf(st.name to updMs),
            estimatedRemainingMins = stateMachine.estimateEtaMins(items, st),
            updatedAtMs = updMs
        )
    }

    private data class InvoiceClosureInfo(
        val invoiceId: String,
        val invoiceNumber: String,
        val status: String,
        val grandTotalPaise: Long,
        val paidPaise: Long,
        val paidAtMs: Long?,
        val updatedAtMs: Long
    )
}
