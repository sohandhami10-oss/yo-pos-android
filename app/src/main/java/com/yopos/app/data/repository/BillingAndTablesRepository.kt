package com.yopos.app.data.repository

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.gson.Gson
import com.yopos.app.data.local.dao.PosDao
import com.yopos.app.data.local.entities.InvoiceEntity
import com.yopos.app.data.local.entities.TableEntity
import com.yopos.app.data.remote.FirebasePaths
import com.yopos.app.domain.model.*
import kotlinx.coroutines.tasks.await
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

interface BillingAndTablesRepository {
    suspend fun addTable(orgId: String, outletId: String, name: String, section: String, capacity: Int): Result<Unit>
    suspend fun updateTableStatus(orgId: String, outletId: String, tableId: String, status: TableStatus): Result<Unit>
    suspend fun transferOrMergeTables(
        orgId: String,
        outletId: String,
        fromTable: TableInfo,
        toTable: TableInfo,
        merge: Boolean
    ): Result<Unit>

    suspend fun recordPayment(
        orgId: String,
        outletId: String,
        invoice: Invoice,
        method: String,
        amountPaise: Long,
        reference: String,
        tableId: String?,
        operator: OperatorContext,
        isOnline: Boolean
    ): Result<Invoice>

    suspend fun issueCreditNote(
        orgId: String,
        outletId: String,
        invoice: Invoice,
        refundPaise: Long,
        reason: String,
        operator: OperatorContext,
        isOnline: Boolean
    ): Result<Unit>

    suspend fun voidInvoice(
        orgId: String,
        outletId: String,
        invoice: Invoice,
        reason: String,
        operator: OperatorContext
    ): Result<Unit>
}

