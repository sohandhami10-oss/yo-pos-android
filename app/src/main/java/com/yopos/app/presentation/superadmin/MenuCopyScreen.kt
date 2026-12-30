package com.yopos.app.presentation.superadmin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yopos.app.presentation.common.theme.*
import com.yopos.app.presentation.settings.SettingSwitch

@Composable
fun MenuCopyScreen(
    state: SuperAdminUiState,
    onCopy: (sourceId: String, targetIds: List<String>, overwrite: Boolean, categoryFilter: String?) -> Unit
) {
    var sourceId by remember(state.outlets) { mutableStateOf(state.outlets.firstOrNull()?.outletId.orEmpty()) }
    var targetIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var overwrite by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SuperAdminHeader("Menu Copy & Merge", "Copy full menu items between outlets in bulk")

        Surface(shape = RoundedCornerShape(16.dp), color = YoDarkSurface, border = BorderStroke(1.dp, YoDarkLine)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("1. Select Source Outlet", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = SaPurpleLight)
                state.outlets.forEach { o ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = sourceId == o.outletId, onClick = {
                            sourceId = o.outletId
                            targetIds = targetIds - o.outletId
                        })
                        Text(o.name, color = YoDarkText)
                    }
                }
            }
        }

        Surface(shape = RoundedCornerShape(16.dp), color = YoDarkSurface, border = BorderStroke(1.dp, YoDarkLine)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("2. Select Target Outlet(s)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = YoEmerald)
                val candidates = state.outlets.filter { it.outletId != sourceId }
                if (candidates.isEmpty()) {
                    Text("Add at least two outlets to copy menus.", style = MaterialTheme.typography.bodySmall, color = YoDarkMuted)
                } else {
                    candidates.forEach { o ->
                        val checked = targetIds.contains(o.outletId)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = checked, onCheckedChange = {
                                targetIds = if (it) targetIds + o.outletId else targetIds - o.outletId
                            })
                            Text(o.name, color = YoDarkText)
                        }
                    }
                }
            }
        }

        Surface(shape = RoundedCornerShape(16.dp), color = YoDarkSurface, border = BorderStroke(1.dp, YoDarkLine)) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SettingSwitch(
                    "Overwrite existing items with same ID",
                    overwrite,
                    { overwrite = it },
                    subtitle = "Off = Merge mode (skip duplicate item names)"
                )
            }
        }

        if (state.isBusy || state.copyProgress > 0f) {
            Surface(shape = RoundedCornerShape(14.dp), color = SaPurple.copy(alpha = 0.14f), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(state.copyStatusText.ifBlank { "Copying menu..." }, style = MaterialTheme.typography.labelLarge, color = SaPurpleLight, fontWeight = FontWeight.Bold)
                    LinearProgressIndicator(progress = { state.copyProgress }, modifier = Modifier.fillMaxWidth(), color = SaPurple)
                }
            }
        }

        Button(
            enabled = !state.isBusy && sourceId.isNotBlank() && targetIds.isNotEmpty(),
            colors = ButtonDefaults.buttonColors(containerColor = SaPurple, contentColor = Color.White),
            shape = RoundedCornerShape(14.dp),
            onClick = { onCopy(sourceId, targetIds.toList(), overwrite, null) },
            modifier = Modifier.fillMaxWidth().height(50.dp)
        ) {
            Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Copy Menu to ${targetIds.size} Outlet(s)", fontWeight = FontWeight.ExtraBold)
        }
    }
}
