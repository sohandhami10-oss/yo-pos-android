package com.yopos.app.data.repository

import com.google.firebase.firestore.FirebaseFirestore
import com.google.gson.Gson
import com.yopos.app.data.local.dao.CoreDao
import com.yopos.app.data.local.entities.OutletConfigEntity
import com.yopos.app.data.remote.FirebasePaths
import com.yopos.app.domain.model.OutletConfig
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

interface OutletRepository {
    fun observeOutletConfig(orgId: String, outletId: String, fallbackName: String): Flow<OutletConfig>
}

@Singleton
class OutletRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val coreDao: CoreDao
) : OutletRepository {

    private val gson = Gson()

    override fun observeOutletConfig(
        orgId: String,
        outletId: String,
        fallbackName: String
    ): Flow<OutletConfig> = callbackFlow {
        val docRef = firestore.collection(
            FirebasePaths.outletCollection(orgId, outletId, FirebasePaths.COL_SETTINGS)
        ).document(FirebasePaths.DOC_CONFIG)

        val reg = docRef.addSnapshotListener { snap, err ->
            if (err != null) {
                trySend(OutletConfig(resName = fallbackName.ifBlank { "YO POS" }))
                return@addSnapshotListener
            }
            val data = snap?.data
            val cfg = if (data != null) {
                val normalized = data.toMutableMap()
                if (!normalized.containsKey("showQrOnInvoicePreview") && normalized.containsKey("showQrInPreview")) {
                    normalized["showQrOnInvoicePreview"] = normalized["showQrInPreview"]
                }
                if (!normalized.containsKey("showQrOnPrintedBill") && normalized.containsKey("showQrOnInvoice")) {
                    normalized["showQrOnPrintedBill"] = normalized["showQrOnInvoice"]
                }
                if (!normalized.containsKey("showUpiOnBill") && normalized.containsKey("showUpiIdOnBill")) {
                    normalized["showUpiOnBill"] = normalized["showUpiIdOnBill"]
                }
                if (!normalized.containsKey("invoiceTemplate") && normalized.containsKey("invoiceFormatTemplate")) {
                    normalized["invoiceTemplate"] = normalized["invoiceFormatTemplate"]
                }
                if (!normalized.containsKey("showRatingQrOnPaidBill") && normalized.containsKey("feedbackQrEnabled")) {
                    normalized["showRatingQrOnPaidBill"] = normalized["feedbackQrEnabled"]
                }
                if ((normalized["ratingQrUrl"] as? String).isNullOrBlank() && !(normalized["feedbackUrl"] as? String).isNullOrBlank()) {
                    normalized["ratingQrUrl"] = normalized["feedbackUrl"]
                }
                if (!normalized.containsKey("billCopies") && normalized.containsKey("billPrintCopies")) {
                    normalized["billCopies"] = normalized["billPrintCopies"]
                }
                if (!normalized.containsKey("kotCopies") && normalized.containsKey("kotPrintCopies")) {
                    normalized["kotCopies"] = normalized["kotPrintCopies"]
                }
                if (!normalized.containsKey("openDrawerOnCash") && normalized.containsKey("openDrawerOnCashPay")) {
                    normalized["openDrawerOnCash"] = normalized["openDrawerOnCashPay"]
                }
                if (!normalized.containsKey("autoReconnectPrinter") && normalized.containsKey("printerAutoReconnect")) {
                    normalized["autoReconnectPrinter"] = normalized["printerAutoReconnect"]
                }
                if (!normalized.containsKey("kdsVolumePercent") && normalized.containsKey("kdsSoundVolume")) {
                    normalized["kdsVolumePercent"] = normalized["kdsSoundVolume"]
                }
                if (!normalized.containsKey("notifySelfOrder") && normalized.containsKey("notifySelfOrderSound")) {
                    normalized["notifySelfOrder"] = normalized["notifySelfOrderSound"]
                }
                if (!normalized.containsKey("notifyNewKot") && normalized.containsKey("notifyNewKotSound")) {
                    normalized["notifyNewKot"] = normalized["notifyNewKotSound"]
                }
                if (!normalized.containsKey("shiftReminderHours") && normalized.containsKey("shiftCloseReminderHours")) {
                    normalized["shiftReminderHours"] = normalized["shiftCloseReminderHours"]
                }
                val json = gson.toJson(normalized)
                runCatching { gson.fromJson(json, OutletConfig::class.java) }
                    .getOrElse { OutletConfig(resName = fallbackName.ifBlank { "YO POS" }) }
            } else {
                OutletConfig(resName = fallbackName.ifBlank { "YO POS" })
            }
            val merged = cfg.copy(
                resName = cfg.resName.ifBlank { fallbackName.ifBlank { "YO POS" } },
                orgId = orgId.ifBlank { "default_org" },
                outletId = outletId
            )
            trySend(merged)
            launch {
                coreDao.upsertOutletConfig(
                    OutletConfigEntity(
                        outletId = outletId,
                        orgId = orgId,
                        configJson = gson.toJson(merged)
                    )
                )
            }
        }

        awaitClose { reg.remove() }
    }
}
