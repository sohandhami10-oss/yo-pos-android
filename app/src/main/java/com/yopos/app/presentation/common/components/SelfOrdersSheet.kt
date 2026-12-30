package com.yopos.app.presentation.common.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
    onDismiss: () -> Unit
) {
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
                            text = "Guest QR Self-Orders (${selfOrders.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = YoDarkText
                        )
                        Text(
                            text = "Incoming orders from dosapodipointinventory.free.nf",
                            style = MaterialTheme.typography.labelSmall,
                            color = YoDarkMuted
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
                    modifier = Modifier.heightIn(max = 420.dp),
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
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = YoWarning.copy(alpha = 0.18f)
                                        ) {
                                            Text(
                                                text = so.table.ifBlank { "COUNTER" },
                                                style = MaterialTheme.typography.labelMedium,
                                                color = YoWarning,
                                                fontWeight = FontWeight.ExtraBold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                        Column {
                                            Text(
                                                text = so.guestName.ifBlank { "Walk-in Guest" },
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = YoDarkText,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = listOfNotNull(so.guestPhone.takeIf { it.isNotBlank() }, timeStr).joinToString(" • "),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = YoDarkMuted
                                            )
                                        }
                                    }
                                    Text(
                                        text = BusinessRules.formatCurrency(totalPaise, currency),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = YoEmerald
                                    )
                                }

                                HorizontalDivider(color = YoDarkLine.copy(alpha = 0.6f))

                                so.items.forEach { item ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "${item.qty}× ${item.name}${if (item.notes.isNotBlank()) " (${item.notes})" else ""}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = YoDarkText,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = BusinessRules.formatCurrency(item.pricePaise * item.qty, currency),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = YoDarkMuted
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = { onApprove(so) },
                                        colors = ButtonDefaults.buttonColors(containerColor = YoEmerald, contentColor = Color(0xFF042F1E)),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text("Approve & Fire KOT", fontWeight = FontWeight.ExtraBold, maxLines = 1)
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
}
