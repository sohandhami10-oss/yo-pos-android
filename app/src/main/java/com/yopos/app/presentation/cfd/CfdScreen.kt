package com.yopos.app.presentation.cfd

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.yopos.app.R
import com.yopos.app.data.repository.CfdDisplayState
import com.yopos.app.domain.model.CartItem
import com.yopos.app.domain.model.OutletConfig
import com.yopos.app.domain.usecase.BusinessRules
import com.yopos.app.presentation.common.theme.*
import com.yopos.app.util.UpiQrGenerator
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val GoldAccent = Color(0xFFF5B82E)
private val TealGlow = Color(0xFF10B981)
private val PurpleGlow = Color(0xFF8B5CF6)
private val CfdCardBg = Color(0xFF0E1524)
private val CfdInnerBg = Color(0xFF090E18)
private val CfdBorder = Color(0xFF1E293B)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CfdScreen(
    orgId: String,
    outletId: String,
    config: OutletConfig,
    viewModel: CfdViewModel = hiltViewModel()
) {
    KeepScreenOn(enabled = true)

    LaunchedEffect(orgId, outletId, config.cfdDefaultDensity, config.cfdPaidClearSec) {
        viewModel.bind(orgId, outletId, config.cfdDefaultDensity, config.cfdPaidClearSec)
    }

    val liveState by viewModel.state.collectAsStateWithLifecycle()
    val nowMs by viewModel.nowMs.collectAsStateWithLifecycle()
    val previewOverride by viewModel.previewOverride.collectAsStateWithLifecycle()
    val density by viewModel.density.collectAsStateWithLifecycle()
    var showModeSheet by remember { mutableStateOf(false) }
    var isCompactFullscreen by remember { mutableStateOf(false) }

    // Effective state (supports previewing any CFD view from the amber tune button)
    val state = remember(liveState, previewOverride, config) {
        when (previewOverride) {
            CfdPreviewOverride.LIVE -> liveState
            CfdPreviewOverride.IDLE -> liveState.copy(mode = "IDLE")
            CfdPreviewOverride.CART -> if (liveState.items.isNotEmpty()) {
                liveState.copy(mode = "CART")
            } else {
                CfdDisplayState(
                    mode = "CART",
                    table = "T-1",
                    channel = "DINE_IN",
                    orderRef = "ORD-${(System.currentTimeMillis() / 1000)}",
                    items = listOf(
                        CartItem(name = "Butter Dosa", pricePaise = 8000L, qty = 1),
                        CartItem(name = "Filter Coffee", pricePaise = 4000L, qty = 2)
                    ),
                    subtotalPaise = 16000L,
                    taxPaise = 800L,
                    grandTotalPaise = 16800L
                )
            }
            CfdPreviewOverride.PAYMENT -> if (liveState.items.isNotEmpty() && liveState.grandTotalPaise > 0) {
                liveState.copy(mode = "PAYMENT")
            } else {
                val samplePaise = 16800L
                val vpa = config.upiVpa.ifBlank { "yopos@upi" }
                val pn = config.upiMerchantName.ifBlank { config.resName.ifBlank { "YO POS" } }
                val invRef = "${config.fyPrefix.ifBlank { "YO/26-27" }}/000142"
                val uri = "upi://pay?pa=${URLEncoder.encode(vpa, "UTF-8")}&pn=${URLEncoder.encode(pn, "UTF-8")}&am=168.00&cu=INR&tn=${URLEncoder.encode(invRef, "UTF-8")}"
                CfdDisplayState(
                    mode = "PAYMENT",
                    table = "T-1",
                    channel = "DINE_IN",
                    orderRef = invRef,
                    items = listOf(
                        CartItem(name = "Butter Dosa", pricePaise = 8000L, qty = 1),
                        CartItem(name = "Filter Coffee", pricePaise = 4000L, qty = 2)
                    ),
                    subtotalPaise = 16000L,
                    taxPaise = 800L,
                    grandTotalPaise = samplePaise,
                    upiUri = uri,
                    upiPa = vpa,
                    upiMerchantName = pn
                )
            }
            CfdPreviewOverride.PAID -> liveState.copy(
                mode = "PAID",
                grandTotalPaise = liveState.grandTotalPaise.takeIf { it > 0 } ?: 16800L,
                earnedPoints = liveState.earnedPoints.takeIf { it > 0 } ?: 16
            )
        }
    }

    val clockText = remember(nowMs) {
        SimpleDateFormat("hh:mm:ss a", Locale.US).format(Date(nowMs))
    }

    val pulse = rememberInfiniteTransition(label = "cfdPulse")
    val liveAlpha by pulse.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "cfdLiveDot"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(YoDarkBackground)
            .padding(horizontal = if (isCompactFullscreen) 10.dp else 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Shared Top Status Header Bar
        CfdTopStatusBar(
            config = config,
            state = state,
            clockText = clockText,
            liveAlpha = liveAlpha,
            isPreviewing = previewOverride != CfdPreviewOverride.LIVE,
            onOpenSettings = { showModeSheet = true },
            onToggleFullscreen = { isCompactFullscreen = !isCompactFullscreen }
        )

        // Smoothly animated CFD View Switcher
        AnimatedContent(
            targetState = state.mode.uppercase(Locale.US),
            transitionSpec = { fadeIn(tween(260)).togetherWith(fadeOut(tween(180))) },
            label = "cfdModeContent",
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { mode ->
            when (mode) {
                "CART" -> CfdOrderSummaryView(
                    config = config,
                    state = state,
                    isFinalBill = false
                )

                "PAYMENT" -> CfdOrderSummaryView(
                    config = config,
                    state = state,
                    isFinalBill = true
                )

                "PAID" -> CfdPaidThankYouView(
                    config = config,
                    state = state
                )

                else -> CfdWelcomeIdleView(
                    config = config,
                    liveAlpha = liveAlpha
                )
            }
        }
    }

    if (showModeSheet) {
        ModalBottomSheet(
            onDismissRequest = { showModeSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "CFD Display Mode",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = "Keep on Live Sync to follow POS automatically, or preview any screen.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                CfdPreviewOverride.entries.forEach { mode ->
                    val selected = previewOverride == mode
                    Surface(
                        onClick = {
                            viewModel.setPreviewOverride(mode)
                            showModeSheet = false
                        },
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) YoCrimson.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, if (selected) YoCrimson else MaterialTheme.colorScheme.outline)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = mode.label,
                                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                color = if (selected) YoCrimsonLight else MaterialTheme.colorScheme.onSurface
                            )
                            if (selected) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = YoCrimson)
                            }
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                Text("Display Density", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CfdDensity.entries.forEach { d ->
                        val active = density == d
                        FilterChip(
                            selected = active,
                            onClick = { viewModel.setDensity(d) },
                            label = { Text(d.label, fontWeight = FontWeight.Bold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = YoCrimson,
                                selectedLabelColor = Color.White
                            ),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CfdTopStatusBar(
    config: OutletConfig,
    state: CfdDisplayState,
    clockText: String,
    liveAlpha: Float,
    isPreviewing: Boolean,
    onOpenSettings: () -> Unit,
    onToggleFullscreen: () -> Unit
) {
    val mode = state.mode.uppercase(Locale.US)
    val (dotColor, statusText, pillText, pillColor) = when (mode) {
        "PAYMENT" -> Quad(
            YoCrimsonLight,
            "FINAL BILL • PAY NOW",
            "${state.channel.replace("_", "-")} • ${state.table.ifBlank { "COUNTER" }}",
            YoCrimson
        )
        "CART" -> Quad(
            GoldAccent,
            "PREPARING ORDER • LIVE ESTIMATE",
            "${state.channel.replace("_", "-")} • ${state.table.ifBlank { "COUNTER" }}",
            YoCrimson
        )
        "PAID" -> Quad(
            YoEmerald,
            "PAYMENT RECEIVED • THANK YOU",
            "PAID",
            YoEmerald
        )
        else -> Quad(
            YoEmerald,
            "COUNTER READY • WELCOME",
            "READY",
            YoCrimson
        )
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = CfdCardBg,
        border = BorderStroke(1.dp, CfdBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Logo badge
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color.Black,
                border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.35f)),
                modifier = Modifier.size(38.dp)
            ) {
                CfdOutletLogo(config = config, modifier = Modifier.fillMaxSize().padding(3.dp))
            }

            // Name + Live Sync + Status line
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = config.resName.ifBlank { "YO POS" },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = YoEmerald.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, YoEmerald.copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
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
                            Text(
                                text = if (isPreviewing) "PREVIEW" else "LIVE SYNC",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = YoEmerald,
                                maxLines = 1
                            )
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Text(
                        text = statusText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFE2E8F0),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Right Status Pill + Clock
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = pillColor.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, pillColor.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = pillText,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (pillColor == YoEmerald) YoEmerald else YoCrimsonLight,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        maxLines = 1
                    )
                }
                Text(
                    text = clockText,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = YoDarkMuted
                )
            }

            // Amber tune button + Fullscreen button
            Surface(
                onClick = onOpenSettings,
                shape = RoundedCornerShape(10.dp),
                color = GoldAccent.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.3f)),
                modifier = Modifier.size(32.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Tune, contentDescription = "CFD Mode", tint = GoldAccent, modifier = Modifier.size(16.dp))
                }
            }
            Surface(
                onClick = onToggleFullscreen,
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, CfdBorder),
                modifier = Modifier.size(32.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Fullscreen, contentDescription = "Fullscreen", tint = YoDarkMuted, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
private fun CfdWelcomeIdleView(
    config: OutletConfig,
    liveAlpha: Float
) {
    val greeting = remember {
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> "Good Morning!"
            in 12..16 -> "Good Afternoon!"
            else -> "Good Evening!"
        }
    }
    val menuQrContent = remember(config.resName, config.ratingQrUrl) {
        config.ratingQrUrl.takeIf { it.isNotBlank() }
            ?: "https://yopos.app/menu?outlet=${URLEncoder.encode(config.resName.ifBlank { "YO POS" }, "UTF-8")}"
    }
    val menuQrBmp = remember(menuQrContent) {
        UpiQrGenerator.generateQrBitmap(menuQrContent, 360)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xFF0A0F1A))
            .border(1.dp, CfdBorder, RoundedCornerShape(22.dp))
    ) {
        // Warm golden ambient radial glow behind logo
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(320.dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            GoldAccent.copy(alpha = 0.24f),
                            GoldAccent.copy(alpha = 0.06f),
                            Color.Transparent
                        ),
                        center = Offset(500f, 240f),
                        radius = 480f
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Spacer(Modifier.height(4.dp))

            // Hero circular logo flanked by golden horizontal rules + live dot
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(1.dp)
                        .background(Brush.horizontalGradient(listOf(Color.Transparent, GoldAccent.copy(alpha = 0.65f))))
                )
                Box(modifier = Modifier.size(112.dp), contentAlignment = Alignment.Center) {
                    Surface(
                        shape = CircleShape,
                        color = Color(0xFF05070B),
                        border = BorderStroke(2.dp, GoldAccent.copy(alpha = 0.85f)),
                        shadowElevation = 10.dp,
                        modifier = Modifier.size(104.dp)
                    ) {
                        CfdOutletLogo(config = config, modifier = Modifier.fillMaxSize().padding(8.dp))
                    }
                    // Overlapping emerald live badge
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .offset(x = (-6).dp, y = (-6).dp)
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF0A0F1A))
                            .border(1.5.dp, GoldAccent, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .alpha(liveAlpha)
                                .clip(CircleShape)
                                .background(YoEmerald)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(1.dp)
                        .background(Brush.horizontalGradient(listOf(GoldAccent.copy(alpha = 0.65f), Color.Transparent)))
                )
            }

            // WELCOME TO flanked by gold lines
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(modifier = Modifier.weight(1f).height(1.dp).background(GoldAccent.copy(alpha = 0.25f)))
                Text(
                    text = "WELCOME TO",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = GoldAccent,
                    letterSpacing = 2.2.sp
                )
                Box(modifier = Modifier.weight(1f).height(1.dp).background(GoldAccent.copy(alpha = 0.25f)))
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = config.resName.ifBlank { "YO POS" },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = GoldAccent,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = greeting,
                    fontSize = 36.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    letterSpacing = (-0.8).sp,
                    textAlign = TextAlign.Center
                )
                // Signature golden curved underline
                Canvas(modifier = Modifier.width(170.dp).height(8.dp)) {
                    val path = Path().apply {
                        moveTo(0f, size.height * 0.7f)
                        quadraticTo(size.width / 2f, -size.height * 0.3f, size.width, size.height * 0.7f)
                    }
                    drawPath(
                        path = path,
                        color = GoldAccent,
                        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = config.cfdTagline.ifBlank { "Freshly prepared to order — Thank you for visiting!" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFE2E8F0),
                    textAlign = TextAlign.Center
                )
            }

            // 3 Sleek Glowing Feature Pills
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                CfdFeaturePill(
                    text = "Live Itemized Bill",
                    accentColor = GoldAccent,
                    leadingContent = {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(GoldAccent.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.ReceiptLong, contentDescription = null, tint = GoldAccent, modifier = Modifier.size(17.dp))
                        }
                    }
                )
                CfdFeaturePill(
                    text = "Instant UPI Scan & Pay",
                    accentColor = TealGlow,
                    leadingContent = {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = TealGlow.copy(alpha = 0.18f),
                            border = BorderStroke(1.dp, TealGlow.copy(alpha = 0.4f))
                        ) {
                            Text(
                                text = "UPI",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = TealGlow,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                    }
                )
                CfdFeaturePill(
                    text = "Loyalty Rewards",
                    accentColor = PurpleGlow,
                    leadingContent = {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(PurpleGlow.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.CardGiftcard, contentDescription = null, tint = Color(0xFFC4B5FD), modifier = Modifier.size(17.dp))
                        }
                    }
                )
            }

            // Scan to explore our Menu Card with payment method chips
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = CfdCardBg,
                border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (menuQrBmp != null) {
                        Surface(shape = RoundedCornerShape(14.dp), color = Color.White) {
                            Image(
                                bitmap = menuQrBmp.asImageBitmap(),
                                contentDescription = "Menu QR",
                                modifier = Modifier
                                    .size(96.dp)
                                    .padding(6.dp)
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = buildAnnotatedString {
                                withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.ExtraBold)) {
                                    append("Scan to explore our ")
                                }
                                withStyle(SpanStyle(color = GoldAccent, fontWeight = FontWeight.ExtraBold)) {
                                    append("Menu")
                                }
                            },
                            fontSize = 15.sp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
                            PaymentChipMini("UPI", YoEmerald)
                            PaymentChipMini("G Pay", Color(0xFFCBD5E1))
                            PaymentChipMini("PhonePe", Color(0xFFA78BFA))
                            PaymentChipMini("Paytm", Color(0xFF38BDF8))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            PaymentChipMini("CASH", Color(0xFFCBD5E1))
                            PaymentChipMini("CARD", Color(0xFFCBD5E1))
                            PaymentChipMini("OTHER", Color(0xFFCBD5E1))
                        }
                    }
                }
            }

            // Bottom Footer Rule
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(modifier = Modifier.weight(1f).height(1.dp).background(GoldAccent.copy(alpha = 0.35f)))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Rounded.Restaurant, contentDescription = null, tint = GoldAccent, modifier = Modifier.size(14.dp))
                    Text(
                        text = config.billFooter.ifBlank { "Thank you! Visit Again." },
                        style = MaterialTheme.typography.labelLarge,
                        color = GoldAccent
                    )
                }
                Box(modifier = Modifier.weight(1f).height(1.dp).background(GoldAccent.copy(alpha = 0.35f)))
            }
        }
    }
}

