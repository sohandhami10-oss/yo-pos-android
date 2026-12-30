package com.yopos.app.presentation.common.components

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yopos.app.data.repository.OperationsRepository
import com.yopos.app.data.repository.SelfOrderEntry
import com.yopos.app.domain.model.OperatorContext
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SelfOrdersViewModel @Inject constructor(
    private val operationsRepository: OperationsRepository
) : ViewModel() {

    private val _pendingOrders = MutableStateFlow<List<SelfOrderEntry>>(emptyList())
    val pendingOrders: StateFlow<List<SelfOrderEntry>> = _pendingOrders.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private var orgId = "default_org"
    private var outletId = ""
    private var listenJob: Job? = null

    fun bind(newOrgId: String, newOutletId: String) {
        if (newOutletId.isBlank() || (orgId == newOrgId && outletId == newOutletId && listenJob != null)) return
        orgId = newOrgId
        outletId = newOutletId
        listenJob?.cancel()
        listenJob = viewModelScope.launch {
            operationsRepository.observePendingSelfOrders(newOrgId, newOutletId).collect { list ->
                _pendingOrders.value = list
            }
        }
    }

    fun approve(entry: SelfOrderEntry, operator: OperatorContext) {
        viewModelScope.launch {
            val res = operationsRepository.approveSelfOrder(orgId, outletId, entry, operator)
            _message.value = res.fold(
                onSuccess = { "Self-order approved & KOT fired for ${entry.table}" },
                onFailure = { it.message ?: "Failed to approve self-order" }
            )
        }
    }

    fun reject(entry: SelfOrderEntry) {
        viewModelScope.launch {
            val res = operationsRepository.rejectSelfOrder(orgId, outletId, entry.id)
            _message.value = res.fold(
                onSuccess = { "Self-order rejected" },
                onFailure = { it.message ?: "Failed to reject self-order" }
            )
        }
    }

    fun clearMessage() {
        _message.value = null
    }
}
