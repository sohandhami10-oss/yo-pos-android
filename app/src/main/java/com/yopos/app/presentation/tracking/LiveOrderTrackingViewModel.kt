package com.yopos.app.presentation.tracking

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yopos.app.data.model.TrackedOrderSnapshot
import com.yopos.app.data.repository.AdvancedFeaturesRepository
import com.yopos.app.domain.model.OrderChannel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LiveTrackingUiState(
    val orders: List<TrackedOrderSnapshot> = emptyList(),
    val selectedChannel: String = "ALL",
    val searchQuery: String = "",
    val selectedOrderId: String? = null
) {
    val filteredOrders: List<TrackedOrderSnapshot>
        get() = orders.filter { o ->
            val chOk = selectedChannel == "ALL" || o.channel.name == selectedChannel
            val q = searchQuery.trim().lowercase()
            val qOk = q.isEmpty() || o.table.lowercase().contains(q) || o.orderNumber.lowercase().contains(q) || o.id.lowercase().contains(q)
            chOk && qOk
        }

    val selectedOrder: TrackedOrderSnapshot?
        get() = selectedOrderId?.let { id -> orders.firstOrNull { it.id == id } } ?: filteredOrders.firstOrNull()
}

@HiltViewModel
class LiveOrderTrackingViewModel @Inject constructor(
    private val advancedRepo: AdvancedFeaturesRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(LiveTrackingUiState())
    val uiState: StateFlow<LiveTrackingUiState> = _uiState.asStateFlow()

    private var currentOrgId = ""
    private var currentOutletId = ""
    private var observeJob: Job? = null

    fun bind(orgId: String, outletId: String) {
        if (outletId.isBlank() || (currentOrgId == orgId && currentOutletId == outletId && observeJob != null)) return
        currentOrgId = orgId
        currentOutletId = outletId
        observeJob?.cancel()
        observeJob = viewModelScope.launch {
            advancedRepo.observeLiveTracking(orgId, outletId).collectLatest { list ->
                _uiState.update { it.copy(orders = list) }
            }
        }
    }

    fun selectChannel(ch: String) {
        _uiState.update { it.copy(selectedChannel = ch) }
    }

    fun updateSearch(q: String) {
        _uiState.update { it.copy(searchQuery = q) }
    }

    fun selectOrder(id: String) {
        _uiState.update { it.copy(selectedOrderId = id) }
    }
}
