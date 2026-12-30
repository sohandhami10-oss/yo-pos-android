package com.yopos.app.data.sync

import android.os.Build
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import com.yopos.app.data.local.entities.OutboxOpEntity
import com.yopos.app.data.model.LifecycleOrderStatus
import com.yopos.app.data.remote.FirebasePaths
import com.yopos.app.data.repository.OutboxRepository
import com.yopos.app.data.repository.OutboxSyncManager
import com.yopos.app.util.NetworkMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

enum class SyncHealthState(val label: String) {
    SYNCED("Synced"),
    SYNCING("Syncing…"),
    OFFLINE("Offline Mode"),
    ATTENTION_DLQ("Failed Ops"),
    ERROR("Sync Error")
}

data class DevicePresence(
    val deviceId: String,
    val name: String,
    val role: String,
    val appVersion: String,
    val online: Boolean,
    val lastSeenMs: Long
) {
    val isRecentlyActive: Boolean
        get() = online && (System.currentTimeMillis() - lastSeenMs) <= 120_000L
}

data class RealtimeSyncSnapshot(
    val orgId: String = "",
    val outletId: String = "",
    val isOnline: Boolean = true,
    val syncState: SyncHealthState = SyncHealthState.SYNCED,
    val pendingOps: List<OutboxOpEntity> = emptyList(),
    val deadLetterOps: List<OutboxOpEntity> = emptyList(),
    val activeDevices: List<DevicePresence> = emptyList(),
    val liveOrderCount: Int = 0,
    val activeTableCount: Int = 0,
    val lastSyncAtMs: Long = 0L,
    val lastError: String? = null
) {
    val pendingCount: Int get() = pendingOps.size
    val deadLetterCount: Int get() = deadLetterOps.size
}

/**
 * Central real-time synchronization & cross-module consistency orchestrator for YO POS.
 * Keeps POS, KDS, CFD, Live Order Tracker, Tables, Waitlist/Token, Device Presence,
 * and the offline Room Outbox + Dead Letter Queue unified under one StateFlow.
 */
