package com.yopos.app.presentation.tables

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yopos.app.data.repository.BillingAndTablesRepository
import com.yopos.app.data.repository.PosRepository
import com.yopos.app.domain.model.TableInfo
import com.yopos.app.domain.model.TableStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class TablesUiState(
    val tables: List<TableInfo> = emptyList(),
    val floors: List<String> = listOf("All Floors"),
    val selectedFloor: String = "All Floors",
    val isBusy: Boolean = false,
    val message: String? = null
)

@HiltViewModel
class TablesViewModel @Inject constructor(
    private val posRepository: PosRepository,
    private val billingAndTablesRepository: BillingAndTablesRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(TablesUiState())
    val uiState: StateFlow<TablesUiState> = _uiState.asStateFlow()

    private var currentOrgId = "default_org"
    private var currentOutletId = ""
    private var observeJob: Job? = null

    fun bind(orgId: String, outletId: String) {
        if (currentOrgId == orgId && currentOutletId == outletId && observeJob != null) return
        currentOrgId = orgId
        currentOutletId = outletId
        observeJob?.cancel()
        observeJob = viewModelScope.launch {
            posRepository.observeTables(outletId).collectLatest { list ->
                val floors = listOf("All Floors") + list.map { it.section.ifBlank { "Main Hall" } }.distinct().sorted()
                _uiState.update {
                    it.copy(
                        tables = list,
                        floors = floors
                    )
                }
            }
        }
    }

    fun selectFloor(floor: String) {
        _uiState.update { it.copy(selectedFloor = floor) }
    }

    fun addTable(name: String, section: String, capacity: Int) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val res = billingAndTablesRepository.addTable(currentOrgId, currentOutletId, name, section, capacity)
            _uiState.update {
                it.copy(
                    isBusy = false,
                    message = res.fold(onSuccess = { "Table $name added" }, onFailure = { e -> e.message ?: "Failed" })
                )
            }
        }
    }

    fun markTableStatus(table: TableInfo, status: TableStatus) {
        viewModelScope.launch {
            billingAndTablesRepository.updateTableStatus(currentOrgId, currentOutletId, table.id, status)
        }
    }

    fun transferOrMerge(from: TableInfo, to: TableInfo, merge: Boolean) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val res = billingAndTablesRepository.transferOrMergeTables(
                currentOrgId, currentOutletId, from, to, merge
            )
            _uiState.update {
                it.copy(
                    isBusy = false,
                    message = res.fold(
                        onSuccess = { "${if (merge) "Merged" else "Transferred"} ${from.name} → ${to.name}" },
                        onFailure = { e -> e.message ?: "Operation failed" }
                    )
                )
            }
        }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null) }
    }
}
