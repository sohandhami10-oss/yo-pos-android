package com.yopos.app.presentation.kds

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yopos.app.data.local.SessionPreferences
import com.yopos.app.data.repository.OperationsRepository
import com.yopos.app.domain.model.KotStatus
import com.yopos.app.domain.model.KotTicket
import com.yopos.app.domain.model.OutletConfig
import com.yopos.app.util.EscPosPrinterManager
import com.yopos.app.util.VoiceAnnouncer
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class KdsFilter(val label: String) {
    ALL("All"),
    PENDING("Pending"),
    ACTIVE("Active"),
    READY("Ready"),
    DELAYED("Delayed")
}

data class KdsUiState(
    val tickets: List<KotTicket> = emptyList(),
    val recentlyCompleted: List<KotTicket> = emptyList(),
    val filter: KdsFilter = KdsFilter.ALL,
    val voiceEnabled: Boolean = true,
    val tokenTvMode: Boolean = false,
    val doneItemsMap: Map<String, Set<Int>> = emptyMap(),
    val nowMs: Long = System.currentTimeMillis(),
    val message: String? = null
)

@HiltViewModel
class KdsViewModel @Inject constructor(
    private val opsRepo: OperationsRepository,
    private val voiceAnnouncer: VoiceAnnouncer,
    private val printerManager: EscPosPrinterManager,
    private val sessionPreferences: SessionPreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(KdsUiState())
    val uiState: StateFlow<KdsUiState> = _uiState.asStateFlow()

    private var currentOrgId = "default_org"
    private var currentOutletId = ""
    private var currentConfig = OutletConfig()
    private var observeJob: Job? = null
    private var knownKotIds = setOf<String>()

    init {
        viewModelScope.launch {
            while (true) {
                delay(1_000L)
                _uiState.update { it.copy(nowMs = System.currentTimeMillis()) }
            }
        }
    }

    fun bind(orgId: String, outletId: String, config: OutletConfig) {
        currentConfig = config
        if (currentOrgId == orgId && currentOutletId == outletId && observeJob != null) return
        currentOrgId = orgId
        currentOutletId = outletId
        opsRepo.startSync(orgId, outletId)

        observeJob?.cancel()
        observeJob = viewModelScope.launch {
            val hiddenStates = setOf("BILLED", "BILL_GENERATED", "PARTIALLY_PAID", "PAID", "COMPLETED", "SETTLED", "VOID", "VOIDED", "CANCELLED")
            opsRepo.observeActiveKots(outletId).collectLatest { raw ->
                val list = raw.filter { it.orderState.name.uppercase() !in hiddenStates }
                val newTickets = list.filter { it.status == KotStatus.NEW && !knownKotIds.contains(it.id) }
                if (knownKotIds.isNotEmpty() && newTickets.isNotEmpty() && _uiState.value.voiceEnabled) {
                    newTickets.forEach { t ->
                        voiceAnnouncer.speak("New kitchen order for ${t.table}")
                    }
                }
                knownKotIds = list.map { it.id }.toSet()
                _uiState.update { it.copy(tickets = list, nowMs = System.currentTimeMillis()) }
            }
        }
    }

    fun setFilter(filter: KdsFilter) {
        _uiState.update { it.copy(filter = filter) }
    }

    fun toggleVoice() {
        _uiState.update { it.copy(voiceEnabled = !it.voiceEnabled) }
    }

    fun toggleTokenTvMode() {
        _uiState.update { it.copy(tokenTvMode = !it.tokenTvMode) }
    }

    fun toggleItemDone(kotId: String, itemIdx: Int) {
        _uiState.update { st ->
            val current = st.doneItemsMap[kotId].orEmpty()
            val next = if (current.contains(itemIdx)) current - itemIdx else current + itemIdx
            st.copy(doneItemsMap = st.doneItemsMap + (kotId to next))
        }
    }

    fun advanceStatus(ticket: KotTicket, nextStatus: KotStatus) {
        viewModelScope.launch {
            val res = opsRepo.updateKotStatus(currentOrgId, currentOutletId, ticket.id, nextStatus)
            res.onSuccess {
                if (nextStatus == KotStatus.READY && _uiState.value.voiceEnabled) {
                    voiceAnnouncer.speak("Order for ${ticket.table} is ready")
                }
                if (nextStatus == KotStatus.COMPLETED) {
                    _uiState.update { st ->
                        val updated = (listOf(ticket.copy(status = KotStatus.COMPLETED)) +
                            st.recentlyCompleted.filterNot { it.id == ticket.id }).take(10)
                        st.copy(recentlyCompleted = updated)
                    }
                }
            }.onFailure { err ->
                _uiState.update { it.copy(message = err.message ?: "Update failed") }
            }
        }
    }

    fun printKot(ticket: KotTicket) {
        viewModelScope.launch {
            val printer = sessionPreferences.savedPrinterFlow.first()
            if (!printer.isConfigured) {
                _uiState.update { it.copy(message = "Configure a thermal printer in Settings first") }
                return@launch
            }
            val res = printerManager.printKot(printer, ticket, currentConfig)
            res.onSuccess {
                _uiState.update { it.copy(message = "KOT ${ticket.id} printed") }
            }.onFailure { err ->
                _uiState.update { it.copy(message = err.message ?: "KOT print failed") }
            }
        }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null) }
    }
}
