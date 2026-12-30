package com.yopos.app.presentation.superadmin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.yopos.app.data.model.OutletDetail
import com.yopos.app.domain.usecase.BusinessRules
import com.yopos.app.presentation.common.components.YoposEmptyState
import com.yopos.app.presentation.common.theme.*
import com.yopos.app.presentation.settings.SettingSwitch
import com.yopos.app.presentation.settings.SettingTextField

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OutletsScreen(
    orgId: String,
    state: SuperAdminUiState,
    currency: String,
    onSaveOutlet: (OutletDetail) -> Unit,
    onArchiveOutlet: (String) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<OutletDetail?>(null) }
    var confirmDelete by remember { mutableStateOf<OutletDetail?>(null) }

    val filtered = remember(state.outletDetails, search) {
        val q = search.trim().lowercase()
        if (q.isEmpty()) state.outletDetails
        else state.outletDetails.filter { it.name.lowercase().contains(q) || it.address.lowercase().contains(q) || it.outletId.lowercase().contains(q) }
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SuperAdminHeader("Outlet Management", "${state.outletDetails.size} outlet(s) in organization")

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Search outlets...") },
                leadingIcon = { Icon(Icons.Rounded.Search, null, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = { editing = OutletDetail(orgId = orgId) },
                colors = ButtonDefaults.buttonColors(containerColor = SaPurple, contentColor = Color.White),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("New Outlet")
            }
        }

        if (filtered.isEmpty()) {
            YoposEmptyState(
                icon = Icons.Rounded.Store,
                title = "No outlets yet",
                subtitle = "Create your first outlet to start managing multi-location operations.",
                actionLabel = "Create First Outlet",
                onAction = { editing = OutletDetail(orgId = orgId) }
            )
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(filtered, key = { it.outletId }) { o ->
                    val stats = state.chainSummaries.firstOrNull { it.outlet.outletId == o.outletId }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = YoDarkSurface,
                        border = BorderStroke(1.dp, if (o.isActive) SaPurpleLight.copy(alpha = 0.45f) else YoDarkLine),
                        modifier = Modifier.fillMaxWidth().clickable { editing = o }
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(o.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = YoDarkText)
                                    Text(o.address.ifBlank { "No address set" }, style = MaterialTheme.typography.bodySmall, color = YoDarkMuted)
                                }
                                Surface(shape = RoundedCornerShape(999.dp), color = (if (o.isActive) YoEmerald else YoError).copy(alpha = 0.16f)) {
                                    Text(
                                        if (o.isActive) "ACTIVE" else "INACTIVE",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (o.isActive) YoEmerald else YoError,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "Hours: ${o.operatingHours} • ${stats?.ticketCount ?: 0} bills • ${BusinessRules.formatCurrency(stats?.revenuePaise ?: 0L, currency)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = YoDarkMuted
                                )
                                IconButton(onClick = { confirmDelete = o }, modifier = Modifier.size(30.dp)) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Archive", tint = YoError, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editing?.let { current ->
        var name by remember { mutableStateOf(current.name) }
        var address by remember { mutableStateOf(current.address) }
        var phone by remember { mutableStateOf(current.phone) }
        var gstin by remember { mutableStateOf(current.gstin) }
        var logo by remember { mutableStateOf(current.logoUrl) }
        var manager by remember { mutableStateOf(current.managerName) }
        var hours by remember { mutableStateOf(current.operatingHours) }
        var active by remember { mutableStateOf(current.isActive) }

        ModalBottomSheet(onDismissRequest = { editing = null }, containerColor = YoDarkSurface) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (current.outletId.isBlank()) "Create New Outlet" else "Edit Outlet", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                SettingTextField("Outlet Name *", name, { name = it }, isError = name.isBlank())
                SettingTextField("Address / City", address, { address = it })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingTextField("Phone", phone, { phone = it }, keyboardType = KeyboardType.Phone, modifier = Modifier.weight(1f))
                    SettingTextField("Hours", hours, { hours = it }, modifier = Modifier.weight(1f))
                }
                SettingTextField("GSTIN Override (Optional)", gstin, { gstin = it })
                SettingTextField("Logo URL Override (Optional)", logo, { logo = it })
                SettingTextField("Assigned Manager", manager, { manager = it })
                SettingSwitch("Outlet Active", active, { active = it })
                Button(
                    enabled = name.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = SaPurple, contentColor = Color.White),
                    onClick = {
                        onSaveOutlet(
                            current.copy(
                                name = name, address = address, phone = phone,
                                gstin = gstin, logoUrl = logo, managerName = manager,
                                operatingHours = hours, isActive = active
                            )
                        )
                        editing = null
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Save Outlet", fontWeight = FontWeight.ExtraBold) }
            }
        }
    }

    confirmDelete?.let { o ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            containerColor = YoDarkSurface,
            title = { Text("Archive Outlet?", fontWeight = FontWeight.Bold) },
            text = { Text("This will deactivate and hide \"${o.name}\" from active operations.") },
            confirmButton = {
                Button(colors = ButtonDefaults.buttonColors(containerColor = YoError), onClick = {
                    onArchiveOutlet(o.outletId)
                    confirmDelete = null
                }) { Text("Archive") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } }
        )
    }
}
