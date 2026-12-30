package com.yopos.app.presentation.kds

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.yopos.app.R
import com.yopos.app.domain.model.KotStatus
import com.yopos.app.domain.model.KotTicket
import com.yopos.app.domain.model.OrderChannel
import com.yopos.app.domain.model.OutletConfig
import com.yopos.app.presentation.common.theme.YoDarkMuted
import com.yopos.app.presentation.common.theme.YoEmerald
import com.yopos.app.presentation.common.theme.YoWarning
import com.yopos.app.util.UpiQrGenerator
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class TokenChannelFilter(val label: String) {
    ALL("ALL"),
    TAKEAWAY("TAKEAWAY"),
    DELIVERY("DELIVERY"),
    DINE_IN("DINE-IN")
}

private val TokenCardBg = Color(0xFF0E1524)
private val TokenBorder = Color(0xFF1F2A3E)
private val TokenGold = Color(0xFFF5B82E)

@Composable
fun TokenTvView(
    config: OutletConfig,
    tickets: List<KotTicket>,
    recentlyCompleted: List<KotTicket>,
    nowMs: Long,
    voiceEnabled: Boolean,
    onToggleVoice: () -> Unit,
    onExitTvMode: () -> Unit
) {
    var channelFilter by remember { mutableStateOf(TokenChannelFilter.ALL) }

    val filtered = remember(tickets, channelFilter) {
        when (channelFilter) {
            TokenChannelFilter.ALL -> tickets
            TokenChannelFilter.TAKEAWAY -> tickets.filter { it.channel == OrderChannel.TAKEAWAY }
            TokenChannelFilter.DELIVERY -> tickets.filter { it.channel == OrderChannel.DELIVERY }
            TokenChannelFilter.DINE_IN -> tickets.filter { it.channel == OrderChannel.DINE_IN }
        }
    }

    val prepTickets = remember(filtered) {
        filtered.filter { it.status == KotStatus.NEW || it.status == KotStatus.PREPARING }
    }
    val readyTickets = remember(filtered) {
        filtered.filter { it.status == KotStatus.READY }
    }

    val dateText = remember(nowMs) {
        SimpleDateFormat("EEE, MMM dd", Locale.US).format(Date(nowMs)).uppercase(Locale.US)
    }
    val clockText = remember(nowMs) {
        SimpleDateFormat("hh:mm:ss a", Locale.US).format(Date(nowMs))
    }

    val avgPrepMins = remember(tickets, nowMs) {
        if (tickets.isEmpty()) 8
        else tickets.map { ((nowMs - it.timestampMs) / 60_000L).coerceAtLeast(1L) }.average().toInt().coerceIn(3, 45)
    }

    val menuQrContent = remember(config.resName, config.ratingQrUrl) {
        config.ratingQrUrl.takeIf { it.isNotBlank() }
            ?: "https://yopos.app/menu?outlet=${URLEncoder.encode(config.resName.ifBlank { "YO POS" }, "UTF-8")}"
    }
    val menuQrBmp = remember(menuQrContent) {
        UpiQrGenerator.generateQrBitmap(menuQrContent, 260)
    }

    val pulse = rememberInfiniteTransition(label = "tokenPulse")
    val liveAlpha by pulse.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "tokenLiveDot"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. Branded Token TV Header (Logo + Name + • LIVE | Date + Live Clock)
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
                    shape = RoundedCornerShape(12.dp),
                    color = Color.Black,
                    border = BorderStroke(1.dp, TokenGold.copy(alpha = 0.35f)),
                    modifier = Modifier.size(44.dp)
                ) {
                    if (config.logoUrl.isNotBlank()) {
                        AsyncImage(
                            model = config.logoUrl,
                            contentDescription = config.resName,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(4.dp)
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
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = config.resName.ifBlank { "YO POS" },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = YoEmerald.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, YoEmerald.copy(alpha = 0.4f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .alpha(liveAlpha)
                                        .clip(CircleShape)
                                        .background(YoEmerald)
                                )
                                Text("LIVE", fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = YoEmerald)
                            }
                        }
                    }
                    Text(
                        text = "ORDER COLLECTION & KITCHEN STATUS",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = YoDarkMuted,
                        letterSpacing = 0.6.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = dateText,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = YoDarkMuted,
                    letterSpacing = 0.5.sp
                )
                Text(
                    text = clockText,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White
                )
            }
        }

        // 2. Segmented Channel Filter Bar (ALL white active pill | TAKEAWAY | DELIVERY | DINE-IN)
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = TokenCardBg,
            border = BorderStroke(1.dp, TokenBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                TokenChannelFilter.entries.forEach { tab ->
                    val selected = channelFilter == tab
                    val bg by animateColorAsState(
                        targetValue = if (selected) Color.White else Color.Transparent,
                        animationSpec = tween(160),
                        label = "tokenTabBg"
                    )
                    val fg by animateColorAsState(
                        targetValue = if (selected) Color(0xFF080C14) else YoDarkMuted,
                        animationSpec = tween(160),
                        label = "tokenTabFg"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .background(bg)
                            .clickable { channelFilter = tab }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tab.label,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = fg,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // 3. Utility Row: Live dot | CHIME + VOICE toggle | Exit TV button
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = TokenCardBg,
                border = BorderStroke(1.dp, YoEmerald.copy(alpha = 0.35f)),
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .alpha(liveAlpha)
                            .clip(CircleShape)
                            .background(YoEmerald)
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                onClick = onToggleVoice,
                shape = RoundedCornerShape(10.dp),
                color = TokenCardBg,
                border = BorderStroke(1.dp, if (voiceEnabled) YoEmerald.copy(alpha = 0.45f) else TokenBorder),
                modifier = Modifier.height(36.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (voiceEnabled) Icons.Rounded.RecordVoiceOver else Icons.Rounded.VolumeOff,
                        contentDescription = null,
                        tint = if (voiceEnabled) YoEmerald else YoDarkMuted,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (voiceEnabled) "CHIME + VOICE" else "MUTED",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (voiceEnabled) YoEmerald else YoDarkMuted
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                onClick = onExitTvMode,
                shape = RoundedCornerShape(10.dp),
                color = TokenCardBg,
                border = BorderStroke(1.dp, TokenBorder),
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.FullscreenExit, contentDescription = "Exit TV", tint = YoDarkMuted, modifier = Modifier.size(18.dp))
                }
            }
        }

        // 4. Amber Promo Banner
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color(0xFF2B210B),
                            Color(0xFF3E2D0B),
                            Color(0xFF2B210B)
                        )
                    )
                )
                .padding(horizontal = 12.dp, vertical = 9.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Rounded.LocalOffer, contentDescription = null, tint = TokenGold, modifier = Modifier.size(14.dp))
                Text(
                    text = "FRESHLY PREPARED • Order hot at ${config.resName.ifBlank { "Counter" }}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = TokenGold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // 5. IN PREPARATION Panel
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = TokenCardBg,
            border = BorderStroke(1.dp, TokenBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = TokenGold.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, TokenGold.copy(alpha = 0.35f)),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.SoupKitchen, contentDescription = null, tint = TokenGold, modifier = Modifier.size(22.dp))
                            }
                        }
                        Column {
                            Text(
                                text = "IN PREPARATION",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White
                            )
                            Text(
                                text = "FRESHLY PREPARED • FAST (~5–8M)",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = YoEmerald,
                                letterSpacing = 0.4.sp
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = TokenGold
                    ) {
                        Text(
                            text = prepTickets.size.toString(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFF1A1100),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                        )
                    }
                }

                HorizontalDivider(color = TokenBorder)

                if (prepTickets.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp, horizontal = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFF172033),
                            border = BorderStroke(1.dp, TokenBorder),
                            modifier = Modifier.size(50.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.SoupKitchen, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                            }
                        }
                        Text("No orders in preparation", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
                        Text(
                            "Active kitchen tokens will appear here automatically.",
                            style = MaterialTheme.typography.bodySmall,
                            color = YoDarkMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 110.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp, max = 260.dp)
                            .padding(14.dp)
                    ) {
                        items(prepTickets, key = { it.id }) { t ->
                            val mins = ((nowMs - t.timestampMs) / 60_000L).coerceAtLeast(0L)
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = TokenGold.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, TokenGold.copy(alpha = 0.45f))
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = t.table,
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = TokenGold,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = "${t.channel.label} • ${mins}m",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = YoDarkMuted
                                    )
                                }
                            }
                        }
                    }
                }

                // Bottom QR Strip inside IN PREPARATION card
                HorizontalDivider(color = TokenBorder)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF0A101B))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (menuQrBmp != null) {
                        Surface(shape = RoundedCornerShape(10.dp), color = Color.White) {
                            Image(
                                bitmap = menuQrBmp.asImageBitmap(),
                                contentDescription = "Menu QR",
                                modifier = Modifier.size(58.dp).padding(4.dp)
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "While You Wait — Explore Full Menu",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                        Text(
                            text = "Avg Prep Today: ~$avgPrepMins min • Freshly cooked",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = TokenGold
                        )
                    }
                }
            }
        }

        // 6. READY FOR PICKUP Panel (Emerald glow border)
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color(0xFF071A17),
            border = BorderStroke(1.2.dp, YoEmerald.copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = YoEmerald.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, YoEmerald.copy(alpha = 0.4f)),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.NotificationsActive, contentDescription = null, tint = YoEmerald, modifier = Modifier.size(22.dp))
                            }
                        }
                        Column {
                            Text(
                                text = "READY FOR PICKUP",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = YoEmerald
                            )
                            Text(
                                text = "PLEASE COLLECT AT COUNTER",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFE2E8F0),
                                letterSpacing = 0.4.sp
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = YoEmerald
                    ) {
                        Text(
                            text = readyTickets.size.toString(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFF042F1E),
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                        )
                    }
                }

                HorizontalDivider(color = YoEmerald.copy(alpha = 0.28f))

                if (readyTickets.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp, horizontal = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFF142429),
                            border = BorderStroke(1.dp, YoEmerald.copy(alpha = 0.28f)),
                            modifier = Modifier.size(50.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Notifications, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                            }
                        }
                        Text("No orders ready for pickup", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
                        Text(
                            "Ready tokens will be called out and displayed here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = YoDarkMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 120.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp, max = 260.dp)
                            .padding(14.dp)
                    ) {
                        items(readyTickets, key = { it.id }) { t ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = YoEmerald,
                                shadowElevation = 6.dp
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = t.table,
                                        style = MaterialTheme.typography.headlineMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color(0xFF042F1E),
                                        maxLines = 1
                                    )
                                    Text(
                                        text = "READY NOW",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color(0xFF042F1E).copy(alpha = 0.85f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 7. RECENTLY COMPLETED Strip
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = TokenCardBg,
            border = BorderStroke(1.dp, TokenBorder),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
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
                        Icon(Icons.Rounded.CheckCircleOutline, contentDescription = null, tint = YoDarkMuted, modifier = Modifier.size(18.dp))
                        Text(
                            text = "RECENTLY COMPLETED",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            letterSpacing = 0.6.sp
                        )
                    }
                    Text(
                        text = "${recentlyCompleted.size} Recent",
                        style = MaterialTheme.typography.labelLarge,
                        color = YoDarkMuted
                    )
                }

                if (recentlyCompleted.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(recentlyCompleted, key = { it.id }) { t ->
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = YoEmerald.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, YoEmerald.copy(alpha = 0.35f))
                            ) {
                                Text(
                                    text = "✓ ${t.table}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = YoEmerald,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
