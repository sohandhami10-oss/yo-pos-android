package com.yopos.app.presentation.kds

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yopos.app.presentation.common.theme.YoCrimson
import com.yopos.app.presentation.common.theme.YoCrimsonLight
import com.yopos.app.presentation.common.theme.YoDarkLine
import com.yopos.app.presentation.common.theme.YoDarkMuted
import com.yopos.app.presentation.common.theme.YoDarkText
import com.yopos.app.presentation.common.theme.YoEmerald
import com.yopos.app.presentation.common.theme.YoWarning
import com.yopos.app.service.KdsIncomingOrderAlert
import kotlinx.coroutines.delay

/**
 * High-contrast, eye-catching, animated Kitchen Order Popup Alert.
 * Displayed exclusively on Kitchen (KDS) logins when a new waiter order arrives.
 */
@Composable
fun KdsIncomingOrderPopup(
    alert: KdsIncomingOrderAlert,
    onAcceptAndPrep: () -> Unit,
    onStopRing: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    var visible by remember { mutableStateOf(false) }
    var elapsedSec by remember(alert.kotId) { mutableIntStateOf(0) }

    LaunchedEffect(alert.kotId) {
        visible = true
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        while (true) {
            elapsedSec = ((System.currentTimeMillis() - alert.receivedAtMs) / 1000L).toInt().coerceAtLeast(0)
            delay(1000L)
        }
    }

    val infinite = rememberInfiniteTransition(label = "kdsAlertPulse")
    val ringScale by infinite.animateFloat(
        initialValue = 1f,
        targetValue = 1.45f,
        animationSpec = infiniteRepeatable(tween(950, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "ringScale"
    )
    val ringAlpha by infinite.animateFloat(
        initialValue = 0.65f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(950, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "ringAlpha"
    )
    val bellTilt by infinite.animateFloat(
        initialValue = -14f,
        targetValue = 14f,
        animationSpec = infiniteRepeatable(tween(220, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "bellTilt"
    )
    val borderGlowAlpha by infinite.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(750, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "borderGlow"
    )

    val elapsedText = remember(elapsedSec) {
        when {
            elapsedSec < 3 -> "Just now"
            elapsedSec < 60 -> "${elapsedSec}s ago"
            else -> "${elapsedSec / 60}m ${elapsedSec % 60}s ago"
        }
    }

    val channelColor = when (alert.channel.uppercase()) {
        "TAKEAWAY" -> YoWarning
        "DELIVERY" -> Color(0xFF38BDF8)
        else -> YoEmerald
    }

    Dialog(
        onDismissRequest = onStopRing,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true, dismissOnClickOutside = false)
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(220)) + scaleIn(initialScale = 0.86f, animationSpec = tween(260, easing = FastOutSlowInEasing))
        ) {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = Color(0xFF0C1220),
                border = BorderStroke(
                    width = 2.dp,
                    brush = Brush.linearGradient(
                        listOf(
                            YoCrimson.copy(alpha = borderGlowAlpha),
                            YoCrimsonLight.copy(alpha = borderGlowAlpha * 0.9f),
                            YoEmerald.copy(alpha = borderGlowAlpha * 0.7f)
                        )
                    )
                ),
                shadowElevation = 24.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .widthIn(max = 460.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Glowing gradient top header
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        YoCrimson.copy(alpha = 0.34f),
                                        Color(0xFF0C1220)
                                    )
                                )
                            )
                            .padding(horizontal = 20.dp, vertical = 20.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Top status badges row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = YoCrimson.copy(alpha = 0.24f),
                                    border = BorderStroke(1.dp, YoCrimsonLight.copy(alpha = 0.6f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(YoCrimsonLight)
                                        )
                                        Text(
                                            "LIVE ORDER",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            fontWeight = FontWeight.ExtraBold,
                                            letterSpacing = 0.8.sp
                                        )
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = YoWarning.copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        elapsedText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = YoWarning,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            // Pulsing animated ringing bell icon
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(82.dp)) {
                                Box(
                                    modifier = Modifier
                                        .size(64.dp)
                                        .scale(ringScale)
                                        .alpha(ringAlpha)
                                        .clip(CircleShape)
                                        .background(YoCrimson)
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = YoCrimson,
                                    shadowElevation = 12.dp,
                                    modifier = Modifier.size(62.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.NotificationsActive,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier
                                                .size(32.dp)
                                                .rotate(bellTilt)
                                        )
                                    }
                                }
                            }

                            Text(
                                text = "NEW KITCHEN ORDER",
                                style = MaterialTheme.typography.labelMedium,
                                color = YoCrimsonLight,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 1.6.sp
                            )

                            Text(
                                text = alert.table,
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Black,
                                color = YoDarkText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = channelColor.copy(alpha = 0.18f),
                                    border = BorderStroke(1.dp, channelColor.copy(alpha = 0.45f))
                                ) {
                                    Text(
                                        alert.channel.replace("_", " "),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = channelColor,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                                Text(
                                    "By ${alert.waitStaff}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = YoDarkMuted,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = YoDarkLine.copy(alpha = 0.7f))

                    // Itemized ticket list
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "ORDER ITEMS (${alert.itemsSummary.size})",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = YoDarkMuted,
                            letterSpacing = 0.8.sp
                        )
                        alert.itemsSummary.forEach { line ->
                            val parts = line.split("× ", limit = 2)
                            val qtyLabel = if (parts.size == 2) "${parts[0]}×" else "•"
                            val itemName = if (parts.size == 2) parts[1] else line
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color(0xFF161F31),
                                border = BorderStroke(1.dp, Color(0xFF243047)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = YoCrimson.copy(alpha = 0.22f)
                                    ) {
                                        Text(
                                            qtyLabel,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Black,
                                            color = YoCrimsonLight,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                        )
                                    }
                                    Text(
                                        itemName,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = YoDarkText,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }

                    // Prominent action buttons
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 18.dp, bottom = 18.dp, top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onAcceptAndPrep,
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = YoEmerald,
                                contentColor = Color(0xFF042F1E)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "Accept & Start Preparing",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        OutlinedButton(
                            onClick = onStopRing,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, YoDarkLine),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                        ) {
                            Icon(Icons.Rounded.NotificationsOff, contentDescription = null, tint = YoDarkMuted, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Stop Ring", color = YoDarkMuted, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
