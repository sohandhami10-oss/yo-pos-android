package com.yopos.app.presentation.tracking

import android.content.Intent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import com.yopos.app.data.model.LifecycleItemStatus
import com.yopos.app.data.model.LifecycleOrderStatus
import com.yopos.app.data.model.OrderLifecycleRecord
import com.yopos.app.domain.model.OutletConfig
import com.yopos.app.domain.usecase.BusinessRules
import com.yopos.app.presentation.common.components.YoposEmptyState
import com.yopos.app.presentation.common.theme.*
import com.yopos.app.util.UpiQrGenerator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
    val timeFmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }

    var qrOrder by remember { mutableStateOf<OrderLifecycleRecord?>(null) }
    var auditOrder by remember { mutableStateOf<OrderLifecycleRecord?>(null) }
    var forceCompleteTarget by remember { mutableStateOf<OrderLifecycleRecord?>(null) }
    var forceReason by remember { mutableStateOf("") }
    var showScanLookup by remember { mutableStateOf(false) }
    var scanInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(YoDarkBackground)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header with DYNAMIC real status pill (fixes hardcoded "LIVE" bug!)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Order Lifecycle Tracker",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = YoDarkText
                )
                Text(
                    "Synced with POS, KDS, Billing & CFD • Single Source of Truth",
                    style = MaterialTheme.typography.labelSmall,
                    color = YoDarkMuted
                )
            }
            val hasLive = state.liveCount > 0
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (hasLive) YoEmerald.copy(alpha = 0.16f) else YoDarkSurfaceElevated
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (hasLive) YoEmerald else YoDarkMuted)
                    )
                    Text(
                        if (hasLive) "${state.liveCount} LIVE" else "ALL CLOSED",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (hasLive) YoEmerald else YoDarkMuted,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }

        // Inline feedback banner
        state.message?.let { msg ->
            Surface(shape = RoundedCornerShape(10.dp), color = YoEmerald.copy(alpha = 0.15f), modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(msg, style = MaterialTheme.typography.bodySmall, color = YoEmerald, modifier = Modifier.weight(1f))
                    TextButton(onClick = viewModel::clearBanner) { Text("OK", color = YoEmerald) }
                }
            }
        }
        state.error?.let { err ->
            Surface(shape = RoundedCornerShape(10.dp), color = YoError.copy(alpha = 0.15f), modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(err, style = MaterialTheme.typography.bodySmall, color = YoError, modifier = Modifier.weight(1f))
                    TextButton(onClick = viewModel::clearBanner) { Text("Dismiss", color = YoError) }
                }
            }
        }

        // Status Tabs: LIVE | COMPLETED | CANCELLED | ALL
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TrackingTabFilter.entries.forEach { tab ->
                val count = when (tab) {
                    TrackingTabFilter.LIVE -> state.liveCount
                    TrackingTabFilter.COMPLETED -> state.completedCount
                    TrackingTabFilter.CANCELLED -> state.cancelledCount
                    TrackingTabFilter.ALL -> state.orders.size
                }
                FilterChip(
                    selected = state.selectedTab == tab,
                    onClick = { viewModel.selectTab(tab) },
                    label = { Text("${tab.label} ($count)") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = when (tab) {
                            TrackingTabFilter.LIVE -> YoEmerald
                            TrackingTabFilter.COMPLETED -> YoBlue
                            TrackingTabFilter.CANCELLED -> YoError
                            TrackingTabFilter.ALL -> YoCrimson
                        },
                        selectedLabelColor = Color.White
                    )
                )
            }
        }

        // Channel chips + QR lookup button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("ALL" to "All", "DINE_IN" to "Dine-In", "TAKEAWAY" to "Takeaway", "DELIVERY" to "Delivery").forEach { (key, label) ->
                    AssistChip(
                        onClick = { viewModel.selectChannel(key) },
                        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = if (state.selectedChannel == key) YoCrimson.copy(alpha = 0.2f) else YoDarkSurface,
                            labelColor = if (state.selectedChannel == key) YoCrimsonLight else YoDarkMuted
                        )
                    )
                }
            }
            FilledTonalButton(
                onClick = { showScanLookup = true },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Rounded.QrCodeScanner, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Check QR", style = MaterialTheme.typography.labelSmall)
            }
        }

        OutlinedTextField(
            value = state.searchQuery,
            onValueChange = viewModel::updateSearch,
            placeholder = { Text("Search table, order ID, or short code...") },
            leadingIcon = { Icon(Icons.Rounded.Search, null, modifier = Modifier.size(18.dp)) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        )

        if (state.filteredOrders.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                YoposEmptyState(
                    icon = if (state.selectedTab == TrackingTabFilter.LIVE) Icons.Rounded.Timeline else Icons.Rounded.Verified,
                    title = when (state.selectedTab) {
                        TrackingTabFilter.LIVE -> "No active live orders"
                        TrackingTabFilter.COMPLETED -> "No completed orders yet"
                        TrackingTabFilter.CANCELLED -> "No cancelled orders"
                        TrackingTabFilter.ALL -> "No orders found"
                    },
                    subtitle = if (state.selectedTab == TrackingTabFilter.LIVE) {
                        "Orders automatically move to Completed once PAID/CLOSED and lock forever."
                    } else {
                        "Completed orders are locked with closedAt timestamps and stopped live listeners."
                    }
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(state.filteredOrders, key = { it.orderId }) { order ->
                    OrderLifecycleCard(
                        order = order,
                        currency = config.currency,
                        timeFmt = timeFmt,
                        onOpenQr = { qrOrder = order },
                        onShare = {
                            val link = UpiQrGenerator.buildTrackingUrl(order.trackingToken.ifBlank { order.orderId }, config, orgId, outletId)
                            runCatching {
                                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, "Order ${order.orderNumber} status (${order.currentStatus.label}):\n$link")
                                }, "Share Order Link"))
                            }
                        },
                        onInspectStatus = { viewModel.inspectScannedOrder(order.orderId) },
                        onOpenAudit = { auditOrder = order },
                        onAdvanceItem = { lineId, next -> viewModel.advanceItemStatus(order, lineId, next) },
                        onRequestForceComplete = {
                            forceReason = ""
                            forceCompleteTarget = order
                        },
                        onReopenEarly = {
                            viewModel.reopenEarlyOrder(order, "Manager reopened early order", "Manager", isManager = true)
                        }
                    )
                }
            }
        }
    }

    // QR Code Modal (warns clearly if order is already completed!)
    qrOrder?.let { order ->
        val tokenRef = order.trackingToken.ifBlank { order.orderId }
        val url = remember(order) { UpiQrGenerator.buildTrackingUrl(tokenRef, config, orgId, outletId) }
        val bmp = remember(url) { UpiQrGenerator.generateQrBitmap(url, 380) }
        AlertDialog(
            onDismissRequest = { qrOrder = null },
            containerColor = YoDarkSurface,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        if (order.isLive) Icons.Rounded.QrCode2 else Icons.Rounded.Lock,
                        null,
                        tint = if (order.isLive) YoEmerald else YoWarning
                    )
                    Text(if (order.isLive) "Live Tracking QR" else "Order Completed (Closed)", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    if (!order.isLive) {
                        Surface(shape = RoundedCornerShape(10.dp), color = YoBlue.copy(alpha = 0.16f), modifier = Modifier.fillMaxWidth()) {
                            Text(
                                "This order is already ${order.currentStatus.label.lowercase()}. Scanning this QR shows the final closed receipt status, NOT a live view.",
                                style = MaterialTheme.typography.bodySmall,
                                color = YoDarkText,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    if (bmp != null) {
                        Surface(color = Color.White, shape = RoundedCornerShape(14.dp)) {
                            Image(bmp.asImageBitmap(), null, modifier = Modifier.size(190.dp).padding(10.dp))
                        }
                    }
                    Text("${order.tableNo} • ${order.orderNumber}", fontWeight = FontWeight.Bold, color = YoDarkText)
                    if (order.shortCode.isNotBlank()) {
                        Text("Code: ${order.shortCode}", style = MaterialTheme.typography.labelMedium, color = YoEmerald, fontWeight = FontWeight.Bold)
                    }
                    order.closedAtMs?.let { c ->
                        Text("Closed: ${timeFmt.format(Date(c))}", style = MaterialTheme.typography.labelSmall, color = YoDarkMuted)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { qrOrder = null }) { Text("Close") } }
        )
    }

    // QR / Token Verification Dialog ("This order is already completed" screen!)
    if (showScanLookup || state.scannedPayload != null || state.scanNotFoundMessage != null || state.isScanningLookup) {
        AlertDialog(
            onDismissRequest = {
                showScanLookup = false
                viewModel.dismissScanDialog()
            },
            containerColor = YoDarkSurface,
            title = { Text("Customer QR / Status Check", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = scanInput,
                        onValueChange = { scanInput = it },
                        label = { Text("Order ID, Short Code, or Token") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { viewModel.inspectScannedOrder(scanInput) },
                        enabled = scanInput.isNotBlank() && !state.isScanningLookup,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (state.isScanningLookup) "Checking..." else "Verify Order Status")
                    }
                    state.scanNotFoundMessage?.let { msg ->
                        Text(msg, style = MaterialTheme.typography.bodySmall, color = YoError)
                    }
                    state.scannedPayload?.let { payload ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = when {
                                payload.isExpired -> YoError.copy(alpha = 0.14f)
                                payload.isAlreadyCompleted -> YoBlue.copy(alpha = 0.14f)
                                !payload.isLive -> YoWarning.copy(alpha = 0.14f)
                                else -> YoEmerald.copy(alpha = 0.14f)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(
                                        when {
                                            payload.isExpired -> Icons.Rounded.TimerOff
                                            payload.isAlreadyCompleted -> Icons.Rounded.CheckCircle
                                            !payload.isLive -> Icons.Rounded.Cancel
                                            else -> Icons.Rounded.Sensors
                                        },
                                        null,
                                        tint = when {
                                            payload.isExpired -> YoError
                                            payload.isAlreadyCompleted -> YoBlue
                                            !payload.isLive -> YoWarning
                                            else -> YoEmerald
                                        }
                                    )
                                    Text(
                                        payload.statusBannerMessage,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = YoDarkText
                                    )
                                }
                                Text("Order: ${payload.orderNumber} • Table ${payload.tableNo}", style = MaterialTheme.typography.bodySmall, color = YoDarkMuted)
                                Text("Status: ${payload.currentStatus.label} (${payload.progressPercentage}%)", style = MaterialTheme.typography.labelMedium, color = YoDarkText)
                                Text(
                                    "isLive=${payload.isLive} • trackingActive=${payload.trackingActive} • canTrack=${payload.canTrack}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = YoDarkMuted
                                )
                                payload.closedAt?.let { closedAt ->
                                    Text("Closed At: ${timeFmt.format(Date(closedAt))}", style = MaterialTheme.typography.labelSmall, color = YoBlue, fontWeight = FontWeight.Bold)
                                }
                                if (state.scanListenerStopped) {
                                    Text("Real-time listener stopped (no further live polling).", style = MaterialTheme.typography.labelSmall, color = YoEmerald)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showScanLookup = false
                    viewModel.dismissScanDialog()
                }) { Text("Close") }
            }
        )
    }

    // Manager Force-Complete Confirmation Dialog
    forceCompleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { forceCompleteTarget = null },
            containerColor = YoDarkSurface,
            title = { Text("Force Complete Order?", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "This will permanently lock ${target.orderNumber}, set isLive=false, stop tracking, and record a manager audit entry.",
                        style = MaterialTheme.typography.bodySmall,
                        color = YoDarkMuted
                    )
                    OutlinedTextField(
                        value = forceReason,
                        onValueChange = { forceReason = it },
                        label = { Text("Mandatory Reason *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.forceComplete(target, forceReason, "Manager", isManager = true)
                        forceCompleteTarget = null
                    },
                    enabled = forceReason.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = YoCrimson)
                ) { Text("Complete & Lock") }
            },
            dismissButton = { TextButton(onClick = { forceCompleteTarget = null }) { Text("Cancel") } }
        )
    }

    // Audit Trail Dialog
    auditOrder?.let { target ->
        AlertDialog(
            onDismissRequest = { auditOrder = null },
            containerColor = YoDarkSurface,
            title = { Text("Audit Trail • ${target.orderNumber}", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (target.auditTrail.isEmpty()) {
                        Text("Stage timestamps recorded:", style = MaterialTheme.typography.labelMedium, color = YoDarkMuted)
                        target.stageTimestamps.entries.sortedBy { it.value }.forEach { (k, v) ->
                            Text("• $k — ${timeFmt.format(Date(v))}", style = MaterialTheme.typography.bodySmall, color = YoDarkText)
                        }
                    } else {
                        target.auditTrail.forEach { a ->
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text("${a.fromStatus.label} → ${a.toStatus.label}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = YoEmerald)
                                Text(a.reason, style = MaterialTheme.typography.bodySmall, color = YoDarkText)
                                Text("${a.changedBy} • ${a.deviceId} • ${timeFmt.format(Date(a.timestampMs))}", style = MaterialTheme.typography.labelSmall, color = YoDarkMuted)
                                HorizontalDivider(modifier = Modifier.padding(top = 6.dp), color = YoDarkLine.copy(alpha = 0.5f))
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { auditOrder = null }) { Text("Close") } }
        )
    }
}

@Composable
private fun OrderLifecycleCard(
    order: OrderLifecycleRecord,
    currency: String,
    timeFmt: SimpleDateFormat,
    onOpenQr: () -> Unit,
    onShare: () -> Unit,
    onInspectStatus: () -> Unit,
    onOpenAudit: () -> Unit,
    onAdvanceItem: (String, LifecycleItemStatus) -> Unit,
    onRequestForceComplete: () -> Unit,
    onReopenEarly: () -> Unit
) {
    val isCancelled = order.currentStatus == LifecycleOrderStatus.CANCELLED || order.currentStatus == LifecycleOrderStatus.VOIDED
    val borderColor = when {
        order.isLive -> YoEmerald.copy(alpha = 0.45f)
        isCancelled -> YoError.copy(alpha = 0.4f)
        else -> YoDarkLine
    }
    val statusColor = when {
        order.isLive -> YoEmerald
        isCancelled -> YoError
        else -> YoBlue
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (order.isLive) YoDarkSurface else YoDarkSurface.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "${order.tableNo} • ${order.channel.label}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = YoDarkText
                        )
                        Surface(shape = RoundedCornerShape(999.dp), color = statusColor.copy(alpha = 0.16f)) {
                            Text(
                                text = when {
                                    order.isLive -> "LIVE"
                                    isCancelled -> order.currentStatus.label.uppercase()
                                    else -> "COMPLETED"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = statusColor,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                        if (order.isLocked) {
                            Icon(Icons.Rounded.Lock, contentDescription = "Locked", tint = YoDarkMuted, modifier = Modifier.size(14.dp))
                        }
                    }
                    Text(
                        "Order ${order.orderNumber} • ${order.currentStatus.label} (${order.progressPercentage}%)",
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (order.isLive && order.estimatedRemainingMins > 0) {
                        Surface(shape = RoundedCornerShape(999.dp), color = YoWarning.copy(alpha = 0.16f)) {
                            Text(
                                "~${order.estimatedRemainingMins}m",
                                style = MaterialTheme.typography.labelSmall,
                                color = YoWarning,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    IconButton(onClick = onOpenQr) {
                        Icon(Icons.Rounded.QrCode2, "QR", tint = if (order.isLive) YoCrimsonLight else YoDarkMuted)
                    }
                    IconButton(onClick = onShare) {
                        Icon(Icons.Rounded.Share, "Share", tint = YoBlue)
                    }
                }
            }

            // Progress bar
            val animatedProgress by animateColorAsState(targetValue = statusColor, label = "barColor")
            LinearProgressIndicator(
                progress = { (order.progressPercentage / 100f).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp)),
                color = animatedProgress,
                trackColor = YoDarkSurfaceElevated
            )

            // Explicit closedAt banner for completed/cancelled orders
            order.closedAtMs?.let { c ->
                Text(
                    "Closed at ${timeFmt.format(Date(c))} • Real-time tracking stopped",
                    style = MaterialTheme.typography.labelSmall,
                    color = YoDarkMuted
                )
            }

            HorizontalDivider(color = YoDarkLine.copy(alpha = 0.5f))

            // Item-level status chips (tap to advance when order is LIVE)
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                order.items.forEach { item ->
                    val nextStatus = when (item.status) {
                        LifecycleItemStatus.PENDING -> LifecycleItemStatus.SENT_TO_KITCHEN
                        LifecycleItemStatus.SENT_TO_KITCHEN -> LifecycleItemStatus.PREPARING
                        LifecycleItemStatus.PREPARING -> LifecycleItemStatus.READY
                        LifecycleItemStatus.READY -> LifecycleItemStatus.SERVED
                        else -> null
                    }
                    val pillColor = when (item.status) {
                        LifecycleItemStatus.READY, LifecycleItemStatus.SERVED -> YoEmerald
                        LifecycleItemStatus.PREPARING -> YoWarning
                        LifecycleItemStatus.CANCELLED -> YoError
                        else -> YoBlue
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${item.qty}× ${item.name}", style = MaterialTheme.typography.bodySmall, color = YoDarkText, modifier = Modifier.weight(1f))
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = pillColor.copy(alpha = 0.16f),
                            modifier = Modifier.clickable(enabled = order.isLive && !order.isLocked && nextStatus != null) {
                                if (nextStatus != null) onAdvanceItem(item.lineId, nextStatus)
                            }
                        ) {
                            Text(
                                text = if (order.isLive && !order.isLocked && nextStatus != null) "${item.status.label} ▸" else item.status.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = pillColor,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            // Footer totals & actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    BusinessRules.formatCurrency(order.grandTotalPaise, currency),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = statusColor
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onOpenAudit, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Text("Audit", style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(onClick = onInspectStatus, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Text("Scan View", style = MaterialTheme.typography.labelSmall)
                    }
                    if (order.isLive && !order.isLocked) {
                        TextButton(onClick = onRequestForceComplete, contentPadding = PaddingValues(horizontal = 8.dp)) {
                            Text("Force Close", style = MaterialTheme.typography.labelSmall, color = YoCrimsonLight)
                        }
                    } else if (isCancelled && order.paidPaise == 0L && order.billId.isNullOrBlank()) {
                        TextButton(onClick = onReopenEarly, contentPadding = PaddingValues(horizontal = 8.dp)) {
                            Text("Re-open", style = MaterialTheme.typography.labelSmall, color = YoWarning)
                        }
                    }
                }
            }
        }
    }
}
