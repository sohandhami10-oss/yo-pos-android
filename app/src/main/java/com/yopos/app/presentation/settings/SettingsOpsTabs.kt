package com.yopos.app.presentation.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yopos.app.domain.model.*
import com.yopos.app.presentation.common.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// 11. Tables & Floor
@Composable
fun TablesFloorTab(
    tables: List<TableInfo>,
    onSaveTable: (TableInfo) -> Unit,
    onDeleteTable: (String) -> Unit,
    config: OutletConfig = OutletConfig()
) {
    var editing by remember { mutableStateOf<TableInfo?>(null) }
    var qrTableTarget by remember { mutableStateOf<Pair<Boolean, String?>>(false to null) }

    SettingSectionCard("Tables & Floor (${tables.size})", Icons.Rounded.TableRestaurant, accent = YoBlue) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { editing = TableInfo(name = "T-${tables.size + 1}", section = "Main", capacity = 4) },
                colors = ButtonDefaults.buttonColors(containerColor = YoCrimson),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add Table")
            }
            OutlinedButton(
                onClick = { qrTableTarget = true to null },
                border = BorderStroke(1.dp, YoEmerald.copy(alpha = 0.6f))
            ) {
                Icon(Icons.Rounded.QrCode2, contentDescription = null, tint = YoEmerald, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Menu QR", color = YoEmerald)
            }
        }

        if (tables.isEmpty()) {
            Text("No tables configured yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            tables.forEach { t ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth().clickable { editing = t }
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(t.name, fontWeight = FontWeight.Bold)
                            Text("${t.section} • ${t.capacity} seats • ${t.status.name}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { qrTableTarget = true to t.name }) {
                            Icon(Icons.Rounded.QrCode2, contentDescription = "Table Self-Order QR", tint = YoEmerald, modifier = Modifier.size(20.dp))
                        }
                        IconButton(onClick = { onDeleteTable(t.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = YoError, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }

    if (qrTableTarget.first) {
        com.yopos.app.presentation.common.components.TableQrDialog(
            config = config,
            orgId = config.orgId,
            outletId = config.outletId,
            tableName = qrTableTarget.second,
            onDismiss = { qrTableTarget = false to null }
        )
    }

    editing?.let { tbl ->
        var name by remember { mutableStateOf(tbl.name) }
        var section by remember { mutableStateOf(tbl.section) }
        var cap by remember { mutableStateOf(tbl.capacity.toString()) }
        AlertDialog(
            onDismissRequest = { editing = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(if (tbl.id.isBlank()) "Add Table" else "Edit Table") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingTextField("Table Name *", name, { name = it })
                    SettingTextField("Floor / Section", section, { section = it })
                    SettingTextField("Capacity (Seats)", cap, { cap = it }, keyboardType = KeyboardType.Number)
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) {
                        onSaveTable(tbl.copy(name = name, section = section, capacity = cap.toIntOrNull() ?: 4))
                        editing = null
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } }
        )
    }
}

// 12. Inventory & Stock Rules
@Composable
fun InventoryStockTab(
    cfg: OutletConfig,
    onUpdate: ((OutletConfig) -> OutletConfig) -> Unit
) {
    SettingSectionCard("Inventory & Stock Rules", Icons.Rounded.Inventory2, accent = YoWarning) {
        SettingSwitch("Allow Negative Stock", cfg.allowNegativeStock, { v -> onUpdate { it.copy(allowNegativeStock = v) } })
        SettingSlider("Global Low Stock Threshold", cfg.globalLowStockThreshold, 1f..50f) { v -> onUpdate { it.copy(globalLowStockThreshold = v) } }
        SettingDropdown("Deduct Stock On", cfg.deductStockOn, listOf("KOT", "INVOICE", "PAYMENT"), { v -> onUpdate { it.copy(deductStockOn = v) } })
        SettingSwitch("Low Stock Notification Alerts", cfg.lowStockNotify, { v -> onUpdate { it.copy(lowStockNotify = v) } })
    }
}

// 13. Loyalty Program
@Composable
fun LoyaltyProgramTab(
    cfg: OutletConfig,
    onUpdate: ((OutletConfig) -> OutletConfig) -> Unit
) {
    SettingSectionCard("Loyalty Program Rules", Icons.Rounded.CardGiftcard, accent = YoCrimsonLight) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingTextField("Earn Rate (pts/100)", cfg.loyaltyEarnRate.toString(), { v -> onUpdate { it.copy(loyaltyEarnRate = v.toDoubleOrNull() ?: 0.0) } }, keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
            SettingTextField("Point Value (${cfg.currency})", cfg.loyaltyPointValue.toString(), { v -> onUpdate { it.copy(loyaltyPointValue = v.toDoubleOrNull() ?: 1.0) } }, keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingTextField("Min Points to Redeem", cfg.minPointsToRedeem.toString(), { v -> onUpdate { it.copy(minPointsToRedeem = v.toIntOrNull() ?: 0) } }, keyboardType = KeyboardType.Number, modifier = Modifier.weight(1f))
            SettingTextField("Max Redeem % of Bill", cfg.maxRedeemPercentOfBill.toString(), { v -> onUpdate { it.copy(maxRedeemPercentOfBill = v.toDoubleOrNull() ?: 50.0) } }, keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
        }
        SettingSlider("Birthday Bonus Points", cfg.birthdayBonusPoints, 0f..500f, unit = " pts") { v -> onUpdate { it.copy(birthdayBonusPoints = v) } }
        SettingSwitch("Allow First Order Bonus", cfg.firstOrderBonusEnabled, { v -> onUpdate { it.copy(firstOrderBonusEnabled = v) } })
        SettingSwitch("Auto-Apply Best Promo", cfg.autoApplyPromo, { v -> onUpdate { it.copy(autoApplyPromo = v) } })
        SettingSwitch("Allow First-Order Promos", cfg.allowFirstOrderPromos, { v -> onUpdate { it.copy(allowFirstOrderPromos = v) } })
    }
}

// 14. Coupons & Offers
@Composable
fun CouponsOffersTab(
    coupons: List<Coupon>,
    currency: String,
    onSaveCoupon: (Coupon) -> Unit,
    onDeleteCoupon: (String) -> Unit
) {
    var editing by remember { mutableStateOf<Coupon?>(null) }

    SettingSectionCard("Coupons & Offers (${coupons.size})", Icons.Rounded.LocalOffer, accent = YoEmerald) {
        Button(
            onClick = { editing = Coupon(code = "SAVE10", title = "10% Off", type = "PERCENT", value = 10.0) },
            colors = ButtonDefaults.buttonColors(containerColor = YoCrimson),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Create Coupon")
        }

        coupons.forEach { c ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                border = BorderStroke(1.dp, if (c.active) YoEmerald.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth().clickable { editing = c }
            ) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${c.code} — ${c.title}", fontWeight = FontWeight.Bold)
                        Text(
                            "${if (c.type == "PERCENT") "${c.value}%" else "$currency${c.value}"} • Min $currency${c.minOrder} • ${if (c.active) "Active" else "Paused"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { onDeleteCoupon(c.id) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = YoError, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }

    editing?.let { c ->
        var code by remember { mutableStateOf(c.code) }
        var title by remember { mutableStateOf(c.title) }
        var type by remember { mutableStateOf(c.type) }
        var value by remember { mutableStateOf(c.value.toString()) }
        var minOrder by remember { mutableStateOf(c.minOrder.toString()) }
        var active by remember { mutableStateOf(c.active) }
        var limit by remember { mutableStateOf(c.usageLimit.toString()) }
        AlertDialog(
            onDismissRequest = { editing = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(if (c.id.isBlank()) "New Coupon" else "Edit Coupon") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingTextField("Coupon Code *", code, { code = it.uppercase() })
                    SettingTextField("Title", title, { title = it })
                    SettingDropdown("Discount Type", type, listOf("PERCENT", "FLAT"), { type = it })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SettingTextField("Value", value, { value = it }, keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                        SettingTextField("Min Order", minOrder, { minOrder = it }, keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                    }
                    SettingTextField("Usage Limit (0=Unlimited)", limit, { limit = it }, keyboardType = KeyboardType.Number)
                    SettingSwitch("Active", active, { active = it })
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (code.isNotBlank()) {
                        onSaveCoupon(c.copy(code = code, title = title, type = type, value = value.toDoubleOrNull() ?: 0.0, minOrder = minOrder.toDoubleOrNull() ?: 0.0, usageLimit = limit.toIntOrNull() ?: 0, active = active))
                        editing = null
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } }
        )
    }
}

// 15. Waitlist / Token Config
@Composable
fun WaitlistConfigTab(
    cfg: OutletConfig,
    onUpdate: ((OutletConfig) -> OutletConfig) -> Unit
) {
    SettingSectionCard("Waitlist & Token Config", Icons.Rounded.ConfirmationNumber, accent = YoWarning) {
        SettingSwitch("Enable Digital Waitlist", cfg.waitlistEnabled, { v -> onUpdate { it.copy(waitlistEnabled = v) } })
        SettingSwitch("Require Guest Phone Number", cfg.waitlistRequirePhone, { v -> onUpdate { it.copy(waitlistRequirePhone = v) } })
        SettingTextField("Token Prefix", cfg.tokenPrefix, { v -> onUpdate { it.copy(tokenPrefix = v.uppercase().take(4)) } }, placeholder = "T / TW / W")
        SettingSlider("Max Party Size", cfg.waitlistMaxPartySize, 2f..30f, unit = " pax") { v -> onUpdate { it.copy(waitlistMaxPartySize = v) } }
        SettingSlider("Auto-Expire Entries After", cfg.waitlistAutoExpireMins, 15f..240f, unit = " min") { v -> onUpdate { it.copy(waitlistAutoExpireMins = v) } }
        SettingTextField(
            "WhatsApp Notify Template",
            cfg.waitlistNotifyTemplate,
            { v -> onUpdate { it.copy(waitlistNotifyTemplate = v) } },
            singleLine = false
        )
    }
}

// 16. Voice & Notifications
@Composable
fun VoiceNotificationsTab(
    cfg: OutletConfig,
    onUpdate: ((OutletConfig) -> OutletConfig) -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var testStatus by remember { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingSectionCard("KDS Custom Ringtone & Background Alert", Icons.Rounded.NotificationsActive, accent = YoCrimson) {
            SettingSwitch(
                "Ring ONLY on Kitchen (KDS) Login",
                cfg.kdsRingOnlyKitchenRole,
                { v -> onUpdate { it.copy(kdsRingOnlyKitchenRole = v) } }
            )
            SettingSwitch(
                "Run KDS Alert in Background",
                cfg.kdsBackgroundAlertEnabled,
                { v -> onUpdate { it.copy(kdsBackgroundAlertEnabled = v) } }
            )
            SettingSwitch(
                "Show Popup Card on New Order",
                cfg.kdsPopupAlertEnabled,
                { v -> onUpdate { it.copy(kdsPopupAlertEnabled = v) } }
            )
            SettingSwitch(
                "Loop Ringtone Until Accepted",
                cfg.kdsRingtoneLoop,
                { v -> onUpdate { it.copy(kdsRingtoneLoop = v) } }
            )
            SettingTextField(
                label = "Custom Ringtone URL (MP3 / WAV / OGG)",
                value = cfg.kdsRingtoneUrl,
                onValueChange = { v -> onUpdate { it.copy(kdsRingtoneUrl = v.trim()) } },
                placeholder = "https://example.com/kitchen-bell.mp3"
            )
            Text(
                text = "Paste any direct audio link (.mp3, .wav, .ogg). If empty or unreachable, KDS uses the built-in alarm ringtone automatically.",
                style = MaterialTheme.typography.labelSmall,
                color = YoDarkMuted
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        testStatus = "Playing preview…"
                        com.yopos.app.service.KdsRingtonePlayer.playPreview(
                            context = context,
                            url = cfg.kdsRingtoneUrl,
                            volumePercent = cfg.kdsVolumePercent,
                            loop = false,
                            scope = scope,
                            onStatus = { msg -> testStatus = msg }
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = YoCrimson),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Test Ringtone")
                }
                OutlinedButton(
                    onClick = {
                        com.yopos.app.service.KdsRingtonePlayer.stop()
                        testStatus = "Stopped"
                    }
                ) {
                    Icon(Icons.Rounded.Stop, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Stop")
                }
                if (cfg.kdsRingtoneUrl.isNotBlank()) {
                    TextButton(onClick = { onUpdate { it.copy(kdsRingtoneUrl = "") } }) {
                        Text("Clear")
                    }
                }
            }
            testStatus?.let { msg ->
                Text(msg, style = MaterialTheme.typography.labelSmall, color = YoEmerald)
            }
        }

        SettingSectionCard("Voice & Alert Preferences", Icons.Rounded.VolumeUp, accent = YoBlue) {
            SettingSwitch("Enable KDS / Token Voice", cfg.voiceEnabled, { v -> onUpdate { it.copy(voiceEnabled = v) } })
            SettingDropdown("Voice Language", cfg.voiceLanguage, listOf("en-US", "en-IN", "hi-IN", "ne-NP"), { v -> onUpdate { it.copy(voiceLanguage = v) } })
            SettingSlider("KDS Sound Volume", cfg.kdsVolumePercent, 0f..100f, unit = "%") { v -> onUpdate { it.copy(kdsVolumePercent = v) } }
            SettingSwitch("New KOT Notification", cfg.notifyNewKot, { v -> onUpdate { it.copy(notifyNewKot = v) } })
            SettingSwitch("Self-Order Notification", cfg.notifySelfOrder, { v -> onUpdate { it.copy(notifySelfOrder = v) } })
            SettingSwitch("Low Stock Toast Alerts", cfg.notifyLowStockToast, { v -> onUpdate { it.copy(notifyLowStockToast = v) } })
            SettingTextField("WhatsApp Country Code", cfg.waCountryCode, { v -> onUpdate { it.copy(waCountryCode = v.filter { c -> c.isDigit() }.take(4)) } }, placeholder = "91 / 977", keyboardType = KeyboardType.Number)
            SettingSlider("Shift Reminder Interval", cfg.shiftReminderHours, 4f..16f, unit = " hr") { v -> onUpdate { it.copy(shiftReminderHours = v) } }
        }
    }
}

// 17. Offline & Sync
@Composable
fun OfflineSyncTab(
    cfg: OutletConfig,
    onUpdate: ((OutletConfig) -> OutletConfig) -> Unit
) {
    SettingSectionCard("Offline Outbox & Sync", Icons.Rounded.CloudSync, accent = YoEmerald) {
        SettingSwitch("Enable Offline Mode (Room Outbox)", cfg.offlineModeEnabled, { v -> onUpdate { it.copy(offlineModeEnabled = v) } })
        SettingSlider("Max Outbox Queue Size", cfg.maxOutboxSize, 100f..2000f) { v -> onUpdate { it.copy(maxOutboxSize = v) } }
        SettingSlider("Auto Sync Interval", cfg.autoSyncIntervalSec, 10f..180f, unit = "s") { v -> onUpdate { it.copy(autoSyncIntervalSec = v) } }
        SettingDropdown("Conflict Strategy", cfg.syncConflictStrategy, listOf("LAST_WRITE_WINS", "SERVER_WINS", "MANUAL_REVIEW"), { v -> onUpdate { it.copy(syncConflictStrategy = v) } })
    }
}

// 18. Advanced Flags
private val FLAG_LABELS = mapOf(
    "selfOrdering" to "Self Ordering (QR)",
    "digitalMenuBoard" to "Digital Menu Board",
    "loyalty" to "Loyalty & Rewards",
    "splitBill" to "Split Bill",
    "waitlist" to "Digital Waitlist",
    "tableReservations" to "Table Reservations",
    "smartUpsell" to "Smart Upsell Suggestions",
    "voiceAnnouncements" to "Voice Announcements",
    "feedback" to "Guest Feedback & Ratings",
    "staffAttendance" to "Staff Attendance & Roster"
)

@Composable
fun AdvancedFlagsTab(
    cfg: OutletConfig,
    onUpdate: ((OutletConfig) -> OutletConfig) -> Unit
) {
    SettingSectionCard("Feature Flags", Icons.Rounded.Tune, accent = YoCrimsonLight) {
        FLAG_LABELS.forEach { (key, title) ->
            val checked = cfg.featureFlags[key] ?: true
            SettingSwitch(
                title = title,
                subtitle = key,
                checked = checked,
                onCheckedChange = { v ->
                    onUpdate { st -> st.copy(featureFlags = st.featureFlags + (key to v)) }
                }
            )
        }
    }
}

// 19. Audit Log
@Composable
fun AuditLogTab(logs: List<AuditLogEntry>) {
    SettingSectionCard("Recent Audit Log (${logs.size})", Icons.Rounded.History, accent = YoDarkMuted) {
        if (logs.isEmpty()) {
            Text("No recent configuration changes logged.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            logs.take(30).forEach { log ->
                val dateStr = remember(log.timestampMs) {
                    if (log.timestampMs > 0L) SimpleDateFormat("dd MMM, hh:mm a", Locale.US).format(Date(log.timestampMs)) else "—"
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(log.action.ifBlank { "UPDATE" }, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge, color = YoCrimsonLight)
                            Text(dateStr, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (log.details.isNotBlank()) {
                            Text(log.details, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Text("${log.user.ifBlank { "System" }} • ${log.role}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
