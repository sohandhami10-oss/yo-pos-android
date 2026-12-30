package com.yopos.app.presentation.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yopos.app.data.local.SavedPrinterConfig
import com.yopos.app.data.local.SessionPreferences
import com.yopos.app.data.repository.AdminAndStaffRepository
import com.yopos.app.data.repository.CfdDisplayState
import com.yopos.app.data.repository.PosRepository
import com.yopos.app.domain.model.*
import com.yopos.app.domain.usecase.cfd.BroadcastCfdUseCase
import com.yopos.app.util.EscPosPrinterManager
import com.yopos.app.util.PairedPrinterDevice
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiState(
    val menuItems: List<MenuItem> = emptyList(),
    val tables: List<TableInfo> = emptyList(),
    val coupons: List<Coupon> = emptyList(),
    val staffList: List<UserStaff> = emptyList(),
    val auditLogs: List<AuditLogEntry> = emptyList(),
    val pairedPrinters: List<PairedPrinterDevice> = emptyList(),
    val discoveredPrinters: List<PairedPrinterDevice> = emptyList(),
    val usbPrinters: List<PairedPrinterDevice> = emptyList(),
    val isBluetoothEnabled: Boolean = false,
    val isScanningBt: Boolean = false,
    val connectingAddress: String? = null,
    val savedPrinter: SavedPrinterConfig = SavedPrinterConfig(),
    val appLanguage: String = "en",
    val draftConfig: OutletConfig = OutletConfig(),
    val hasUnsavedChanges: Boolean = false,
    val validationError: String? = null,
    val isBusy: Boolean = false,
    val message: String? = null
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val adminRepo: AdminAndStaffRepository,
    private val posRepo: PosRepository,
    private val broadcastCfdUseCase: BroadcastCfdUseCase,
    private val printerManager: EscPosPrinterManager,
    private val prefs: SessionPreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private var currentOrgId = "default_org"
    private var currentOutletId = ""
    private var originalConfig: OutletConfig = OutletConfig()
    private var observeJob: Job? = null
    private var staffJob: Job? = null
    private var auditJob: Job? = null
    private var scanJob: Job? = null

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

    fun bind(orgId: String, outletId: String, config: OutletConfig) {
        if (!_uiState.value.hasUnsavedChanges) {
            originalConfig = config
            _uiState.update { it.copy(draftConfig = config) }
        } else {
            originalConfig = config
        }
        if (currentOrgId == orgId && currentOutletId == outletId && observeJob != null) return
        currentOrgId = orgId
        currentOutletId = outletId
        refreshPrinters()

        observeJob?.cancel()
        observeJob = viewModelScope.launch {
            combine(
                posRepo.observeMenuItems(outletId),
                posRepo.observeTables(outletId),
                posRepo.observeCoupons(outletId)
            ) { menu, tables, coupons ->
                Triple(menu, tables, coupons)
            }.collectLatest { (menu, tables, coupons) ->
                _uiState.update { it.copy(menuItems = menu, tables = tables, coupons = coupons) }
            }
        }

        staffJob?.cancel()
        staffJob = viewModelScope.launch {
            adminRepo.observeAllOrgUsers(orgId).collectLatest { users ->
                _uiState.update { it.copy(staffList = users) }
            }
        }

        auditJob?.cancel()
        auditJob = viewModelScope.launch {
            adminRepo.observeAuditLogs(orgId, outletId).collectLatest { logs ->
                _uiState.update { it.copy(auditLogs = logs) }
            }
        }
    }

    fun updateDraft(transform: (OutletConfig) -> OutletConfig) {
        _uiState.update { st ->
            val next = transform(st.draftConfig)
            st.copy(
                draftConfig = next,
                hasUnsavedChanges = next != originalConfig,
                validationError = null
            )
        }
    }

    fun discardChanges() {
        _uiState.update {
            it.copy(
                draftConfig = originalConfig,
                hasUnsavedChanges = false,
                validationError = null,
                message = "Changes discarded"
            )
        }
    }

    private fun validateConfig(cfg: OutletConfig): String? {
        if (cfg.resName.isBlank()) return "Restaurant / Outlet Name is required."
        if (cfg.defaultGstPercent < 0.0 || cfg.defaultGstPercent > 50.0) return "Tax % must be between 0 and 50."
        if (cfg.serviceChargePercent < 0.0 || cfg.serviceChargePercent > 30.0) return "Service charge must be 0–30%."
        if (cfg.highDiscountThresholdPercent < 0.0 || cfg.highDiscountThresholdPercent > 100.0) return "High discount threshold must be 0–100%."
        if (cfg.managerPin.isNotBlank() && (!cfg.managerPin.all { it.isDigit() } || cfg.managerPin.length !in 4..6)) {
            return "Manager PIN must be 4 to 6 digits."
        }
        val hexRegex = Regex("^#[0-9A-Fa-f]{6}$")
        if (!hexRegex.matches(cfg.primaryColor.trim())) return "Primary color must be a valid hex (e.g. #dc143c)."
        if (!hexRegex.matches(cfg.accentColor.trim())) return "Accent color must be a valid hex (e.g. #10b981)."
        return null
    }

    fun saveAllDraftChanges() {
        val cfg = _uiState.value.draftConfig
        val err = validateConfig(cfg)
        if (err != null) {
            _uiState.update { it.copy(validationError = err, message = err) }
            return
        }
        val updates = mapOf<String, Any?>(
            "resName" to cfg.resName.trim(),
            "businessType" to cfg.businessType.trim(),
            "address" to cfg.address.trim(),
            "phone" to cfg.phone.trim(),
            "customerCareEmail" to cfg.customerCareEmail.trim(),
            "customerCarePhone" to cfg.customerCarePhone.trim(),
            "customerCareWhatsapp" to cfg.customerCareWhatsapp.trim(),
            "gstin" to cfg.gstin.trim(),
            "logoUrl" to cfg.logoUrl.trim(),
            "faviconUrl" to cfg.faviconUrl.trim(),
            "primaryColor" to cfg.primaryColor.trim(),
            "accentColor" to cfg.accentColor.trim(),
            "currency" to cfg.currency.trim(),
            "currencyCode" to cfg.currencyCode.trim(),
            "fyPrefix" to cfg.fyPrefix.trim(),
            "invoiceTemplate" to cfg.invoiceTemplate.trim(),
            "billFooter" to cfg.billFooter.trim(),
            "showLogoOnBill" to cfg.showLogoOnBill,
            "showAddressOnBill" to cfg.showAddressOnBill,
            "showGstinOnBill" to cfg.showGstinOnBill,
            "showUpiOnBill" to cfg.showUpiOnBill,
            "showUpiIdOnBill" to cfg.showUpiOnBill,
            "showQrOnInvoicePreview" to cfg.showQrOnInvoicePreview,
            "showQrInPreview" to cfg.showQrOnInvoicePreview,
            "showQrOnPrintedBill" to cfg.showQrOnPrintedBill,
            "showQrOnInvoice" to cfg.showQrOnPrintedBill,
            "showPaymentQrOnBill" to cfg.showPaymentQrOnBill,
            "showRatingQrOnPaidBill" to cfg.showRatingQrOnPaidBill,
            "feedbackQrEnabled" to cfg.showRatingQrOnPaidBill,
            "ratingQrUrl" to cfg.ratingQrUrl.trim(),
            "feedbackUrl" to cfg.ratingQrUrl.trim(),
            "feedbackExpiryHours" to cfg.feedbackExpiryHours.coerceAtLeast(1),
            // Security & Tutorial
            "posPinLock" to cfg.posPinLock,
            "managerPin" to cfg.managerPin.trim(),
            "quickLockPinCloud" to cfg.quickLockPinCloud.trim(),
            "syncQuickPinToCloud" to cfg.syncQuickPinToCloud,
            "autoLockMins" to cfg.autoLockMins,
            "lockOnLogin" to cfg.lockOnLogin,
            "lockOnTabHidden" to cfg.lockOnTabHidden,
            "maxFailedPinAttempts" to cfg.maxFailedPinAttempts,
            "lockoutMinutes" to cfg.lockoutMinutes,
            "allowStaffPinSwitch" to cfg.allowStaffPinSwitch,
            "allowQuickPinUnlock" to cfg.allowQuickPinUnlock,
            "forceLockAllDevices" to cfg.forceLockAllDevices,
            "sessionTimeoutMins" to cfg.sessionTimeoutMins,
            "tutorialEnabled" to cfg.tutorialEnabled,
            // Role Permissions
            "rolePermissions" to cfg.rolePermissions,
            // Tax, Fees & Bill
            "defaultGstPercent" to cfg.defaultGstPercent,
            "taxLabel" to cfg.taxLabel.trim(),
            "taxInclusive" to cfg.taxInclusive,
            "splitTaxHalf" to cfg.splitTaxHalf,
            "serviceChargePercent" to cfg.serviceChargePercent,
            "defaultPkgFeePaise" to cfg.defaultPkgFeePaise,
            "defaultDelFeePaise" to cfg.defaultDelFeePaise,
            "autoApplyPkgOnTakeawayDelivery" to cfg.autoApplyPkgOnTakeawayDelivery,
            "tipSuggestionsCsv" to cfg.tipSuggestionsCsv.trim(),
            "defaultPaperWidth" to cfg.defaultPaperWidth,
            "billCopies" to cfg.billCopies,
            "billPrintCopies" to cfg.billCopies,
            "kotCopies" to cfg.kotCopies,
            "kotPrintCopies" to cfg.kotCopies,
            "showTaxBreakdownOnBill" to cfg.showTaxBreakdownOnBill,
            "selfOrderGuestFields" to cfg.selfOrderGuestFields,
            "selfOrderAutoAccept" to cfg.selfOrderAutoAccept,
            "waCountryCode" to cfg.waCountryCode.trim().ifBlank { "91" },
            // Payments
            "allowPartialPayments" to cfg.allowPartialPayments,
            "autoSettleExactCash" to cfg.autoSettleExactCash,
            "openDrawerOnCash" to cfg.openDrawerOnCash,
            "openDrawerOnCashPay" to cfg.openDrawerOnCash,
            "highDiscountThresholdPercent" to cfg.highDiscountThresholdPercent,
            "maxSplitParties" to cfg.maxSplitParties,
            "upiVpa" to cfg.upiVpa.trim(),
            "upiMerchantName" to cfg.upiMerchantName.trim(),
            "upiQrEnabled" to cfg.upiQrEnabled,
            // Hardware
            "autoReconnectPrinter" to cfg.autoReconnectPrinter,
            "printerAutoReconnect" to cfg.autoReconnectPrinter,
            // Displays (CFD + Token)
            "cfdIdleTimeoutSec" to cfg.cfdIdleTimeoutSec,
            "cfdPaidClearSec" to cfg.cfdPaidClearSec,
            "cfdTagline" to cfg.cfdTagline.trim(),
            "cfdDefaultDensity" to cfg.cfdDefaultDensity,
            "cfdShowWelcomeAnimation" to cfg.cfdShowWelcomeAnimation,
            "cfdShowQrOnWelcome" to cfg.cfdShowQrOnWelcome,
            "cfdAutoShowOnOrderStart" to cfg.cfdAutoShowOnOrderStart,
            // Digital Menu Board
            "digitalMenuEnabled" to cfg.digitalMenuEnabled,
            "digitalMenuLayout" to cfg.digitalMenuLayout,
            "digitalMenuShowDietaryTags" to cfg.digitalMenuShowDietaryTags,
            // Inventory
            "allowNegativeStock" to cfg.allowNegativeStock,
            "globalLowStockThreshold" to cfg.globalLowStockThreshold,
            "deductStockOn" to cfg.deductStockOn,
            "lowStockNotify" to cfg.lowStockNotify,
            // Loyalty
            "loyaltyEarnRate" to cfg.loyaltyEarnRate,
            "loyaltyPointValue" to cfg.loyaltyPointValue,
            "minPointsToRedeem" to cfg.minPointsToRedeem,
            "maxRedeemPercentOfBill" to cfg.maxRedeemPercentOfBill,
            "birthdayBonusPoints" to cfg.birthdayBonusPoints,
            "firstOrderBonusEnabled" to cfg.firstOrderBonusEnabled,
            "autoApplyPromo" to cfg.autoApplyPromo,
            "allowFirstOrderPromos" to cfg.allowFirstOrderPromos,
            // Waitlist
            "waitlistEnabled" to cfg.waitlistEnabled,
            "tokenPrefix" to cfg.tokenPrefix.trim().uppercase(),
            "waitlistRequirePhone" to cfg.waitlistRequirePhone,
            "waitlistMaxPartySize" to cfg.waitlistMaxPartySize,
            "waitlistAutoExpireMins" to cfg.waitlistAutoExpireMins,
            "waitlistNotifyTemplate" to cfg.waitlistNotifyTemplate,
            // Voice & Notifications
            "voiceEnabled" to cfg.voiceEnabled,
            "voiceLanguage" to cfg.voiceLanguage,
            "kdsVolumePercent" to cfg.kdsVolumePercent,
            "kdsSoundVolume" to cfg.kdsVolumePercent,
            "kdsRingtoneUrl" to cfg.kdsRingtoneUrl.trim(),
            "kdsRingtoneLoop" to cfg.kdsRingtoneLoop,
            "kdsPopupAlertEnabled" to cfg.kdsPopupAlertEnabled,
            "kdsBackgroundAlertEnabled" to cfg.kdsBackgroundAlertEnabled,
            "kdsRingOnlyKitchenRole" to cfg.kdsRingOnlyKitchenRole,
            "notifyNewKot" to cfg.notifyNewKot,
            "notifyNewKotSound" to cfg.notifyNewKot,
            "notifySelfOrder" to cfg.notifySelfOrder,
            "notifySelfOrderSound" to cfg.notifySelfOrder,
            "notifyLowStockToast" to cfg.notifyLowStockToast,
            "shiftReminderHours" to cfg.shiftReminderHours,
            "shiftCloseReminderHours" to cfg.shiftReminderHours,
            "kdsWarnMins" to cfg.kdsWarnMins,
            "kdsCritMins" to cfg.kdsCritMins,
            // Offline & Sync
            "offlineModeEnabled" to cfg.offlineModeEnabled,
            "maxOutboxSize" to cfg.maxOutboxSize,
            "autoSyncIntervalSec" to cfg.autoSyncIntervalSec,
            "syncConflictStrategy" to cfg.syncConflictStrategy,
            // Feature flags
            "featureFlags" to cfg.featureFlags
        )

        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val res = adminRepo.saveOutletConfig(currentOrgId, currentOutletId, updates)
            res.onSuccess {
                originalConfig = cfg
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        hasUnsavedChanges = false,
                        validationError = null,
                        message = "All settings saved to Firebase!"
                    )
                }
            }.onFailure { e ->
                _uiState.update {
                    it.copy(isBusy = false, message = e.message ?: "Failed to save settings")
                }
            }
        }
    }

    fun testBroadcastCfd(config: OutletConfig) {
        viewModelScope.launch {
            val res = broadcastCfdUseCase(
                currentOrgId,
                currentOutletId,
                CfdDisplayState(
                    mode = "PAYMENT",
                    table = "TEST-1",
                    channel = "DINE_IN",
                    orderRef = "${config.fyPrefix.ifBlank { "YO/26-27" }}/TEST",
                    items = listOf(
                        CartItem(name = "Masala Dosa", pricePaise = 12000L, qty = 2),
                        CartItem(name = "Filter Coffee", pricePaise = 4000L, qty = 1)
                    ),
                    subtotalPaise = 28000L,
                    taxPaise = 1400L,
                    grandTotalPaise = 29400L,
                    upiUri = "upi://pay?pa=${config.upiVpa}&pn=${config.resName}&am=294.00&cu=INR",
                    upiPa = config.upiVpa,
                    upiMerchantName = config.upiMerchantName.ifBlank { config.resName }
                )
            )
            _uiState.update {
                it.copy(message = res.fold({ "Test order sent to CFD!" }, { e -> "CFD test failed: ${e.message}" }))
            }
        }
    }

    // Staff CRUD
    fun updateStaffRole(uid: String, role: UserRole) {
        viewModelScope.launch {
            val res = adminRepo.updateStaffMeta(currentOrgId, uid, mapOf("role" to role.key))
            _uiState.update { it.copy(message = res.fold({ "Staff role updated" }, { e -> e.message ?: "Failed" })) }
        }
    }

    fun toggleStaffActive(staff: UserStaff) {
        viewModelScope.launch {
            val res = adminRepo.updateStaffMeta(currentOrgId, staff.uid, mapOf("active" to !staff.active))
            _uiState.update { it.copy(message = res.fold({ "${staff.name} status updated" }, { e -> e.message ?: "Failed" })) }
        }
    }

    // Menu CRUD
    fun saveMenuItem(item: MenuItem) {
        viewModelScope.launch {
            val res = adminRepo.saveMenuItem(currentOrgId, currentOutletId, item)
            _uiState.update { it.copy(message = res.fold({ "Menu item saved" }, { e -> e.message ?: "Failed" })) }
        }
    }

    fun deleteMenuItem(itemId: String) {
        viewModelScope.launch {
            val res = adminRepo.deleteMenuItem(currentOrgId, currentOutletId, itemId)
            _uiState.update { it.copy(message = res.fold({ "Menu item archived" }, { e -> e.message ?: "Failed" })) }
        }
    }

    fun toggleAvailability(item: MenuItem) {
        viewModelScope.launch {
            adminRepo.toggleMenuItemAvailability(currentOrgId, currentOutletId, item.id, !item.isAvailable)
        }
    }

    // Tables CRUD
    fun saveTable(table: TableInfo) {
        viewModelScope.launch {
            val res = adminRepo.saveTable(currentOrgId, currentOutletId, table)
            _uiState.update { it.copy(message = res.fold({ "Table saved" }, { e -> e.message ?: "Failed" })) }
        }
    }

    fun deleteTable(tableId: String) {
        viewModelScope.launch {
            val res = adminRepo.deleteTable(currentOrgId, currentOutletId, tableId)
            _uiState.update { it.copy(message = res.fold({ "Table removed" }, { e -> e.message ?: "Failed" })) }
        }
    }

    // Coupons CRUD
    fun saveCoupon(coupon: Coupon) {
        viewModelScope.launch {
            val res = adminRepo.saveCoupon(currentOrgId, currentOutletId, coupon)
            _uiState.update { it.copy(message = res.fold({ "Coupon saved" }, { e -> e.message ?: "Failed" })) }
        }
    }

    fun deleteCoupon(couponId: String) {
        viewModelScope.launch {
            val res = adminRepo.deleteCoupon(currentOrgId, currentOutletId, couponId)
            _uiState.update { it.copy(message = res.fold({ "Coupon deleted" }, { e -> e.message ?: "Failed" })) }
        }
    }

    // Printer controls
    fun refreshPrinters() {
        _uiState.update {
            it.copy(
                isBluetoothEnabled = printerManager.isBluetoothEnabled(),
                pairedPrinters = printerManager.getPairedPrinters(),
                usbPrinters = printerManager.getUsbPrinters()
            )
        }
    }

    fun startBluetoothScan() {
        scanJob?.cancel()
        refreshPrinters()
        if (!printerManager.isBluetoothEnabled()) {
            _uiState.update { it.copy(message = "Please enable Bluetooth to scan nearby printers") }
            return
        }
        _uiState.update { it.copy(isScanningBt = true, discoveredPrinters = emptyList()) }
        scanJob = viewModelScope.launch {
            printerManager.scanNearbyBluetoothPrinters()
                .onCompletion {
                    _uiState.update { it.copy(isScanningBt = false) }
                    refreshPrinters()
                }
                .collect { found ->
                    val pairedAddrs = _uiState.value.pairedPrinters.map { it.address }.toSet()
                    _uiState.update {
                        it.copy(discoveredPrinters = found.filter { d -> !pairedAddrs.contains(d.address) })
                    }
                }
        }
    }

    fun stopBluetoothScan() {
        scanJob?.cancel()
        scanJob = null
        _uiState.update { it.copy(isScanningBt = false) }
    }

    fun connectAndSaveBluetoothPrinter(
        device: PairedPrinterDevice,
        paperWidth: String,
        autoBill: Boolean,
        autoKot: Boolean
    ) {
        stopBluetoothScan()
        viewModelScope.launch {
            _uiState.update { it.copy(connectingAddress = device.address) }
            val res = printerManager.pairAndTestBluetooth(device.address)
            res.onSuccess {
                val cfg = SavedPrinterConfig(
                    mode = "BLUETOOTH",
                    name = device.name,
                    address = device.address,
                    paperWidth = paperWidth,
                    autoPrintBill = autoBill,
                    autoPrintKot = autoKot
                )
                prefs.savePrinterConfig(cfg)
                refreshPrinters()
                _uiState.update {
                    it.copy(
                        connectingAddress = null,
                        message = "Connected & saved ${device.name} ($paperWidth)"
                    )
                }
            }.onFailure { e ->
                refreshPrinters()
                _uiState.update {
                    it.copy(
                        connectingAddress = null,
                        message = e.message ?: "Could not connect to ${device.name}"
                    )
                }
            }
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

    fun testQrPrint(printerCfg: SavedPrinterConfig, outletConfig: OutletConfig) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val res = printerManager.testQrPrint(printerCfg, outletConfig)
            _uiState.update {
                it.copy(
                    isBusy = false,
                    message = res.fold(
                        onSuccess = { "Test QR print sent (${printerCfg.paperWidth})!" },
                        onFailure = { e -> "Test QR print failed: ${e.message}" }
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

    fun clearMessage() {
        _uiState.update { it.copy(message = null) }
    }
}
