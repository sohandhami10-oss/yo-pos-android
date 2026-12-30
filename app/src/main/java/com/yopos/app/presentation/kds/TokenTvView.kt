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

/**
 * Single-screen Token TV layout — NO vertical scroll on the root viewport.
 * Automatically adapts between portrait phone (stacked 50/50 split) and
 * landscape tablet / TV (side-by-side 50/50 split) so everything stays visible at once.
 */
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
        UpiQrGenerator.generateQrBitmap(menuQrContent, 200)
    }

    val pulse = rememberInfiniteTransition(label = "tokenPulse")
    val liveAlpha by pulse.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "tokenLiveDot"
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isLandscape = maxWidth >= 680.dp

        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // 1. Compact Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color.Black,
                        border = BorderStroke(1.dp, TokenGold.copy(alpha = 0.35f)),
                        modifier = Modifier.size(36.dp)
                    ) {
                        if (config.logoUrl.isNotBlank()) {
                            AsyncImage(
                                model = config.logoUrl,
                                contentDescription = config.resName,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize().padding(3.dp)
                            )
                        } else {
                            Image(
                                painter = painterResource(id = R.drawable.yopos_brand_logo),
                                contentDescription = "YO POS",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize().padding(5.dp)
                            )
                        }
                    }
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = config.resName.ifBlank { "YO POS" },
                                style = MaterialTheme.typography.titleMedium,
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
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(5.dp)
                                            .alpha(liveAlpha)
                                            .clip(CircleShape)
                                            .background(YoEmerald)
                                    )
                                    Text("LIVE", fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, color = YoEmerald)
                                }
                            }
                        }
                        Text(
                            text = "ORDER COLLECTION & KITCHEN STATUS",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = YoDarkMuted,
                            letterSpacing = 0.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(dateText, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = YoDarkMuted)
                    Text(clockText, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, color = Color.White)
                }
            }

            // 2. Segmented Channel Tabs + Compact Voice & Exit TV Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = TokenCardBg,
                    border = BorderStroke(1.dp, TokenBorder),
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(2.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        TokenChannelFilter.entries.forEach { tab ->
                            val selected = channelFilter == tab
                            val bg by animateColorAsState(
                                targetValue = if (selected) Color.White else Color.Transparent,
                                animationSpec = tween(150),
                                label = "tvTabBg"
                            )
                            val fg by animateColorAsState(
                                targetValue = if (selected) Color(0xFF080C14) else YoDarkMuted,
                                animationSpec = tween(150),
                                label = "tvTabFg"
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(bg)
                                    .clickable { channelFilter = tab }
                                    .padding(vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(tab.label, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, color = fg, maxLines = 1)
                            }
                        }
                    }
                }

                Surface(
                    onClick = onToggleVoice,
                    shape = RoundedCornerShape(10.dp),
                    color = TokenCardBg,
                    border = BorderStroke(1.dp, if (voiceEnabled) YoEmerald.copy(alpha = 0.45f) else TokenBorder),
                    modifier = Modifier.height(32.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (voiceEnabled) Icons.Rounded.RecordVoiceOver else Icons.Rounded.VolumeOff,
                            contentDescription = "Voice",
                            tint = if (voiceEnabled) YoEmerald else YoDarkMuted,
                            modifier = Modifier.size(14.dp)
                        )
                        if (isLandscape) {
                            Text(
                                text = if (voiceEnabled) "CHIME + VOICE" else "MUTED",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (voiceEnabled) YoEmerald else YoDarkMuted
                            )
                        }
                    }
                }

                Surface(
                    onClick = onExitTvMode,
                    shape = RoundedCornerShape(10.dp),
                    color = TokenCardBg,
                    border = BorderStroke(1.dp, TokenBorder),
                    modifier = Modifier.size(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.FullscreenExit, contentDescription = "Exit TV", tint = YoDarkMuted, modifier = Modifier.size(16.dp))
                    }
                }
            }

            // 3. Compact Amber Promo Banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Brush.horizontalGradient(listOf(Color(0xFF2B210B), Color(0xFF3E2D0B), Color(0xFF2B210B))))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(Icons.Rounded.LocalOffer, contentDescription = null, tint = TokenGold, modifier = Modifier.size(12.dp))
                    Text(
                        text = "FRESHLY PREPARED • Order hot at ${config.resName.ifBlank { "Counter" }} • Avg ~$avgPrepMins min",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = TokenGold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // 4. Main Dual Panels — Guaranteed Single-Screen Fit via weight(1f)!
            if (isLandscape) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    InPreparationPanel(
                        prepTickets = prepTickets,
                        nowMs = nowMs,
                        avgPrepMins = avgPrepMins,
                        menuQrBmp = menuQrBmp,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                    ReadyForPickupPanel(
                        readyTickets = readyTickets,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    InPreparationPanel(
                        prepTickets = prepTickets,
                        nowMs = nowMs,
                        avgPrepMins = avgPrepMins,
                        menuQrBmp = menuQrBmp,
                        modifier = Modifier
                            .weight(1.05f)
                            .fillMaxWidth()
                    )
                    ReadyForPickupPanel(
                        readyTickets = readyTickets,
                        modifier = Modifier
                            .weight(0.95f)
                            .fillMaxWidth()
                    )
                }
            }

            // 5. Compact RECENTLY COMPLETED Footer Bar
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = TokenCardBg,
                border = BorderStroke(1.dp, TokenBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.CheckCircleOutline, contentDescription = null, tint = YoDarkMuted, modifier = Modifier.size(16.dp))
                    Text(
                        text = "RECENT",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        letterSpacing = 0.5.sp
                    )
                    if (recentlyCompleted.isEmpty()) {
                        Text(
                            text = "Completed tokens appear here",
                            fontSize = 10.sp,
                            color = YoDarkMuted,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            items(recentlyCompleted, key = { it.id }) { t ->
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = YoEmerald.copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, YoEmerald.copy(alpha = 0.35f))
                                ) {
                                    Text(
                                        text = "✓ ${t.table}",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = YoEmerald,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        text = "${recentlyCompleted.size}",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = YoDarkMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun InPreparationPanel(
    prepTickets: List<KotTicket>,
    nowMs: Long,
    avgPrepMins: Int,
    menuQrBmp: android.graphics.Bitmap?,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = TokenCardBg,
        border = BorderStroke(1.dp, TokenBorder),
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = TokenGold.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, TokenGold.copy(alpha = 0.35f)),
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.SoupKitchen, contentDescription = null, tint = TokenGold, modifier = Modifier.size(18.dp))
                        }
                    }
                    Column {
                        Text("IN PREPARATION", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, color = Color.White)
                        Text("FRESHLY PREPARED • FAST (~5–8M)", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = YoEmerald)
                    }
                }
                Surface(shape = RoundedCornerShape(999.dp), color = TokenGold) {
                    Text(
                        text = prepTickets.size.toString(),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFF1A1100),
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 3.dp)
                    )
                }
            }

            HorizontalDivider(color = TokenBorder)

            // Body fills remaining space
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                if (prepTickets.isEmpty()) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Icon(Icons.Rounded.SoupKitchen, contentDescription = null, tint = YoDarkMuted.copy(alpha = 0.7f), modifier = Modifier.size(28.dp))
                        Text("No orders in preparation", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
                        Text(
                            "Active kitchen tokens appear here live.",
                            fontSize = 11.sp,
                            color = YoDarkMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 92.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(prepTickets, key = { it.id }) { t ->
                            val mins = ((nowMs - t.timestampMs) / 60_000L).coerceAtLeast(0L)
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = TokenGold.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, TokenGold.copy(alpha = 0.45f))
                            ) {
                                Column(
                                    modifier = Modifier.padding(8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(t.table, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = TokenGold, maxLines = 1)
                                    Text("${t.channel.label} • ${mins}m", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = YoDarkMuted, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }

            // Compact bottom QR Strip
            HorizontalDivider(color = TokenBorder)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF0A101B))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (menuQrBmp != null) {
                    Surface(shape = RoundedCornerShape(8.dp), color = Color.White) {
                        Image(
                            bitmap = menuQrBmp.asImageBitmap(),
                            contentDescription = "Menu QR",
                            modifier = Modifier.size(38.dp).padding(3.dp)
                        )
                    }
                }
                Column {
                    Text("While You Wait — Explore Full Menu", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, maxLines = 1)
                    Text("Avg Prep Today: ~$avgPrepMins min • Freshly cooked", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = TokenGold, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun ReadyForPickupPanel(
    readyTickets: List<KotTicket>,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF071A17),
        border = BorderStroke(1.2.dp, YoEmerald.copy(alpha = 0.55f)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = YoEmerald.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, YoEmerald.copy(alpha = 0.4f)),
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.NotificationsActive, contentDescription = null, tint = YoEmerald, modifier = Modifier.size(18.dp))
                        }
                    }
                    Column {
                        Text("READY FOR PICKUP", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, color = YoEmerald)
                        Text("PLEASE COLLECT AT COUNTER", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color(0xFFE2E8F0))
                    }
                }
                Surface(shape = RoundedCornerShape(999.dp), color = YoEmerald) {
                    Text(
                        text = readyTickets.size.toString(),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFF042F1E),
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 3.dp)
                    )
                }
            }

            HorizontalDivider(color = YoEmerald.copy(alpha = 0.28f))

            // Body fills remaining space
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                if (readyTickets.isEmpty()) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(12.dp)
                    ) {
                        Icon(Icons.Rounded.Notifications, contentDescription = null, tint = YoEmerald.copy(alpha = 0.7f), modifier = Modifier.size(28.dp))
                        Text("No orders ready for pickup", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
                        Text(
                            "Ready tokens will be called out here.",
                            fontSize = 11.sp,
                            color = YoDarkMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 100.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(readyTickets, key = { it.id }) { t ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = YoEmerald,
                                shadowElevation = 4.dp
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(t.table, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, color = Color(0xFF042F1E), maxLines = 1)
                                    Text("READY NOW", fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF042F1E).copy(alpha = 0.85f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
