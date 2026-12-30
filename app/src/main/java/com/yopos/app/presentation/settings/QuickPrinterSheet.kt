package com.yopos.app.presentation.settings

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yopos.app.data.local.SavedPrinterConfig
import com.yopos.app.domain.model.OutletConfig
import com.yopos.app.presentation.common.theme.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickPrinterSheet(
    orgId: String,
    outletId: String,
    config: OutletConfig,
    onDismiss: () -> Unit,
    onOpenFullPrinterSettings: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    LaunchedEffect(orgId, outletId, config) {
        viewModel.bind(orgId, outletId, config)
        viewModel.refreshPrinters()
    }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val saved = state.savedPrinter

    var paperWidth by remember(saved.paperWidth) { mutableStateOf(saved.paperWidth.ifBlank { "80mm" }) }
    var autoBill by remember(saved.autoPrintBill) { mutableStateOf(saved.autoPrintBill) }
    var autoKot by remember(saved.autoPrintKot) { mutableStateOf(saved.autoPrintKot) }
    var permNote by remember { mutableStateOf<String?>(null) }

    val btEnableLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshPrinters()
        if (it.resultCode == android.app.Activity.RESULT_OK) {
            viewModel.startBluetoothScan()
        }
    }

    val btPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        if (perms.values.all { it }) {
            permNote = null
            viewModel.refreshPrinters()
            if (!viewModel.uiState.value.isBluetoothEnabled) {
                runCatching { btEnableLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) }
            } else {
                viewModel.startBluetoothScan()
            }
        } else {
            permNote = "Please allow Nearby Devices / Bluetooth permission to connect printers."
        }
    }

    fun requestBtScanSafe() {
        val needed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        btPermLauncher.launch(needed)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (saved.isConfigured) YoEmerald.copy(alpha = 0.16f) else YoWarning.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Print,
                            contentDescription = null,
                            tint = if (saved.isConfigured) YoEmerald else YoWarning
                        )
                    }
                    Column {
                        Text("Quick Printer Setup", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                        Text(
                            text = if (saved.isConfigured) {
                                "${saved.name.ifBlank { saved.address }} • ${saved.paperWidth}"
                            } else {
                                "No printer connected yet"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (saved.isConfigured) YoEmerald else YoWarning,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                TextButton(onClick = {
                    onDismiss()
                    onOpenFullPrinterSettings()
                }) {
                    Text("Full Setup", color = YoCrimsonLight, fontWeight = FontWeight.Bold)
                }
            }

            // Inline Feedback Banner
            val bannerMsg = permNote ?: state.message
            if (!bannerMsg.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = YoBlue.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, YoBlue.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(bannerMsg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        IconButton(
                            onClick = { permNote = null; viewModel.clearMessage() },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }

            // Quick Paper Size + Auto Print Settings + Manual Save!
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Paper Size", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        listOf("80mm", "58mm").forEach { size ->
                            FilterChip(
                                selected = paperWidth == size,
                                onClick = { paperWidth = size },
                                label = { Text("$size Roll", fontWeight = FontWeight.Bold) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = YoCrimson,
                                    selectedLabelColor = Color.White
                                ),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    SettingSwitch("Auto-Print Bill", autoBill, { autoBill = it })
                    SettingSwitch("Auto-Print KOT", autoKot, { autoKot = it })
                    Button(
                        onClick = {
                            viewModel.savePrinterConfig(
                                saved.copy(
                                    paperWidth = paperWidth,
                                    autoPrintBill = autoBill,
                                    autoPrintKot = autoKot
                                )
                            )
                            viewModel.saveOutletConfig(mapOf("defaultPaperWidth" to paperWidth))
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = YoCrimson),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(44.dp)
                    ) {
                        Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save Printer Settings", fontWeight = FontWeight.ExtraBold)
                    }
                }
            }

            // Scan & Test Print Buttons
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = ::requestBtScanSafe,
                    colors = ButtonDefaults.buttonColors(containerColor = YoBlue),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).height(44.dp)
                ) {
                    Icon(Icons.Rounded.BluetoothSearching, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (state.isScanningBt) "Scanning..." else "Scan BT", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = {
                        viewModel.testPrint(
                            saved.copy(paperWidth = paperWidth, autoPrintBill = autoBill, autoPrintKot = autoKot),
                            config
                        )
                    },
                    enabled = saved.isConfigured && !state.isBusy,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).height(44.dp)
                ) {
                    if (state.isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.Print, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Test Print", fontWeight = FontWeight.Bold)
                    }
                }
            }

            OutlinedButton(
                onClick = {
                    viewModel.testQrPrint(
                        saved.copy(paperWidth = paperWidth, autoPrintBill = autoBill, autoPrintKot = autoKot),
                        config
                    )
                },
                enabled = saved.isConfigured && !state.isBusy,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(42.dp)
            ) {
                Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(17.dp), tint = YoEmerald)
                Spacer(Modifier.width(6.dp))
                Text("Test QR Print ($paperWidth)", fontWeight = FontWeight.Bold, color = YoEmerald)
            }

            // Paired & Discovered Bluetooth Printers
            if (state.pairedPrinters.isNotEmpty() || state.discoveredPrinters.isNotEmpty()) {
                Text("Available Bluetooth Printers", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                state.pairedPrinters.forEach { dev ->
                    val isActive = saved.address.equals(dev.address, ignoreCase = true)
                    val isConnecting = state.connectingAddress == dev.address
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        border = BorderStroke(1.dp, if (isActive) YoEmerald else MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier.size(8.dp).clip(CircleShape)
                                        .background(if (isActive) YoEmerald else YoBlue)
                                )
                                Column {
                                    Text(dev.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(dev.address, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Button(
                                onClick = {
                                    viewModel.connectAndSaveBluetoothPrinter(dev, paperWidth, autoBill, autoKot)
                                },
                                enabled = state.connectingAddress == null,
                                colors = ButtonDefaults.buttonColors(containerColor = if (isActive) YoEmerald else YoCrimson),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                if (isConnecting) {
                                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                } else {
                                    Text(if (isActive) "Active" else "Connect", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }
                state.discoveredPrinters.forEach { dev ->
                    val isConnecting = state.connectingAddress == dev.address
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(dev.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("Nearby • ${dev.address}", style = MaterialTheme.typography.labelSmall, color = YoWarning)
                            }
                            OutlinedButton(
                                onClick = { viewModel.connectAndSaveBluetoothPrinter(dev, paperWidth, autoBill, autoKot) },
                                enabled = state.connectingAddress == null,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                if (isConnecting) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                } else {
                                    Text("Pair", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