@Singleton
class BillingAndTablesRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val posDao: PosDao,
    private val outboxRepository: OutboxRepository,
    private val outboxSyncManager: OutboxSyncManager
) : BillingAndTablesRepository {

    private val gson = Gson()

    override suspend fun addTable(
        orgId: String,
        outletId: String,
        name: String,
        section: String,
        capacity: Int
    ): Result<Unit> = runCatching {
        val cleanName = name.trim().uppercase()
        require(cleanName.isNotEmpty()) { "Table name required" }
        val docRef = firestore.collection(FirebasePaths.outletCollection(orgId, outletId, FirebasePaths.COL_TABLES))
            .document()
        val data = mapOf(
            "name" to cleanName,
            "floor" to section.ifBlank { "Main Hall" },
            "zone" to section.ifBlank { "Main Hall" },
            "capacity" to capacity.coerceAtLeast(1),
            "status" to "FREE",
            "billPrinted" to false
        )
        posDao.upsertTables(
            listOf(
                TableEntity(
                    id = docRef.id,
                    outletId = outletId,
                    name = cleanName,
                    section = section.ifBlank { "Main Hall" },
                    capacity = capacity.coerceAtLeast(1),
                    status = "FREE",
                    billPrinted = false
                )
            )
        )
        docRef.set(data).await()
        Unit
    }

    override suspend fun updateTableStatus(
        orgId: String,
        outletId: String,
        tableId: String,
        status: TableStatus
    ): Result<Unit> = runCatching {
        val billPrinted = status == TableStatus.BILL_PRINTED
        val occupiedSince = if (status == TableStatus.OCCUPIED) System.currentTimeMillis() else null
        posDao.updateTableStatus(tableId, status.key, billPrinted, occupiedSince)
        firestore.collection(FirebasePaths.outletCollection(orgId, outletId, FirebasePaths.COL_TABLES))
            .document(tableId)
            .update(
                mapOf(
                    "status" to status.key,
                    "billPrinted" to billPrinted,
                    "occupiedSince" to if (status == TableStatus.OCCUPIED) FieldValue.serverTimestamp() else null
                )
            )
            .await()
        Unit
    }

    override suspend fun transferOrMergeTables(
        orgId: String,
        outletId: String,
        fromTable: TableInfo,
        toTable: TableInfo,
        merge: Boolean
    ): Result<Unit> = runCatching {
        require(fromTable.name != toTable.name) { "Select two different tables" }
        fun col(c: String) = firestore.collection(FirebasePaths.outletCollection(orgId, outletId, c))

        val srcSnap = col(FirebasePaths.COL_ORDERS).document(fromTable.name).get().await()
        require(srcSnap.exists()) { "No active order on ${fromTable.name}" }
        val dstSnap = col(FirebasePaths.COL_ORDERS).document(toTable.name).get().await()

        @Suppress("UNCHECKED_CAST")
        val srcItems = srcSnap.get("items") as? List<Map<String, Any?>> ?: emptyList()
        @Suppress("UNCHECKED_CAST")
        val dstItems = if (dstSnap.exists()) (dstSnap.get("items") as? List<Map<String, Any?>> ?: emptyList()) else emptyList()

        val finalItems = if (merge) dstItems + srcItems else srcItems
        val targetOrderId = (dstSnap.getString("orderId").takeIf { merge } ?: srcSnap.getString("orderId"))
            ?: "ORD-${System.currentTimeMillis()}"

        val batch = firestore.batch()
        batch.set(
            col(FirebasePaths.COL_ORDERS).document(toTable.name),
            mapOf(
                "outletId" to outletId,
                "orderId" to targetOrderId,
                "table" to toTable.name,
                "status" to (srcSnap.getString("status") ?: "SENT_TO_KITCHEN"),
                "channel" to "DINE_IN",
                "items" to finalItems,
                "updatedAt" to FieldValue.serverTimestamp()
            ),
            SetOptions.merge()
        )
        batch.delete(col(FirebasePaths.COL_ORDERS).document(fromTable.name))
        batch.update(
            col(FirebasePaths.COL_TABLES).document(fromTable.id),
            mapOf("status" to "FREE", "billPrinted" to false, "occupiedSince" to null)
        )
        batch.update(
            col(FirebasePaths.COL_TABLES).document(toTable.id),
            mapOf("status" to "OCCUPIED", "occupiedSince" to FieldValue.serverTimestamp())
        )
        batch.commit().await()
        Unit
    }

    override suspend fun recordPayment(
        orgId: String,
        outletId: String,
        invoice: Invoice,
        method: String,
        amountPaise: Long,
        reference: String,
        tableId: String?,
        operator: OperatorContext,
        isOnline: Boolean
    ): Result<Invoice> = runCatching {
        require(amountPaise > 0L) { "Payment amount must be greater than 0" }
        val payId = "PAY-${UUID.randomUUID().toString().take(8)}"
        val nowMs = System.currentTimeMillis()
        val entry = PaymentEntry(
            id = payId,
            method = method.uppercase(),
            amountPaise = amountPaise,
            reference = reference,
            paidBy = operator.email,
            timestampMs = nowMs
        )
        val nextPayments = invoice.payments + entry
        val nextPaid = nextPayments.sumOf { it.amountPaise }
        val nextRem = (invoice.grandTotalPaise - nextPaid).coerceAtLeast(0L)
        val isFullyPaid = nextRem <= 0L
        val methods = nextPayments.map { it.method }.distinct()
        val combinedMethod = if (methods.size > 1) "SPLIT" else (methods.firstOrNull() ?: method)
        val nextStatus = if (isFullyPaid) BillStatus.PAID else BillStatus.PARTIALLY_PAID

        val updatedInvoice = invoice.copy(
            payments = nextPayments,
            paidAmountPaise = nextPaid,
            remainingPaise = nextRem,
            status = nextStatus,
            paymentMethod = combinedMethod
        )

        // Optimistic Room update
        posDao.upsertInvoice(
            InvoiceEntity(
                id = updatedInvoice.id,
                outletId = outletId,
                invoiceNumber = updatedInvoice.invoiceNumber,
                orderId = updatedInvoice.orderId,
                table = updatedInvoice.table,
                channel = updatedInvoice.channel.key,
                items = updatedInvoice.items,
                subtotalPaise = updatedInvoice.subtotalPaise,
                discountPaise = updatedInvoice.discountPaise,
                taxPaise = updatedInvoice.taxPaise,
                serviceChargePaise = updatedInvoice.serviceChargePaise,
                packagingPaise = updatedInvoice.packagingPaise,
                deliveryPaise = updatedInvoice.deliveryPaise,
                tipPaise = updatedInvoice.tipPaise,
                grandTotalPaise = updatedInvoice.grandTotalPaise,
                paidAmountPaise = updatedInvoice.paidAmountPaise,
                remainingPaise = updatedInvoice.remainingPaise,
                status = updatedInvoice.status.key,
                paymentMethod = updatedInvoice.paymentMethod,
                payments = updatedInvoice.payments,
                customerId = updatedInvoice.customerId,
                customerName = updatedInvoice.customerName,
                customerPhone = updatedInvoice.customerPhone,
                createdBy = updatedInvoice.createdBy,
                timestampMs = updatedInvoice.timestampMs
            )
        )
        if (isFullyPaid && invoice.channel == OrderChannel.DINE_IN && !tableId.isNullOrBlank()) {
            posDao.updateTableStatus(tableId, "FREE", false, null)
        }

        val payload = gson.toJson(
            mapOf(
                "invoiceId" to invoice.id,
                "channel" to invoice.channel.key,
                "tableId" to tableId,
                "paymentEntry" to mapOf(
                    "id" to entry.id,
                    "method" to entry.method,
                    "amountPaise" to entry.amountPaise,
                    "reference" to entry.reference,
                    "paidBy" to entry.paidBy,
                    "timestampMs" to entry.timestampMs
                )
            )
        )
        outboxRepository.enqueue(orgId, outletId, OutboxOpType.PAYMENT, payload)
        if (isOnline) {
            val (_, failed) = outboxSyncManager.syncPendingOps()
            if (failed > 0) outboxSyncManager.scheduleBackgroundSync()
        } else {
            outboxSyncManager.scheduleBackgroundSync()
        }
        updatedInvoice
    }

    override suspend fun issueCreditNote(
        orgId: String,
        outletId: String,
        invoice: Invoice,
        refundPaise: Long,
        reason: String,
        operator: OperatorContext,
        isOnline: Boolean
    ): Result<Unit> = runCatching {
        require(refundPaise in 1..invoice.grandTotalPaise) { "Invalid refund amount" }
        val cnId = "CN-${System.currentTimeMillis().toString().takeLast(6)}"
        val payload = gson.toJson(
            mapOf(
                "cnId" to cnId,
                "invoiceId" to invoice.id,
                "refundPaise" to refundPaise,
                "reason" to reason,
                "issuedBy" to operator.email
            )
        )
        outboxRepository.enqueue(orgId, outletId, OutboxOpType.CREDIT_NOTE, payload)
        if (isOnline) {
            outboxSyncManager.syncPendingOps()
        } else {
            outboxSyncManager.scheduleBackgroundSync()
        }
    }

    override suspend fun voidInvoice(
        orgId: String,
        outletId: String,
        invoice: Invoice,
        reason: String,
        operator: OperatorContext
    ): Result<Unit> = runCatching {
        firestore.collection(FirebasePaths.outletCollection(orgId, outletId, FirebasePaths.COL_INVOICES))
            .document(invoice.id)
            .update(
                mapOf(
                    "status" to BillStatus.VOIDED_REOPENED.key,
                    "voidReason" to reason,
                    "reopenedBy" to operator.email,
                    "reopenedAt" to FieldValue.serverTimestamp()
                )
            )
            .await()
        Unit
    }
}
