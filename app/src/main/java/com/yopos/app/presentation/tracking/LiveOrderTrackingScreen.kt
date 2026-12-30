package com.yopos.app.presentation.tracking

import android.content.Intent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yopos.app.data.model.OrderTrackingStage
import com.yopos.app.data.model.TrackedOrderSnapshot
import com.yopos.app.domain.model.OutletConfig
import com.yopos.app.domain.usecase.BusinessRules
import com.yopos.app.presentation.common.components.YoposEmptyState
import com.yopos.app.presentation.common.theme.*
import com.yopos.app.util.UpiQrGenerator

@Composable
fun LiveOrderTrackingScreen(
    orgId: String,
    outletId: String,
    config: OutletConfig,
    viewModel: LiveOrderTrackingViewModel = hiltViewModel()
) {
    LaunchedEffect(orgId, outletId) { viewModel.bind(orgId, outletId) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var qrOrder by remember { mutableStateOf<TrackedOrderSnapshot?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(YoDarkBackground)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("Live Order Tracking", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = YoDarkText)
                Text("Real-time 7-stage customer tracker synced with KDS & Billing", style = MaterialTheme.typography.labelSmall, color = YoDarkMuted)
            }
            Surface(shape = RoundedCornerShape(999.dp), color = YoEmerald.copy(alpha = 0.16f)) {
                Text("LIVE", style = MaterialTheme.typography.labelSmall, color = YoEmerald, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
            }
        }

        // Channel filters
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("ALL" to "All", "DINE_IN" to "Dine-In", "TAKEAWAY" to "Takeaway", "DELIVERY" to "Delivery").forEach { (key, label) ->
                FilterChip(
                    selected = state.selectedChannel == key,
                    onClick = { viewModel.selectChannel(key) },
                    label = { Text(label) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = YoCrimson, selectedLabelColor = Color.White)
                )
            }
        }

        OutlinedTextField(
            value = state.searchQuery,
            onValueChange = viewModel::updateSearch,
            placeholder = { Text("Search table or order ID...") },
            leadingIcon = { Icon(Icons.Rounded.Search, null, modifier = Modifier.size(18.dp)) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        )

        if (state.filteredOrders.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                YoposEmptyState(
                    icon = Icons.Rounded.Timeline,
                    title = "No live orders to track",
                    subtitle = "Orders sent to kitchen (KOT) appear here automatically with live progress & customer QR links."
                )
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(state.filteredOrders, key = { it.id }) { order ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = YoDarkSurface,
                        border = BorderStroke(1.dp, YoDarkLine),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column {
                                    Text("${order.table} • ${order.channel.label}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = YoDarkText)
                                    Text("Order ${order.orderNumber} • ${order.stage.label}", style = MaterialTheme.typography.labelSmall, color = YoEmerald, fontWeight = FontWeight.Bold)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (order.etaMins > 0) {
                                        Surface(shape = RoundedCornerShape(999.dp), color = YoWarning.copy(alpha = 0.16f)) {
                                            Text("~${order.etaMins} min", style = MaterialTheme.typography.labelSmall, color = YoWarning, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                                        }
                                    }
                                    IconButton(onClick = { qrOrder = order }) {
                                        Icon(Icons.Rounded.QrCode2, contentDescription = "Tracking QR", tint = YoCrimsonLight)
                                    }
                                    IconButton(onClick = {
                                        val link = UpiQrGenerator.buildTrackingUrl(order.orderNumber, config, orgId, outletId)
                                        runCatching {
                                            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_TEXT, "Track your order live at ${config.resName}:\n$link")
                                            }, "Share Tracking Link"))
                                        }
                                    }) {
                                        Icon(Icons.Rounded.Share, contentDescription = "Share link", tint = YoBlue)
                                    }
                                }
                            }

                            // 7-Stage Progress Timeline
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    OrderTrackingStage.entries.forEach { st ->
                                        val done = st.step <= order.stage.step
                                        val dotColor by animateColorAsState(if (done) YoEmerald else YoDarkSurfaceElevated, label = "trackDot")
                                        Box(
                                            modifier = Modifier
                                                .size(if (st == order.stage) 22.dp else 14.dp)
                                                .clip(CircleShape)
                                                .background(dotColor),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (done) {
                                                Icon(Icons.Rounded.Check, null, tint = Color(0xFF042F1E), modifier = Modifier.size(10.dp))
                                            }
                                        }
                                        if (st != OrderTrackingStage.PAID) {
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(3.dp)
                                                    .background(if (st.step < order.stage.step) YoEmerald else YoDarkLine)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "Stage ${order.stage.step + 1}/7: ${order.stage.label}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = YoDarkMuted
                                )
                            }

                            HorizontalDivider(color = YoDarkLine.copy(alpha = 0.6f))

                            // Item-level status
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                order.items.forEach { item ->
                                    val pillColor = when (item.status) {
                                        "READY", "SERVED" -> YoEmerald
                                        "PREPARING" -> YoWarning
                                        else -> YoBlue
                                    }
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text("${item.qty}× ${item.name}", style = MaterialTheme.typography.bodySmall, color = YoDarkText)
                                        Surface(shape = RoundedCornerShape(6.dp), color = pillColor.copy(alpha = 0.16f)) {
                                            Text(item.status, style = MaterialTheme.typography.labelSmall, color = pillColor, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                        }
                                    }
                                }
                            }

                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Total Value", style = MaterialTheme.typography.labelSmall, color = YoDarkMuted)
                                Text(BusinessRules.formatCurrency(order.totalPaise, config.currency), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, color = YoEmerald)
                            }
                        }
                    }
                }
            }
        }
    }

    qrOrder?.let { order ->
        val url = remember(order) { UpiQrGenerator.buildTrackingUrl(order.orderNumber, config, orgId, outletId) }
        val bmp = remember(url) { UpiQrGenerator.generateQrBitmap(url, 380) }
        AlertDialog(
            onDismissRequest = { qrOrder = null },
            containerColor = YoDarkSurface,
            title = { Text("Customer Tracking QR", fontWeight = FontWeight.Bold) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    if (bmp != null) {
                        Surface(color = Color.White, shape = RoundedCornerShape(14.dp)) {
                            Image(bmp.asImageBitmap(), null, modifier = Modifier.size(200.dp).padding(10.dp))
                        }
                    }
                    Text("${order.table} • ${order.orderNumber}", fontWeight = FontWeight.Bold)
                    Text(url, style = MaterialTheme.typography.labelSmall, color = YoDarkMuted, maxLines = 2)
                }
            },
            confirmButton = { TextButton(onClick = { qrOrder = null }) { Text("Close") } }
        )
    }
}
