package com.yopos.app.presentation.kds

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.yopos.app.R
import com.yopos.app.domain.model.KotStatus
import com.yopos.app.domain.model.KotTicket
import com.yopos.app.domain.model.OrderChannel
import com.yopos.app.domain.model.OutletConfig
import com.yopos.app.presentation.common.components.YoposEmptyState
import com.yopos.app.presentation.common.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun KdsScreen(
    orgId: String,
    outletId: String,
    config: OutletConfig,
    viewModel: KdsViewModel = hiltViewModel()
) {
    KeepScreenOn(enabled = true)

    LaunchedEffect(orgId, outletId, config) {
        viewModel.bind(orgId, outletId, config)
    }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val haptics = LocalHapticFeedback.current
    val isWideScreen = LocalConfiguration.current.screenWidthDp >= 720

    LaunchedEffect(state.message) {
        val msg = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        viewModel.clearMessage()
    }

    fun elapsedSecs(t: KotTicket): Long =
        ((state.nowMs - t.timestampMs) / 1_000L).coerceAtLeast(0L)

    fun elapsedMins(t: KotTicket): Long = elapsedSecs(t) / 60L

    fun formatElapsedMmSs(t: KotTicket): String {
        val totalSec = elapsedSecs(t)
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        return String.format(Locale.US, "%02d:%02d", mins, secs)
    }

    val pendingCount = state.tickets.count { it.status == KotStatus.NEW }
    val activeCount = state.tickets.count { it.status == KotStatus.PREPARING }
    val readyCount = state.tickets.count { it.status == KotStatus.READY }
    val criticalCount = state.tickets.count {
        it.status != KotStatus.READY && elapsedMins(it) >= config.kdsCritMins
    }

    val filteredTickets = remember(state.tickets, state.filter, state.nowMs, config.kdsWarnMins) {
        when (state.filter) {
            KdsFilter.ALL -> state.tickets
            KdsFilter.PENDING -> state.tickets.filter { it.status == KotStatus.NEW }
            KdsFilter.ACTIVE -> state.tickets.filter { it.status == KotStatus.PREPARING }
            KdsFilter.READY -> state.tickets.filter { it.status == KotStatus.READY }
            KdsFilter.DELAYED -> state.tickets.filter {
                it.status != KotStatus.READY && elapsedMins(it) >= config.kdsWarnMins
            }
        }
    }

    val liveClockText = remember(state.nowMs) {
        SimpleDateFormat("hh:mm a", Locale.US).format(Date(state.nowMs))
    }

    // Gentle pulse animation for live dot & critical tickets
    val pulseTransition = rememberInfiniteTransition(label = "kdsPulse")
    val liveDotAlpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "liveDot"
    )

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
            if (state.tokenTvMode) {
                TokenTvView(
                    config = config,
                    tickets = state.tickets,
                    recentlyCompleted = state.recentlyCompleted,
                    nowMs = state.nowMs,
                    voiceEnabled = state.voiceEnabled,
                    onToggleVoice = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.toggleVoice()
                    },
                    onExitTvMode = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.toggleTokenTvMode()
                    }
                )
            } else {
                // 1. Branded KDS Header (Outlet badge + Name + • LIVE + Kitchen Display System + Clock)
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    border = BorderStroke(1.dp, YoWarning.copy(alpha = 0.45f)),
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    if (config.logoUrl.isNotBlank()) {
                                        AsyncImage(
                                            model = config.logoUrl,
                                            contentDescription = config.resName,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize().clip(CircleShape)
                                        )
                                    } else {
                                        Image(
                                            painter = painterResource(id = R.drawable.yopos_brand_logo),
                                            contentDescription = "YO POS",
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier.fillMaxSize().padding(6.dp)
                                        )
                                    }
                                }
                                Column {
                                    Text(
                                        text = config.resName.ifBlank { "YO POS Kitchen" },
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = config.businessType.ifBlank { "Restaurant" },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = YoEmerald.copy(alpha = 0.16f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .alpha(liveDotAlpha)
                                                .clip(CircleShape)
                                                .background(YoEmerald)
                                        )
                                        Text(
                                            text = "LIVE",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = YoEmerald,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.toggleVoice()
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = if (state.voiceEnabled) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff,
                                        contentDescription = "Toggle Voice",
                                        tint = if (state.voiceEnabled) YoWarning else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.toggleTokenTvMode()
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Tv,
                                        contentDescription = "Token TV Mode",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Restaurant,
                                    contentDescription = null,
                                    tint = YoWarning,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "Kitchen Display System",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = liveClockText,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                letterSpacing = 0.5.sp
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // 2. Spacious 2x2 Stat KPI Grid (Pending, Active, Ready, Critical SLA)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                KdsKpiCard(
                                    label = "Pending",
                                    count = pendingCount,
                                    icon = Icons.Rounded.Schedule,
                                    color = YoCrimson,
                                    selected = state.filter == KdsFilter.PENDING,
                                    onClick = {
                                        viewModel.setFilter(if (state.filter == KdsFilter.PENDING) KdsFilter.ALL else KdsFilter.PENDING)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                KdsKpiCard(
                                    label = "Active",
                                    count = activeCount,
                                    icon = Icons.Rounded.LocalFireDepartment,
                                    color = YoBlue,
                                    selected = state.filter == KdsFilter.ACTIVE,
                                    onClick = {
                                        viewModel.setFilter(if (state.filter == KdsFilter.ACTIVE) KdsFilter.ALL else KdsFilter.ACTIVE)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                KdsKpiCard(
                                    label = "Ready",
                                    count = readyCount,
                                    icon = Icons.Rounded.CheckCircleOutline,
                                    color = YoEmerald,
                                    selected = state.filter == KdsFilter.READY,
                                    onClick = {
                                        viewModel.setFilter(if (state.filter == KdsFilter.READY) KdsFilter.ALL else KdsFilter.READY)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                KdsKpiCard(
                                    label = "Critical SLA",
                                    count = criticalCount,
                                    icon = Icons.Rounded.WarningAmber,
                                    color = YoWarning,
                                    selected = state.filter == KdsFilter.DELAYED,
                                    onClick = {
                                        viewModel.setFilter(if (state.filter == KdsFilter.DELAYED) KdsFilter.ALL else KdsFilter.DELAYED)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        // 3. Compact Filter Pill Row (matching reference: All (3) amber pill)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(KdsFilter.entries) { f ->
                                val selected = state.filter == f
                                val chipText = when (f) {
                                    KdsFilter.ALL -> "All (${state.tickets.size})"
                                    KdsFilter.PENDING -> if (pendingCount > 0) "Pending ($pendingCount)" else "Pending"
                                    KdsFilter.ACTIVE -> if (activeCount > 0) "Active ($activeCount)" else "Active"
                                    KdsFilter.READY -> if (readyCount > 0) "Ready ($readyCount)" else "Ready"
                                    KdsFilter.DELAYED -> if (criticalCount > 0) "Delayed ($criticalCount)" else "Delayed"
                                }
                                val bg by animateColorAsState(
                                    targetValue = if (selected) YoWarning else MaterialTheme.colorScheme.surface,
                                    animationSpec = tween(160),
                                    label = "kdsChipBg"
                                )
                                val fg by animateColorAsState(
                                    targetValue = if (selected) Color(0xFF1A1100) else MaterialTheme.colorScheme.onSurfaceVariant,
                                    animationSpec = tween(160),
                                    label = "kdsChipFg"
                                )
                                Surface(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.setFilter(f)
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    color = bg,
                                    border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                ) {
                                    Text(
                                        text = chipText,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = fg,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                                    )
                                }
                            }
                        }

                        // 4. Live Ticket Feed (1 col on phone, 2 cols on tablet)
                        if (filteredTickets.isEmpty()) {
                            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                YoposEmptyState(
                                    icon = Icons.Rounded.SoupKitchen,
                                    title = "All Caught Up!",
                                    subtitle = "No kitchen tickets in this queue right now. New KOT orders appear here live."
                                )
                            }
                        } else if (isWideScreen) {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(2),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                contentPadding = PaddingValues(bottom = 16.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                items(filteredTickets, key = { it.id }) { ticket ->
                                    KdsTicketCard(
                                        ticket = ticket,
                                        elapsedLabel = formatElapsedMmSs(ticket),
                                        isCritical = ticket.status != KotStatus.READY && elapsedMins(ticket) >= config.kdsCritMins,
                                        isWarn = ticket.status != KotStatus.READY && elapsedMins(ticket) >= config.kdsWarnMins,
                                        doneSet = state.doneItemsMap[ticket.id].orEmpty(),
                                        onToggleItem = { idx ->
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            viewModel.toggleItemDone(ticket.id, idx)
                                        },
                                        onPrint = { viewModel.printKot(ticket) },
                                        onStartPrep = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            viewModel.advanceStatus(ticket, KotStatus.PREPARING)
                                        },
                                        onMarkReady = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            viewModel.advanceStatus(ticket, KotStatus.READY)
                                        },
                                        onServe = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            viewModel.advanceStatus(ticket, KotStatus.COMPLETED)
                                        },
                                        modifier = Modifier.animateItem()
                                    )
                                }
                            }
                        } else {
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                contentPadding = PaddingValues(bottom = 12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                items(filteredTickets, key = { it.id }) { ticket ->
                                    KdsTicketCard(
                                        ticket = ticket,
                                        elapsedLabel = formatElapsedMmSs(ticket),
                                        isCritical = ticket.status != KotStatus.READY && elapsedMins(ticket) >= config.kdsCritMins,
                                        isWarn = ticket.status != KotStatus.READY && elapsedMins(ticket) >= config.kdsWarnMins,
                                        doneSet = state.doneItemsMap[ticket.id].orEmpty(),
                                        onToggleItem = { idx ->
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            viewModel.toggleItemDone(ticket.id, idx)
                                        },
                                        onPrint = { viewModel.printKot(ticket) },
                                        onStartPrep = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            viewModel.advanceStatus(ticket, KotStatus.PREPARING)
                                        },
                                        onMarkReady = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            viewModel.advanceStatus(ticket, KotStatus.READY)
                                        },
                                        onServe = {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            viewModel.advanceStatus(ticket, KotStatus.COMPLETED)
                                        },
                                        modifier = Modifier.animateItem()
                                    )
                                }
                                item {
                                    Text(
                                        text = "Good Food • Good Mood",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = YoWarning.copy(alpha = 0.85f),
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KdsKpiCard(
    label: String,
    count: Int,
    icon: ImageVector,
    color: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = if (selected) color.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) color else MaterialTheme.colorScheme.outline
        ),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = count.toString().padStart(2, '0'),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(color.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = color,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun KdsTicketCard(
    ticket: KotTicket,
    elapsedLabel: String,
    isCritical: Boolean,
    isWarn: Boolean,
    doneSet: Set<Int>,
    onToggleItem: (Int) -> Unit,
    onPrint: () -> Unit,
    onStartPrep: () -> Unit,
    onMarkReady: () -> Unit,
    onServe: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isReady = ticket.status == KotStatus.READY
    val isPreparing = ticket.status == KotStatus.PREPARING

    val borderColor by androidx.compose.animation.animateColorAsState(
        targetValue = when {
            isReady -> YoEmerald.copy(alpha = 0.55f)
            isCritical -> YoError
            isWarn -> YoWarning
            else -> MaterialTheme.colorScheme.outline
        },
        label = "kdsTicketBorder"
    )

    val badgeColor by androidx.compose.animation.animateColorAsState(
        targetValue = when {
            isReady -> YoEmerald
            isPreparing -> YoBlue
            else -> YoCrimsonLight
        },
        label = "kdsTicketBadge"
    )

    val channelSubtitle = when (ticket.channel) {
        OrderChannel.DINE_IN -> "Dine-In • ${ticket.table}"
        OrderChannel.TAKEAWAY -> "Takeaway • Counter"
        OrderChannel.DELIVERY -> "Delivery • Dispatch"
    }

    val chefNotes = remember(ticket.items) {
        ticket.items.mapNotNull { item ->
            item.notes.trim().takeIf { it.isNotBlank() }
        }.distinct().joinToString(" • ")
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(if (isCritical) 1.8.dp else 1.dp, borderColor),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Card Header: Table Title + Subtitle | Solid Timer/Ready Pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = ticket.table,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "$channelSubtitle  •  #${ticket.id.takeLast(5)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = badgeColor
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (isReady) Icons.Rounded.CheckCircle else Icons.Rounded.Timer,
                            contentDescription = null,
                            tint = if (isReady) Color(0xFF042F1E) else Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (isReady) "Ready" else elapsedLabel,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isReady) Color(0xFF042F1E) else Color.White
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f))

            // Items List with Amber Qty Badges
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ticket.items.forEachIndexed { idx, item ->
                    val isDone = doneSet.contains(idx)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onToggleItem(idx) }
                            .padding(vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 30.dp, height = 28.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (isDone) YoEmerald.copy(alpha = 0.18f)
                                    else YoWarning.copy(alpha = 0.18f)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${item.qty}×",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (isDone) YoEmerald else YoWarning
                            )
                        }
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            textDecoration = if (isDone) TextDecoration.LineThrough else TextDecoration.None,
                            color = if (isDone) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = if (isDone) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                            contentDescription = null,
                            tint = if (isDone) YoEmerald else MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // Chef Note Banner (Amber highlight strip matching reference)
            if (chefNotes.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = YoWarning.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, YoWarning.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.StickyNote2,
                            contentDescription = null,
                            tint = YoWarning,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Chef Note: $chefNotes",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = YoWarning,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Action Buttons matching reference (Print + Start Prep + Mark Ready / Served)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = onPrint,
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Print,
                            contentDescription = "Print KOT",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                if (isReady) {
                    Button(
                        onClick = onServe,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = YoEmerald,
                            contentColor = Color(0xFF042F1E)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                    ) {
                        Icon(Icons.Rounded.TaskAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Served", fontWeight = FontWeight.ExtraBold)
                    }
                } else {
                    if (ticket.status == KotStatus.NEW) {
                        Button(
                            onClick = onStartPrep,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Start Prep", fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }

                    Button(
                        onClick = onMarkReady,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isPreparing) YoBlue else YoCrimson,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Mark Ready", fontWeight = FontWeight.ExtraBold, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun TokenColumn(
    title: String,
    color: Color,
    tickets: List<KotTicket>,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.5.dp, color.copy(alpha = 0.5f)),
        modifier = modifier.fillMaxHeight()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(color))
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = color)
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 100.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(tickets, key = { it.id }) { t ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = color.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, color.copy(alpha = 0.35f))
                    ) {
                        Box(
                            modifier = Modifier.padding(16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(t.table, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, color = color)
                        }
                    }
                }
            }
        }
    }
}
