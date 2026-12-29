package com.yopos.app.presentation.pos

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yopos.app.domain.model.*
import com.yopos.app.domain.usecase.BusinessRules
import com.yopos.app.presentation.common.theme.YoCrimson
import com.yopos.app.presentation.common.theme.YoEmerald
import com.yopos.app.presentation.common.theme.YoPurple
import com.yopos.app.presentation.common.theme.YoPurpleDeep
import com.yopos.app.presentation.common.theme.YoWarning

@Composable
fun CartPanelContent(
    state: PosUiState,
    config: OutletConfig,
    onIncrementQty: (Int) -> Unit,
    onDecrementQty: (Int) -> Unit,
    onUpdateNote: (Int, String) -> Unit,
    onAddUpsell: (MenuItem) -> Unit,
    onOpenGuestModal: () -> Unit,
    onOpenDiscountModal: () -> Unit,
    onOpenChargesModal: () -> Unit,
    onOpenSplitModal: () -> Unit,
    onSendKot: () -> Unit,
    onGenerateBill: () -> Unit,
    onVoidOrder: () -> Unit,
    modifier: Modifier = Modifier
) {
    val order = state.activeOrder
    val totals = state.totals
    val curr = config.currency
    val hasNewItems = order.items.any { it.isNew }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header: Table + Status + Void
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = order.table ?: "No Table Selected",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = "${order.channel.label} • ${order.status.key.replace("_", " ")}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (order.items.isNotEmpty()) {
                TextButton(onClick = onVoidOrder) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = YoCrimson, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Void", color = YoCrimson)
                }
            }
        }

        // Guest / Loyalty Bar
        Surface(
            onClick = onOpenGuestModal,
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Person, contentDescription = null, tint = YoPurple, modifier = Modifier.size(18.dp))
                    Text(
                        text = order.customerName?.let { "$it ${order.customerPhone.orEmpty()}" }
                            ?: "Walk-in Guest • Tap to attach Loyalty",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // Upsell Strip
        if (state.upsellItems.isNotEmpty() && order.items.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.upsellItems, key = { it.id }) { up ->
                    AssistChip(
                        onClick = { onAddUpsell(up) },
                        label = {
                            Text(
                                "+ ${up.name} (${BusinessRules.formatCurrency(up.pricePaise, curr)})",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    )
                }
            }
        }

        // Cart Items
        if (order.items.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .padding(vertical = 28.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Cart is empty. Tap menu items to add.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 280.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(order.items, key = { idx, it -> "${it.lineKey}_$idx" }) { idx, item ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(
                            1.dp,
                            if (item.isNew) YoPurple.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outline
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = item.name,
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = (if (item.isNew) YoPurple else YoEmerald).copy(alpha = 0.16f)
                                        ) {
                                            Text(
                                                text = if (item.isNew) "NEW" else item.kotStatus,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (item.isNew) YoPurple else YoEmerald,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = "${BusinessRules.formatCurrency(item.pricePaise, curr)} × ${item.qty} = ${
                                            BusinessRules.formatCurrency(item.pricePaise * item.qty, curr)
                                        }",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    FilledTonalIconButton(
                                        onClick = { onDecrementQty(idx) },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(Icons.Rounded.Remove, contentDescription = "Decrease", modifier = Modifier.size(16.dp))
                                    }
                                    Text(
                                        text = "${item.qty}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    FilledTonalIconButton(
                                        onClick = { onIncrementQty(idx) },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = "Increase", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = item.notes,
                                onValueChange = { onUpdateNote(idx, it) },
                                placeholder = { Text("Kitchen note...", style = MaterialTheme.typography.bodyMedium) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                textStyle = MaterialTheme.typography.bodyMedium,
                                shape = RoundedCornerShape(10.dp)
                            )
                        }
                    }
                }
            }
        }

        // Quick Action Chips (Offers, Charges/Tip, Split)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onOpenDiscountModal,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Rounded.LocalOffer, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Offers", style = MaterialTheme.typography.labelSmall)
            }
            OutlinedButton(
                onClick = onOpenChargesModal,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Fees/Tip", style = MaterialTheme.typography.labelSmall)
            }
            OutlinedButton(
                onClick = onOpenSplitModal,
                enabled = order.items.isNotEmpty() && !hasNewItems,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Rounded.CallSplit, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Split", style = MaterialTheme.typography.labelSmall)
            }
        }

        // Totals Summary
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SummaryLine("Sub Total", BusinessRules.formatCurrency(totals.subtotalPaise, curr))
                if (totals.discountPaise > 0) {
                    SummaryLine("Discount", "-${BusinessRules.formatCurrency(totals.discountPaise, curr)}", YoEmerald)
                }
                if (totals.loyaltyDiscPaise > 0) {
                    SummaryLine("Loyalty Redeem", "-${BusinessRules.formatCurrency(totals.loyaltyDiscPaise, curr)}", YoEmerald)
                }
                if (totals.packagingPaise + totals.deliveryPaise > 0) {
                    SummaryLine("Pkg / Delivery", BusinessRules.formatCurrency(totals.packagingPaise + totals.deliveryPaise, curr))
                }
                if (totals.serviceChargePaise > 0) {
                    SummaryLine("Service Charge", BusinessRules.formatCurrency(totals.serviceChargePaise, curr))
                }
                SummaryLine(
                    "${config.taxLabel}${if (totals.taxInclusive) " (Incl.)" else ""}",
                    BusinessRules.formatCurrency(totals.totalTaxPaise, curr)
                )
                if (totals.tipPaise > 0) {
                    SummaryLine("Tip", BusinessRules.formatCurrency(totals.tipPaise, curr))
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Total", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                    Text(
                        text = BusinessRules.formatCurrency(totals.grandTotalPaise, curr),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = YoWarning
                    )
                }
            }
        }

        // Send KOT & Generate Bill CTA Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onSendKot,
                enabled = hasNewItems && !state.isSendingKot,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
            ) {
                if (state.isSendingKot) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Rounded.SoupKitchen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Send KOT", fontWeight = FontWeight.Bold)
                }
            }

            Box(
                modifier = Modifier
                    .weight(1.2f)
                    .height(50.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Brush.horizontalGradient(listOf(YoPurpleDeep, YoPurple)))
            ) {
                Button(
                    onClick = onGenerateBill,
                    enabled = order.items.isNotEmpty() && !state.isGeneratingBill,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (state.isGeneratingBill) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                    } else {
                        Icon(Icons.Rounded.ReceiptLong, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Generate Bill", fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryLine(label: String, value: String, valueColor: Color = MaterialTheme.colorScheme.onSurface) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = valueColor)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TableAndOpenOrderSheet(
    tables: List<TableInfo>,
    openOrders: List<Order>,
    activeTable: String?,
    currencySymbol: String,
    onSelectTable: (TableInfo) -> Unit,
    onResumeOrder: (Order) -> Unit,
    onStartChannel: (OrderChannel) -> Unit,
    onDismiss: () -> Unit
) {
    var tab by remember { mutableIntStateOf(0) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Assign Table or Open Order", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("Tables (${tables.size})") })
                FilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text("Open Orders (${openOrders.size})") })
                Spacer(Modifier.weight(1f))
                AssistChip(onClick = { onStartChannel(OrderChannel.TAKEAWAY); onDismiss() }, label = { Text("Takeaway") })
            }

            if (tab == 0) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 96.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.heightIn(max = 360.dp)
                ) {
                    items(tables, key = { it.id }) { tbl ->
                        val color = when (tbl.status) {
                            TableStatus.FREE -> YoEmerald
                            TableStatus.OCCUPIED -> YoCrimson
                            TableStatus.BILL_PRINTED -> YoWarning
                            TableStatus.RESERVED -> YoPurple
                        }
                        val selected = tbl.name == activeTable
                        Surface(
                            onClick = { onSelectTable(tbl); onDismiss() },
                            shape = RoundedCornerShape(14.dp),
                            color = color.copy(alpha = 0.14f),
                            border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) YoPurple else color.copy(alpha = 0.5f))
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(tbl.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                                Text(tbl.status.key.replace("_", " "), style = MaterialTheme.typography.labelSmall, color = color)
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.heightIn(max = 360.dp)
                ) {
                    items(openOrders, key = { it.id }) { ord ->
                        Surface(
                            onClick = { onResumeOrder(ord); onDismiss() },
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(ord.table ?: ord.id, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text("${ord.channel.label} • ${ord.items.sumOf { it.qty }} items", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(
                                    BusinessRules.formatCurrency(ord.items.sumOf { it.pricePaise * it.qty }, currencySymbol),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = YoWarning
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GuestAttachDialog(
    customers: List<Customer>,
    onAttach: (name: String, phone: String) -> Unit,
    onSelectCustomer: (Customer) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Attach Guest / Loyalty") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Phone Number") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Guest Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                val matches = remember(phone, customers) {
                    if (phone.length < 3) emptyList()
                    else customers.filter { it.phone.contains(phone) || it.name.contains(phone, ignoreCase = true) }.take(3)
                }
                matches.forEach { c ->
                    Surface(
                        onClick = { onSelectCustomer(c); onDismiss() },
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${c.name} (${c.phone})", style = MaterialTheme.typography.bodyMedium)
                            Text("${c.loyaltyPoints} pts", style = MaterialTheme.typography.labelLarge, color = YoEmerald)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (name.isNotBlank() || phone.isNotBlank()) {
                    onAttach(name, phone)
                    onDismiss()
                }
            }) { Text("Save & Attach") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun DiscountAndLoyaltyDialog(
    state: PosUiState,
    config: OutletConfig,
    onApplyCoupon: (Coupon) -> Unit,
    onApplyManual: (type: String, value: Double) -> Unit,
    onToggleLoyalty: () -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    var manualType by remember { mutableStateOf("PERCENT") }
    var manualVal by remember { mutableStateOf("") }
    val cust = state.customers.firstOrNull { it.id == state.activeOrder.customerId }
    val offers = remember(state.activeOrder, state.coupons, cust) {
        BusinessRules.getAvailableOffers(state.activeOrder, state.coupons, cust, config)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Offers, Discount & Loyalty") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (cust != null && cust.loyaltyPoints >= config.minPointsToRedeem) {
                    Surface(
                        onClick = { onToggleLoyalty(); onDismiss() },
                        shape = RoundedCornerShape(12.dp),
                        color = YoEmerald.copy(alpha = 0.14f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Loyalty (${cust.loyaltyPoints} pts)", fontWeight = FontWeight.Bold)
                            Text(
                                if (state.activeOrder.redeemPoints > 0) "Remove" else "Redeem",
                                color = YoEmerald,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }

                offers.filter { it.eval.eligible }.take(4).forEach { o ->
                    Surface(
                        onClick = { onApplyCoupon(o.coupon); onDismiss() },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(o.coupon.code, fontWeight = FontWeight.ExtraBold, color = YoWarning)
                                Text(o.coupon.title.ifBlank { o.eval.reason }, style = MaterialTheme.typography.bodyMedium)
                            }
                            Text(
                                "-${BusinessRules.formatCurrency(o.eval.discountPaise, config.currency)}",
                                fontWeight = FontWeight.Bold,
                                color = YoEmerald
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = manualType == "PERCENT", onClick = { manualType = "PERCENT" }, label = { Text("%") })
                    FilterChip(selected = manualType == "FLAT", onClick = { manualType = "FLAT" }, label = { Text(config.currency) })
                }
                OutlinedTextField(
                    value = manualVal,
                    onValueChange = { manualVal = it },
                    label = { Text("Manual Discount Value") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val v = manualVal.toDoubleOrNull() ?: 0.0
                if (v > 0) onApplyManual(manualType, v)
                onDismiss()
            }) { Text("Apply") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onClear(); onDismiss() }) { Text("Clear", color = YoCrimson) }
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        }
    )
}

@Composable
fun ChargesAndTipDialog(
    order: Order,
    currencySymbol: String,
    onSave: (pkgPaise: Long, delPaise: Long, tipPaise: Long) -> Unit,
    onDismiss: () -> Unit
) {
    var pkg by remember { mutableStateOf(BusinessRules.toRupeesString(order.packagingPaise)) }
    var del by remember { mutableStateOf(BusinessRules.toRupeesString(order.deliveryPaise)) }
    var tip by remember { mutableStateOf(BusinessRules.toRupeesString(order.tipPaise)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Charges & Tip ($currencySymbol)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = pkg, onValueChange = { pkg = it }, label = { Text("Packaging Fee") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                OutlinedTextField(value = del, onValueChange = { del = it }, label = { Text("Delivery Fee") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                OutlinedTextField(value = tip, onValueChange = { tip = it }, label = { Text("Tip") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(
                    BusinessRules.toPaise(pkg.toDoubleOrNull() ?: 0.0),
                    BusinessRules.toPaise(del.toDoubleOrNull() ?: 0.0),
                    BusinessRules.toPaise(tip.toDoubleOrNull() ?: 0.0)
                )
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun SplitBillPreviewDialog(
    totals: com.yopos.app.domain.usecase.OrderTotals,
    currencySymbol: String,
    onDismiss: () -> Unit
) {
    var splitCount by remember { mutableIntStateOf(2) }
    val splits = remember(totals, splitCount) { BusinessRules.computeEqualSplit(totals, splitCount) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Split Bill Preview") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Split Between:")
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalIconButton(onClick = { if (splitCount > 2) splitCount-- }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.Remove, contentDescription = null)
                        }
                        Text("$splitCount", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                        FilledTonalIconButton(onClick = { if (splitCount < 8) splitCount++ }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                        }
                    }
                }
                splits.forEachIndexed { idx, s ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Guest ${idx + 1}/$splitCount")
                        Text(BusinessRules.formatCurrency(s.grandTotalPaise, currencySymbol), fontWeight = FontWeight.Bold, color = YoWarning)
                    }
                }
            }
        },
        confirmButton = { Button(onClick = onDismiss) { Text("Done") } }
    )
}
