package com.yopos.app.presentation.superadmin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yopos.app.data.repository.AdminAndStaffRepository
import com.yopos.app.data.repository.AnalyticsRepository
import com.yopos.app.domain.model.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.Calendar
import javax.inject.Inject

data class OutletRevenueSummary(
    val outlet: Outlet,
    val revenuePaise: Long,
    val ticketCount: Int
)

data class SuperAdminUiState(
    val outlets: List<Outlet> = emptyList(),
    val orgUsers: List<UserStaff> = emptyList(),
    val auditLogs: List<AuditLogEntry> = emptyList(),
    val chainSummaries: List<OutletRevenueSummary> = emptyList(),
    val isBusy: Boolean = false,
    val message: String? = null
)

@HiltViewModel
class SuperAdminViewModel @Inject constructor(
    private val adminRepo: AdminAndStaffRepository,
    private val analyticsRepo: AnalyticsRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(SuperAdminUiState())
    val uiState: StateFlow<SuperAdminUiState> = _uiState.asStateFlow()

    private var currentOrgId = ""
    private var observeJob: Job? = null

    fun bind(orgId: String, activeOutletId: String?) {
        if (currentOrgId == orgId && observeJob != null) return
        currentOrgId = orgId
        observeJob?.cancel()
        observeJob = viewModelScope.launch {
            combine(
                adminRepo.observeAllOrgOutlets(orgId),
                adminRepo.observeAllOrgUsers(orgId),
                adminRepo.observeAuditLogs(orgId, activeOutletId)
            ) { outlets, users, logs ->
                Triple(outlets, users, logs)
            }.collectLatest { (outlets, users, logs) ->
                _uiState.update { it.copy(outlets = outlets, orgUsers = users, auditLogs = logs) }
                refreshChainReports(outlets)
            }
        }
    }

    private fun refreshChainReports(outlets: List<Outlet>) {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0)
        }
        val startMs = cal.timeInMillis
        val endMs = System.currentTimeMillis()
        viewModelScope.launch {
            val summaries = outlets.map { o ->
                val invs = analyticsRepo.fetchInvoicesInRange(currentOrgId, o.outletId, startMs, endMs)
                    .filter { it.status == BillStatus.PAID || it.status == BillStatus.PARTIALLY_PAID }
                OutletRevenueSummary(o, invs.sumOf { it.grandTotalPaise }, invs.size)
            }
            _uiState.update { it.copy(chainSummaries = summaries) }
        }
    }

    fun createOutlet(name: String, address: String, phone: String) {
        viewModelScope.launch {
            val res = adminRepo.createOutlet(currentOrgId, name, address, phone)
            _uiState.update { it.copy(message = res.fold({ "Outlet created" }, { e -> e.message ?: "Failed" })) }
        }
    }

    fun toggleOutletActive(outlet: Outlet) {
        viewModelScope.launch {
            adminRepo.toggleOutletActive(currentOrgId, outlet.outletId, !outlet.isActive)
        }
    }

    fun toggleUserActive(user: UserStaff) {
        viewModelScope.launch {
            adminRepo.updateStaffMeta(currentOrgId, user.uid, mapOf("active" to !user.active))
        }
    }

    fun updateUserRole(user: UserStaff, role: UserRole) {
        viewModelScope.launch {
            adminRepo.updateStaffMeta(
                currentOrgId,
                user.uid,
                mapOf("role" to role.key, "isSuperAdmin" to (role == UserRole.SUPER_ADMIN))
            )
        }
    }

    fun copyMenu(sourceOutletId: String, targetOutletId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val res = adminRepo.copyMenuBetweenOutlets(currentOrgId, sourceOutletId, targetOutletId)
            _uiState.update {
                it.copy(
                    isBusy = false,
                    message = res.fold(
                        onSuccess = { cnt -> "Copied $cnt new menu item(s)" },
                        onFailure = { e -> e.message ?: "Copy failed" }
                    )
                )
            }
        }
    }

    fun saveOrgSettings(name: String, gstin: String, currency: String) {
        viewModelScope.launch {
            val res = adminRepo.saveOrgSettings(currentOrgId, name, gstin, currency)
            _uiState.update { it.copy(message = res.fold({ "Org settings saved" }, { e -> e.message ?: "Failed" })) }
        }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null) }
    }
}
