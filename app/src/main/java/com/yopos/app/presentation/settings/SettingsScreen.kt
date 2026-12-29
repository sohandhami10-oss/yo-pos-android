package com.yopos.app.presentation.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yopos.app.domain.model.MenuItem
import com.yopos.app.domain.model.OperatorContext
import com.yopos.app.domain.model.OutletConfig
import com.yopos.app.domain.model.ThemeModeOption
import com.yopos.app.domain.usecase.BusinessRules
import com.yopos.app.presentation.common.theme.YoCrimson
import com.yopos.app.presentation.common.theme.YoEmerald
import com.yopos.app.presentation.common.theme.YoPurple
import com.yopos.app.presentation.common.theme.YoPurpleLight

@Composable
fun SettingsScreen(
    orgId: String,
    outletId: String,
    operator: OperatorContext,
    config: OutletConfig,
    themeMode: ThemeModeOption,
    onSetThemeMode: (ThemeModeOption) -> Unit,
    onOpenDigitalMenuBoard: () -> Unit,
    onSignOut: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    LaunchedEffect(orgId, outletId) {
        viewModel.bind(orgId, outletId)
    }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.message) {
        val msg = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        viewModel.clearMessage()
    }

    var showOutletDialog by remember { mutableStateOf(false) }
    var showTaxDialog by remember { mutableStateOf(false) }
    var showPrinterDialog by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showMenuMgrDialog by remember { mutableStateOf(false) }
    var showCfdDialog by remember { mutableStateOf(false) }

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
            // Operator Profile Card (matching reference Settings UI)
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(YoPurple),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = operator.avatarInitial,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White
                            )
                        }
                        Column {
                            Text(operator.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                            Text(operator.role.displayName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            item {
                SettingsRowItem(Icons.Rounded.Store, "Outlet & UPI Settings", config.resName) { showOutletDialog = true }
            }
            item {
                SettingsRowItem(Icons.Rounded.Percent, "Tax & Charges", "${config.taxLabel} ${config.defaultGstPercent}%") { showTaxDialog = true }
            }
            item {
                SettingsRowItem(Icons.Rounded.RestaurantMenu, "Menu Management", "${state.menuItems.size} items") { showMenuMgrDialog = true }
            }
            item {
                SettingsRowItem(Icons.Rounded.Print, "Printer Settings (Bluetooth)", "${state.pairedPrinters.size} paired") {
                    viewModel.refreshPrinters()
                    showPrinterDialog = true
                }
            }
            item {
                SettingsRowItem(Icons.Rounded.Palette, "Theme", themeMode.key.uppercase()) { showThemeDialog = true }
            }
            item {
                SettingsRowItem(Icons.Rounded.Tv, "CFD Customizer", "Tagline & Display") { showCfdDialog = true }
            }
            item {
                SettingsRowItem(Icons.Rounded.MenuBook, "Digital Menu Board", "Open Live Board", onOpenDigitalMenuBoard)
            }
            item {
                Surface(
                    onClick = onSignOut,
                    shape = RoundedCornerShape(14.dp),
                    color = YoCrimson.copy(alpha = 0.12f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, tint = YoCrimson)
                        Text("Logout", fontWeight = FontWeight.Bold, color = YoCrimson)
                    }
                }
            }
        }
    }

    if (showOutletDialog) {
        var name by remember { mutableStateOf(config.resName) }
        var gstin by remember { mutableStateOf(config.gstin) }
        var address by remember { mutableStateOf(config.address) }
        var upiVpa by remember { mutableStateOf(config.upiVpa) }
        AlertDialog(
            onDismissRequest = { showOutletDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Outlet & UPI Settings") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Outlet Name") }, singleLine = true)
                    OutlinedTextField(value = gstin, onValueChange = { gstin = it }, label = { Text("GSTIN") }, singleLine = true)
                    OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Address") }, singleLine = true)
                    OutlinedTextField(value = upiVpa, onValueChange = { upiVpa = it }, label = { Text("UPI VPA") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.saveOutletConfig(mapOf("resName" to name, "gstin" to gstin, "address" to address, "upiVpa" to upiVpa))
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

    if (showPrinterDialog) {
        AlertDialog(
            onDismissRequest = { showPrinterDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Paired Bluetooth Printers") },
            text = {
                if (state.pairedPrinters.isEmpty()) {
                    Text("No paired Bluetooth ESC/POS printers found. Pair your thermal printer in Android Bluetooth settings first.")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.pairedPrinters.forEach { p ->
                            Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                                Row(modifier = Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(p.name, fontWeight = FontWeight.Bold)
                                    Text(p.address, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { Button(onClick = { showPrinterDialog = false }) { Text("Done") } }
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
private fun SettingsRowItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(icon, contentDescription = null, tint = YoPurpleLight)
                Column {
                    Text(title, fontWeight = FontWeight.Bold)
                    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
