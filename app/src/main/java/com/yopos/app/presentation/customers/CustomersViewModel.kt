package com.yopos.app.presentation.customers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yopos.app.data.model.CustomerSegment
import com.yopos.app.data.model.LoyaltyCampaign
import com.yopos.app.data.model.PersonalizedOffer
import com.yopos.app.data.repository.AdvancedFeaturesRepository
import com.yopos.app.data.repository.AnalyticsRepository
import com.yopos.app.data.repository.PosRepository
import com.yopos.app.domain.model.Customer
import com.yopos.app.domain.model.Invoice
import com.yopos.app.domain.usecase.loyalty.LoyaltyOfferEngineUseCase
import com.yopos.app.util.NetworkMonitor
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CustomersUiState(
    val customers: List<Customer> = emptyList(),
    val searchQuery: String = "",
    val selectedCustomer: Customer? = null,
    val customerHistory: List<Invoice> = emptyList(),
    val segmentCounts: Map<CustomerSegment, Int> = emptyMap(),
    val personalizedOffers: List<PersonalizedOffer> = emptyList(),
    val campaigns: List<LoyaltyCampaign> = emptyList(),
    val isLoadingHistory: Boolean = false,
    val message: String? = null
)

@HiltViewModel
class CustomersViewModel @Inject constructor(
    private val posRepo: PosRepository,
    private val analyticsRepo: AnalyticsRepository,
    private val advancedRepo: AdvancedFeaturesRepository,
    private val offerEngine: LoyaltyOfferEngineUseCase,
    private val networkMonitor: NetworkMonitor
) : ViewModel() {

    private val _uiState = MutableStateFlow(CustomersUiState())
    val uiState: StateFlow<CustomersUiState> = _uiState.asStateFlow()

    private var currentOrgId = "default_org"
    private var currentOutletId = ""
    private var observeJob: Job? = null

    fun bind(orgId: String, outletId: String) {
        if (currentOrgId == orgId && currentOutletId == outletId && observeJob != null) return
        currentOrgId = orgId
        currentOutletId = outletId
        observeJob?.cancel()
        observeJob = viewModelScope.launch {
            combine(
                posRepo.observeCustomers(outletId),
                advancedRepo.observeCampaigns(orgId, outletId)
            ) { list, campaigns -> list to campaigns }.collectLatest { (list, campaigns) ->
                _uiState.update { st ->
                    val refreshed = st.selectedCustomer?.let { sel -> list.firstOrNull { it.id == sel.id } ?: sel }
                    st.copy(
                        customers = list,
                        selectedCustomer = refreshed,
                        segmentCounts = offerEngine.buildSegmentCounts(list),
                        personalizedOffers = offerEngine.generatePersonalizedOffers(list),
                        campaigns = campaigns
                    )
                }
            }
        }
    }

    fun setSearch(q: String) {
        _uiState.update { it.copy(searchQuery = q) }
    }

    fun selectCustomer(customer: Customer?) {
        _uiState.update { it.copy(selectedCustomer = customer, customerHistory = emptyList()) }
        if (customer != null) {
            viewModelScope.launch {
                _uiState.update { it.copy(isLoadingHistory = true) }
                val history = analyticsRepo.fetchCustomerInvoices(currentOrgId, currentOutletId, customer.id)
                _uiState.update { it.copy(customerHistory = history, isLoadingHistory = false) }
            }
        }
    }

    fun addCustomer(name: String, phone: String) {
        viewModelScope.launch {
            posRepo.saveOrFindCustomer(currentOrgId, currentOutletId, name, phone, networkMonitor.isOnline())
            _uiState.update { it.copy(message = "Customer saved") }
        }
    }

    fun adjustPoints(customerId: String, delta: Int) {
        viewModelScope.launch {
            val res = analyticsRepo.adjustCustomerPoints(currentOrgId, currentOutletId, customerId, delta)
            _uiState.update {
                it.copy(
                    message = res.fold(
                        onSuccess = { "Loyalty points updated" },
                        onFailure = { e -> e.message ?: "Update failed" }
                    )
                )
            }
        }
    }

    fun saveCampaign(campaign: LoyaltyCampaign) {
        viewModelScope.launch {
            val res = advancedRepo.saveCampaign(currentOrgId, currentOutletId, campaign)
            _uiState.update {
                it.copy(message = res.fold({ "Campaign created!" }, { e -> e.message ?: "Failed" }))
            }
        }
    }

    fun deleteCampaign(id: String) {
        viewModelScope.launch {
            advancedRepo.deleteCampaign(currentOrgId, currentOutletId, id)
        }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null) }
    }
}
