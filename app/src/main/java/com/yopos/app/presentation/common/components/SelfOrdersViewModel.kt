package com.yopos.app.presentation.common.components

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yopos.app.data.model.TableServiceAlert
import com.yopos.app.data.repository.AdvancedFeaturesRepository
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
    private val operationsRepository: OperationsRepository,
    private val advancedRepo: AdvancedFeaturesRepository
) : ViewModel() {

    private val _pendingOrders = MutableStateFlow<List<SelfOrderEntry>>(emptyList())
    val pendingOrders: StateFlow<List<SelfOrderEntry>> = _pendingOrders.asStateFlow()

    private val _tableAlerts = MutableStateFlow<List<TableServiceAlert>>(emptyList())
    val tableAlerts: StateFlow<List<TableServiceAlert>> = _tableAlerts.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private var orgId = "default_org"
    private var outletId = ""
    private var listenJob: Job? = null
    private var alertsJob: Job? = null
    private var autoAccept = false
    private var currentOperator = OperatorContext()

    fun bind(newOrgId: String, newOutletId: String, operator: OperatorContext = currentOperator, autoAcceptEnabled: Boolean = false) {
        currentOperator = operator
        autoAccept = autoAcceptEnabled
        if (newOutletId.isBlank() || (orgId == newOrgId && outletId == newOutletId && listenJob != null)) return
        orgId = newOrgId
        outletId = newOutletId
        listenJob?.cancel()
        alertsJob?.cancel()
        listenJob = viewModelScope.launch {
            operationsRepository.observePendingSelfOrders(newOrgId, newOutletId).collect { list ->
                _pendingOrders.value = list
                if (autoAccept && list.isNotEmpty()) {
                    list.forEach { so ->
                        operationsRepository.approveSelfOrder(newOrgId, newOutletId, so, currentOperator)
                    }
                    _message.value = "Auto-accepted ${list.size} QR self-order(s)"
                }
            }
        }
        alertsJob = viewModelScope.launch {
            advancedRepo.observeTableAlerts(newOrgId, newOutletId).collect { alerts ->
                _tableAlerts.value = alerts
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

    fun resolveAlert(alert: TableServiceAlert) {
        viewModelScope.launch {
            val res = advancedRepo.resolveTableAlert(orgId, outletId, alert.id)
            _message.value = res.fold(
                onSuccess = { "Resolved ${alert.type.replace("_", " ")} for ${alert.table}" },
                onFailure = { it.message ?: "Failed" }
            )
        }
    }

    fun clearMessage() {
        _message.value = null
    }
}
