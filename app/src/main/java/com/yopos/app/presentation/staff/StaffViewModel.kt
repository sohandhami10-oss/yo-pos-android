package com.yopos.app.presentation.staff

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yopos.app.data.local.dao.CoreDao
import com.yopos.app.data.repository.AdminAndStaffRepository
import com.yopos.app.data.repository.AnalyticsRepository
import com.yopos.app.domain.model.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

data class StaffUiState(
    val staffList: List<UserStaff> = emptyList(),
    val attendance: List<AttendanceRecord> = emptyList(),
    val shifts: List<Shift> = emptyList(),
    val shiftTemplates: List<ShiftTemplate> = emptyList(),
    val leaveRequests: List<LeaveRequest> = emptyList(),
    val message: String? = null
)

@HiltViewModel
class StaffViewModel @Inject constructor(
    private val adminRepo: AdminAndStaffRepository,
    private val analyticsRepo: AnalyticsRepository,
    private val coreDao: CoreDao
) : ViewModel() {

    private val _uiState = MutableStateFlow(StaffUiState())
    val uiState: StateFlow<StaffUiState> = _uiState.asStateFlow()

    private var currentOrgId = "default_org"
    private var currentOutletId = ""
    private var currentOperator = OperatorContext()
    private var observeJob: Job? = null

    fun bind(orgId: String, outletId: String, operator: OperatorContext) {
        currentOperator = operator
        if (currentOrgId == orgId && currentOutletId == outletId && observeJob != null) return
        currentOrgId = orgId
        currentOutletId = outletId
        observeJob?.cancel()
        observeJob = viewModelScope.launch {
            combine(
                coreDao.observeActiveStaff(orgId),
                analyticsRepo.observeAttendance(orgId, outletId),
                adminRepo.observeShifts(orgId, outletId),
                adminRepo.observeShiftTemplates(orgId, outletId),
                adminRepo.observeLeaveRequests(orgId, outletId)
            ) { staffEntities, att, shifts, templates, leaves ->
                val staff = staffEntities.map {
                    UserStaff(
                        uid = it.uid,
                        orgId = it.orgId,
                        email = it.email,
                        name = it.name,
                        pin = it.pin,
                        role = UserRole.fromKey(it.role),
                        isSuperAdmin = it.isSuperAdmin,
                        active = it.active,
                        outlets = it.outlets
                    )
                }.filter { it.isSuperAdmin || it.outlets.any { o -> o.outletId == outletId } }
                StaffUiState(staff, att, shifts, templates, leaves, _uiState.value.message)
            }.collectLatest {
                _uiState.value = it
            }
        }
    }

    fun openShift(openingCashPaise: Long) {
        viewModelScope.launch {
            val res = adminRepo.openShift(currentOrgId, currentOutletId, currentOperator.email, openingCashPaise)
            _uiState.update { it.copy(message = res.fold({ "Shift opened" }, { e -> e.message ?: "Failed" })) }
        }
    }

    fun closeShift(shiftId: String, closingCashPaise: Long) {
        viewModelScope.launch {
            val res = adminRepo.closeShift(currentOrgId, currentOutletId, shiftId, currentOperator.email, closingCashPaise)
            _uiState.update { it.copy(message = res.fold({ "Shift closed" }, { e -> e.message ?: "Failed" })) }
        }
    }

    fun markAttendance(staff: UserStaff, status: String) {
        viewModelScope.launch {
            val res = adminRepo.markAttendance(currentOrgId, currentOutletId, staff, status)
            _uiState.update { it.copy(message = res.fold({ "${staff.name}: $status" }, { e -> e.message ?: "Failed" })) }
        }
    }

    fun submitLeave(fromDate: String, toDate: String, reason: String) {
        viewModelScope.launch {
            val res = adminRepo.submitLeaveRequest(currentOrgId, currentOutletId, currentOperator, fromDate, toDate, reason)
            _uiState.update { it.copy(message = res.fold({ "Leave request submitted" }, { e -> e.message ?: "Failed" })) }
        }
    }

    fun reviewLeave(id: String, status: String) {
        viewModelScope.launch {
            adminRepo.reviewLeaveRequest(currentOrgId, currentOutletId, id, status)
        }
    }

    fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun clearMessage() {
        _uiState.update { it.copy(message = null) }
    }
}
