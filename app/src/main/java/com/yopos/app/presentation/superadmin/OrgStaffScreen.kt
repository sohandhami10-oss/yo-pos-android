package com.yopos.app.presentation.superadmin

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.unit.dp
import com.yopos.app.domain.model.UserRole
import com.yopos.app.domain.model.UserStaff
import com.yopos.app.presentation.common.theme.*
import com.yopos.app.presentation.settings.SettingDropdown
import com.yopos.app.presentation.settings.SettingTextField

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrgStaffScreen(
    state: SuperAdminUiState,
    onAssignStaff: (uid: String, name: String, email: String, role: UserRole, outletIds: List<String>) -> Unit,
    onUpdateRole: (UserStaff, UserRole) -> Unit,
    onToggleActive: (UserStaff) -> Unit,
    onRemoveStaff: (String) -> Unit
) {
    var search by remember { mutableStateOf("") }
    var showAssignSheet by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf<UserStaff?>(null) }

    val filtered = remember(state.orgUsers, search) {
        val q = search.trim().lowercase()
        if (q.isEmpty()) state.orgUsers
        else state.orgUsers.filter {
            it.name.lowercase().contains(q) || it.email.lowercase().contains(q) || it.uid.lowercase().contains(q)
        }
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SuperAdminHeader("Organization Staff & Roles", "${state.orgUsers.size} staff member(s) across chain")

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Search name, email, or UID...") },
                leadingIcon = { Icon(Icons.Rounded.Search, null, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = { showAssignSheet = true },
                colors = ButtonDefaults.buttonColors(containerColor = SaPurple, contentColor = Color.White),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Rounded.PersonAdd, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Assign UID")
            }
        }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(filtered, key = { it.uid }) { user ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = YoDarkSurface,
                    border = BorderStroke(1.dp, if (user.active) SaPurpleLight.copy(alpha = 0.35f) else YoDarkLine),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(user.name.ifBlank { user.email }, fontWeight = FontWeight.Bold, color = YoDarkText)
                                Text("${user.email} • UID: ${user.uid.take(10)}", style = MaterialTheme.typography.labelSmall, color = YoDarkMuted)
                                Text("Outlets: ${user.outlets.size.let { if (it == 0) "Global / All" else "$it assigned" }}", style = MaterialTheme.typography.labelSmall, color = SaPurpleLight)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Switch(checked = user.active, onCheckedChange = { onToggleActive(user) })
                                IconButton(onClick = { confirmRemove = user }) {
                                    Icon(Icons.Rounded.PersonRemove, contentDescription = "Remove", tint = YoError, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        SettingDropdown(
                            label = "Role",
                            selected = user.role.displayName,
                            options = UserRole.entries.map { it.displayName },
                            onSelected = { lbl ->
                                UserRole.entries.firstOrNull { it.displayName == lbl }?.let { onUpdateRole(user, it) }
                            }
                        )
                    }
                }
            }
        }
    }

    if (showAssignSheet) {
        var uid by remember { mutableStateOf("") }
        var name by remember { mutableStateOf("") }
        var email by remember { mutableStateOf("") }
        var role by remember { mutableStateOf(UserRole.CASHIER) }
        var selectedOutlets by remember { mutableStateOf<Set<String>>(state.outlets.map { it.outletId }.toSet()) }

        ModalBottomSheet(onDismissRequest = { showAssignSheet = false }, containerColor = YoDarkSurface) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Assign Staff UID", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                SettingTextField("Firebase Auth UID *", uid, { uid = it }, isError = uid.isBlank())
                SettingTextField("Full Name", name, { name = it })
                SettingTextField("Email Address", email, { email = it })
                SettingDropdown("Role", role.displayName, UserRole.entries.map { it.displayName }, { lbl ->
                    role = UserRole.entries.firstOrNull { it.displayName == lbl } ?: UserRole.CASHIER
                })
                Text("Grant Outlet Access:", style = MaterialTheme.typography.labelLarge, color = YoDarkMuted)
                state.outlets.forEach { o ->
                    val checked = selectedOutlets.contains(o.outletId)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = checked, onCheckedChange = {
                            selectedOutlets = if (it) selectedOutlets + o.outletId else selectedOutlets - o.outletId
                        })
                        Text(o.name, color = YoDarkText)
                    }
                }
                Button(
                    enabled = uid.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = SaPurple, contentColor = Color.White),
                    onClick = {
                        onAssignStaff(uid, name, email, role, selectedOutlets.toList())
                        showAssignSheet = false
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Assign Staff", fontWeight = FontWeight.ExtraBold) }
            }
        }
    }

    confirmRemove?.let { u ->
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            containerColor = YoDarkSurface,
            title = { Text("Remove Staff Access?", fontWeight = FontWeight.Bold) },
            text = { Text("Deactivate \"${u.name.ifBlank { u.email }}\" across all outlets?") },
            confirmButton = {
                Button(colors = ButtonDefaults.buttonColors(containerColor = YoError), onClick = {
                    onRemoveStaff(u.uid)
                    confirmRemove = null
                }) { Text("Deactivate") }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = null }) { Text("Cancel") } }
        )
    }
}
