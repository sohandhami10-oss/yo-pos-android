package com.yopos.app.presentation.common.components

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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yopos.app.data.model.TableServiceAlert
import com.yopos.app.data.repository.SelfOrderEntry
import com.yopos.app.domain.usecase.BusinessRules
import com.yopos.app.presentation.common.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SelfOrdersSheet(
    selfOrders: List<SelfOrderEntry>,
    currency: String,
    onApprove: (SelfOrderEntry) -> Unit,
    onReject: (SelfOrderEntry) -> Unit,
    onOpenCounterQr: () -> Unit,
    onDismiss: () -> Unit,
    tableAlerts: List<TableServiceAlert> = emptyList(),
    onResolveAlert: (TableServiceAlert) -> Unit = {}
) {
    var editingOrder by remember { mutableStateOf<SelfOrderEntry?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = YoDarkSurface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, tint = YoWarning)
                    Column {
                        Text(
                            text = "QR Table Ordering 2.0 (${selfOrders.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = YoDarkText
                        )
                        Text(
                            text = "${tableAlerts.size} active waiter/bill alert(s)",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (tableAlerts.isNotEmpty()) YoCrimsonLight else YoDarkMuted
                        )
                    }
                }
                OutlinedButton(
                    onClick = onOpenCounterQr,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    border = BorderStroke(1.dp, YoEmerald.copy(alpha = 0.6f))
                ) {
                    Icon(Icons.Rounded.QrCode2, contentDescription = null, tint = YoEmerald, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("QR", color = YoEmerald, fontWeight = FontWeight.Bold)
                }
            }

            // Live Waiter Call / Bill Request Alerts
            if (tableAlerts.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    tableAlerts.forEach { alert ->
                        val isBill = alert.type == "REQUEST_BILL"
                        val accent = if (isBill) YoBlue else YoCrimsonLight
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = accent.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                                    Icon(if (isBill) Icons.Rounded.ReceiptLong else Icons.Rounded.NotificationsActive, null, tint = accent, modifier = Modifier.size(18.dp))
                                    Column {
                                        Text(
                                            text = "${alert.table} • ${if (isBill) "Requested Bill" else "Called Waiter"}",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = YoDarkText
                                        )
                                        if (alert.note.isNotBlank()) {
                                            Text(alert.note, style = MaterialTheme.typography.labelSmall, color = YoDarkMuted)
                                        }
                                    }
                                }
                                TextButton(onClick = { onResolveAlert(alert) }) {
                                    Text("Done", color = YoEmerald, fontWeight = FontWeight.ExtraBold)
                                }
                            }
                        }
                    }
                }
            }

            if (selfOrders.isEmpty()) {
                YoposEmptyState(
                    icon = Icons.Rounded.QrCodeScanner,
                    title = "No pending self-orders",
                    subtitle = "Guest QR table orders awaiting confirmation will appear here live.",
                    actionLabel = "View / Download Counter QR",
                    onAction = onOpenCounterQr
                )
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(selfOrders, key = { it.id }) { so ->
                        val totalPaise = so.items.sumOf { it.pricePaise * it.qty }
                        val timeStr = SimpleDateFormat("hh:mm a", Locale.US).format(Date(so.createdAtMs))
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = YoDarkBackground,
                            border = BorderStroke(1.dp, YoWarning.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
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
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Surface(shape = RoundedCornerShape(8.dp), color = YoWarning.copy(alpha = 0.18f)) {
                                            Text(
                                                text = "SELF-ORDER • ${so.table.ifBlank { "COUNTER" }}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = YoWarning,
                                                fontWeight = FontWeight.ExtraBold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                        Column {
                                            Text(so.guestName.ifBlank { "Walk-in Guest" }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = YoDarkText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(listOfNotNull(so.guestPhone.takeIf { it.isNotBlank() }, timeStr).joinToString(" • "), style = MaterialTheme.typography.labelSmall, color = YoDarkMuted)
                                        }
                                    }
                                    Text(BusinessRules.formatCurrency(totalPaise, currency), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, color = YoEmerald)
                                }

                                HorizontalDivider(color = YoDarkLine.copy(alpha = 0.6f))

                                so.items.forEach { item ->
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("${item.qty}× ${item.name}${if (item.notes.isNotBlank()) " (${item.notes})" else ""}", style = MaterialTheme.typography.bodySmall, color = YoDarkText, modifier = Modifier.weight(1f))
                                        Text(BusinessRules.formatCurrency(item.pricePaise * item.qty, currency), style = MaterialTheme.typography.bodySmall, color = YoDarkMuted)
                                    }
                                }

                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Button(
                                        onClick = { onApprove(so) },
                                        colors = ButtonDefaults.buttonColors(containerColor = YoEmerald, contentColor = Color(0xFF042F1E)),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Rounded.CheckCircle, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Approve", fontWeight = FontWeight.ExtraBold, maxLines = 1)
                                    }
                                    OutlinedButton(
                                        onClick = { editingOrder = so },
                                        border = BorderStroke(1.dp, YoBlue.copy(alpha = 0.6f)),
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Text("Modify", color = YoBlue, fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(
                                        onClick = { onReject(so) },
                                        border = BorderStroke(1.dp, YoError.copy(alpha = 0.6f)),
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Text("Reject", color = YoError, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Modify Self-Order items before approving
    editingOrder?.let { orig ->
        var modifiedItems by remember { mutableStateOf(orig.items) }
        AlertDialog(
            onDismissRequest = { editingOrder = null },
            containerColor = YoDarkSurface,
            title = { Text("Modify Order • ${orig.table}", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    modifiedItems.forEachIndexed { idx, item ->
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(item.name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = YoDarkText)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = {
                                    modifiedItems = if (item.qty <= 1) modifiedItems.filterIndexed { i, _ -> i != idx }
                                    else modifiedItems.toMutableList().also { it[idx] = item.copy(qty = item.qty - 1) }
                                }) { Icon(Icons.Rounded.RemoveCircleOutline, null, modifier = Modifier.size(18.dp)) }
                                Text("${item.qty}", fontWeight = FontWeight.Bold)
                                IconButton(onClick = {
                                    modifiedItems = modifiedItems.toMutableList().also { it[idx] = item.copy(qty = item.qty + 1) }
                                }) { Icon(Icons.Rounded.AddCircleOutline, null, modifier = Modifier.size(18.dp)) }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = modifiedItems.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = YoEmerald, contentColor = Color(0xFF042F1E)),
                    onClick = {
                        onApprove(orig.copy(items = modifiedItems))
                        editingOrder = null
                    }
                ) { Text("Approve Modified") }
            },
            dismissButton = { TextButton(onClick = { editingOrder = null }) { Text("Cancel") } }
        )
    }
}
