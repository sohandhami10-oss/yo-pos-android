package com.yopos.app.data.repository

import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.yopos.app.data.remote.FirebasePaths
import com.yopos.app.domain.model.*
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.Date
import javax.inject.Inject
import javax.inject.Singleton

interface AnalyticsRepository {
    suspend fun fetchInvoicesInRange(orgId: String, outletId: String, startMs: Long, endMs: Long): List<Invoice>
    fun observeFeedback(orgId: String, outletId: String): Flow<List<FeedbackEntry>>
    fun observeAttendance(orgId: String, outletId: String): Flow<List<AttendanceRecord>>
    suspend fun fetchCustomerInvoices(orgId: String, outletId: String, customerId: String): List<Invoice>
    suspend fun adjustCustomerPoints(orgId: String, outletId: String, customerId: String, deltaPoints: Int): Result<Unit>
}

@Singleton
class AnalyticsRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore
) : AnalyticsRepository {

    private fun col(orgId: String, outletId: String, name: String) =
        firestore.collection(FirebasePaths.outletCollection(orgId, outletId, name))

    override suspend fun fetchInvoicesInRange(
        orgId: String,
        outletId: String,
        startMs: Long,
        endMs: Long
    ): List<Invoice> = runCatching {
        val snap = col(orgId, outletId, FirebasePaths.COL_INVOICES)
            .whereGreaterThanOrEqualTo("timestamp", Timestamp(Date(startMs)))
            .whereLessThanOrEqualTo("timestamp", Timestamp(Date(endMs)))
            .limit(800)
            .get()
            .await()
        snap.documents.map { d -> mapInvoiceDoc(d.id, outletId, d.data.orEmpty(), d.getTimestamp("timestamp")?.toDate()?.time) }
    }.getOrDefault(emptyList())

    override fun observeFeedback(orgId: String, outletId: String): Flow<List<FeedbackEntry>> = callbackFlow {
        val reg = col(orgId, outletId, FirebasePaths.COL_FEEDBACK)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(60)
            .addSnapshotListener { snap, _ ->
                snap ?: return@addSnapshotListener
                val list = snap.documents.map { d ->
                    FeedbackEntry(
                        id = d.id,
                        outletId = outletId,
                        invoiceId = d.getString("invoiceId") ?: d.getString("invoiceNumber") ?: "",
                        guestName = d.getString("customerName") ?: d.getString("guestName") ?: "Guest",
                        rating = (d.getLong("rating") ?: 5L).toInt(),
                        comment = d.getString("comment") ?: "",
                        createdAtMs = d.getTimestamp("createdAt")?.toDate()?.time
                            ?: d.getLong("createdAtMs")
                            ?: System.currentTimeMillis()
                    )
                }
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    override fun observeAttendance(orgId: String, outletId: String): Flow<List<AttendanceRecord>> = callbackFlow {
        val reg = col(orgId, outletId, FirebasePaths.COL_ATTENDANCE)
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .limit(150)
            .addSnapshotListener { snap, _ ->
                snap ?: return@addSnapshotListener
                val list = snap.documents.map { d ->
                    val inMs = (d.getLong("clockInMs") ?: 0L).takeIf { it > 0L }
                        ?: d.getTimestamp("checkIn")?.toDate()?.time
                    val outMs = (d.getLong("clockOutMs") ?: 0L).takeIf { it > 0L }
                        ?: d.getTimestamp("checkOut")?.toDate()?.time
                    AttendanceRecord(
                        id = d.id,
                        outletId = outletId,
                        staffUid = d.getString("uid") ?: d.getString("staffUid") ?: "",
                        staffName = d.getString("name") ?: d.getString("staffName") ?: "Staff",
                        date = d.getString("date") ?: "",
                        status = d.getString("status") ?: "PRESENT",
                        checkInMs = inMs,
                        checkOutMs = outMs,
                        updatedAtMs = d.getTimestamp("updatedAt")?.toDate()?.time ?: System.currentTimeMillis()
                    )
                }
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    override suspend fun fetchCustomerInvoices(
        orgId: String,
        outletId: String,
        customerId: String
    ): List<Invoice> = runCatching {
        val snap = col(orgId, outletId, FirebasePaths.COL_INVOICES)
            .whereEqualTo("customerId", customerId)
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .limit(50)
            .get()
            .await()
        snap.documents.map { d -> mapInvoiceDoc(d.id, outletId, d.data.orEmpty(), d.getTimestamp("timestamp")?.toDate()?.time) }
    }.getOrDefault(emptyList())

    override suspend fun adjustCustomerPoints(
        orgId: String,
        outletId: String,
        customerId: String,
        deltaPoints: Int
    ): Result<Unit> = runCatching {
        col(orgId, outletId, FirebasePaths.COL_CUSTOMERS)
            .document(customerId)
            .update("loyaltyPoints", FieldValue.increment(deltaPoints.toLong()))
            .await()
        Unit
    }

    @Suppress("UNCHECKED_CAST")
    private fun mapInvoiceDoc(id: String, outletId: String, data: Map<String, Any>, tsMs: Long?): Invoice {
        val rawItems = data["items"] as? List<Map<String, Any?>> ?: emptyList()
        val items = rawItems.map { m ->
            CartItem(
                itemId = m["id"] as? String ?: m["itemId"] as? String ?: "",
                name = m["name"] as? String ?: "",
                category = m["category"] as? String ?: "General",
                pricePaise = (m["pricePaise"] as? Number)?.toLong() ?: 0L,
                qty = (m["qty"] as? Number)?.toInt() ?: 1
            )
        }
        val rawPayments = data["payments"] as? List<Map<String, Any?>> ?: emptyList()
        val payments = rawPayments.map { p ->
            PaymentEntry(
                id = p["id"] as? String ?: "",
                method = p["method"] as? String ?: "CASH",
                amountPaise = (p["amountPaise"] as? Number)?.toLong() ?: 0L,
                paidBy = p["paidBy"] as? String ?: ""
            )
        }
        return Invoice(
            id = id,
            outletId = outletId,
            invoiceNumber = data["invoiceNumber"] as? String ?: id,
            orderId = data["orderId"] as? String,
            table = data["table"] as? String,
            channel = OrderChannel.fromKey(data["channel"] as? String),
            items = items,
            subtotalPaise = (data["subtotalPaise"] as? Number)?.toLong() ?: 0L,
            discountPaise = (data["discountPaise"] as? Number)?.toLong() ?: 0L,
            taxPaise = (data["totalTaxPaise"] as? Number)?.toLong() ?: (data["taxPaise"] as? Number)?.toLong() ?: 0L,
            serviceChargePaise = (data["serviceChargePaise"] as? Number)?.toLong() ?: 0L,
            packagingPaise = (data["packagingPaise"] as? Number)?.toLong() ?: 0L,
            deliveryPaise = (data["deliveryPaise"] as? Number)?.toLong() ?: 0L,
            tipPaise = (data["tipPaise"] as? Number)?.toLong() ?: 0L,
            grandTotalPaise = (data["grandTotalPaise"] as? Number)?.toLong() ?: 0L,
            paidAmountPaise = (data["paidAmountPaise"] as? Number)?.toLong() ?: 0L,
            remainingPaise = (data["remainingPaise"] as? Number)?.toLong() ?: 0L,
            status = BillStatus.fromKey(data["status"] as? String),
            paymentMethod = data["paymentMethod"] as? String ?: "",
            payments = payments,
            customerId = data["customerId"] as? String,
            customerName = data["customerName"] as? String,
            customerPhone = data["customerPhone"] as? String,
            createdBy = (data["createdBy"] as? String)?.takeIf { it.isNotBlank() }
                ?: (data["servedBy"] as? String)
                ?: "",
            timestampMs = tsMs ?: System.currentTimeMillis()
        )
    }
}
