package com.yopos.app.presentation.memberships

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yopos.app.data.model.MemberSubscription
import com.yopos.app.data.model.MembershipPlan
import com.yopos.app.data.model.MembershipUsageLog
import com.yopos.app.data.repository.AdvancedFeaturesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MembershipsUiState(
    val plans: List<MembershipPlan> = emptyList(),
    val subscriptions: List<MemberSubscription> = emptyList(),
    val usageLogs: List<MembershipUsageLog> = emptyList(),
    val searchQuery: String = "",
    val message: String? = null
) {
    val activeMemberCount: Int get() = subscriptions.count { it.status == "ACTIVE" }
    val expiringSoonCount: Int get() = subscriptions.count { it.isExpiringSoon }
    val totalRevenuePaise: Long get() = subscriptions.sumOf { it.amountPaidPaise }
    val utilizationPercent: Int
        get() {
            val mealSubs = subscriptions.filter { it.totalMeals > 0 }
            if (mealSubs.isEmpty()) return 0
            val total = mealSubs.sumOf { it.totalMeals }.coerceAtLeast(1)
            val used = mealSubs.sumOf { (it.totalMeals - it.remainingMeals).coerceAtLeast(0) }
            return ((used.toDouble() / total.toDouble()) * 100.0).toInt().coerceIn(0, 100)
        }
}

@HiltViewModel
class MembershipsViewModel @Inject constructor(
    private val advancedRepo: AdvancedFeaturesRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(MembershipsUiState())
    val uiState: StateFlow<MembershipsUiState> = _uiState.asStateFlow()

    private var orgId = ""
    private var outletId = ""
    private var observeJob: Job? = null

    fun bind(newOrgId: String, newOutletId: String) {
        if (newOutletId.isBlank() || (orgId == newOrgId && outletId == newOutletId && observeJob != null)) return
        orgId = newOrgId
        outletId = newOutletId
        observeJob?.cancel()
        observeJob = viewModelScope.launch {
            combine(
                advancedRepo.observeMembershipPlans(orgId, outletId),
                advancedRepo.observeSubscriptions(orgId, outletId),
                advancedRepo.observeMembershipUsage(orgId, outletId)
            ) { plans, subs, logs -> Triple(plans, subs, logs) }
                .collectLatest { (plans, subs, logs) ->
                    _uiState.update { it.copy(plans = plans, subscriptions = subs, usageLogs = logs) }
                }
        }
    }

    fun setSearch(q: String) = _uiState.update { it.copy(searchQuery = q) }

    fun savePlan(plan: MembershipPlan) {
        viewModelScope.launch {
            val res = advancedRepo.saveMembershipPlan(orgId, outletId, plan)
            _uiState.update { it.copy(message = res.fold({ "Plan saved" }, { e -> e.message ?: "Failed" })) }
        }
    }

    fun deletePlan(planId: String) {
        viewModelScope.launch { advancedRepo.deleteMembershipPlan(orgId, outletId, planId) }
    }

    fun enrollMember(plan: MembershipPlan, name: String, phone: String) {
        viewModelScope.launch {
            val res = advancedRepo.enrollMember(orgId, outletId, plan, name, phone, "")
            _uiState.update {
                it.copy(message = res.fold({ s -> "Activated ${s.membershipCode} for ${s.customerName}" }, { e -> e.message ?: "Failed" }))
            }
        }
    }

    fun redeemCredit(sub: MemberSubscription) {
        viewModelScope.launch {
            val res = advancedRepo.redeemMembershipCredit(orgId, outletId, sub, "Redeemed at POS")
            _uiState.update { it.copy(message = res.fold({ "Benefit redeemed!" }, { e -> e.message ?: "Failed" })) }
        }
    }

    fun updateStatus(sub: MemberSubscription, status: String) {
        viewModelScope.launch {
            val res = advancedRepo.updateSubscriptionStatus(orgId, outletId, sub.id, status, "Status changed to $status")
            _uiState.update { it.copy(message = res.fold({ "Member $status" }, { e -> e.message ?: "Failed" })) }
        }
    }

    fun renew(sub: MemberSubscription) {
        val plan = _uiState.value.plans.firstOrNull { it.id == sub.planId }
        viewModelScope.launch {
            val res = advancedRepo.renewSubscription(orgId, outletId, sub, plan)
            _uiState.update { it.copy(message = res.fold({ "Membership renewed!" }, { e -> e.message ?: "Failed" })) }
        }
    }

    fun clearMessage() = _uiState.update { it.copy(message = null) }
}
