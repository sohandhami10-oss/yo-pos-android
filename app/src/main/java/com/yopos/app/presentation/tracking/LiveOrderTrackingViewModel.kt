package com.yopos.app.presentation.tracking

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yopos.app.data.model.CustomerLiveTrackingPayload
import com.yopos.app.data.model.LifecycleItemStatus
import com.yopos.app.data.model.LifecycleOrderStatus
import com.yopos.app.data.model.OrderLifecycleRecord
import com.yopos.app.data.repository.OrderLifecycleRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class TrackingTabFilter(val label: String) {
    LIVE("Live"),
    COMPLETED("Completed"),
    CANCELLED("Cancelled"),
    ALL("All")
}

data class LiveTrackingUiState(
    val orders: List<OrderLifecycleRecord> = emptyList(),
    val selectedTab: TrackingTabFilter = TrackingTabFilter.LIVE,
    val selectedChannel: String = "ALL",
    val searchQuery: String = "",
    val scannedPayload: CustomerLiveTrackingPayload? = null,
    val scanNotFoundMessage: String? = null,
    val scanListenerStopped: Boolean = false,
    val isScanningLookup: Boolean = false,
    val message: String? = null,
    val error: String? = null
) {
    val liveCount: Int get() = orders.count { it.isLive && !it.isLocked }
    val completedCount: Int get() = orders.count {
        it.currentStatus == LifecycleOrderStatus.PAID || it.currentStatus == LifecycleOrderStatus.COMPLETED
    }
    val cancelledCount: Int get() = orders.count {
        it.currentStatus == LifecycleOrderStatus.CANCELLED || it.currentStatus == LifecycleOrderStatus.VOIDED
    }

    val filteredOrders: List<OrderLifecycleRecord>
        get() = orders.filter { o ->
            val tabOk = when (selectedTab) {
                TrackingTabFilter.LIVE -> o.isLive && !o.isLocked
                TrackingTabFilter.COMPLETED -> o.currentStatus == LifecycleOrderStatus.PAID || o.currentStatus == LifecycleOrderStatus.COMPLETED
                TrackingTabFilter.CANCELLED -> o.currentStatus == LifecycleOrderStatus.CANCELLED || o.currentStatus == LifecycleOrderStatus.VOIDED
                TrackingTabFilter.ALL -> true
            }
            val chOk = selectedChannel == "ALL" || o.channel.name == selectedChannel
            val q = searchQuery.trim().lowercase()
            val qOk = q.isEmpty() ||
                o.tableNo.lowercase().contains(q) ||
                o.orderNumber.lowercase().contains(q) ||
                o.orderId.lowercase().contains(q) ||
                o.shortCode.lowercase().contains(q)
            tabOk && chOk && qOk
        }
}

