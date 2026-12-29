package com.yopos.app.presentation.dashboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yopos.app.domain.model.OutletConfig
import com.yopos.app.domain.usecase.BusinessRules
import com.yopos.app.presentation.common.theme.*

@Composable
fun DashboardScreen(
    orgId: String,
    outletId: String,
    config: OutletConfig,
    onNewOrderClick: () -> Unit,
    onKotViewClick: () -> Unit,
    onViewAllClick: () -> Unit,
    viewModel: DashboardViewModel = hiltViewModel()
) {
    LaunchedEffect(orgId, outletId) {
        viewModel.bind(orgId, outletId)
    }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val privacy by viewModel.privacyMode.collectAsStateWithLifecycle()
    val curr = config.currency
    fun maskOr(text: String): String = if (privacy) "••••" else text

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Date Range Filter Chips
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(DateRangePreset.entries.filter { it != DateRangePreset.CUSTOM }) { preset ->
                val selected = state.rangePreset == preset
                FilterChip(
                    selected = selected,
                    onClick = { viewModel.selectRange(preset) },
                    label = { Text(preset.label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = YoPurple,
                        selectedLabelColor = Color.White
                    )
                )
            }
        }

        // Hero Sales Gradient Card (matching reference UI)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(
                    Brush.horizontalGradient(
                        listOf(YoPurpleDeep, YoPurple, Color(0xFF4C1D95))
                    )
                )
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color.White.copy(alpha = 0.16f),
                            modifier = Modifier.size(46.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Restaurant, contentDescription = null, tint = Color.White)
                            }
                        }
                        Column {
                            Text(
                                text = "${state.rangePreset.label} Sales",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                            Text(
                                text = maskOr(BusinessRules.formatCurrency(state.revenuePaise, curr)),
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White
                            )
                        }
                    }

                    IconButton(onClick = viewModel::togglePrivacy) {
                        Icon(
                            imageVector = if (privacy) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = "Privacy Mode",
                            tint = Color.White
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Paid Tickets: ${maskOr(state.paidTickets.toString())}",
                        style = MaterialTheme.typography.labelLarge,
                        color = YoEmerald
                    )
                    Text(
                        text = "${config.taxLabel}: ${maskOr(BusinessRules.formatCurrency(state.taxPaise, curr))}",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White.copy(alpha = 0.9f)
                    )
                }
            }
        }

        // 2x2 Status Grid (New Orders, In Kitchen, Ready, Completed/Paid)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DashMetricCard("New Orders", state.kdsNewCount.toString().padStart(2, '0'), Icons.Rounded.Timelapse, YoCrimson, Modifier.weight(1f))
            DashMetricCard("In Kitchen", state.kdsActiveCount.toString().padStart(2, '0'), Icons.Rounded.SoupKitchen, YoBlue, Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DashMetricCard("Ready", state.kdsReadyCount.toString().padStart(2, '0'), Icons.Rounded.CheckCircle, YoEmerald, Modifier.weight(1f))
            DashMetricCard("Open Bills / Tables", "${state.openBillsCount} / ${state.activeTablesCount}", Icons.Rounded.TableRestaurant, YoPurpleLight, Modifier.weight(1f))
        }

        // Quick Actions (matching reference UI)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Quick Actions", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onViewAllClick)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            ) {
                Text("View All", style = MaterialTheme.typography.labelLarge, color = YoPurpleLight)
                Spacer(Modifier.width(4.dp))
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, tint = YoPurpleLight, modifier = Modifier.size(16.dp))
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            QuickTile("New Order", Icons.Rounded.ShoppingCart, listOf(YoPurpleDeep, YoPurple), onNewOrderClick, Modifier.weight(1f))
            QuickTile("KOT View", Icons.Rounded.SoupKitchen, listOf(Color(0xFF1E293B), Color(0xFF1E3A5F)), onKotViewClick, Modifier.weight(1f))
        }

        // Revenue Trend Chart
        if (state.trendBuckets.isNotEmpty() && !privacy) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Revenue Trend", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    val maxVal = state.trendBuckets.maxOf { it.revenuePaise }.coerceAtLeast(1L)
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(110.dp)
                    ) {
                        val barCount = state.trendBuckets.size
                        val slotW = size.width / barCount
                        val barW = slotW * 0.55f
                        state.trendBuckets.forEachIndexed { idx, bucket ->
                            val ratio = (bucket.revenuePaise.toFloat() / maxVal.toFloat()).coerceIn(0.08f, 1f)
                            val barH = size.height * ratio
                            drawRoundRect(
                                color = YoPurple,
                                topLeft = Offset(idx * slotW + (slotW - barW) / 2f, size.height - barH),
                                size = Size(barW, barH),
                                cornerRadius = CornerRadius(8f, 8f)
                            )
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        state.trendBuckets.forEach { b ->
                            Text(b.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        // Top Selling Items
        if (state.topItems.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Top Items", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    state.topItems.forEach { item ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${item.qty}× ${item.name}", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                maskOr(BusinessRules.formatCurrency(item.revenuePaise, curr)),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = YoEmerald
                            )
                        }
                    }
                }
            }
        }

        // Live Widgets: Waitlist, Feedback, Who is On Shift
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Live Outlet Pulse", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Digital Waitlist", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${state.waitlistActive.size} Waiting", fontWeight = FontWeight.Bold, color = YoWarning)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Guest Feedback", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        if (state.recentFeedback.isEmpty()) "No ratings yet"
                        else String.format("%.1f ★ (%d)", state.avgRating, state.recentFeedback.size),
                        fontWeight = FontWeight.Bold,
                        color = YoEmerald
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Staff On Shift", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${state.onShiftStaff.size} Active", fontWeight = FontWeight.Bold, color = YoPurpleLight)
                }
            }
        }
    }
}

@Composable
private fun DashMetricCard(
    title: String,
    value: String,
    icon: ImageVector,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(color.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
            }
            Text(title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
private fun QuickTile(
    title: String,
    icon: ImageVector,
    gradient: List<Color>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(92.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.verticalGradient(gradient))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
        }
    }
}
