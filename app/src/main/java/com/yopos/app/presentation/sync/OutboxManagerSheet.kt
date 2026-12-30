package com.yopos.app.presentation.sync

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yopos.app.data.sync.RealtimeSyncSnapshot
import com.yopos.app.data.sync.SyncHealthState
import com.yopos.app.presentation.common.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OutboxManagerSheet(
    snapshot: RealtimeSyncSnapshot,
    onForceSync: () -> Unit,
    onRetryOp: (String) -> Unit,
    onRetryAllDlq: () -> Unit,
    onDiscardOp: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val fmt = remember { SimpleDateFormat("dd MMM, hh:mm:ss a", Locale.getDefault()) }
    val healthColor = when (snapshot.syncState) {
        SyncHealthState.SYNCED -> YoEmerald
        SyncHealthState.SYNCING -> YoBlue
        SyncHealthState.OFFLINE -> YoWarning
        SyncHealthState.ATTENTION_DLQ, SyncHealthState.ERROR -> YoError
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = YoDarkSurface
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Realtime Sync & Outbox",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = YoDarkText
                        )
                        Text(
                            snapshot.lastSyncAtMs.takeIf { it > 0L }?.let { "Last sync: ${fmt.format(Date(it))}" }
                                ?: "Automatic WorkManager + Firestore sync",
                            style = MaterialTheme.typography.labelSmall,
                            color = YoDarkMuted
                        )
                    }
                    Surface(shape = RoundedCornerShape(999.dp), color = healthColor.copy(alpha = 0.16f)) {
                        Text(
                            snapshot.syncState.label.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            color = healthColor,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Cross-module live health KPIs
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SyncStatCard("Live Orders", snapshot.liveOrderCount.toString(), YoEmerald, Modifier.weight(1f))
                    SyncStatCard("Tables Active", snapshot.activeTableCount.toString(), YoBlue, Modifier.weight(1f))
                    SyncStatCard("Pending Ops", snapshot.pendingCount.toString(), YoWarning, Modifier.weight(1f))
                    SyncStatCard("Dead Letters", snapshot.deadLetterCount.toString(), YoError, Modifier.weight(1f))
                }
            }

            snapshot.lastError?.let { err ->
                item {
                    Surface(shape = RoundedCornerShape(12.dp), color = YoError.copy(alpha = 0.14f), modifier = Modifier.fillMaxWidth()) {
                        Text(err, style = MaterialTheme.typography.bodySmall, color = YoError, modifier = Modifier.padding(10.dp))
                    }
                }
            }

            // Force Sync action button
            item {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onForceSync,
                        enabled = snapshot.isOnline,
                        colors = ButtonDefaults.buttonColors(containerColor = YoCrimson),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Sync, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Force Sync Now")
                    }
                    if (snapshot.deadLetterCount > 0) {
                        OutlinedButton(onClick = onRetryAllDlq) {
                            Text("Retry All DLQ")
                        }
                    }
                }
            }

            // Device Presence section
            item {
                Text(
                    "Online Terminals (${snapshot.activeDevices.count { it.isRecentlyActive }})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = YoDarkText
                )
            }
            if (snapshot.activeDevices.isEmpty()) {
                item {
                    Text("No active terminal heartbeats yet.", style = MaterialTheme.typography.bodySmall, color = YoDarkMuted)
                }
            } else {
                items(snapshot.activeDevices.take(8), key = { it.deviceId }) { dev ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = YoDarkSurfaceElevated,
                        border = BorderStroke(1.dp, YoDarkLine),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(if (dev.isRecentlyActive) YoEmerald else YoDarkMuted)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(dev.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = YoDarkText)
                                Text("${dev.role} • ${dev.deviceId.takeLast(6)}", style = MaterialTheme.typography.labelSmall, color = YoDarkMuted)
                            }
                            Text(
                                if (dev.isRecentlyActive) "ONLINE" else "IDLE",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (dev.isRecentlyActive) YoEmerald else YoDarkMuted,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Pending Outbox section
            item {
                Text(
                    "Pending Outbox Queue (${snapshot.pendingCount})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = YoDarkText
                )
            }
            if (snapshot.pendingOps.isEmpty()) {
                item {
                    Surface(shape = RoundedCornerShape(12.dp), color = YoEmerald.copy(alpha = 0.1f), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "All offline actions are synced. No pending writes.",
                            style = MaterialTheme.typography.bodySmall,
                            color = YoEmerald,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            } else {
                items(snapshot.pendingOps, key = { it.opId }) { op ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = YoDarkSurfaceElevated,
                        border = BorderStroke(1.dp, YoWarning.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(op.type, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = YoWarning)
                                Text("Retries: ${op.retries}/10", style = MaterialTheme.typography.labelSmall, color = YoDarkMuted)
                            }
                            Text(fmt.format(Date(op.createdAt)), style = MaterialTheme.typography.labelSmall, color = YoDarkMuted)
                            op.lastError?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = YoError, maxLines = 2)
                            }
                        }
                    }
                }
            }

            // Dead Letter Queue (DLQ) section
            if (snapshot.deadLetterOps.isNotEmpty()) {
                item {
                    Text(
                        "Dead Letter Queue (${snapshot.deadLetterCount}) — Action Required",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = YoError
                    )
                }
                items(snapshot.deadLetterOps, key = { it.opId }) { op ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = YoError.copy(alpha = 0.1f),
                        border = BorderStroke(1.dp, YoError.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(op.type, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = YoError)
                                Text("Failed (${op.retries})", style = MaterialTheme.typography.labelSmall, color = YoError)
                            }
                            Text(op.lastError ?: "Permanent sync failure", style = MaterialTheme.typography.bodySmall, color = YoDarkText)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { onRetryOp(op.opId) }) { Text("Retry") }
                                TextButton(onClick = { onDiscardOp(op.opId) }) { Text("Discard", color = YoError) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SyncStatCard(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = YoDarkSurfaceElevated,
        border = BorderStroke(1.dp, YoDarkLine),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = color)
            Text(label, style = MaterialTheme.typography.labelSmall, color = YoDarkMuted, maxLines = 1)
        }
    }
}