@HiltViewModel
class LiveOrderTrackingViewModel @Inject constructor(
    private val lifecycleRepo: OrderLifecycleRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(LiveTrackingUiState())
    val uiState: StateFlow<LiveTrackingUiState> = _uiState.asStateFlow()

    private var currentOrgId = ""
    private var currentOutletId = ""
    private var observeJob: Job? = null
    private var scanJob: Job? = null

    fun bind(orgId: String, outletId: String) {
        if (outletId.isBlank() || (currentOrgId == orgId && currentOutletId == outletId && observeJob != null)) return
        currentOrgId = orgId
        currentOutletId = outletId
        observeJob?.cancel()
        observeJob = viewModelScope.launch {
            lifecycleRepo.observeAllOrders(orgId, outletId).collectLatest { list ->
                _uiState.update { it.copy(orders = list) }
            }
        }
    }

    fun selectTab(tab: TrackingTabFilter) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun selectChannel(ch: String) {
        _uiState.update { it.copy(selectedChannel = ch) }
    }

    fun updateSearch(q: String) {
        _uiState.update { it.copy(searchQuery = q) }
    }

    fun clearBanner() {
        _uiState.update { it.copy(message = null, error = null) }
    }

    /** Advance an item's status with optimistic UI + rollback on failure. */
    fun advanceItemStatus(
        order: OrderLifecycleRecord,
        lineId: String,
        nextStatus: LifecycleItemStatus,
        changedBy: String = "KDS/POS",
        deviceId: String = "ANDROID_POS"
    ) {
        val snapshot = _uiState.value.orders
        // Optimistic update
        _uiState.update { st ->
            st.copy(
                orders = st.orders.map { o ->
                    if (o.orderId == order.orderId) {
                        o.copy(items = o.items.map { i -> if (i.lineId == lineId) i.copy(status = nextStatus) else i })
                    } else o
                }
            )
        }
        viewModelScope.launch {
            val res = lifecycleRepo.updateItemStatus(
                orgId = currentOrgId,
                outletId = currentOutletId,
                orderId = order.orderId,
                lineId = lineId,
                newStatus = nextStatus,
                changedBy = changedBy,
                deviceId = deviceId
            )
            res.onSuccess { updated ->
                _uiState.update { it.copy(message = "${updated.orderNumber} → ${updated.currentStatus.label}") }
            }.onFailure { err ->
                // Rollback on failure
                _uiState.update { it.copy(orders = snapshot, error = err.message ?: "Status update rejected") }
            }
        }
    }

    /** Force-complete an order (Manager permission + mandatory reason). */
    fun forceComplete(
        order: OrderLifecycleRecord,
        reason: String,
        changedBy: String,
        isManager: Boolean
    ) {
        viewModelScope.launch {
            val res = lifecycleRepo.forceCompleteOrder(
                orgId = currentOrgId,
                outletId = currentOutletId,
                orderId = order.orderId,
                changedBy = changedBy,
                deviceId = "ANDROID_POS",
                reason = reason,
                isManager = isManager
            )
            res.onSuccess {
                _uiState.update { it.copy(message = "Order ${order.orderNumber} force-completed & locked") }
            }.onFailure { err ->
                _uiState.update { it.copy(error = err.message ?: "Force complete failed") }
            }
        }
    }

    /** Re-open early cancelled/voided order (Manager only). */
    fun reopenEarlyOrder(
        order: OrderLifecycleRecord,
        reason: String,
        changedBy: String,
        isManager: Boolean
    ) {
        viewModelScope.launch {
            val res = lifecycleRepo.reopenEarlyOrder(
                orgId = currentOrgId,
                outletId = currentOutletId,
                orderId = order.orderId,
                changedBy = changedBy,
                deviceId = "ANDROID_POS",
                reason = reason,
                isManager = isManager
            )
            res.onSuccess {
                _uiState.update { it.copy(message = "Order ${order.orderNumber} reopened") }
            }.onFailure { err ->
                _uiState.update { it.copy(error = err.message ?: "Cannot reopen this order") }
            }
        }
    }

    /**
     * Simulate QR / Token scan lookup.
     * Displays "This order is already completed" immediately when closed/locked,
     * and auto-stops its live listener 45s after completion.
     */
    fun inspectScannedOrder(codeOrId: String) {
        scanJob?.cancel()
        _uiState.update {
            it.copy(
                isScanningLookup = true,
                scannedPayload = null,
                scanNotFoundMessage = null,
                scanListenerStopped = false
            )
        }
        scanJob = viewModelScope.launch {
            val first = lifecycleRepo.lookupOrderForScan(currentOrgId, currentOutletId, codeOrId)
            if (first == null) {
                _uiState.update {
                    it.copy(
                        isScanningLookup = false,
                        scanNotFoundMessage = "No order found for '$codeOrId'"
                    )
                }
                return@launch
            }
            _uiState.update { it.copy(isScanningLookup = false, scannedPayload = first) }
            if (!first.isLive || first.isAlreadyCompleted || first.isExpired) {
                _uiState.update { it.copy(scanListenerStopped = true) }
                return@launch
            }
            lifecycleRepo.observeTrackedOrderByTokenOrId(currentOrgId, currentOutletId, codeOrId, graceSecondsAfterClose = 45)
                .collectLatest { live ->
                    if (live != null) {
                        _uiState.update { it.copy(scannedPayload = live) }
                    }
                }
            _uiState.update { it.copy(scanListenerStopped = true) }
        }
    }

    fun dismissScanDialog() {
        scanJob?.cancel()
        _uiState.update {
            it.copy(scannedPayload = null, scanNotFoundMessage = null, isScanningLookup = false, scanListenerStopped = false)
        }
    }
}
