package com.yopos.app.presentation.kds

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yopos.app.domain.model.KotStatus
import com.yopos.app.domain.model.KotTicket
import com.yopos.app.domain.model.OutletConfig
import com.yopos.app.presentation.common.theme.*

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

    LaunchedEffect(state.message) {
        val msg = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        viewModel.clearMessage()
    }

    fun elapsedMins(t: KotTicket): Long =
        ((state.nowMs - t.timestampMs) / 60_000L).coerceAtLeast(0L)

    val pendingCount = state.tickets.count { it.status == KotStatus.NEW }
    val activeCount = state.tickets.count { it.status == KotStatus.PREPARING }
    val readyCount = state.tickets.count { it.status == KotStatus.READY }
    val criticalCount = state.tickets.count {
        it.status != KotStatus.READY && elapsedMins(it) >= config.kdsCritMins
    }

    val filteredTickets = remember(state.tickets, state.filter, state.nowMs) {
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

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header: Kitchen Orders + • LIVE + Voice + Token TV
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (state.tokenTvMode) "Token Display TV" else "Kitchen Orders",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = YoEmerald.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = "• LIVE",
                            style = MaterialTheme.typography.labelSmall,
                            color = YoEmerald,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = viewModel::toggleVoice) {
                        Icon(
                            imageVector = if (state.voiceEnabled) Icons.Rounded.VolumeUp else Icons.Rounded.VolumeOff,
                            contentDescription = "Toggle Voice",
                            tint = if (state.voiceEnabled) YoPurpleLight else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = viewModel::toggleTokenTvMode) {
                        Icon(
                            imageVector = Icons.Rounded.Tv,
                            contentDescription = "Token TV Mode",
                            tint = if (state.tokenTvMode) YoEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (state.tokenTvMode) {
                // Token TV Mode: Large Ready vs Preparing display
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TokenColumn(
                        title = "PREPARING",
                        color = YoWarning,
                        tickets = state.tickets.filter { it.status == KotStatus.NEW || it.status == KotStatus.PREPARING },
                        modifier = Modifier.weight(1f)
                    )
                    TokenColumn(
                        title = "READY FOR PICKUP",
                        color = YoEmerald,
                        tickets = state.tickets.filter { it.status == KotStatus.READY },
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                // 4 Status Cards (matching reference UI: Pending, Active, Ready, Critical)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    KdsStatMini("Pending", pendingCount, Icons.Rounded.Timelapse, YoCrimson, Modifier.weight(1f))
                    KdsStatMini("Active", activeCount, Icons.Rounded.SoupKitchen, YoBlue, Modifier.weight(1f))
                    KdsStatMini("Ready", readyCount, Icons.Rounded.CheckCircle, YoEmerald, Modifier.weight(1f))
                    KdsStatMini("Critical", criticalCount, Icons.Rounded.Warning, YoWarning, Modifier.weight(1f))
                }

                // Filter Chips
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(KdsFilter.entries) { f ->
                        val selected = state.filter == f
                        FilterChip(
                            selected = selected,
                            onClick = { viewModel.setFilter(f) },
                            label = { Text(f.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = YoPurple,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }

                if (filteredTickets.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No active kitchen tickets.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        items(filteredTickets, key = { it.id }) { ticket ->
                            val mins = elapsedMins(ticket)
                            val isCritical = ticket.status != KotStatus.READY && mins >= config.kdsCritMins
                            val isWarn = ticket.status != KotStatus.READY && mins >= config.kdsWarnMins
                            val doneSet = state.doneItemsMap[ticket.id].orEmpty()

                            val (statusColor, statusLabel) = when (ticket.status) {
                                KotStatus.NEW -> YoCrimson to "Pending"
                                KotStatus.PREPARING -> YoBlue to "In Progress"
                                KotStatus.READY -> YoEmerald to "Ready"
                                else -> YoPurple to ticket.status.key
                            }

                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    width = if (isCritical) 2.dp else 1.dp,
                                    color = when {
                                        isCritical -> YoCrimson
                                        isWarn -> YoWarning
                                        else -> MaterialTheme.colorScheme.outline
                                    }
                                )
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text(
                                                text = ticket.table,
                                                style = MaterialTheme.typography.titleLarge,
                                                fontWeight = FontWeight.ExtraBold
                                            )
                                            Text(
                                                text = "${ticket.id} • ${ticket.channel.label}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }

                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = statusColor.copy(alpha = 0.16f)
                                            ) {
                                                Text(
                                                    text = statusLabel,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = statusColor,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                                )
                                            }
                                            Text(
                                                text = "${mins}m",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = if (isCritical) YoCrimson else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))

                                    // Tap items to mark done
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        ticket.items.forEachIndexed { idx, item ->
                                            val isDone = doneSet.contains(idx)
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable { viewModel.toggleItemDone(ticket.id, idx) }
                                                    .padding(vertical = 4.dp, horizontal = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = "${item.qty}× ${item.name}",
                                                        style = MaterialTheme.typography.bodyLarge,
                                                        fontWeight = FontWeight.Bold,
                                                        textDecoration = if (isDone) TextDecoration.LineThrough else TextDecoration.None,
                                                        color = if (isDone) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                                                    )
                                                    if (item.notes.isNotBlank()) {
                                                        Text(
                                                            text = "Note: ${item.notes}",
                                                            style = MaterialTheme.typography.bodyMedium,
                                                            color = YoWarning
                                                        )
                                                    }
                                                }
                                                Icon(
                                                    imageVector = if (isDone) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                                    contentDescription = null,
                                                    tint = if (isDone) YoEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }
                                    }

                                    // Action Buttons
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        OutlinedIconButton(
                                            onClick = { viewModel.printKot(ticket) }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Print,
                                                contentDescription = "Print KOT"
                                            )
                                        }
                                        if (ticket.status == KotStatus.NEW) {
                                            OutlinedButton(
                                                onClick = { viewModel.advanceStatus(ticket, KotStatus.PREPARING) },
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Text("Start Prep")
                                            }
                                        }
                                        if (ticket.status != KotStatus.READY) {
                                            Button(
                                                onClick = { viewModel.advanceStatus(ticket, KotStatus.READY) },
                                                colors = ButtonDefaults.buttonColors(containerColor = YoPurple),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Mark Ready")
                                            }
                                        } else {
                                            Button(
                                                onClick = { viewModel.advanceStatus(ticket, KotStatus.COMPLETED) },
                                                colors = ButtonDefaults.buttonColors(containerColor = YoEmerald),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Text("Complete & Clear", color = Color.Black, fontWeight = FontWeight.Bold)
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
    }
}

@Composable
private fun KdsStatMini(
    label: String,
    count: Int,
    icon: ImageVector,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(color.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(15.dp))
            }
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(count.toString().padStart(2, '0'), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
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
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = color)
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 100.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(tickets, key = { it.id }) { t ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = color.copy(alpha = 0.16f)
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
