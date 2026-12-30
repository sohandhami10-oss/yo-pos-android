package com.yopos.app.presentation.tables

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yopos.app.domain.model.OutletConfig
import com.yopos.app.domain.model.TableInfo
import com.yopos.app.domain.model.TableStatus
import com.yopos.app.presentation.common.components.TableQrDialog
import com.yopos.app.presentation.common.theme.YoCrimson
import com.yopos.app.presentation.common.theme.YoEmerald
import com.yopos.app.presentation.common.theme.YoPurple
import com.yopos.app.presentation.common.theme.YoWarning

@Composable
fun TablesScreen(
    orgId: String,
    outletId: String,
    onOpenTableInPos: (TableInfo) -> Unit,
    config: OutletConfig = OutletConfig(),
    viewModel: TablesViewModel = hiltViewModel()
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

    var showAddDialog by remember { mutableStateOf(false) }
    var showTransferDialog by remember { mutableStateOf(false) }
    var qrTarget by remember { mutableStateOf<Pair<Boolean, String?>>(false to null) }

    val filteredTables = remember(state.tables, state.selectedFloor) {
        if (state.selectedFloor == "All Floors") state.tables
        else state.tables.filter { it.section.equals(state.selectedFloor, ignoreCase = true) }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                containerColor = YoPurple,
                contentColor = Color.White
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Add Table")
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Tables & Floor", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                    Text(
                        "${state.tables.count { it.status == TableStatus.OCCUPIED }} Occupied • ${state.tables.count { it.status == TableStatus.FREE }} Free",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { qrTarget = true to null }) {
                        Icon(Icons.Rounded.QrCode2, contentDescription = "Counter Self-Order QR", tint = YoEmerald)
                    }
                    OutlinedButton(onClick = { showTransferDialog = true }) {
                        Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Move")
                    }
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.floors) { floor ->
                    val selected = state.selectedFloor == floor
                    FilterChip(
                        selected = selected,
                        onClick = { viewModel.selectFloor(floor) },
                        label = { Text(floor) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = YoPurple,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }

            if (filteredTables.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No tables configured. Tap + to add one.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 124.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 84.dp)
                ) {
                    items(filteredTables, key = { it.id }) { tbl ->
                        val (accent, label) = when (tbl.status) {
                            TableStatus.FREE -> YoEmerald to "Free"
                            TableStatus.OCCUPIED -> YoCrimson to "Occupied"
                            TableStatus.BILL_PRINTED -> YoWarning to "Billing"
                            TableStatus.RESERVED -> YoPurple to "Reserved"
                        }
                        val elapsedMins = tbl.occupiedSinceMs?.let { ((System.currentTimeMillis() - it) / 60_000L).coerceAtLeast(0L) }

                        Surface(
                            onClick = { onOpenTableInPos(tbl) },
                            shape = RoundedCornerShape(16.dp),
                            color = accent.copy(alpha = 0.13f),
                            border = BorderStroke(1.5.dp, accent.copy(alpha = 0.65f))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = accent)
                                    IconButton(
                                        onClick = { qrTarget = true to tbl.name },
                                        modifier = Modifier.size(26.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.QrCode2,
                                            contentDescription = "Table ${tbl.name} QR",
                                            tint = YoEmerald,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = tbl.name,
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    text = if (elapsedMins != null && tbl.status != TableStatus.FREE) "${elapsedMins}m • ${tbl.capacity}p • ${tbl.section}" else "${tbl.capacity}p • ${tbl.section}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (qrTarget.first) {
        TableQrDialog(
            config = config,
            orgId = orgId,
            outletId = outletId,
            tableName = qrTarget.second,
            onDismiss = { qrTarget = false to null }
        )
    }

    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var section by remember { mutableStateOf("Main Hall") }
        var cap by remember { mutableStateOf("4") }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Add Table") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Table Name (e.g. T-05)") }, singleLine = true)
                    OutlinedTextField(value = section, onValueChange = { section = it }, label = { Text("Floor / Zone") }, singleLine = true)
                    OutlinedTextField(
                        value = cap,
                        onValueChange = { cap = it },
                        label = { Text("Seats") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) {
                        viewModel.addTable(name, section, cap.toIntOrNull() ?: 4)
                        showAddDialog = false
                    }
                }) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("Cancel") } }
        )
    }

    if (showTransferDialog) {
        val occupied = state.tables.filter { it.status == TableStatus.OCCUPIED || it.status == TableStatus.BILL_PRINTED }
        var fromTable by remember { mutableStateOf(occupied.firstOrNull()) }
        var toTable by remember { mutableStateOf(state.tables.firstOrNull { it != fromTable }) }
        var merge by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showTransferDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Transfer or Merge Table") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (occupied.isEmpty()) {
                        Text("No occupied tables to transfer.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Text("From Table:", style = MaterialTheme.typography.labelLarge)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(occupied, key = { it.id }) { t ->
                                FilterChip(
                                    selected = fromTable?.id == t.id,
                                    onClick = { fromTable = t },
                                    label = { Text(t.name) }
                                )
                            }
                        }
                        Text("To Table:", style = MaterialTheme.typography.labelLarge)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(state.tables.filter { it.id != fromTable?.id }, key = { it.id }) { t ->
                                FilterChip(
                                    selected = toTable?.id == t.id,
                                    onClick = { toTable = t },
                                    label = { Text(t.name) }
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = merge, onCheckedChange = { merge = it })
                            Text("Merge with destination order (keep both)")
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = fromTable != null && toTable != null,
                    onClick = {
                        val f = fromTable
                        val t = toTable
                        if (f != null && t != null) {
                            viewModel.transferOrMerge(f, t, merge)
                            showTransferDialog = false
                        }
                    }
                ) { Text(if (merge) "Merge" else "Transfer") }
            },
            dismissButton = { TextButton(onClick = { showTransferDialog = false }) { Text("Cancel") } }
        )
    }
}
