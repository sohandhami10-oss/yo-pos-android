package com.yopos.app.presentation.settings

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yopos.app.data.local.SavedPrinterConfig
import com.yopos.app.domain.model.*
import com.yopos.app.presentation.common.theme.*

enum class SettingsTab(val title: String, val shortTitle: String, val icon: ImageVector, val accent: Color) {
    BRANDING("Branding & Core", "Branding", Icons.Rounded.Store, YoCrimson),
    SECURITY("Security & Tutorial", "Security", Icons.Rounded.Security, YoWarning),
    ROLES("Role Permissions", "Roles", Icons.Rounded.AdminPanelSettings, YoBlue),
    STAFF("Outlet Staff", "Staff", Icons.Rounded.Groups, YoEmerald),
    TAX_BILL("Tax, Fees & Bill", "Tax & Bill", Icons.Rounded.ReceiptLong, YoWarning),
    PAYMENTS("Payments", "Payments", Icons.Rounded.Payments, YoEmerald),
    PRINTERS("Hardware & Printers", "Printers", Icons.Rounded.Print, YoBlue),
    DISPLAYS("Displays (CFD + Token)", "Displays", Icons.Rounded.Tv, YoCrimsonLight),
    MENU("Menu Management", "Menu", Icons.Rounded.RestaurantMenu, YoWarning),
    DIGITAL_MENU("Digital Menu Board", "Menu Board", Icons.Rounded.MenuBook, YoEmerald),
    TABLES("Tables & Floor", "Tables", Icons.Rounded.TableRestaurant, YoBlue),
    INVENTORY("Inventory & Stock Rules", "Inventory", Icons.Rounded.Inventory2, YoWarning),
    LOYALTY("Loyalty Program", "Loyalty", Icons.Rounded.CardGiftcard, YoCrimsonLight),
    COUPONS("Coupons & Offers", "Coupons", Icons.Rounded.LocalOffer, YoEmerald),
    WAITLIST("Waitlist / Token Config", "Waitlist", Icons.Rounded.ConfirmationNumber, YoWarning),
    VOICE("Voice & Notifications", "Voice", Icons.Rounded.VolumeUp, YoBlue),
    OFFLINE("Offline & Sync", "Offline", Icons.Rounded.CloudSync, YoEmerald),
    FLAGS("Advanced Flags", "Flags", Icons.Rounded.Tune, YoCrimsonLight),
    AUDIT("Audit Log", "Audit Log", Icons.Rounded.History, YoDarkMuted)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    orgId: String,
    outletId: String,
    operator: OperatorContext,
    config: OutletConfig,
    themeMode: ThemeModeOption,
    onSetThemeMode: (ThemeModeOption) -> Unit,
    onOpenDigitalMenuBoard: () -> Unit,
    onOpenSupport: () -> Unit,
    onSignOut: () -> Unit,
    onOpenCfd: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel()
) {
    LaunchedEffect(orgId, outletId, config) {
        viewModel.bind(orgId, outletId, config)
    }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by remember { mutableStateOf(SettingsTab.BRANDING) }
    val isTablet = LocalConfiguration.current.screenWidthDp >= 720

    val btEnableLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshPrinters()
        if (it.resultCode == android.app.Activity.RESULT_OK) {
            viewModel.startBluetoothScan()
        }
    }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        if (perms.values.all { it }) {
            viewModel.refreshPrinters()
            if (!state.isBluetoothEnabled) {
                runCatching { btEnableLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) }
            } else {
                viewModel.startBluetoothScan()
            }
        }
    }

    fun requestBtScan() {
        val needed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        btPermissionLauncher.launch(needed)
    }

    LaunchedEffect(state.message) {
        val msg = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        viewModel.clearMessage()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            UnsavedChangesBar(
                visible = state.hasUnsavedChanges,
                isBusy = state.isBusy,
                validationError = state.validationError,
                onDiscard = viewModel::discardChanges,
                onSave = viewModel::saveAllDraftChanges
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Top Settings Header with Unsaved Changes Badge + Quick Theme / Support / Sign Out
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Settings",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold
                        )
                        AnimatedVisibility(visible = state.hasUnsavedChanges) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = YoWarning.copy(alpha = 0.18f),
                                border = BorderStroke(1.dp, YoWarning.copy(alpha = 0.5f))
                            ) {
                                Text(
                                    text = "Unsaved Changes",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = YoWarning,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = "${operator.displayName} • ${operator.role.displayName} • ${state.draftConfig.resName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IconButton(onClick = onOpenSupport) {
                        Icon(Icons.Rounded.SupportAgent, contentDescription = "Support", tint = YoEmerald)
                    }
                    IconButton(onClick = onSignOut) {
                        Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = "Sign Out", tint = YoCrimson)
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline)

            if (isTablet) {
                // Tablet Master-Detail: Fixed Left Sidebar + Right Detail Pane
                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    LazyColumn(
                        modifier = Modifier
                            .width(236.dp)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(vertical = 8.dp, horizontal = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        items(SettingsTab.entries) { tab ->
                            val active = selectedTab == tab
                            val bg by animateColorAsState(
                                targetValue = if (active) YoCrimson.copy(alpha = 0.16f) else Color.Transparent,
                                animationSpec = tween(150),
                                label = "tabBg"
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(bg)
                                    .clickable { selectedTab = tab }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = null,
                                    tint = if (active) YoCrimson else tab.accent.copy(alpha = 0.8f),
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = tab.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (active) FontWeight.ExtraBold else FontWeight.Medium,
                                    color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    VerticalDivider(color = MaterialTheme.colorScheme.outline)
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        SettingsTabContent(
                            tab = selectedTab,
                            state = state,
                            themeMode = themeMode,
                            onSetThemeMode = onSetThemeMode,
                            viewModel = viewModel,
                            onRequestBtScan = ::requestBtScan,
                            onOpenDigitalMenuBoard = onOpenDigitalMenuBoard,
                            onOpenCfd = onOpenCfd
                        )
                    }
                }
            } else {
                // Phone: Horizontal Scrollable Chips + Content Below
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(vertical = 8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(SettingsTab.entries) { tab ->
                        val active = selectedTab == tab
                        val bg by animateColorAsState(
                            targetValue = if (active) YoCrimson else MaterialTheme.colorScheme.surfaceVariant,
                            animationSpec = tween(150),
                            label = "mobTabBg"
                        )
                        val fg by animateColorAsState(
                            targetValue = if (active) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            animationSpec = tween(150),
                            label = "mobTabFg"
                        )
                        Surface(
                            onClick = { selectedTab = tab },
                            shape = RoundedCornerShape(999.dp),
                            color = bg,
                            border = if (active) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(tab.icon, contentDescription = null, tint = fg, modifier = Modifier.size(14.dp))
                                Text(tab.shortTitle, style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1)
                            }
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    SettingsTabContent(
                        tab = selectedTab,
                        state = state,
                        themeMode = themeMode,
                        onSetThemeMode = onSetThemeMode,
                        viewModel = viewModel,
                        onRequestBtScan = ::requestBtScan,
                        onOpenDigitalMenuBoard = onOpenDigitalMenuBoard,
                        onOpenCfd = onOpenCfd
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsTabContent(
    tab: SettingsTab,
    state: SettingsUiState,
    themeMode: ThemeModeOption,
    onSetThemeMode: (ThemeModeOption) -> Unit,
    viewModel: SettingsViewModel,
    onRequestBtScan: () -> Unit,
    onOpenDigitalMenuBoard: () -> Unit,
    onOpenCfd: () -> Unit
) {
    AnimatedContent(
        targetState = tab,
        transitionSpec = { fadeIn(tween(180)).togetherWith(fadeOut(tween(120))) },
        label = "settingsTabSwitch"
    ) { current ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .padding(bottom = if (state.hasUnsavedChanges) 90.dp else 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (current) {
                SettingsTab.BRANDING -> BrandingCoreTab(state.draftConfig, themeMode, onSetThemeMode, viewModel::updateDraft, viewModel::setLanguage, state.appLanguage)
                SettingsTab.SECURITY -> SecurityTutorialTab(state.draftConfig, viewModel::updateDraft)
                SettingsTab.ROLES -> RolePermissionsTab(state.draftConfig, viewModel::updateDraft)
                SettingsTab.STAFF -> OutletStaffTab(state.staffList, viewModel::updateStaffRole, viewModel::toggleStaffActive)
                SettingsTab.TAX_BILL -> TaxFeesBillTab(state.draftConfig, viewModel::updateDraft)
                SettingsTab.PAYMENTS -> PaymentsTab(state.draftConfig, viewModel::updateDraft)
                SettingsTab.PRINTERS -> HardwarePrintersTab(state, viewModel, onRequestBtScan)
                SettingsTab.DISPLAYS -> DisplaysTab(state.draftConfig, viewModel::updateDraft, {
                    viewModel.testBroadcastCfd(state.draftConfig)
                }, onOpenCfd)
                SettingsTab.MENU -> MenuManagementTab(state.menuItems, state.draftConfig.currency, viewModel::saveMenuItem, viewModel::deleteMenuItem, viewModel::toggleAvailability)
                SettingsTab.DIGITAL_MENU -> DigitalMenuBoardTab(state.draftConfig, viewModel::updateDraft, onOpenDigitalMenuBoard)
                SettingsTab.TABLES -> TablesFloorTab(state.tables, viewModel::saveTable, viewModel::deleteTable, state.draftConfig)
                SettingsTab.INVENTORY -> InventoryStockTab(state.draftConfig, viewModel::updateDraft)
                SettingsTab.LOYALTY -> LoyaltyProgramTab(state.draftConfig, viewModel::updateDraft)
                SettingsTab.COUPONS -> CouponsOffersTab(state.coupons, state.draftConfig.currency, viewModel::saveCoupon, viewModel::deleteCoupon)
                SettingsTab.WAITLIST -> WaitlistConfigTab(state.draftConfig, viewModel::updateDraft)
                SettingsTab.VOICE -> VoiceNotificationsTab(state.draftConfig, viewModel::updateDraft)
                SettingsTab.OFFLINE -> OfflineSyncTab(state.draftConfig, viewModel::updateDraft)
                SettingsTab.FLAGS -> AdvancedFlagsTab(state.draftConfig, viewModel::updateDraft)
                SettingsTab.AUDIT -> AuditLogTab(state.auditLogs)
            }
        }
    }
}
