package com.yopos.app.presentation.superadmin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yopos.app.data.model.Organization
import com.yopos.app.data.model.OutletDetail
import com.yopos.app.data.model.OutletHealthScorecard
import com.yopos.app.data.repository.AdminAndStaffRepository
import com.yopos.app.data.repository.AdvancedFeaturesRepository
import com.yopos.app.data.repository.AnalyticsRepository
import com.yopos.app.domain.model.*
import com.yopos.app.domain.usecase.superadmin.ComputeOutletScorecardUseCase
import com.yopos.app.domain.usecase.superadmin.RawOutletSignals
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
    val organization: Organization = Organization(),
    val outlets: List<Outlet> = emptyList(),
    val outletDetails: List<OutletDetail> = emptyList(),
    val orgUsers: List<UserStaff> = emptyList(),
    val auditLogs: List<AuditLogEntry> = emptyList(),
    val chainSummaries: List<OutletRevenueSummary> = emptyList(),
    val scorecards: List<OutletHealthScorecard> = emptyList(),
    val chainAvgHealthScore: Int = 0,
    val copyProgress: Float = 0f,
    val copyStatusText: String = "",
    val isLoading: Boolean = true,
    val isBusy: Boolean = false,
    val message: String? = null
)

@HiltViewModel
class SuperAdminViewModel @Inject constructor(
    private val adminRepo: AdminAndStaffRepository,
    private val analyticsRepo: AnalyticsRepository,
    private val advancedRepo: AdvancedFeaturesRepository,
    private val scorecardUseCase: ComputeOutletScorecardUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(SuperAdminUiState())
    val uiState: StateFlow<SuperAdminUiState> = _uiState.asStateFlow()

    private var currentOrgId = ""
    private var currentCurrency = "₹"
    private var observeJob: Job? = null

    fun bind(orgId: String, activeOutletId: String?, currency: String = "₹") {
        currentCurrency = currency
        if (currentOrgId == orgId && observeJob != null) return
        currentOrgId = orgId
        observeJob?.cancel()
        observeJob = viewModelScope.launch {
            combine(
                advancedRepo.observeOrganization(orgId),
                adminRepo.observeAllOrgOutlets(orgId),
                advancedRepo.observeOutletDetails(orgId),
                adminRepo.observeAllOrgUsers(orgId),
                adminRepo.observeAuditLogs(orgId, activeOutletId)
            ) { org, outlets, details, users, logs ->
                Tuple5(org, outlets, details, users, logs)
            }.collectLatest { (org, outlets, details, users, logs) ->
                _uiState.update {
                    it.copy(
                        organization = org,
                        outlets = outlets,
                        outletDetails = details,
                        orgUsers = users,
                        auditLogs = logs,
                        isLoading = false
                    )
                }
                refreshChainReportsAndScorecards(outlets)
            }
        }
    }

    private fun refreshChainReportsAndScorecards(outlets: List<Outlet>) {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val startMs = cal.timeInMillis
        val endMs = System.currentTimeMillis()
        viewModelScope.launch {
            val summaries = mutableListOf<OutletRevenueSummary>()
            val signals = mutableListOf<RawOutletSignals>()
            outlets.forEach { o ->
                val invs = analyticsRepo.fetchInvoicesInRange(currentOrgId, o.outletId, startMs, endMs)
                    .filter { it.status == BillStatus.PAID || it.status == BillStatus.PARTIALLY_PAID }
                val rev = invs.sumOf { it.grandTotalPaise }
                summaries += OutletRevenueSummary(o, rev, invs.size)

                val fb = runCatching { advancedRepo.fetchOutletTarget(currentOrgId, o.outletId) }
                    .getOrDefault(com.yopos.app.data.model.OutletTargetConfig(outletId = o.outletId))
                val avgRating = runCatching {
                    analyticsRepo.observeFeedback(currentOrgId, o.outletId).first().let { list ->
                        if (list.isEmpty()) 0.0 else list.map { it.rating }.average()
                    }
                }.getOrDefault(0.0)
                val complaints = runCatching {
                    analyticsRepo.observeFeedback(currentOrgId, o.outletId).first().count { it.rating <= 2 }
                }.getOrDefault(0)
                val attendancePct = runCatching {
                    val att = analyticsRepo.observeAttendance(currentOrgId, o.outletId).first()
                    if (att.isEmpty()) 92.0 else (att.count { it.status == "PRESENT" }.toDouble() / att.size.toDouble()) * 100.0
                }.getOrDefault(92.0)

                signals += RawOutletSignals(
                    outlet = o,
                    revenuePaise = rev,
                    ticketCount = invs.size,
                    avgRating = avgRating,
                    complaintCount = complaints,
                    attendanceRate = attendancePct,
                    tableTurnover = (invs.size.toDouble() / 6.0).coerceIn(0.5, 6.0),
                    target = fb
                )
            }
            val cards = scorecardUseCase(signals, currentCurrency)
            val avgScore = if (cards.isEmpty()) 0 else cards.map { it.healthScore }.average().toInt()
            _uiState.update {
                it.copy(
                    chainSummaries = summaries,
                    scorecards = cards,
                    chainAvgHealthScore = avgScore
                )
            }
        }
    }

    fun saveOrganization(org: Organization) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val res = advancedRepo.saveOrganization(org.copy(orgId = currentOrgId))
            _uiState.update {
                it.copy(
                    isBusy = false,
                    message = res.fold({ "Organization settings saved!" }, { e -> e.message ?: "Save failed" })
                )
            }
        }
    }

    fun saveOutletDetail(detail: OutletDetail) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val res = advancedRepo.saveOutletDetail(detail.copy(orgId = currentOrgId))
            _uiState.update {
                it.copy(
                    isBusy = false,
                    message = res.fold({ "Outlet saved!" }, { e -> e.message ?: "Failed" })
                )
            }
        }
    }

    fun archiveOutlet(outletId: String) {
        viewModelScope.launch {
            val res = advancedRepo.archiveOutlet(currentOrgId, outletId)
            _uiState.update { it.copy(message = res.fold({ "Outlet archived" }, { e -> e.message ?: "Failed" })) }
        }
    }

    fun toggleOutletActive(outlet: Outlet) {
        viewModelScope.launch {
            adminRepo.toggleOutletActive(currentOrgId, outlet.outletId, !outlet.isActive)
        }
    }

    fun assignStaff(uid: String, name: String, email: String, role: UserRole, outletIds: List<String>) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val res = advancedRepo.assignStaffMember(currentOrgId, uid, name, email, role, outletIds)
            _uiState.update {
                it.copy(
                    isBusy = false,
                    message = res.fold({ "Staff UID assigned!" }, { e -> e.message ?: "Failed" })
                )
            }
        }
    }

    fun removeStaff(uid: String) {
        viewModelScope.launch {
            val res = advancedRepo.removeStaffMember(currentOrgId, uid)
            _uiState.update { it.copy(message = res.fold({ "Staff removed" }, { e -> e.message ?: "Failed" })) }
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

    fun copyMenuAdvanced(sourceOutletId: String, targetOutletIds: List<String>, overwrite: Boolean, categoryFilter: String?) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, copyProgress = 0.05f, copyStatusText = "Starting...") }
            val res = advancedRepo.copyMenuToTargets(
                orgId = currentOrgId,
                sourceOutletId = sourceOutletId,
                targetOutletIds = targetOutletIds,
                overwrite = overwrite,
                categoryFilter = categoryFilter,
                onProgress = { p, txt ->
                    _uiState.update { it.copy(copyProgress = p, copyStatusText = txt) }
                }
            )
            _uiState.update {
                it.copy(
                    isBusy = false,
                    message = res.fold(
                        onSuccess = { cnt -> "Copied $cnt menu item(s) across ${targetOutletIds.size} outlet(s)!" },
                        onFailure = { e -> e.message ?: "Copy failed" }
                    )
                )
            }
        }
    }

    fun clearMessage() = _uiState.update { it.copy(message = null) }

    private data class Tuple5<A, B, C, D, E>(val a: A, val b: B, val c: C, val d: D, val e: E)
}
