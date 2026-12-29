package com.yopos.app.presentation.settings

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.yopos.app.data.local.SavedPrinterConfig
import com.yopos.app.domain.model.MenuItem
import com.yopos.app.domain.model.OperatorContext
import com.yopos.app.domain.model.OutletConfig
import com.yopos.app.domain.model.ThemeModeOption
import com.yopos.app.domain.usecase.BusinessRules
import com.yopos.app.presentation.common.theme.*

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
    viewModel: SettingsViewModel = hiltViewModel()
) {
    LaunchedEffect(orgId, outletId) {
        viewModel.bind(orgId, outletId)
    }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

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
        val granted = perms.values.any { it }
        if (granted) {
            viewModel.refreshPrinters()
            if (!state.isBluetoothEnabled) {
                btEnableLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            } else {
                viewModel.startBluetoothScan()
            }
        }
    }

    fun requestInAppBtScan() {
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

    var showOutletDialog by remember { mutableStateOf(false) }
    var showTaxDialog by remember { mutableStateOf(false) }
    var showPrinterSheet by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showLangDialog by remember { mutableStateOf(false) }
    var showMenuMgrDialog by remember { mutableStateOf(false) }
    var showCfdDialog by remember { mutableStateOf(false) }

    val printerSummary = if (state.savedPrinter.isConfigured) {
        "${state.savedPrinter.name.ifBlank { state.savedPrinter.address }} (${state.savedPrinter.mode} • ${state.savedPrinter.paperWidth})"
    } else {
        "Not configured • Tap to add Bluetooth / Wi-Fi printer"
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Operator Profile Gradient Card
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            Brush.horizontalGradient(listOf(YoPurpleDeep, YoPurple, Color(0xFF3B1B7A)))
                        )
                        .padding(18.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = operator.avatarInitial,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = operator.displayName,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White
                            )
                            Text(
                                text = "${operator.role.displayName} • ${config.resName}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }
                    }
                }
            }

            item { SectionLabel("OUTLET & BRANDING") }
            item {
                SettingsRowItem(
                    icon = Icons.Rounded.Store,
                    accent = YoPurpleLight,
                    title = "Outlet, Bill Logo & UPI",
                    subtitle = if (config.logoUrl.isNotBlank()) "${config.resName} • Logo configured" else config.resName
                ) { showOutletDialog = true }
            }
            item {
                SettingsRowItem(
                    icon = Icons.Rounded.Percent,
                    accent = YoEmerald,
                    title = "Tax & Charges",
                    subtitle = "${config.taxLabel} ${config.defaultGstPercent}% • Svc ${config.serviceChargePercent}%"
                ) { showTaxDialog = true }
            }
            item {
                SettingsRowItem(
                    icon = Icons.Rounded.RestaurantMenu,
                    accent = YoWarning,
                    title = "Menu Management",
                    subtitle = "${state.menuItems.size} dishes configured"
                ) { showMenuMgrDialog = true }
            }

            item { SectionLabel("HARDWARE & PRINTING") }
            item {
                SettingsRowItem(
                    icon = Icons.Rounded.Print,
                    accent = YoBlue,
                    title = "Thermal Printer Setup",
                    subtitle = printerSummary
                ) {
                    viewModel.refreshPrinters()
                    showPrinterSheet = true
                }
            }

            item { SectionLabel("DISPLAYS & THEME") }
            item {
                SettingsRowItem(
                    icon = Icons.Rounded.Palette,
                    accent = YoPurpleLight,
                    title = "Theme Mode",
                    subtitle = themeMode.key.uppercase()
                ) { showThemeDialog = true }
            }
            item {
                SettingsRowItem(
                    icon = Icons.Rounded.Tv,
                    accent = YoEmerald,
                    title = "CFD & Bill Footer",
                    subtitle = "Welcome tagline & receipt footer"
                ) { showCfdDialog = true }
            }
            item {
                SettingsRowItem(
                    icon = Icons.Rounded.MenuBook,
                    accent = YoWarning,
                    title = "Digital Menu Board",
                    subtitle = "Open live customer menu display",
                    onClick = onOpenDigitalMenuBoard
                )
            }

            item { SectionLabel("LANGUAGE & SUPPORT") }
            item {
                val langLabel = when (state.appLanguage) {
                    "ne" -> "नेपाली (Nepali)"
                    "hi" -> "हिन्दी (Hindi)"
                    else -> "English"
                }
                SettingsRowItem(
                    icon = Icons.Rounded.Language,
                    accent = YoBlue,
                    title = "Language",
                    subtitle = langLabel
                ) { showLangDialog = true }
            }
            item {
                SettingsRowItem(
                    icon = Icons.Rounded.SupportAgent,
                    accent = YoEmerald,
                    title = "Help & Support",
                    subtitle = "Diagnostics, Guides & Submit Ticket",
                    onClick = onOpenSupport
                )
            }

            item {
                Spacer(Modifier.height(4.dp))
                Surface(
                    onClick = onSignOut,
                    shape = RoundedCornerShape(16.dp),
                    color = YoCrimson.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, YoCrimson.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, tint = YoCrimson)
                        Spacer(Modifier.width(8.dp))
                        Text("Logout", fontWeight = FontWeight.ExtraBold, color = YoCrimson)
                    }
                }
                Spacer(Modifier.height(18.dp))
            }
        }
    }

    if (showOutletDialog) {
        var name by remember { mutableStateOf(config.resName) }
        var logoUrl by remember { mutableStateOf(config.logoUrl) }
        var showLogo by remember { mutableStateOf(config.showLogoOnBill) }
        var gstin by remember { mutableStateOf(config.gstin) }
        var address by remember { mutableStateOf(config.address) }
        var upiVpa by remember { mutableStateOf(config.upiVpa) }
        var ratingQrUrl by remember { mutableStateOf(config.ratingQrUrl) }
        var showPaymentQr by remember { mutableStateOf(config.showPaymentQrOnBill) }
        var showRatingQr by remember { mutableStateOf(config.showRatingQrOnPaidBill) }
        AlertDialog(
            onDismissRequest = { showOutletDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Outlet, Bill Logo, UPI & QR") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (logoUrl.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color.White,
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .padding(bottom = 4.dp)
                        ) {
                            AsyncImage(
                                model = logoUrl,
                                contentDescription = "Bill Logo",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .size(72.dp)
                                    .padding(6.dp)
                            )
                        }
                    }
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Outlet Name") }, singleLine = true)
                    OutlinedTextField(value = logoUrl, onValueChange = { logoUrl = it }, label = { Text("Bill Logo URL (https://...)") }, singleLine = true)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = showLogo, onCheckedChange = { showLogo = it })
                        Text("Print Logo on Bills & PDFs")
                    }
                    OutlinedTextField(value = gstin, onValueChange = { gstin = it }, label = { Text("GSTIN") }, singleLine = true)
                    OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Address") }, singleLine = true)
                    OutlinedTextField(value = upiVpa, onValueChange = { upiVpa = it }, label = { Text("UPI VPA (Payment QR)") }, singleLine = true)
                    OutlinedTextField(
                        value = ratingQrUrl,
                        onValueChange = { ratingQrUrl = it },
                        label = { Text("Rating / Google Review URL (Optional)") },
                        placeholder = { Text("https://g.page/r/... (auto-generated if blank)") },
                        singleLine = true
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = showPaymentQr, onCheckedChange = { showPaymentQr = it })
                        Text("Show Payment UPI QR on Unpaid Bills")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = showRatingQr, onCheckedChange = { showRatingQr = it })
                        Text("Show 5-Star Rating QR on Paid Bills")
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.saveOutletConfig(
                        mapOf(
                            "resName" to name.trim(),
                            "logoUrl" to logoUrl.trim(),
                            "showLogoOnBill" to showLogo,
                            "gstin" to gstin.trim(),
                            "address" to address.trim(),
                            "upiVpa" to upiVpa.trim(),
                            "ratingQrUrl" to ratingQrUrl.trim(),
                            "showPaymentQrOnBill" to showPaymentQr,
                            "showRatingQrOnPaidBill" to showRatingQr
                        )
                    )
                    showOutletDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showOutletDialog = false }) { Text("Cancel") } }
        )
    }

    if (showTaxDialog) {
        var gst by remember { mutableStateOf(config.defaultGstPercent.toString()) }
        var svc by remember { mutableStateOf(config.serviceChargePercent.toString()) }
        var inclusive by remember { mutableStateOf(config.taxInclusive) }
        AlertDialog(
            onDismissRequest = { showTaxDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Tax & Charges") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = gst, onValueChange = { gst = it }, label = { Text("Default GST %") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    OutlinedTextField(value = svc, onValueChange = { svc = it }, label = { Text("Service Charge %") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = inclusive, onCheckedChange = { inclusive = it })
                        Text("Tax Inclusive Prices")
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.saveOutletConfig(
                        mapOf(
                            "defaultGstPercent" to (gst.toDoubleOrNull() ?: 5.0),
                            "serviceChargePercent" to (svc.toDoubleOrNull() ?: 0.0),
                            "taxInclusive" to inclusive
                        )
                    )
                    showTaxDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showTaxDialog = false }) { Text("Cancel") } }
        )
    }

    // Complete Add & Configure Thermal Printer Bottom Sheet
    if (showPrinterSheet) {
        val cur = state.savedPrinter
        var tab by remember(cur) {
            mutableIntStateOf(
                when (cur.mode) {
                    "NETWORK" -> 1
                    "USB" -> 2
                    else -> 0
                }
            )
        }
        var paperWidth by remember(cur) { mutableStateOf(cur.paperWidth) }
        var autoBill by remember(cur) { mutableStateOf(cur.autoPrintBill) }
        var autoKot by remember(cur) { mutableStateOf(cur.autoPrintKot) }
        var netName by remember(cur) { mutableStateOf(if (cur.mode == "NETWORK") cur.name else "Kitchen / Counter LAN Printer") }
        var netIp by remember(cur) { mutableStateOf(if (cur.mode == "NETWORK") cur.address else "192.168.1.100") }
        var netPort by remember(cur) { mutableStateOf(cur.port.toString()) }

        ModalBottomSheet(
            onDismissRequest = { showPrinterSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Thermal Printer Setup", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                    if (cur.isConfigured) {
                        Button(
                            onClick = { viewModel.testPrint(cur, config) },
                            enabled = !state.isBusy,
                            colors = ButtonDefaults.buttonColors(containerColor = YoEmerald)
                        ) {
                            Text("Test Print", color = Color.Black, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                if (cur.isConfigured) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = YoEmerald.copy(alpha = 0.14f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Active: ${cur.name.ifBlank { cur.address }}", fontWeight = FontWeight.Bold, color = YoEmerald)
                                Text("${cur.mode} • ${cur.address} • ${cur.paperWidth}", style = MaterialTheme.typography.bodyMedium)
                            }
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = YoEmerald)
                        }
                    }
                }

                // Mode Tabs: Bluetooth vs Wi-Fi / LAN vs USB OTG
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = tab == 0,
                        onClick = { tab = 0; viewModel.refreshPrinters() },
                        label = { Text("Bluetooth", style = MaterialTheme.typography.labelSmall) },
                        leadingIcon = { Icon(Icons.Rounded.Bluetooth, contentDescription = null, modifier = Modifier.size(15.dp)) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = YoPurple, selectedLabelColor = Color.White)
                    )
                    FilterChip(
                        selected = tab == 1,
                        onClick = { tab = 1 },
                        label = { Text("Wi-Fi / LAN", style = MaterialTheme.typography.labelSmall) },
                        leadingIcon = { Icon(Icons.Rounded.Wifi, contentDescription = null, modifier = Modifier.size(15.dp)) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = YoPurple, selectedLabelColor = Color.White)
                    )
                    FilterChip(
                        selected = tab == 2,
                        onClick = { tab = 2; viewModel.refreshPrinters() },
                        label = { Text("USB OTG", style = MaterialTheme.typography.labelSmall) },
                        leadingIcon = { Icon(Icons.Rounded.Usb, contentDescription = null, modifier = Modifier.size(15.dp)) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = YoPurple, selectedLabelColor = Color.White)
                    )
                }

                // Paper Width + Auto Print toggles
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Paper:", fontWeight = FontWeight.Bold)
                    listOf("58mm", "80mm").forEach { w ->
                        FilterChip(
                            selected = paperWidth == w,
                            onClick = {
                                paperWidth = w
                                if (cur.isConfigured) {
                                    viewModel.savePrinterConfig(cur.copy(paperWidth = w))
                                }
                            },
                            label = { Text(w) }
                        )
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Auto-Print Bill on Generate")
                    Switch(checked = autoBill, onCheckedChange = {
                        autoBill = it
                        if (cur.isConfigured) viewModel.savePrinterConfig(cur.copy(autoPrintBill = it))
                    })
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Auto-Print KOT on Send")
                    Switch(checked = autoKot, onCheckedChange = {
                        autoKot = it
                        if (cur.isConfigured) viewModel.savePrinterConfig(cur.copy(autoPrintKot = it))
                    })
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                if (tab == 0) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Bluetooth Printers", fontWeight = FontWeight.Bold)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (state.isScanningBt) {
                                    OutlinedButton(onClick = viewModel::stopBluetoothScan) {
                                        Text("Stop")
                                    }
                                } else {
                                    Button(
                                        onClick = { requestInAppBtScan() },
                                        colors = ButtonDefaults.buttonColors(containerColor = YoPurple)
                                    ) {
                                        Icon(Icons.Rounded.BluetoothSearching, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                                        Spacer(Modifier.width(4.dp))
                                        Text("Scan Nearby", color = Color.White, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        AnimatedVisibility(visible = state.isScanningBt) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth(),
                                    color = YoPurpleLight
                                )
                                Text(
                                    "Scanning nearby Bluetooth thermal printers...",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = YoPurpleLight
                                )
                            }
                        }

                        if (!state.isBluetoothEnabled) {
                            Surface(
                                onClick = { requestInAppBtScan() },
                                shape = RoundedCornerShape(12.dp),
                                color = YoWarning.copy(alpha = 0.14f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Bluetooth is OFF — Tap to enable & scan", color = YoWarning, fontWeight = FontWeight.Bold)
                                    Icon(Icons.Rounded.BluetoothDisabled, contentDescription = null, tint = YoWarning)
                                }
                            }
                        }

                        if (state.pairedPrinters.isNotEmpty()) {
                            Text("Paired Devices", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            state.pairedPrinters.forEach { dev ->
                                val isSelected = cur.mode == "BLUETOOTH" && cur.address == dev.address
                                val isConnecting = state.connectingAddress == dev.address
                                Surface(
                                    onClick = {
                                        viewModel.connectAndSaveBluetoothPrinter(dev, paperWidth, autoBill, autoKot)
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isSelected) YoPurple.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
                                    border = if (isSelected) BorderStroke(1.5.dp, YoPurple) else null,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Icon(Icons.Rounded.Print, contentDescription = null, tint = if (isSelected) YoPurpleLight else MaterialTheme.colorScheme.onSurfaceVariant)
                                            Column {
                                                Text(dev.name, fontWeight = FontWeight.Bold)
                                                Text(dev.address, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                        if (isConnecting) {
                                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                        } else {
                                            Text(
                                                if (isSelected) "CONNECTED ✓" else "Connect",
                                                color = if (isSelected) YoEmerald else YoPurpleLight,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (state.discoveredPrinters.isNotEmpty()) {
                            Text("Nearby Unpaired Devices", style = MaterialTheme.typography.labelLarge, color = YoEmerald)
                            state.discoveredPrinters.forEach { dev ->
                                val isConnecting = state.connectingAddress == dev.address
                                Surface(
                                    onClick = {
                                        viewModel.connectAndSaveBluetoothPrinter(dev, paperWidth, autoBill, autoKot)
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    border = BorderStroke(1.dp, YoEmerald.copy(alpha = 0.4f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Icon(Icons.Rounded.Bluetooth, contentDescription = null, tint = YoEmerald)
                                            Column {
                                                Text(dev.name, fontWeight = FontWeight.Bold)
                                                Text(dev.address, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                        if (isConnecting) {
                                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                        } else {
                                            Text("Pair & Connect", color = YoEmerald, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        } else if (!state.isScanningBt && state.pairedPrinters.isEmpty() && state.isBluetoothEnabled) {
                            Text(
                                "Tap 'Scan Nearby' to discover nearby Bluetooth thermal printers directly inside the app.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else if (tab == 1) {
                    Text("Add Wi-Fi / LAN ESC/POS Printer", fontWeight = FontWeight.Bold)
                    OutlinedTextField(value = netName, onValueChange = { netName = it }, label = { Text("Printer Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = netIp, onValueChange = { netIp = it }, label = { Text("IP Address (e.g. 192.168.1.100)") }, singleLine = true, modifier = Modifier.weight(2f))
                        OutlinedTextField(value = netPort, onValueChange = { netPort = it }, label = { Text("Port") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Button(
                        onClick = {
                            if (netIp.isNotBlank()) {
                                viewModel.savePrinterConfig(
                                    SavedPrinterConfig(
                                        mode = "NETWORK",
                                        name = netName.ifBlank { "Network Printer" },
                                        address = netIp.trim(),
                                        port = netPort.toIntOrNull() ?: 9100,
                                        paperWidth = paperWidth,
                                        autoPrintBill = autoBill,
                                        autoPrintKot = autoKot
                                    )
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Save Network Printer")
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Connected USB Printers", fontWeight = FontWeight.Bold)
                        TextButton(onClick = { viewModel.refreshPrinters() }) { Text("Scan USB") }
                    }
                    if (state.usbPrinters.isEmpty()) {
                        Text(
                            "No USB thermal printer detected. Connect your thermal printer via USB OTG cable and tap 'Scan USB'.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        state.usbPrinters.forEach { dev ->
                            val isSelected = cur.mode == "USB" && cur.address == dev.address
                            Surface(
                                onClick = {
                                    viewModel.savePrinterConfig(
                                        SavedPrinterConfig(
                                            mode = "USB",
                                            name = dev.name,
                                            address = dev.address,
                                            paperWidth = paperWidth,
                                            autoPrintBill = autoBill,
                                            autoPrintKot = autoKot
                                        )
                                    )
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) YoPurple.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
                                border = if (isSelected) BorderStroke(1.5.dp, YoPurple) else null,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(dev.name, fontWeight = FontWeight.Bold)
                                        Text(dev.address, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text(if (isSelected) "DEFAULT ✓" else "Select", color = YoPurpleLight, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showLangDialog) {
        AlertDialog(
            onDismissRequest = { showLangDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Select Language") },
            text = {
                Column {
                    listOf("en" to "English", "ne" to "नेपाली (Nepali)", "hi" to "हिन्दी (Hindi)").forEach { (code, label) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = state.appLanguage == code, onClick = { viewModel.setLanguage(code); showLangDialog = false })
                            Text(label)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showLangDialog = false }) { Text("Close") } }
        )
    }

    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Select Theme") },
            text = {
                Column {
                    ThemeModeOption.entries.forEach { opt ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = themeMode == opt, onClick = { onSetThemeMode(opt); showThemeDialog = false })
                            Text(opt.key.uppercase())
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showThemeDialog = false }) { Text("Close") } }
        )
    }

    if (showCfdDialog) {
        var tagline by remember { mutableStateOf(config.cfdTagline) }
        var footer by remember { mutableStateOf(config.billFooter) }
        AlertDialog(
            onDismissRequest = { showCfdDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("CFD & Receipt Footer") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = tagline, onValueChange = { tagline = it }, label = { Text("CFD Welcome Tagline") })
                    OutlinedTextField(value = footer, onValueChange = { footer = it }, label = { Text("Bill Footer") })
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.saveOutletConfig(mapOf("cfdTagline" to tagline, "billFooter" to footer))
                    showCfdDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showCfdDialog = false }) { Text("Cancel") } }
        )
    }

    if (showMenuMgrDialog) {
        var addName by remember { mutableStateOf("") }
        var addCat by remember { mutableStateOf("General") }
        var addPrice by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showMenuMgrDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Menu Management") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = addName, onValueChange = { addName = it }, label = { Text("New Dish Name") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(value = addCat, onValueChange = { addCat = it }, label = { Text("Category") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = addPrice, onValueChange = { addPrice = it }, label = { Text("Price (${config.currency})") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Button(
                        onClick = {
                            val p = BusinessRules.toPaise(addPrice.toDoubleOrNull() ?: 0.0)
                            if (addName.isNotBlank() && p > 0) {
                                viewModel.saveMenuItem(MenuItem(name = addName, category = addCat, pricePaise = p))
                                addName = ""; addPrice = ""
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Add Dish") }

                    HorizontalDivider()
                    LazyColumn(modifier = Modifier.heightIn(max = 220.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(state.menuItems, key = { it.id }) { item ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.name, fontWeight = FontWeight.SemiBold)
                                    Text("${item.category} • ${BusinessRules.formatCurrency(item.pricePaise, config.currency)}", style = MaterialTheme.typography.bodyMedium)
                                }
                                Switch(checked = item.isAvailable, onCheckedChange = { viewModel.toggleAvailability(item) })
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showMenuMgrDialog = false }) { Text("Done") } }
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = YoPurpleLight,
        modifier = Modifier.padding(top = 6.dp, start = 4.dp)
    )
}

@Composable
private fun SettingsRowItem(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                }
                Column {
                    Text(title, fontWeight = FontWeight.Bold)
                    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
