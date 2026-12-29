package com.yopos.app.presentation.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yopos.app.data.local.SavedPrinterConfig
import com.yopos.app.data.local.SessionPreferences
import com.yopos.app.data.repository.AdminAndStaffRepository
import com.yopos.app.data.repository.PosRepository
import com.yopos.app.domain.model.MenuItem
import com.yopos.app.domain.model.OutletConfig
import com.yopos.app.util.EscPosPrinterManager
import com.yopos.app.util.PairedPrinterDevice
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiState(
    val menuItems: List<MenuItem> = emptyList(),
    val pairedPrinters: List<PairedPrinterDevice> = emptyList(),
    val usbPrinters: List<PairedPrinterDevice> = emptyList(),
    val savedPrinter: SavedPrinterConfig = SavedPrinterConfig(),
    val appLanguage: String = "en",
    val isBusy: Boolean = false,
    val message: String? = null
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val adminRepo: AdminAndStaffRepository,
    private val posRepo: PosRepository,
    private val printerManager: EscPosPrinterManager,
    private val prefs: SessionPreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private var currentOrgId = "default_org"
    private var currentOutletId = ""
    private var observeJob: Job? = null

    init {
        viewModelScope.launch {
            prefs.savedPrinterFlow.collectLatest { printer ->
                _uiState.update { it.copy(savedPrinter = printer) }
            }
        }
        viewModelScope.launch {
            prefs.appLanguageFlow.collectLatest { lang ->
                _uiState.update { it.copy(appLanguage = lang) }
            }
        }
    }

    fun bind(orgId: String, outletId: String) {
        if (currentOrgId == orgId && currentOutletId == outletId && observeJob != null) return
        currentOrgId = orgId
        currentOutletId = outletId
        refreshPrinters()
        observeJob?.cancel()
        observeJob = viewModelScope.launch {
            posRepo.observeMenuItems(outletId).collectLatest { list ->
                _uiState.update { it.copy(menuItems = list) }
            }
        }
    }

    fun refreshPrinters() {
        _uiState.update {
            it.copy(
                pairedPrinters = printerManager.getPairedPrinters(),
                usbPrinters = printerManager.getUsbPrinters()
            )
        }
    }

    fun setLanguage(langCode: String) {
        viewModelScope.launch {
            prefs.setAppLanguage(langCode)
            _uiState.update { it.copy(message = "Language updated") }
        }
    }

    fun savePrinterConfig(printerCfg: SavedPrinterConfig) {
        viewModelScope.launch {
            prefs.savePrinterConfig(printerCfg)
            _uiState.update { it.copy(message = "Thermal printer saved: ${printerCfg.name.ifBlank { printerCfg.address }}") }
        }
    }

    fun testPrint(printerCfg: SavedPrinterConfig, outletConfig: OutletConfig) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val res = printerManager.testPrint(printerCfg, outletConfig)
            _uiState.update {
                it.copy(
                    isBusy = false,
                    message = res.fold(
                        onSuccess = { "Test print sent successfully!" },
                        onFailure = { e -> "Test print failed: ${e.message}" }
                    )
                )
            }
        }
    }

    fun saveOutletConfig(updates: Map<String, Any?>) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val res = adminRepo.saveOutletConfig(currentOrgId, currentOutletId, updates)
            _uiState.update {
                it.copy(
                    isBusy = false,
                    message = res.fold({ "Settings saved" }, { e -> e.message ?: "Save failed" })
                )
            }
        }
    }

    fun saveMenuItem(item: MenuItem) {
        viewModelScope.launch {
            val res = adminRepo.saveMenuItem(currentOrgId, currentOutletId, item)
            _uiState.update {
                it.copy(message = res.fold({ "Menu item saved" }, { e -> e.message ?: "Failed" }))
            }
        }
    }

    fun toggleAvailability(item: MenuItem) {
        viewModelScope.launch {
            adminRepo.toggleMenuItemAvailability(
                currentOrgId, currentOutletId, item.id, !item.isAvailable
            )
        }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null) }
    }
}
