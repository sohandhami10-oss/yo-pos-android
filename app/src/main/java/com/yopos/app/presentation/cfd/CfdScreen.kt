package com.yopos.app.presentation.cfd

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yopos.app.domain.model.OutletConfig
import com.yopos.app.domain.usecase.BusinessRules
import com.yopos.app.presentation.common.theme.*
import com.yopos.app.util.UpiQrGenerator
import java.util.Calendar

@Composable
fun CfdScreen(
    orgId: String,
    outletId: String,
    config: OutletConfig,
    viewModel: CfdViewModel = hiltViewModel()
) {
    KeepScreenOn(enabled = true)

    LaunchedEffect(orgId, outletId) {
        viewModel.bind(orgId, outletId)
    }

    val state by viewModel.state.collectAsStateWithLifecycle()
    val greeting = remember {
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> "Good Morning!"
            in 12..16 -> "Good Afternoon!"
            else -> "Good Evening!"
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF160E33), MaterialTheme.colorScheme.background)
                )
            )
            .padding(20.dp)
    ) {
        when (state.mode.uppercase()) {
            "CART" -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "${config.resName} • ${state.table.ifBlank { state.channel }}",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.ExtraBold
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(state.items) { item ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("${item.qty}× ${item.name}", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    BusinessRules.formatCurrency(item.pricePaise * item.qty, config.currency),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(18.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Total Payable", style = MaterialTheme.typography.titleLarge)
                            Text(
                                text = BusinessRules.formatCurrency(state.grandTotalPaise, config.currency),
                                style = MaterialTheme.typography.headlineLarge,
                                color = YoWarning,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }

            "PAYMENT" -> {
                val qrBmp = remember(state.upiUri) {
                    if (state.upiUri.isNotBlank()) UpiQrGenerator.generateQrBitmap(state.upiUri, 512) else null
                }
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("Scan & Pay via UPI", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = BusinessRules.formatCurrency(state.grandTotalPaise, config.currency),
                        style = MaterialTheme.typography.headlineLarge,
                        color = YoWarning,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Spacer(Modifier.height(16.dp))
                    if (qrBmp != null) {
                        Surface(shape = RoundedCornerShape(20.dp), color = Color.White, modifier = Modifier.padding(8.dp)) {
                            Image(
                                bitmap = qrBmp.asImageBitmap(),
                                contentDescription = "UPI QR",
                                modifier = Modifier
                                    .size(240.dp)
                                    .padding(12.dp)
                            )
                        }
                    }
                    if (state.upiPa.isNotBlank()) {
                        Text(state.upiPa, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            "PAID" -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(84.dp)
                            .clip(CircleShape)
                            .background(YoEmerald.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = YoEmerald, modifier = Modifier.size(48.dp))
                    }
                    Spacer(Modifier.height(14.dp))
                    Text("Payment Received!", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold)
                    if (state.earnedPoints > 0) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "+${state.earnedPoints} Loyalty Points Earned",
                            style = MaterialTheme.typography.titleMedium,
                            color = YoEmerald
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(config.billFooter, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            else -> {
                // IDLE / Welcome Screen
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = YoPurple.copy(alpha = 0.2f),
                        modifier = Modifier.size(78.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Restaurant, contentDescription = null, tint = YoPurpleLight, modifier = Modifier.size(40.dp))
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Text("WELCOME TO", style = MaterialTheme.typography.labelLarge, color = YoPurpleLight)
                    Text(
                        text = config.resName.ifBlank { "YO POS" },
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(greeting, style = MaterialTheme.typography.titleLarge, color = YoEmerald)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = config.cfdTagline,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}
