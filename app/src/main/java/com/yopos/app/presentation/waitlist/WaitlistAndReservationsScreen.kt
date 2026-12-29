package com.yopos.app.presentation.waitlist

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import com.yopos.app.domain.model.TableInfo
import com.yopos.app.domain.model.TableStatus
import com.yopos.app.presentation.common.theme.YoCrimson
import com.yopos.app.presentation.common.theme.YoEmerald
import com.yopos.app.presentation.common.theme.YoPurple
import com.yopos.app.presentation.common.theme.YoWarning
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun WaitlistAndReservationsScreen(
    orgId: String,
    outletId: String,
    initialTab: Int = 0, // 0 = Waitlist, 1 = Reservations
    viewModel: WaitlistViewModel = hiltViewModel()
) {
    LaunchedEffect(orgId, outletId) {
        viewModel.bind(orgId, outletId)
    }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var tab by remember(initialTab) { mutableIntStateOf(initialTab) }
    var showAddDialog by remember { mutableStateOf(false) }
    var seatTarget by remember { mutableStateOf<Pair<Boolean, String>?>(null) } // isWaitlist to id

    LaunchedEffect(state.message) {
        val msg = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        viewModel.clearMessage()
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
                Icon(Icons.Rounded.Add, contentDescription = "Add")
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = tab == 0,
                        onClick = { tab = 0 },
                        label = { Text("Waitlist (${state.waitlist.count { it.status == "WAITING" || it.status == "NOTIFIED" }})") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = YoPurple,
                            selectedLabelColor = Color.White
                        )
                    )
                    FilterChip(
                        selected = tab == 1,
                        onClick = { tab = 1 },
                        label = { Text("Reservations (${state.reservations.count { it.status == "CONFIRMED" }})") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = YoPurple,
                            selectedLabelColor = Color.White
                        )
                    )
                }

                IconButton(onClick = viewModel::toggleAudioMode) {
                    Icon(
                        imageVector = if (state.audioVoiceMode) Icons.Rounded.RecordVoiceOver else Icons.Rounded.NotificationsActive,
                        contentDescription = "Audio Mode",
                        tint = if (state.audioVoiceMode) YoEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (tab == 0) {
                val activeList = state.waitlist.filter { it.status != "SEATED" && it.status != "CANCELLED" }
                if (activeList.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Waitlist is empty. Tap + to issue a token.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 84.dp)
                    ) {
                        items(activeList, key = { it.id }) { entry ->
                            val isNotified = entry.status == "NOTIFIED"
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, if (isNotified) YoEmerald else MaterialTheme.colorScheme.outline)
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = YoPurple.copy(alpha = 0.2f)
                                            ) {
                                                Text(
                                                    text = entry.tokenLabel,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = YoPurple,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                                )
                                            }
                                            Column {
                                                Text(entry.guestName, fontWeight = FontWeight.Bold)
                                                Text("${entry.partySize} Guests • ${entry.phone.ifBlank { "No phone" }}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = (if (isNotified) YoEmerald else YoWarning).copy(alpha = 0.16f)
                                        ) {
                                            Text(
                                                text = entry.status,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (isNotified) YoEmerald else YoWarning,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = { viewModel.notifyWaitlist(entry) },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Rounded.Campaign, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Notify")
                                        }
                                        Button(
                                            onClick = { seatTarget = true to entry.id },
                                            colors = ButtonDefaults.buttonColors(containerColor = YoEmerald),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("Seat", color = Color.Black, fontWeight = FontWeight.Bold)
                                        }
                                        IconButton(onClick = { viewModel.deleteWaitlist(entry) }) {
                                            Icon(Icons.Rounded.Close, contentDescription = "Remove", tint = YoCrimson)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                val activeRes = state.reservations.filter { it.status == "CONFIRMED" }
                if (activeRes.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No upcoming reservations. Tap + to book.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 84.dp)
                    ) {
                        items(activeRes, key = { it.id }) { res ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(res.guestName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        Text("${res.date} • ${res.time} • ${res.partySize}p", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        if (res.phone.isNotBlank()) {
                                            Text(res.phone, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Button(
                                            onClick = { seatTarget = false to res.id },
                                            colors = ButtonDefaults.buttonColors(containerColor = YoEmerald)
                                        ) {
                                            Text("Seat", color = Color.Black, fontWeight = FontWeight.Bold)
                                        }
                                        IconButton(onClick = { viewModel.cancelReservation(res) }) {
                                            Icon(Icons.Rounded.Cancel, contentDescription = "Cancel", tint = YoCrimson)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("") }
        var pax by remember { mutableStateOf("2") }
        val today = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
        var date by remember { mutableStateOf(today) }
        var time by remember { mutableStateOf("19:30") }
        var notes by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(if (tab == 0) "Add to Waitlist" else "New Reservation") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Guest Name *") }, singleLine = true)
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true)
                    OutlinedTextField(value = pax, onValueChange = { pax = it }, label = { Text("Party Size") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                    if (tab == 1) {
                        OutlinedTextField(value = date, onValueChange = { date = it }, label = { Text("Date (YYYY-MM-DD)") }, singleLine = true)
                        OutlinedTextField(value = time, onValueChange = { time = it }, label = { Text("Time (HH:MM)") }, singleLine = true)
                        OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") }, singleLine = true)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) {
                        val size = pax.toIntOrNull() ?: 2
                        if (tab == 0) viewModel.addWaitlist(name, phone, size)
                        else viewModel.addReservation(name, phone, size, date, time, notes)
                        showAddDialog = false
                    }
                }) { Text(if (tab == 0) "Issue Token" else "Book") }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("Cancel") } }
        )
    }

    seatTarget?.let { (isWaitlist, entryId) ->
        val freeTables = state.tables.filter { it.status == TableStatus.FREE }
        var pickedTable by remember { mutableStateOf<TableInfo?>(freeTables.firstOrNull()) }

        AlertDialog(
            onDismissRequest = { seatTarget = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Select Free Table") },
            text = {
                if (freeTables.isEmpty()) {
                    Text("No free tables available right now.", color = YoWarning)
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(freeTables, key = { it.id }) { tbl ->
                            FilterChip(
                                selected = pickedTable?.id == tbl.id,
                                onClick = { pickedTable = tbl },
                                label = { Text("${tbl.name} (${tbl.capacity}p)") }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = pickedTable != null,
                    onClick = {
                        pickedTable?.let { viewModel.seatToTable(isWaitlist, entryId, it) }
                        seatTarget = null
                    }
                ) { Text("Seat Guest") }
            },
            dismissButton = { TextButton(onClick = { seatTarget = null }) { Text("Cancel") } }
        )
    }
}