@Composable
private fun CfdFeaturePill(
    text: String,
    accentColor: Color,
    leadingContent: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = CfdCardBg,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            accentColor.copy(alpha = 0.14f),
                            accentColor.copy(alpha = 0.04f),
                            accentColor.copy(alpha = 0.14f)
                        )
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                leadingContent()
                Text(
                    text = text,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun PaymentChipMini(label: String, tint: Color) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = tint.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.25f))
    ) {
        Text(
            text = label,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            color = tint,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
            maxLines = 1
        )
    }
}

@Composable
private fun CfdOrderSummaryView(
    config: OutletConfig,
    state: CfdDisplayState,
    isFinalBill: Boolean
) {
    val totalItems = remember(state.items) { state.items.sumOf { it.qty } }
    val upiQrBmp = remember(state.upiUri, isFinalBill) {
        if (isFinalBill && state.upiUri.isNotBlank()) UpiQrGenerator.generateQrBitmap(state.upiUri, 420) else null
    }
    val curr = config.currency

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // ORDER SUMMARY Card (takes available height)
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = CfdCardBg,
            border = BorderStroke(1.dp, CfdBorder),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(YoCrimson.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.ReceiptLong, contentDescription = null, tint = YoCrimsonLight, modifier = Modifier.size(16.dp))
                        }
                        Text(
                            text = "ORDER SUMMARY",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.8.sp,
                            color = Color.White
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, CfdBorder)
                        ) {
                            Text(
                                text = "$totalItems ITEM${if (totalItems == 1) "" else "S"}",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = YoDarkMuted,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        if (state.orderRef.isNotBlank()) {
                            Text(
                                text = state.orderRef,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = YoCrimsonLight,
                                maxLines = 1
                            )
                        }
                    }
                }

                HorizontalDivider(color = CfdBorder)

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    items(state.items) { item ->
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                // Crimson qty square badge
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = YoCrimson.copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, YoCrimson.copy(alpha = 0.3f)),
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = item.qty.toString(),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = YoCrimsonLight
                                        )
                                    }
                                }

                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        // Veg square dot indicator
                                        Box(
                                            modifier = Modifier
                                                .size(13.dp)
                                                .border(1.dp, YoEmerald, RoundedCornerShape(3.dp)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(6.dp)
                                                    .clip(CircleShape)
                                                    .background(YoEmerald)
                                            )
                                        }
                                        Text(
                                            text = item.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = "${item.qty} × ${BusinessRules.formatCurrency(item.pricePaise, curr)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = YoDarkMuted
                                    )
                                }

                                Text(
                                    text = BusinessRules.formatCurrency(item.pricePaise * item.qty, curr),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White
                                )
                            }
                            HorizontalDivider(color = CfdBorder.copy(alpha = 0.55f))
                        }
                    }
                }
            }
        }

        // Bottom Estimate / Final Bill + UPI QR Card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = CfdCardBg,
            border = BorderStroke(1.dp, if (isFinalBill) YoCrimson.copy(alpha = 0.4f) else CfdBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Status strip
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isFinalBill) YoCrimson.copy(alpha = 0.14f) else CfdInnerBg,
                    border = BorderStroke(1.dp, if (isFinalBill) YoCrimson.copy(alpha = 0.35f) else CfdBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (isFinalBill) {
                                Icon(Icons.Rounded.Verified, contentDescription = null, tint = YoCrimsonLight, modifier = Modifier.size(16.dp))
                            } else {
                                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(GoldAccent))
                            }
                            Text(
                                text = if (isFinalBill) "FINAL BILL READY" else "PREPARING ORDER",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.7.sp,
                                color = if (isFinalBill) YoCrimsonLight else Color.White
                            )
                        }
                        Text(
                            text = if (isFinalBill) "SCAN QR BELOW" else "LIVE ESTIMATE",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = YoDarkMuted
                        )
                    }
                }

                // Totals inner box
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = CfdInnerBg,
                    border = BorderStroke(1.dp, CfdBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Subtotal", style = MaterialTheme.typography.bodyMedium, color = YoDarkMuted)
                            Text(BusinessRules.formatCurrency(state.subtotalPaise, curr), style = MaterialTheme.typography.bodyMedium, color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                        if (state.discountPaise > 0) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Discount", style = MaterialTheme.typography.bodyMedium, color = YoEmerald)
                                Text("-${BusinessRules.formatCurrency(state.discountPaise, curr)}", style = MaterialTheme.typography.bodyMedium, color = YoEmerald, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(config.taxLabel.ifBlank { "GST" }, style = MaterialTheme.typography.bodyMedium, color = YoDarkMuted)
                            Text(BusinessRules.formatCurrency(state.taxPaise, curr), style = MaterialTheme.typography.bodyMedium, color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                // Prominent Total Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column {
                        Text(
                            text = if (isFinalBill) "FINAL AMOUNT DUE" else "RUNNING ESTIMATE",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = YoDarkMuted
                        )
                        Text(
                            text = "TOTAL",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                    }
                    Text(
                        text = BusinessRules.formatCurrency(state.grandTotalPaise, curr),
                        fontSize = 28.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = YoCrimsonLight
                    )
                }

                // Embedded Scan & Pay UPI QR Card on Final Bill
                if (isFinalBill && upiQrBmp != null) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFF0A1618),
                        border = BorderStroke(1.dp, YoEmerald.copy(alpha = 0.38f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(shape = RoundedCornerShape(14.dp), color = Color.White) {
                                Image(
                                    bitmap = upiQrBmp.asImageBitmap(),
                                    contentDescription = "UPI QR",
                                    modifier = Modifier
                                        .size(116.dp)
                                        .padding(8.dp)
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = YoEmerald.copy(alpha = 0.16f),
                                    border = BorderStroke(1.dp, YoEmerald.copy(alpha = 0.4f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, tint = YoEmerald, modifier = Modifier.size(13.dp))
                                        Text(
                                            text = "SCAN & PAY (UPI)",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = YoEmerald
                                        )
                                    }
                                }
                                Text(
                                    text = BusinessRules.formatCurrency(state.grandTotalPaise, curr),
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = YoEmerald
                                )
                                Text(
                                    text = "Payee: ${state.upiMerchantName.ifBlank { config.upiMerchantName.ifBlank { config.resName } }}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (state.upiPa.isNotBlank()) {
                                    Text(
                                        text = "UPI: ${state.upiPa}",
                                        fontSize = 10.sp,
                                        color = YoDarkMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (state.orderRef.isNotBlank()) {
                                    Text(
                                        text = "Ref: ${state.orderRef}",
                                        fontSize = 10.sp,
                                        color = YoDarkMuted,
                                        maxLines = 1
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
private fun CfdPaidThankYouView(
    config: OutletConfig,
    state: CfdDisplayState
) {
    val ratingUrl = remember(config.ratingQrUrl, config.resName, state.orderRef) {
        config.ratingQrUrl.takeIf { it.isNotBlank() }
            ?: "https://yopos.app/rate?outlet=${URLEncoder.encode(config.resName.ifBlank { "YO POS" }, "UTF-8")}&bill=${URLEncoder.encode(state.orderRef, "UTF-8")}"
    }
    val ratingQrBmp = remember(ratingUrl) { UpiQrGenerator.generateQrBitmap(ratingUrl, 360) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xFF071312))
            .border(1.dp, YoEmerald.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .clip(CircleShape)
                    .background(YoEmerald.copy(alpha = 0.18f))
                    .border(2.dp, YoEmerald.copy(alpha = 0.6f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = YoEmerald, modifier = Modifier.size(50.dp))
            }
            Text(
                text = "Payment Received!",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                textAlign = TextAlign.Center
            )
            if (state.grandTotalPaise > 0) {
                Text(
                    text = BusinessRules.formatCurrency(state.grandTotalPaise, config.currency),
                    fontSize = 30.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = YoEmerald
                )
            }
            if (state.earnedPoints > 0) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = GoldAccent.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, GoldAccent.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = "★ +${state.earnedPoints} Loyalty Points Earned",
                        style = MaterialTheme.typography.labelLarge,
                        color = GoldAccent,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }
            if (ratingQrBmp != null) {
                Spacer(Modifier.height(4.dp))
                Surface(shape = RoundedCornerShape(16.dp), color = Color.White) {
                    Image(
                        bitmap = ratingQrBmp.asImageBitmap(),
                        contentDescription = "Rate Us QR",
                        modifier = Modifier.size(136.dp).padding(8.dp)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    repeat(5) {
                        Icon(Icons.Rounded.Star, contentDescription = null, tint = GoldAccent, modifier = Modifier.size(18.dp))
                    }
                }
                Text("Scan to rate your experience!", style = MaterialTheme.typography.bodyMedium, color = YoDarkMuted)
            }
            Text(
                text = config.billFooter.ifBlank { "Thank you! Visit Again." },
                style = MaterialTheme.typography.labelLarge,
                color = GoldAccent
            )
        }
    }
}

@Composable
private fun CfdOutletLogo(config: OutletConfig, modifier: Modifier = Modifier) {
    if (config.logoUrl.isNotBlank()) {
        AsyncImage(
            model = config.logoUrl,
            contentDescription = config.resName,
            contentScale = ContentScale.Fit,
            modifier = modifier
        )
    } else {
        Image(
            painter = painterResource(id = R.drawable.yopos_brand_logo),
            contentDescription = "YO POS",
            contentScale = ContentScale.Fit,
            modifier = modifier
        )
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