@Singleton
class RealtimeSyncManager @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val outboxRepository: OutboxRepository,
    private val outboxSyncManager: OutboxSyncManager,
    private val networkMonitor: NetworkMonitor
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _snapshot = MutableStateFlow(RealtimeSyncSnapshot())
    val snapshot: StateFlow<RealtimeSyncSnapshot> = _snapshot.asStateFlow()

    private val localDeviceId: String = "${Build.MODEL.replace(" ", "_")}_${UUID.randomUUID().toString().take(6).uppercase()}"
    private var heartbeatJob: Job? = null
    private var monitorJob: Job? = null
    private var presenceReg: ListenerRegistration? = null
    private var liveOrdersReg: ListenerRegistration? = null
    private var tablesReg: ListenerRegistration? = null
    private var currentOrgId = ""
    private var currentOutletId = ""
    private var currentRole = "STAFF"

    private fun outletCol(orgId: String, outletId: String, col: String) =
        firestore.collection(FirebasePaths.outletCollection(orgId, outletId, col))

    fun startSyncSession(
        orgId: String,
        outletId: String,
        operatorRole: String = "STAFF",
        appVersion: String = "1.0.0"
    ) {
        if (orgId.isBlank() || outletId.isBlank()) return
        if (currentOrgId == orgId && currentOutletId == outletId && monitorJob != null) return
        stopSyncSession()

        currentOrgId = orgId
        currentOutletId = outletId
        currentRole = operatorRole
        _snapshot.update { it.copy(orgId = orgId, outletId = outletId) }

        // Ensure periodic background sync survives app kill / device reboot
        outboxSyncManager.schedulePeriodicSafetySync()

        // 1. Observe Network + Outbox Pending + Dead Letters
        monitorJob = scope.launch {
            combine(
                networkMonitor.isOnlineFlow,
                outboxRepository.observePendingOps(),
                outboxRepository.observeDeadLetters()
            ) { online, pending, dlq -> Triple(online, pending, dlq) }
                .collectLatest { (online, pending, dlq) ->
                    val health = when {
                        !online -> SyncHealthState.OFFLINE
                        dlq.isNotEmpty() -> SyncHealthState.ATTENTION_DLQ
                        pending.isNotEmpty() -> SyncHealthState.SYNCING
                        else -> SyncHealthState.SYNCED
                    }
                    _snapshot.update {
                        it.copy(
                            isOnline = online,
                            pendingOps = pending,
                            deadLetterOps = dlq,
                            syncState = health
                        )
                    }
                    if (online && pending.isNotEmpty()) {
                        forceSyncNow()
                    }
                }
        }

        // 2. Presence heartbeat (every 30s) so managers see which terminals are online
        heartbeatJob = scope.launch {
            while (true) {
                if (networkMonitor.isOnline()) {
                    runCatching {
                        outletCol(orgId, outletId, FirebasePaths.COL_DEVICES).document(localDeviceId).set(
                            mapOf(
                                "deviceId" to localDeviceId,
                                "name" to Build.MODEL.ifBlank { "Android Terminal" },
                                "role" to currentRole,
                                "appVersion" to appVersion,
                                "online" to true,
                                "lastSeenMs" to System.currentTimeMillis()
                            ),
                            SetOptions.merge()
                        ).await()
                    }
                }
                delay(30_000L)
            }
        }

        // 3. Real-time Presence listener
        presenceReg = outletCol(orgId, outletId, FirebasePaths.COL_DEVICES)
            .addSnapshotListener { snap, _ ->
                snap ?: return@addSnapshotListener
                val devices = snap.documents.map { d ->
                    DevicePresence(
                        deviceId = d.getString("deviceId") ?: d.id,
                        name = d.getString("name") ?: "Terminal",
                        role = d.getString("role") ?: "STAFF",
                        appVersion = d.getString("appVersion") ?: "",
                        online = d.getBoolean("online") ?: false,
                        lastSeenMs = d.getLong("lastSeenMs") ?: 0L
                    )
                }.sortedByDescending { it.isRecentlyActive }
                _snapshot.update { it.copy(activeDevices = devices) }
            }

        // 4. Lightweight Live Order count listener (single-field filter, minimal bandwidth)
        liveOrdersReg = outletCol(orgId, outletId, FirebasePaths.COL_ORDER_TRACKING)
            .whereEqualTo("isLive", true)
            .addSnapshotListener { snap, _ ->
                snap ?: return@addSnapshotListener
                _snapshot.update { it.copy(liveOrderCount = snap.size()) }
            }

        // 5. Lightweight Active Table count listener
        tablesReg = outletCol(orgId, outletId, FirebasePaths.COL_TABLES)
            .addSnapshotListener { snap, _ ->
                snap ?: return@addSnapshotListener
                val occupied = snap.documents.count {
                    val s = (it.getString("status") ?: "FREE").uppercase()
                    s == "OCCUPIED" || s == "BILL_PRINTED" || s == "BILLING"
                }
                _snapshot.update { it.copy(activeTableCount = occupied) }
            }
    }

    fun stopSyncSession() {
        val org = currentOrgId
        val outlet = currentOutletId
        if (org.isNotBlank() && outlet.isNotBlank()) {
            scope.launch {
                runCatching {
                    outletCol(org, outlet, FirebasePaths.COL_DEVICES).document(localDeviceId)
                        .update(mapOf("online" to false, "lastSeenMs" to System.currentTimeMillis()))
                }
            }
        }
        heartbeatJob?.cancel()
        monitorJob?.cancel()
        heartbeatJob = null
        monitorJob = null
        presenceReg?.remove()
        liveOrdersReg?.remove()
        tablesReg?.remove()
        presenceReg = null
        liveOrdersReg = null
        tablesReg = null
        currentOrgId = ""
        currentOutletId = ""
    }

    /** Force immediate Outbox flush (used by Manager UI & auto-reconnect). */
    fun forceSyncNow() {
        scope.launch {
            if (!networkMonitor.isOnline()) {
                _snapshot.update { it.copy(syncState = SyncHealthState.OFFLINE, lastError = "Device is offline") }
                return@launch
            }
            _snapshot.update { it.copy(syncState = SyncHealthState.SYNCING, lastError = null) }
            runCatching {
                val (synced, failed) = outboxSyncManager.syncPendingOps()
                _snapshot.update { st ->
                    st.copy(
                        lastSyncAtMs = System.currentTimeMillis(),
                        syncState = when {
                            st.deadLetterCount > 0 -> SyncHealthState.ATTENTION_DLQ
                            failed > 0 -> SyncHealthState.ERROR
                            else -> SyncHealthState.SYNCED
                        },
                        lastError = if (failed > 0) "$failed op(s) failed; retrying automatically" else null
                    )
                }
                synced
            }.onFailure { err ->
                _snapshot.update { it.copy(syncState = SyncHealthState.ERROR, lastError = err.message) }
            }
        }
    }

    fun retryDeadLetter(opId: String) {
        scope.launch {
            _snapshot.update { it.copy(syncState = SyncHealthState.SYNCING) }
            outboxSyncManager.retryDeadLetterAndSync(opId)
            _snapshot.update { it.copy(lastSyncAtMs = System.currentTimeMillis()) }
        }
    }

    fun retryAllDeadLetters() {
        scope.launch {
            _snapshot.update { it.copy(syncState = SyncHealthState.SYNCING) }
            outboxSyncManager.retryAllDeadLettersAndSync()
            _snapshot.update { it.copy(lastSyncAtMs = System.currentTimeMillis()) }
        }
    }

    fun discardDeadLetter(opId: String) {
        scope.launch { outboxRepository.discardOp(opId) }
    }

    /** Enforce cross-module consistency: Table status always reflects real order state. */
    suspend fun syncTableStatusForOrder(
        orgId: String,
        outletId: String,
        tableId: String?,
        status: LifecycleOrderStatus
    ) {
        if (tableId.isNullOrBlank()) return
        val tableStatus = when (status) {
            LifecycleOrderStatus.DRAFT,
            LifecycleOrderStatus.PAID,
            LifecycleOrderStatus.COMPLETED,
            LifecycleOrderStatus.CANCELLED,
            LifecycleOrderStatus.VOIDED -> "FREE"
            LifecycleOrderStatus.BILL_GENERATED,
            LifecycleOrderStatus.PARTIALLY_PAID -> "BILL_PRINTED"
            else -> "OCCUPIED"
        }
        val billPrinted = tableStatus == "BILL_PRINTED"
        runCatching {
            outletCol(orgId, outletId, FirebasePaths.COL_TABLES).document(tableId).update(
                mapOf(
                    "status" to tableStatus,
                    "billPrinted" to billPrinted,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }

    /** Push fresh state into CFD so customer-facing tablet never shows stale data. */
    suspend fun publishCfdState(
        orgId: String,
        outletId: String,
        orderId: String,
        status: LifecycleOrderStatus,
        grandTotalPaise: Long = 0L
    ) {
        val cfdMode = when (status) {
            LifecycleOrderStatus.PAID, LifecycleOrderStatus.COMPLETED -> "PAID"
            LifecycleOrderStatus.CANCELLED, LifecycleOrderStatus.VOIDED -> "IDLE"
            else -> "ACTIVE"
        }
        runCatching {
            outletCol(orgId, outletId, "CFD").document(FirebasePaths.DOC_ACTIVE_TERMINAL_STATE).set(
                mapOf(
                    "state" to cfdMode,
                    "lastOrderId" to orderId,
                    "lastOrderStatus" to status.name,
                    "isLive" to status.isLiveOrder,
                    "grandTotalPaise" to grandTotalPaise,
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                SetOptions.merge()
            ).await()
        }
    }

    /** Immutable global audit logger (who, when, device, entity, action, reason). */
    suspend fun writeAuditEvent(
        orgId: String,
        outletId: String,
        entityType: String,
        entityId: String,
        action: String,
        actorUid: String,
        reason: String = "",
        extra: Map<String, Any?> = emptyMap()
    ) {
        runCatching {
            val payload = mutableMapOf<String, Any?>(
                "entityType" to entityType,
                "entityId" to entityId,
                "action" to action,
                "actorUid" to actorUid,
                "deviceId" to localDeviceId,
                "reason" to reason,
                "timestampMs" to System.currentTimeMillis(),
                "timestamp" to FieldValue.serverTimestamp()
            )
            payload.putAll(extra)
            outletCol(orgId, outletId, FirebasePaths.COL_AUDIT_TRAIL).add(payload).await()
        }
    }
}
