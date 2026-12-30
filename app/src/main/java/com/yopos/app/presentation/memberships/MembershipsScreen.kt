package com.yopos.app.presentation.memberships

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yopos.app.data.model.MemberSubscription
import com.yopos.app.data.model.MembershipPlan
import com.yopos.app.data.model.MembershipPlanType
import com.yopos.app.domain.model.OutletConfig
import com.yopos.app.domain.usecase.BusinessRules
import com.yopos.app.presentation.common.components.YoposEmptyState
import com.yopos.app.presentation.common.theme.*
import com.yopos.app.presentation.settings.SettingDropdown
import com.yopos.app.presentation.settings.SettingTextField
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MembershipsScreen(
    orgId: String,
    outletId: String,
    config: OutletConfig,
    viewModel: MembershipsViewModel = hiltViewModel()
) {
    LaunchedEffect(orgId, outletId) { viewModel.bind(orgId, outletId) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val curr = config.currency

    var tab by remember { mutableIntStateOf(0) }
    var showPlanDialog by remember { mutableStateOf(false) }
    var enrollPlan by remember { mutableStateOf<MembershipPlan?>(null) }

    LaunchedEffect(state.message) {
        val m = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(m, duration = SnackbarDuration.Short)
        viewModel.clearMessage()
    }

    Scaffold(
        containerColor = YoDarkBackground,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (tab == 0) {
                ExtendedFloatingActionButton(
                    onClick = { showPlanDialog = true },
                    containerColor = YoCrimson,
                    contentColor = Color.White,
                    icon = { Icon(Icons.Rounded.Add, null) },
                    text = { Text("New Plan") }
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Subscriptions & Memberships", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = YoDarkText)

            // KPI Summary Strip
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiniKpi("Active", state.activeMemberCount.toString(), YoEmerald, Modifier.weight(1f))
                MiniKpi("Expiring", state.expiringSoonCount.toString(), YoWarning, Modifier.weight(1f))
                MiniKpi("Utilization", "${state.utilizationPercent}%", YoBlue, Modifier.weight(1f))
                MiniKpi("Revenue", BusinessRules.formatCurrency(state.totalRevenuePaise, curr), YoCrimsonLight, Modifier.weight(1.3f))
            }

            TabRow(selectedTabIndex = tab, containerColor = YoDarkSurface, contentColor = YoDarkText) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Plans (${state.plans.size})") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Members (${state.subscriptions.size})") })
                Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Usage") })
            }

            when (tab) {
                0 -> {
                    if (state.plans.isEmpty()) {
                        YoposEmptyState(
                            icon = Icons.Rounded.CardMembership,
                            title = "No membership plans yet",
                            subtitle = "Create Fixed Meal, Unlimited, Discount, or Free Item plans to boost repeat revenue.",
                            actionLabel = "Create First Plan",
                            onAction = { showPlanDialog = true }
                        )
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 88.dp)) {
                            items(state.plans, key = { it.id }) { plan ->
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = YoDarkSurface,
                                    border = BorderStroke(1.dp, YoDarkLine),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(plan.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = YoDarkText)
                                                Text("${plan.type.label} • ${plan.validityDays} days • ${plan.memberCount} members", style = MaterialTheme.typography.labelSmall, color = YoDarkMuted)
                                            }
                                            Text(BusinessRules.formatCurrency(plan.pricePaise, curr), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = YoEmerald)
                                        }
                                        val perk = when (plan.type) {
                                            MembershipPlanType.FIXED_MEALS -> "${plan.totalMeals} Meal Credits"
                                            MembershipPlanType.UNLIMITED -> "Unlimited Visits during validity"
                                            MembershipPlanType.DISCOUNT -> "${plan.discountPercent}% OFF every bill"
                                            MembershipPlanType.FREE_ITEM -> "Free ${plan.freeItemName}"
                                        }
                                        Text(perk, style = MaterialTheme.typography.bodySmall, color = YoCrimsonLight, fontWeight = FontWeight.SemiBold)
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Button(
                                                onClick = { enrollPlan = plan },
                                                colors = ButtonDefaults.buttonColors(containerColor = YoEmerald, contentColor = Color(0xFF042F1E)),
                                                modifier = Modifier.weight(1f)
                                            ) { Text("Enroll Member", fontWeight = FontWeight.ExtraBold) }
                                            IconButton(onClick = { viewModel.deletePlan(plan.id) }) {
                                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = YoError)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = viewModel::setSearch,
                        placeholder = { Text("Lookup by phone, name, or MEM code...") },
                        leadingIcon = { Icon(Icons.Rounded.Search, null, modifier = Modifier.size(18.dp)) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    val filtered = state.subscriptions.filter {
                        val q = state.searchQuery.trim().lowercase()
                        q.isEmpty() || it.customerName.lowercase().contains(q) || it.customerPhone.contains(q) || it.membershipCode.lowercase().contains(q)
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                        items(filtered, key = { it.id }) { sub ->
                            MemberCard(
                                sub = sub,
                                onRedeem = { viewModel.redeemCredit(sub) },
                                onPauseToggle = { viewModel.updateStatus(sub, if (sub.status == "PAUSED") "ACTIVE" else "PAUSED") },
                                onRenew = { viewModel.renew(sub) },
                                onCancel = { viewModel.updateStatus(sub, "CANCELLED") }
                            )
                        }
                    }
                }

                2 -> {
                    val fmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.US) }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                        items(state.usageLogs, key = { it.id }) { log ->
                            Surface(shape = RoundedCornerShape(12.dp), color = YoDarkSurface, border = BorderStroke(1.dp, YoDarkLine)) {
                                Row(modifier = Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${log.customerName.ifBlank { "Member" }} • ${log.action}", fontWeight = FontWeight.Bold, color = YoDarkText, style = MaterialTheme.typography.bodySmall)
                                        Text("${log.planName} ${if (log.note.isNotBlank()) "— ${log.note}" else ""}", style = MaterialTheme.typography.labelSmall, color = YoDarkMuted)
                                    }
                                    Text(fmt.format(Date(log.timestampMs)), style = MaterialTheme.typography.labelSmall, color = YoDarkMuted)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPlanDialog) {
        var name by remember { mutableStateOf("") }
        var type by remember { mutableStateOf(MembershipPlanType.FIXED_MEALS) }
        var price by remember { mutableStateOf("2999") }
        var days by remember { mutableStateOf("30") }
        var meals by remember { mutableStateOf("20") }
        var disc by remember { mutableStateOf("15") }
        var freeItem by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showPlanDialog = false },
            containerColor = YoDarkSurface,
            title = { Text("Create Membership Plan", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingTextField("Plan Name *", name, { name = it })
                    SettingDropdown("Plan Type", type.label, MembershipPlanType.entries.map { it.label }, { lbl ->
                        type = MembershipPlanType.entries.firstOrNull { it.label == lbl } ?: MembershipPlanType.FIXED_MEALS
                    })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SettingTextField("Price ($curr)", price, { price = it }, keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                        SettingTextField("Days", days, { days = it }, keyboardType = KeyboardType.Number, modifier = Modifier.weight(0.7f))
                    }
                    when (type) {
                        MembershipPlanType.FIXED_MEALS -> SettingTextField("Total Meal Credits", meals, { meals = it }, keyboardType = KeyboardType.Number)
                        MembershipPlanType.DISCOUNT -> SettingTextField("Discount %", disc, { disc = it }, keyboardType = KeyboardType.Decimal)
                        MembershipPlanType.FREE_ITEM -> SettingTextField("Free Item Name", freeItem, { freeItem = it })
                        MembershipPlanType.UNLIMITED -> Text("Members enjoy unlimited eligible visits during validity.", style = MaterialTheme.typography.bodySmall, color = YoDarkMuted)
                    }
                }
            },
            confirmButton = {
                Button(colors = ButtonDefaults.buttonColors(containerColor = YoCrimson), onClick = {
                    if (name.isNotBlank()) {
                        viewModel.savePlan(
                            MembershipPlan(
                                name = name,
                                type = type,
                                pricePaise = BusinessRules.toPaise(price.toDoubleOrNull() ?: 0.0),
                                validityDays = days.toIntOrNull() ?: 30,
                                totalMeals = meals.toIntOrNull() ?: 20,
                                discountPercent = disc.toDoubleOrNull() ?: 15.0,
                                freeItemName = freeItem
                            )
                        )
                        showPlanDialog = false
                    }
                }) { Text("Save Plan") }
            },
            dismissButton = { TextButton(onClick = { showPlanDialog = false }) { Text("Cancel") } }
        )
    }

    enrollPlan?.let { plan ->
        var custName by remember { mutableStateOf("") }
        var custPhone by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { enrollPlan = null },
            containerColor = YoDarkSurface,
            title = { Text("Enroll in ${plan.name}", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingTextField("Customer Name *", custName, { custName = it })
                    SettingTextField("Phone Number *", custPhone, { custPhone = it }, keyboardType = KeyboardType.Phone)
                }
            },
            confirmButton = {
                Button(colors = ButtonDefaults.buttonColors(containerColor = YoEmerald, contentColor = Color(0xFF042F1E)), onClick = {
                    if (custName.isNotBlank() && custPhone.isNotBlank()) {
                        viewModel.enrollMember(plan, custName, custPhone)
                        enrollPlan = null
                    }
                }) { Text("Activate") }
            },
            dismissButton = { TextButton(onClick = { enrollPlan = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun MiniKpi(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Surface(shape = RoundedCornerShape(12.dp), color = YoDarkSurface, border = BorderStroke(1.dp, YoDarkLine), modifier = modifier) {
        Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, color = color, maxLines = 1)
            Text(label, style = MaterialTheme.typography.labelSmall, color = YoDarkMuted, maxLines = 1)
        }
    }
}

@Composable
private fun MemberCard(
    sub: MemberSubscription,
    onRedeem: () -> Unit,
    onPauseToggle: () -> Unit,
    onRenew: () -> Unit,
    onCancel: () -> Unit
) {
    val expStr = remember(sub.expiresAtMs) {
        if (sub.expiresAtMs > 0) SimpleDateFormat("dd MMM yy", Locale.US).format(Date(sub.expiresAtMs)) else "—"
    }
    val statusColor = when (sub.status) {
        "ACTIVE" -> if (sub.isExpiringSoon) YoWarning else YoEmerald
        "PAUSED" -> YoBlue
        else -> YoError
    }
    Surface(shape = RoundedCornerShape(14.dp), color = YoDarkSurface, border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f)), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("${sub.customerName} • ${sub.membershipCode}", fontWeight = FontWeight.Bold, color = YoDarkText)
                    Text("${sub.customerPhone} • ${sub.planName} • Exp $expStr", style = MaterialTheme.typography.labelSmall, color = YoDarkMuted)
                }
                Surface(shape = RoundedCornerShape(999.dp), color = statusColor.copy(alpha = 0.16f)) {
                    Text(
                        if (sub.isExpiringSoon) "EXPIRING" else sub.status,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            if (sub.planType == MembershipPlanType.FIXED_MEALS) {
                Text("Remaining Meals: ${sub.remainingMeals} / ${sub.totalMeals}", style = MaterialTheme.typography.labelLarge, color = YoEmerald, fontWeight = FontWeight.Bold)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(enabled = sub.status == "ACTIVE", onClick = onRedeem, colors = ButtonDefaults.buttonColors(containerColor = YoEmerald, contentColor = Color(0xFF042F1E)), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                    Text("Redeem", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(onClick = onPauseToggle, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                    Text(if (sub.status == "PAUSED") "Resume" else "Pause")
                }
                OutlinedButton(onClick = onRenew, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                    Text("Renew")
                }
                IconButton(onClick = onCancel, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.Cancel, contentDescription = "Cancel", tint = YoError, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
