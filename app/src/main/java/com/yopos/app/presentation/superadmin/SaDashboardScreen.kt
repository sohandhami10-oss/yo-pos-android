package com.yopos.app.presentation.superadmin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yopos.app.data.model.OutletHealthScorecard
import com.yopos.app.data.model.ScoreStatus
import com.yopos.app.domain.usecase.BusinessRules
import com.yopos.app.presentation.common.components.YoposShimmer
import com.yopos.app.presentation.common.theme.*

@Composable
fun SaDashboardScreen(
    state: SuperAdminUiState,
    currency: String
) {
    var selectedOutletFilter by remember { mutableStateOf("ALL") }
    var drilldownCard by remember { mutableStateOf<OutletHealthScorecard?>(null) }

    val filteredScorecards = remember(state.scorecards, selectedOutletFilter) {
        if (selectedOutletFilter == "ALL") state.scorecards
        else state.scorecards.filter { it.outletId == selectedOutletFilter }
    }
    val filteredSummaries = remember(state.chainSummaries, selectedOutletFilter) {
        if (selectedOutletFilter == "ALL") state.chainSummaries
        else state.chainSummaries.filter { it.outlet.outletId == selectedOutletFilter }
    }
    val totalRev = filteredSummaries.sumOf { it.revenuePaise }
    val totalTickets = filteredSummaries.sumOf { it.ticketCount }
    val activeOutlets = state.outlets.count { it.isActive }
    val criticalAlerts = state.scorecards.filter { it.status == ScoreStatus.CRITICAL }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SuperAdminHeader("Chain Dashboard", "Consolidated KPIs & Franchisee Health Scorecard (0–100)")

        if (state.isLoading) {
            YoposShimmer(height = 96.dp)
            YoposShimmer(height = 120.dp)
            return
        }

        // Critical Health Alerts banner
        if (criticalAlerts.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = YoError.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, YoError.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Warning, null, tint = YoError)
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${criticalAlerts.size} Outlet Health Alert(s)", fontWeight = FontWeight.ExtraBold, color = YoError)
                        Text(criticalAlerts.joinToString(" • ") { "${it.outletName} (${it.healthScore})" }, style = MaterialTheme.typography.labelSmall, color = YoDarkText)
                    }
                }
            }
        }

        // KPI Banner
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = SaPurple.copy(alpha = 0.16f),
            border = BorderStroke(1.dp, SaPurpleLight.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("Total Chain Revenue (Today)", style = MaterialTheme.typography.labelSmall, color = YoDarkMuted)
                    Text(BusinessRules.formatCurrency(totalRev, currency), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, color = YoEmerald)
                    Text("$totalTickets paid bills", style = MaterialTheme.typography.labelSmall, color = YoDarkMuted)
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Active: $activeOutlets / ${state.outlets.size}", fontWeight = FontWeight.Bold, color = YoDarkText)
                    Text("Chain Score: ${state.chainAvgHealthScore}/100", fontWeight = FontWeight.ExtraBold, color = SaPurpleLight)
                }
            }
        }

        // Filter by outlet pills
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = selectedOutletFilter == "ALL",
                onClick = { selectedOutletFilter = "ALL" },
                label = { Text("All Outlets") },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = SaPurple, selectedLabelColor = Color.White)
            )
            state.outlets.forEach { o ->
                FilterChip(
                    selected = selectedOutletFilter == o.outletId,
                    onClick = { selectedOutletFilter = o.outletId },
                    label = { Text(o.name) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = SaPurple, selectedLabelColor = Color.White)
                )
            }
        }

        // Outlet Performance Scorecards
        Text("Outlet Health Scorecards (Tap to drill down)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = YoDarkText)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(filteredScorecards, key = { it.outletId }) { card ->
                val c = Color(card.status.colorHex)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = YoDarkSurface,
                    border = BorderStroke(1.dp, c.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth().clickable { drilldownCard = card }
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("#${card.rank} ${card.outletName}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = YoDarkText)
                                    val trendColor = if (card.trendDelta >= 0) YoEmerald else YoError
                                    Text(if (card.trendDelta >= 0) "▲+${card.trendDelta}" else "▼${card.trendDelta}", style = MaterialTheme.typography.labelSmall, color = trendColor, fontWeight = FontWeight.Bold)
                                }
                                Text("${card.ticketCount} bills • ${BusinessRules.formatCurrency(card.revenuePaise, currency)}", style = MaterialTheme.typography.labelSmall, color = YoDarkMuted)
                            }
                            HealthScoreChip(card.healthScore, c)
                        }
                        Box(modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)).background(YoDarkSurfaceElevated)) {
                            Box(modifier = Modifier.fillMaxWidth((card.healthScore / 100f).coerceIn(0.03f, 1f)).fillMaxHeight().clip(RoundedCornerShape(999.dp)).background(c))
                        }
                        val diff = card.healthScore - state.chainAvgHealthScore
                        Text(
                            text = "${card.status.label} • ${if (diff >= 0) "+$diff" else "$diff"} vs Chain Avg (${state.chainAvgHealthScore})",
                            style = MaterialTheme.typography.labelSmall,
                            color = YoDarkMuted
                        )
                    }
                }
            }
        }
    }

    drilldownCard?.let { card ->
        ScorecardDrilldownDialog(card = card, chainAvg = state.chainAvgHealthScore, onDismiss = { drilldownCard = null })
    }
}
