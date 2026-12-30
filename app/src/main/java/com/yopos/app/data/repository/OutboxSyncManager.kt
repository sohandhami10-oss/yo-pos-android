package com.yopos.app.data.repository

import android.content.Context
import androidx.work.*
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.yopos.app.data.local.entities.OutboxOpEntity
import com.yopos.app.data.remote.FirebasePaths
import com.yopos.app.domain.usecase.BusinessRules
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class OutboxSyncManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val outboxRepository: OutboxRepository,
    private val firestore: FirebaseFirestore
) {
    private val gson = Gson()
    private val mapType = object : TypeToken<Map<String, Any?>>() {}.type

    fun scheduleBackgroundSync() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val req = OneTimeWorkRequestBuilder<OutboxSyncWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork("yopos_outbox_sync", ExistingWorkPolicy.KEEP, req)
    }

    suspend fun syncPendingOps(): Pair<Int, Int> {
        val pending = outboxRepository.getPendingOps()
        var synced = 0
        var failed = 0
        for (op in pending) {
            try {
                executeIdempotentOp(op)
                outboxRepository.markSynced(op.opId)
                synced++
            } catch (e: Exception) {
                failed++
                val isPermanent = (e as? FirebaseFirestoreException)?.code ==
                    FirebaseFirestoreException.Code.PERMISSION_DENIED
                outboxRepository.markFailed(op.opId, e.message ?: "Sync error", isPermanent)
            }
        }
        return synced to failed
    }

    @Suppress("UNCHECKED_CAST")
    suspend fun executeIdempotentOp(op: OutboxOpEntity) {
        val payload: Map<String, Any?> = gson.fromJson(op.payloadJson, mapType) ?: emptyMap()
        val opDocRef = firestore.collection(
            FirebasePaths.outletCollection(op.orgId, op.outletId, FirebasePaths.COL_PROCESSED_OPS)
        ).document(op.opId)

        fun outletCol(col: String) =
            firestore.collection(FirebasePaths.outletCollection(op.orgId, op.outletId, col))

        firestore.runTransaction { tx ->
            val existingOp = tx.get(opDocRef)
            if (existingOp.exists()) return@runTransaction null

            when (op.type) {
                "KOT" -> {
                    val kotId = payload["kotId"] as? String ?: return@runTransaction null
                    val kotPayload = (payload["kotPayload"] as? Map<String, Any?>)?.toMutableMap()
                        ?: mutableMapOf()
                    kotPayload["outletId"] = op.outletId
                    kotPayload["timestamp"] = FieldValue.serverTimestamp()

                    val tableId = payload["tableId"] as? String
                    val deductions = payload["stockDeductions"] as? List<Map<String, Any?>> ?: emptyList()

                    val stockSnaps = deductions.mapNotNull { d ->
                        val col = d["col"] as? String ?: return@mapNotNull null
                        val id = d["id"] as? String ?: return@mapNotNull null
                        val delta = (d["delta"] as? Number)?.toDouble() ?: 0.0
                        val ref = outletCol(col).document(id)
                        Triple(ref, tx.get(ref), delta)
                    }

                    tx.set(outletCol(FirebasePaths.COL_KOT_TICKETS).document(kotId), kotPayload, SetOptions.merge())
                    stockSnaps.forEach { (ref, snap, delta) ->
                        if (snap.exists()) {
                            val cur = snap.getDouble("stockQty") ?: 0.0
                            tx.update(ref, "stockQty", (cur - delta).coerceAtLeast(0.0))
                        }
                    }
                    if (!tableId.isNullOrBlank()) {
                        tx.update(
                            outletCol(FirebasePaths.COL_TABLES).document(tableId),
                            mapOf("status" to "OCCUPIED", "billPrinted" to false)
                        )
                    }
                }

                "INVOICE_SETTLE_BUNDLE" -> {
                    val invoiceId = payload["invoiceId"] as? String ?: return@runTransaction null
                    val prefix = payload["prefix"] as? String ?: "YO/26-27"
                    val tableName = payload["tableName"] as? String
                    val tableId = payload["tableId"] as? String
                    val invoiceData = (payload["invoiceData"] as? Map<String, Any?>)?.toMutableMap()
                        ?: mutableMapOf()

                    val seqDocId = prefix.replace("/", "-")
                    val seqRef = outletCol(FirebasePaths.COL_INVOICE_SEQUENCES).document(seqDocId)
                    val seqSnap = tx.get(seqRef)
                    val invRef = outletCol(FirebasePaths.COL_INVOICES).document(invoiceId)
                    val invSnap = tx.get(invRef)

                    val deductions = payload["stockDeductions"] as? List<Map<String, Any?>> ?: emptyList()
                    val stockSnaps = deductions.mapNotNull { d ->
                        val col = d["col"] as? String ?: return@mapNotNull null
                        val id = d["id"] as? String ?: return@mapNotNull null
                        val delta = (d["delta"] as? Number)?.toDouble() ?: 0.0
                        val ref = outletCol(col).document(id)
                        Triple(ref, tx.get(ref), delta)
                    }

                    val couponDelta = payload["couponDelta"] as? Map<String, Any?>
                    val cpnId = couponDelta?.get("couponId") as? String
                    val cpnRef = cpnId?.let { outletCol(FirebasePaths.COL_COUPONS).document(it) }
                    val cpnSnap = cpnRef?.let { tx.get(it) }

                    val loyaltyDelta = payload["loyaltyDelta"] as? Map<String, Any?>
                    val custId = loyaltyDelta?.get("customerId") as? String
                    val custRef = custId?.let { outletCol(FirebasePaths.COL_CUSTOMERS).document(it) }
                    val custSnap = custRef?.let { tx.get(it) }

                    if (!invSnap.exists()) {
                        val curSeq = seqSnap.getLong("current") ?: 0L
                        val nextSeq = curSeq + 1L
                        val existingInvNum = invoiceData["invoiceNumber"] as? String ?: ""
                        val finalInvNum = if (existingInvNum.isNotBlank() && !existingInvNum.contains("OFF-")) {
                            existingInvNum
                        } else {
                            BusinessRules.formatInvoiceNumber(prefix, nextSeq)
                        }
                        tx.set(seqRef, mapOf("current" to maxOf(nextSeq, curSeq)))
                        invoiceData["outletId"] = op.outletId
                        invoiceData["invoiceNumber"] = finalInvNum
                        invoiceData["timestamp"] = FieldValue.serverTimestamp()
                        tx.set(invRef, invoiceData)
                    }

                    if (!tableName.isNullOrBlank()) {
                        tx.delete(outletCol(FirebasePaths.COL_ORDERS).document(tableName))
                    }
                    if (!tableId.isNullOrBlank()) {
                        tx.update(
                            outletCol(FirebasePaths.COL_TABLES).document(tableId),
                            mapOf("status" to "BILL_PRINTED", "billPrinted" to true)
                        )
                    }
                    stockSnaps.forEach { (ref, snap, delta) ->
                        if (snap.exists()) {
                            val cur = snap.getDouble("stockQty") ?: 0.0
                            tx.update(ref, "stockQty", (cur - delta).coerceAtLeast(0.0))
                        }
                    }
                    if (cpnRef != null && cpnSnap?.exists() == true && couponDelta != null) {
                        val discP = (couponDelta["discountPaise"] as? Number)?.toLong() ?: 0L
                        val grandP = (couponDelta["grandTotalPaise"] as? Number)?.toLong() ?: 0L
                        val upd = mutableMapOf<String, Any>(
                            "usedCount" to FieldValue.increment(1L),
                            "totalDiscountPaise" to FieldValue.increment(discP),
                            "totalRevenuePaise" to FieldValue.increment(grandP)
                        )
                        if (!custId.isNullOrBlank()) {
                            upd["customerUses.$custId"] = FieldValue.increment(1L)
                        }
                        tx.update(cpnRef, upd)
                    }
                    if (custRef != null && custSnap?.exists() == true && loyaltyDelta != null) {
                        val spent = (loyaltyDelta["spentPaise"] as? Number)?.toLong() ?: 0L
                        val earned = (loyaltyDelta["earnedPoints"] as? Number)?.toLong() ?: 0L
                        val redeemed = (loyaltyDelta["redeemedPoints"] as? Number)?.toLong() ?: 0L
                        tx.update(
                            custRef,
                            mapOf(
                                "visits" to FieldValue.increment(1L),
                                "totalSpentPaise" to FieldValue.increment(spent),
                                "loyaltyPoints" to FieldValue.increment(earned - redeemed),
                                "lastVisit" to FieldValue.serverTimestamp()
                            )
                        )
                    }
                }

                "PAYMENT" -> {
                    val invoiceId = payload["invoiceId"] as? String ?: return@runTransaction null
                    val paymentEntry = payload["paymentEntry"] as? Map<String, Any?> ?: return@runTransaction null
                    val channel = payload["channel"] as? String ?: "DINE_IN"
                    val tableId = payload["tableId"] as? String

                    val invRef = outletCol(FirebasePaths.COL_INVOICES).document(invoiceId)
                    val invSnap = tx.get(invRef)
                    if (!invSnap.exists()) throw IllegalStateException("Invoice not yet synced")

                    val grandTotal = invSnap.getLong("grandTotalPaise") ?: 0L
                    val existingPayments = (invSnap.get("payments") as? List<Map<String, Any?>>).orEmpty()
                    val payId = paymentEntry["id"] as? String
                    if (payId != null && existingPayments.any { it["id"] == payId }) {
                        return@runTransaction null
                    }

                    val nextPayments = existingPayments + paymentEntry
                    val nextPaid = nextPayments.sumOf { (it["amountPaise"] as? Number)?.toLong() ?: 0L }
                    val nextRem = (grandTotal - nextPaid).coerceAtLeast(0L)
                    val isFullyPaid = nextRem <= 0L
                    val methods = nextPayments.mapNotNull { it["method"] as? String }.distinct()
                    val combinedMethod = if (methods.size > 1) "SPLIT" else (methods.firstOrNull() ?: "CASH")
                    val nextStatus = if (isFullyPaid) "PAID" else "PARTIALLY_PAID"

                    val upd = mutableMapOf<String, Any?>(
                        "payments" to nextPayments,
                        "paidAmountPaise" to nextPaid,
                        "remainingPaise" to nextRem,
                        "status" to nextStatus,
                        "orderState" to nextStatus,
                        "paymentMethod" to combinedMethod,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    if (isFullyPaid) {
                        upd["paidAt"] = FieldValue.serverTimestamp()
                        upd["summarySettled"] = true
                    }
                    tx.update(invRef, upd)

                    // Keep single-source-of-truth orderTracking doc synchronized atomically
                    val trackOrderId = invSnap.getString("orderId")?.takeIf { it.isNotBlank() } ?: invoiceId
                    val nowMs = System.currentTimeMillis()
                    tx.set(
                        outletCol(FirebasePaths.COL_ORDER_TRACKING).document(trackOrderId),
                        mapOf(
                            "orderId" to trackOrderId,
                            "billId" to invoiceId,
                            "billStatus" to nextStatus,
                            "currentStatus" to if (isFullyPaid) "COMPLETED" else "PARTIALLY_PAID",
                            "grandTotalPaise" to grandTotal,
                            "paidPaise" to nextPaid,
                            "isLive" to !isFullyPaid,
                            "trackingActive" to !isFullyPaid,
                            "isLocked" to isFullyPaid,
                            "paidAtMs" to if (isFullyPaid) nowMs else null,
                            "closedAtMs" to if (isFullyPaid) nowMs else null,
                            "estimatedRemainingMins" to 0,
                            "updatedAtMs" to nowMs
                        ),
                        SetOptions.merge()
                    )

                    if (isFullyPaid) {
                        val tableName = invSnap.getString("table")
                        if (channel == "DINE_IN" && !tableId.isNullOrBlank()) {
                            tx.update(
                                outletCol(FirebasePaths.COL_TABLES).document(tableId),
                                mapOf("status" to "FREE", "billPrinted" to false, "occupiedSince" to null)
                            )
                        }
                        if (!tableName.isNullOrBlank()) {
                            tx.delete(outletCol(FirebasePaths.COL_ORDERS).document(tableName))
                        }
                    }
                }

                "CREDIT_NOTE" -> {
                    val cnId = payload["cnId"] as? String ?: return@runTransaction null
                    val invoiceId = payload["invoiceId"] as? String ?: return@runTransaction null
                    val refundPaise = (payload["refundPaise"] as? Number)?.toLong() ?: 0L
                    val reason = payload["reason"] as? String ?: "Refund"
                    val issuedBy = payload["issuedBy"] as? String ?: ""

                    val invRef = outletCol(FirebasePaths.COL_INVOICES).document(invoiceId)
                    val invSnap = tx.get(invRef)
                    if (!invSnap.exists()) throw IllegalStateException("Invoice not found")

                    val invNum = invSnap.getString("invoiceNumber") ?: invoiceId
                    tx.set(
                        outletCol(FirebasePaths.COL_CREDIT_NOTES).document(cnId),
                        mapOf(
                            "originalInvoiceNumber" to invNum,
                            "originalInvoiceId" to invoiceId,
                            "refundAmountPaise" to refundPaise,
                            "reason" to reason,
                            "issuedBy" to issuedBy,
                            "timestamp" to FieldValue.serverTimestamp()
                        )
                    )
                }

                "VOID_ORDER" -> {
                    val table = payload["table"] as? String
                    val tableId = payload["tableId"] as? String
                    val channel = payload["channel"] as? String ?: "DINE_IN"
                    val reason = payload["reason"] as? String ?: "Voided"
                    val kotIds = payload["kotIds"] as? List<String> ?: emptyList()

                    if (!table.isNullOrBlank()) {
                        tx.delete(outletCol(FirebasePaths.COL_ORDERS).document(table))
                    }
                    if (channel == "DINE_IN" && !tableId.isNullOrBlank()) {
                        tx.update(
                            outletCol(FirebasePaths.COL_TABLES).document(tableId),
                            mapOf("status" to "FREE", "billPrinted" to false, "occupiedSince" to null)
                        )
                    }
                    kotIds.forEach { kid ->
                        val nowMs = System.currentTimeMillis()
                        tx.update(
                            outletCol(FirebasePaths.COL_KOT_TICKETS).document(kid),
                            mapOf(
                                "status" to "VOID",
                                "orderState" to "VOIDED",
                                "isLive" to false,
                                "trackingActive" to false,
                                "closedAtMs" to nowMs,
                                "voidReason" to reason,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        )
                        tx.set(
                            outletCol(FirebasePaths.COL_ORDER_TRACKING).document(kid),
                            mapOf(
                                "orderId" to kid,
                                "currentStatus" to "VOIDED",
                                "billStatus" to "VOIDED",
                                "isLive" to false,
                                "trackingActive" to false,
                                "isLocked" to true,
                                "closedAtMs" to nowMs,
                                "estimatedRemainingMins" to 0,
                                "updatedAtMs" to nowMs
                            ),
                            SetOptions.merge()
                        )
                    }
                }
            }

            tx.set(
                opDocRef,
                mapOf(
                    "opId" to op.opId,
                    "type" to op.type,
                    "outletId" to op.outletId,
                    "processedAt" to FieldValue.serverTimestamp()
                )
            )
            null
        }.await()
    }
}
