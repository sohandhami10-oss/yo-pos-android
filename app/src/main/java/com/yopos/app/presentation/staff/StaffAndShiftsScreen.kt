package com.yopos.app.presentation.staff

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import com.yopos.app.domain.model.OperatorContext
import com.yopos.app.domain.model.OutletConfig
import com.yopos.app.domain.usecase.BusinessRules
import com.yopos.app.presentation.common.theme.YoCrimson
import com.yopos.app.presentation.common.theme.YoEmerald
import com.yopos.app.presentation.common.theme.YoPurple
import com.yopos.app.presentation.common.theme.YoWarning

@Composable
fun StaffAndShiftsScreen(
    orgId: String,
    outletId: String,
    operator: OperatorContext,
    config: OutletConfig,
    initialTab: Int = 0, // 0 = Shifts & Cash, 1 = Attendance & Leaves
    viewModel: StaffViewModel = hiltViewModel()
) {
    LaunchedEffect(orgId, outletId, operator.uid) {
        viewModel.bind(orgId, outletId, operator)
    }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var tab by remember(initialTab) { mutableIntStateOf(initialTab) }
    var showShiftDialog by remember { mutableStateOf(false) }
    var showLeaveDialog by remember { mutableStateOf(false) }

    LaunchedEffect(state.message) {
        val msg = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        viewModel.clearMessage()
    }

    val activeShift = state.shifts.firstOrNull { it.status == "OPEN" }
    val today = remember { viewModel.todayKey() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    label = { Text("Shifts & Cash") },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = YoPurple, selectedLabelColor = Color.White)
                )
                FilterChip(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    label = { Text("Attendance") },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = YoPurple, selectedLabelColor = Color.White)
                )
                FilterChip(
                    selected = tab == 2,
                    onClick = { tab = 2 },
                    label = { Text("Leaves (${state.leaveRequests.count { it.status == "PENDING" }})") },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = YoPurple, selectedLabelColor = Color.White)
                )
            }

            when (tab) {
                0 -> {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, if (activeShift != null) YoEmerald else MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = if (activeShift != null) "Shift OPEN" else "No Active Shift",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (activeShift != null) YoEmerald else YoWarning
                                )
                                if (activeShift != null) {
                                    Text("Opened by ${activeShift.openedBy}", style = MaterialTheme.typography.bodyMedium)
                                    Text("Float: ${BusinessRules.formatCurrency(activeShift.openingCashPaise, config.currency)}", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            Button(
                                onClick = { showShiftDialog = true },
                                colors = ButtonDefaults.buttonColors(containerColor = if (activeShift != null) YoCrimson else YoPurple)
                            ) {
                                Text(if (activeShift != null) "Close Shift" else "Open Shift")
                            }
                        }
                    }

                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(state.shifts, key = { it.id }) { s ->
                            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column {
                                        Text(s.openedBy, fontWeight = FontWeight.Bold)
                                        Text("Open: ${BusinessRules.formatCurrency(s.openingCashPaise, config.currency)}", style = MaterialTheme.typography.bodyMedium)
                                    }
                                    Text(s.status, color = if (s.status == "OPEN") YoEmerald else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                1 -> {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(state.staffList, key = { it.uid }) { staff ->
                            val todayRec = state.attendance.firstOrNull { it.staffUid == staff.uid && it.date == today }
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Column {
                                            Text(staff.name, fontWeight = FontWeight.Bold)
                                            Text(staff.role.displayName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Text(
                                            text = todayRec?.status ?: "UNMARKED",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = when (todayRec?.status) {
                                                "PRESENT" -> YoEmerald
                                                "LATE" -> YoWarning
                                                "ABSENT", "LEAVE" -> YoCrimson
                                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        listOf("PRESENT", "LATE", "LEAVE", "ABSENT").forEach { st ->
                                            FilterChip(
                                                selected = todayRec?.status == st,
                                                onClick = { viewModel.markAttendance(staff, st) },
                                                label = { Text(st, style = MaterialTheme.typography.labelSmall) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                else -> {
                    Button(onClick = { showLeaveDialog = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Request Leave")
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(state.leaveRequests, key = { it.id }) { lr ->
                            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(lr.staffName, fontWeight = FontWeight.Bold)
                                        Text(lr.status, color = if (lr.status == "APPROVED") YoEmerald else YoWarning, fontWeight = FontWeight.Bold)
                                    }
                                    Text("${lr.fromDate} → ${lr.toDate}: ${lr.reason}", style = MaterialTheme.typography.bodyMedium)
                                    if (lr.status == "PENDING" && operator.role.isAdmin) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Button(onClick = { viewModel.reviewLeave(lr.id, "APPROVED") }, colors = ButtonDefaults.buttonColors(containerColor = YoEmerald)) {
                                                Text("Approve", color = Color.Black)
                                            }
                                            OutlinedButton(onClick = { viewModel.reviewLeave(lr.id, "REJECTED") }) {
                                                Text("Reject", color = YoCrimson)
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
    }

    if (showShiftDialog) {
        var cashText by remember { mutableStateOf("0") }
        AlertDialog(
            onDismissRequest = { showShiftDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(if (activeShift != null) "Close Shift (Z-Report)" else "Open Shift") },
            text = {
                OutlinedTextField(
                    value = cashText,
                    onValueChange = { cashText = it },
                    label = { Text(if (activeShift != null) "Closing Cash (${config.currency})" else "Opening Float (${config.currency})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    val paise = BusinessRules.toPaise(cashText.toDoubleOrNull() ?: 0.0)
                    if (activeShift != null) viewModel.closeShift(activeShift.id, paise)
                    else viewModel.openShift(paise)
                    showShiftDialog = false
                }) { Text(if (activeShift != null) "Close" else "Open") }
            },
            dismissButton = { TextButton(onClick = { showShiftDialog = false }) { Text("Cancel") } }
        )
    }

    if (showLeaveDialog) {
        var fromDate by remember { mutableStateOf(today) }
        var toDate by remember { mutableStateOf(today) }
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showLeaveDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Submit Leave Request") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = fromDate, onValueChange = { fromDate = it }, label = { Text("From (YYYY-MM-DD)") }, singleLine = true)
                    OutlinedTextField(value = toDate, onValueChange = { toDate = it }, label = { Text("To (YYYY-MM-DD)") }, singleLine = true)
                    OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("Reason *") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (reason.isNotBlank()) {
                        viewModel.submitLeave(fromDate, toDate, reason.trim())
                        showLeaveDialog = false
                    }
                }) { Text("Submit") }
            },
            dismissButton = { TextButton(onClick = { showLeaveDialog = false }) { Text("Cancel") } }
        )
    }
}
