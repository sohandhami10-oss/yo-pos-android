package com.yopos.app.presentation.common.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.yopos.app.domain.model.Invoice
import com.yopos.app.domain.model.OutletConfig
import com.yopos.app.presentation.common.theme.YoEmerald
import com.yopos.app.presentation.common.theme.YoPurple
import com.yopos.app.presentation.common.theme.YoPurpleLight
import com.yopos.app.presentation.common.theme.YoWarning
import com.yopos.app.util.BillQrMode
import com.yopos.app.util.UpiQrGenerator

@Composable
fun BillQrCard(
    invoice: Invoice,
    config: OutletConfig,
    modifier: Modifier = Modifier
) {
    val qrInfo = remember(invoice, config) {
        UpiQrGenerator.resolveBillQr(invoice, config)
    } ?: return

    val qrBitmap = remember(qrInfo.content) {
        UpiQrGenerator.generateQrBitmap(qrInfo.content, 420)
    } ?: return

    AnimatedContent(
        targetState = qrInfo,
        transitionSpec = {
            (fadeIn() + scaleIn(initialScale = 0.94f)).togetherWith(fadeOut())
        },
        label = "BillQrTransition",
        modifier = modifier
    ) { info ->
        val isRating = info.mode == BillQrMode.RATING
        val accentColor = if (isRating) YoEmerald else YoPurpleLight
        val borderColor = if (isRating) YoEmerald.copy(alpha = 0.45f) else YoPurple.copy(alpha = 0.45f)
        val headerBrush = if (isRating) {
            Brush.horizontalGradient(listOf(YoEmerald.copy(alpha = 0.18f), YoWarning.copy(alpha = 0.10f)))
        } else {
            Brush.horizontalGradient(listOf(YoPurple.copy(alpha = 0.22f), YoPurpleLight.copy(alpha = 0.10f)))
        }

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(headerBrush)
                    .padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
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
                            imageVector = if (isRating) Icons.Rounded.Verified else Icons.Rounded.QrCode2,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = info.title,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = accentColor.copy(alpha = 0.18f)
                    ) {
                        Text(
                            text = info.badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = accentColor,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                if (isRating) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        repeat(5) {
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = null,
                                tint = YoWarning,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color.White,
                    shadowElevation = 4.dp
                ) {
                    Image(
                        bitmap = qrBitmap.asImageBitmap(),
                        contentDescription = info.title,
                        modifier = Modifier
                            .size(156.dp)
                            .padding(10.dp)
                            .clip(RoundedCornerShape(8.dp))
                    )
                }

                Text(
                    text = info.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
