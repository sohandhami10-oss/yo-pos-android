package com.yopos.app.presentation.superadmin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yopos.app.domain.model.Outlet
import com.yopos.app.domain.model.OutletConfig
import com.yopos.app.domain.model.UserRole
import com.yopos.app.domain.usecase.BusinessRules
import com.yopos.app.presentation.common.theme.YoCrimson
import com.yopos.app.presentation.common.theme.YoEmerald
import com.yopos.app.presentation.common.theme.YoPurple
import com.yopos.app.presentation.common.theme.YoWarning
import com.yopos.app.presentation.navigation.AppDestination
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SuperAdminHostScreen(
    destination: AppDestination,
    orgId: String,
    activeOutletId: String?,
    config: OutletConfig,
    viewModel: SuperAdminViewModel = hiltViewModel()
) {
    LaunchedEffect(orgId, activeOutletId) {
        viewModel.bind(orgId, activeOutletId)
    }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.message) {
        val msg = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        viewModel.clearMessage()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(destination.label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)

            when (destination) {
                AppDestination.SA_DASHBOARD, AppDestination.SA_REPORTS -> {
                    val totalRev = state.chainSummaries.sumOf { it.revenuePaise }
                    val totalTickets = state.chainSummaries.sumOf { it.ticketCount }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = YoPurple.copy(alpha = 0.16f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column {
                                Text("Chain Revenue (Today)", style = MaterialTheme.typography.bodyMedium)
                                Text(BusinessRules.formatCurrency(totalRev, config.currency), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, color = YoWarning)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Outlets: ${state.outlets.size}", fontWeight = FontWeight.Bold)
                                Text("Tickets: $totalTickets", color = YoEmerald, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(state.chainSummaries, key = { it.outlet.outletId }) { sum ->
                            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface) {
                                Row(modifier = Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Column {
                                        Text(sum.outlet.name, fontWeight = FontWeight.Bold)
                                        Text("${sum.ticketCount} paid bills", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text(BusinessRules.formatCurrency(sum.revenuePaise, config.currency), fontWeight = FontWeight.ExtraBold, color = YoEmerald)
                                }
                            }
                        }
                    }
                }

                AppDestination.SA_OUTLETS -> {
                    var showCreate by remember { mutableStateOf(false) }
                    Button(onClick = { showCreate = true }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Create New Outlet")
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(state.outlets, key = { it.outletId }) { o ->
                            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
                                Row(modifier = Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(o.name, fontWeight = FontWeight.Bold)
                                        Text(o.address.ifBlank { o.outletId }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(checked = o.isActive, onCheckedChange = { viewModel.toggleOutletActive(o) })
                                }
                            }
                        }
                    }
                    if (showCreate) {
                        var name by remember { mutableStateOf("") }
                        var addr by remember { mutableStateOf("") }
                        var phone by remember { mutableStateOf("") }
                        AlertDialog(
                            onDismissRequest = { showCreate = false },
                            containerColor = MaterialTheme.colorScheme.surface,
                            title = { Text("Create Outlet") },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Outlet Name *") }, singleLine = true)
                                    OutlinedTextField(value = addr, onValueChange = { addr = it }, label = { Text("Address") }, singleLine = true)
                                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone") }, singleLine = true)
                                }
                            },
                            confirmButton = {
                                Button(onClick = {
                                    if (name.isNotBlank()) { viewModel.createOutlet(name, addr, phone); showCreate = false }
                                }) { Text("Create") }
                            },
                            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Cancel") } }
                        )
                    }
                }

                AppDestination.SA_STAFF -> {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(state.orgUsers, key = { it.uid }) { u ->
                            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(u.name, fontWeight = FontWeight.Bold)
                                            Text("${u.email} • PIN: ${u.pin.ifBlank { "—" }}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Switch(checked = u.active, onCheckedChange = { viewModel.toggleUserActive(u) })
                                    }
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        items(UserRole.entries.toList()) { r ->
                                            FilterChip(
                                                selected = u.role == r,
                                                onClick = { viewModel.updateUserRole(u, r) },
                                                label = { Text(r.displayName, style = MaterialTheme.typography.labelSmall) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                AppDestination.SA_MENU_COPY -> {
                    var src by remember { mutableStateOf<Outlet?>(state.outlets.firstOrNull()) }
                    var dst by remember { mutableStateOf<Outlet?>(state.outlets.getOrNull(1)) }
                    Text("Source Outlet:", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(state.outlets, key = { it.outletId }) { o ->
                            FilterChip(selected = src?.outletId == o.outletId, onClick = { src = o }, label = { Text(o.name) })
                        }
                    }
                    Text("Target Outlet:", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(state.outlets.filter { it.outletId != src?.outletId }, key = { it.outletId }) { o ->
                            FilterChip(selected = dst?.outletId == o.outletId, onClick = { dst = o }, label = { Text(o.name) })
                        }
                    }
                    Button(
                        enabled = src != null && dst != null && !state.isBusy,
                        onClick = { viewModel.copyMenu(src!!.outletId, dst!!.outletId) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (state.isBusy) "Copying..." else "Safe Merge Menu Items")
                    }
                }

                AppDestination.SA_ORG_SETTINGS -> {
                    var name by remember { mutableStateOf(config.resName) }
                    var gstin by remember { mutableStateOf(config.gstin) }
                    var currency by remember { mutableStateOf(config.currency) }
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Organization Name") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = gstin, onValueChange = { gstin = it }, label = { Text("Org GSTIN") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = currency, onValueChange = { currency = it }, label = { Text("Currency Symbol") }, modifier = Modifier.fillMaxWidth())
                    Button(onClick = { viewModel.saveOrgSettings(name, gstin, currency) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Save Organization Settings")
                    }
                }

                AppDestination.SA_AUDIT -> {
                    val fmt = remember { SimpleDateFormat("dd MMM HH:mm", Locale.US) }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(state.auditLogs, key = { it.id }) { log ->
                            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface) {
                                Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(log.action, fontWeight = FontWeight.ExtraBold, color = YoPurple)
                                        Text(fmt.format(Date(log.timestampMs)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (log.details.isNotBlank()) {
                                        Text(log.details, style = MaterialTheme.typography.bodyMedium)
                                    }
                                    Text("${log.user} (${log.role})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }

                else -> Unit
            }
        }
    }
}
