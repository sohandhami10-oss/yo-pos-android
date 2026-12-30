package com.yopos.app.presentation.superadmin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yopos.app.data.model.OutletHealthScorecard
import com.yopos.app.presentation.common.theme.*

val SaPurple = Color(0xFF7C3AED)
val SaPurpleLight = Color(0xFFA78BFA)

@Composable
fun SuperAdminHeader(title: String, subtitle: String? = null) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = YoDarkText)
                Surface(shape = RoundedCornerShape(999.dp), color = SaPurple.copy(alpha = 0.22f), border = BorderStroke(1.dp, SaPurpleLight.copy(alpha = 0.6f))) {
                    Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Rounded.VerifiedUser, null, tint = SaPurpleLight, modifier = Modifier.size(12.dp))
                        Text("SUPER ADMIN", style = MaterialTheme.typography.labelSmall, color = SaPurpleLight, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = YoDarkMuted)
            }
        }
    }
}

@Composable
fun HealthScoreChip(score: Int, statusColor: Color) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = statusColor.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.55f))
    ) {
        Text(
            text = "$score / 100",
            style = MaterialTheme.typography.labelMedium,
            color = statusColor,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun ScorecardDrilldownDialog(
    card: OutletHealthScorecard,
    chainAvg: Int,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = YoDarkSurface,
        title = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(card.outletName, fontWeight = FontWeight.ExtraBold, color = YoDarkText)
                    Text("Rank #${card.rank} • Chain Avg: $chainAvg/100", style = MaterialTheme.typography.labelSmall, color = YoDarkMuted)
                }
                HealthScoreChip(card.healthScore, Color(card.status.colorHex))
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                card.alertMessage?.let { alert ->
                    Surface(shape = RoundedCornerShape(10.dp), color = YoError.copy(alpha = 0.16f), border = BorderStroke(1.dp, YoError.copy(alpha = 0.5f))) {
                        Row(modifier = Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Warning, null, tint = YoError, modifier = Modifier.size(16.dp))
                            Text(alert, style = MaterialTheme.typography.labelSmall, color = YoError)
                        }
                    }
                }
                card.metrics.forEach { m ->
                    val c = Color(m.status.colorHex)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${m.name} (${m.weightPercent}%)", style = MaterialTheme.typography.labelSmall, color = YoDarkText, fontWeight = FontWeight.SemiBold)
                            Text("${m.actualLabel} • ${m.scoreOutOf100}", style = MaterialTheme.typography.labelSmall, color = c, fontWeight = FontWeight.Bold)
                        }
                        Box(modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp)).background(YoDarkSurfaceElevated)) {
                            Box(modifier = Modifier.fillMaxWidth((m.scoreOutOf100 / 100f).coerceIn(0.03f, 1f)).fillMaxHeight().clip(RoundedCornerShape(999.dp)).background(c))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = SaPurpleLight, fontWeight = FontWeight.Bold) }
        }
    )
}
