package com.yopos.app.presentation.waitlist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yopos.app.data.repository.OperationsRepository
import com.yopos.app.data.repository.PosRepository
import com.yopos.app.domain.model.Reservation
import com.yopos.app.domain.model.TableInfo
import com.yopos.app.domain.model.WaitlistEntry
import com.yopos.app.util.VoiceAnnouncer
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class WaitlistUiState(
    val waitlist: List<WaitlistEntry> = emptyList(),
    val reservations: List<Reservation> = emptyList(),
    val tables: List<TableInfo> = emptyList(),
    val audioVoiceMode: Boolean = true,
    val isBusy: Boolean = false,
    val message: String? = null
)

@HiltViewModel
class WaitlistViewModel @Inject constructor(
    private val opsRepo: OperationsRepository,
    private val posRepo: PosRepository,
    private val voiceAnnouncer: VoiceAnnouncer
) : ViewModel() {

    private val _uiState = MutableStateFlow(WaitlistUiState())
    val uiState: StateFlow<WaitlistUiState> = _uiState.asStateFlow()

    private var currentOrgId = "default_org"
    private var currentOutletId = ""
    private var observeJob: Job? = null

    fun bind(orgId: String, outletId: String) {
        if (currentOrgId == orgId && currentOutletId == outletId && observeJob != null) return
        currentOrgId = orgId
        currentOutletId = outletId
        opsRepo.startSync(orgId, outletId)
        observeJob?.cancel()
        observeJob = viewModelScope.launch {
            combine(
                opsRepo.observeWaitlist(outletId),
                opsRepo.observeReservations(outletId),
                posRepo.observeTables(outletId)
            ) { wl, res, tables ->
                Triple(wl, res, tables)
            }.collectLatest { (wl, res, tables) ->
                _uiState.update { it.copy(waitlist = wl, reservations = res, tables = tables) }
            }
        }
    }

    fun toggleAudioMode() {
        _uiState.update { it.copy(audioVoiceMode = !it.audioVoiceMode) }
    }

    fun addWaitlist(name: String, phone: String, partySize: Int) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val res = opsRepo.addWaitlistEntry(currentOrgId, currentOutletId, name, phone, partySize)
            _uiState.update {
                it.copy(
                    isBusy = false,
                    message = res.fold(
                        onSuccess = { entry -> "Token ${entry.tokenLabel} issued for ${entry.guestName}" },
                        onFailure = { e -> e.message ?: "Failed" }
                    )
                )
            }
        }
    }

    fun notifyWaitlist(entry: WaitlistEntry) {
        viewModelScope.launch {
            opsRepo.updateWaitlistStatus(currentOrgId, currentOutletId, entry.id, "NOTIFIED")
            if (_uiState.value.audioVoiceMode) {
                voiceAnnouncer.speak("Token ${entry.tokenLabel}, ${entry.guestName}, your table is ready")
            }
            _uiState.update { it.copy(message = "Notified ${entry.guestName} (${entry.tokenLabel})") }
        }
    }

    fun deleteWaitlist(entry: WaitlistEntry) {
        viewModelScope.launch {
            opsRepo.deleteWaitlistEntry(currentOrgId, currentOutletId, entry.id)
        }
    }

    fun seatToTable(isWaitlist: Boolean, entryId: String, table: TableInfo) {
        viewModelScope.launch {
            val res = opsRepo.seatEntryToTable(currentOrgId, currentOutletId, isWaitlist, entryId, table)
            _uiState.update {
                it.copy(
                    message = res.fold(
                        onSuccess = { "Seated at ${table.name}" },
                        onFailure = { e -> e.message ?: "Seat failed" }
                    )
                )
            }
        }
    }

    fun addReservation(name: String, phone: String, partySize: Int, date: String, time: String, notes: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val res = opsRepo.addReservation(currentOrgId, currentOutletId, name, phone, partySize, date, time, notes)
            _uiState.update {
                it.copy(
                    isBusy = false,
                    message = res.fold(onSuccess = { "Reservation confirmed" }, onFailure = { e -> e.message ?: "Failed" })
                )
            }
        }
    }

    fun cancelReservation(resEntry: Reservation) {
        viewModelScope.launch {
            opsRepo.cancelReservation(currentOrgId, currentOutletId, resEntry.id)
        }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null) }
    }
}
