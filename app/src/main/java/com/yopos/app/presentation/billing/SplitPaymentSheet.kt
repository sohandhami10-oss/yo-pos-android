package com.yopos.app.presentation.billing

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.yopos.app.data.model.SplitMode
import com.yopos.app.data.model.SplitShare
import com.yopos.app.domain.model.Invoice
import com.yopos.app.domain.model.OutletConfig
import com.yopos.app.domain.usecase.BusinessRules
import com.yopos.app.domain.usecase.billing.SplitPaymentUseCase
import com.yopos.app.presentation.common.theme.*
import com.yopos.app.util.UpiQrGenerator

/**
 * Advanced Split + Partial Payment bottom sheet supporting:
 * Equal, By Item, Custom Amount, and By Seat splits, per-split tips,
 * Cash/UPI/Card methods, inline UPI QR per split, and individual receipts.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SplitPaymentSheet(
    invoice: Invoice,
    config: OutletConfig,
    onPaySplit: (method: String, amountPaise: Long, reference: String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val useCase = remember { SplitPaymentUseCase() }
    val curr = config.currency
    val remaining = invoice.remainingPaise.takeIf { it > 0L } ?: invoice.grandTotalPaise
    val paidRatio = if (invoice.grandTotalPaise > 0L) {
        (invoice.paidAmountPaise.toFloat() / invoice.grandTotalPaise.toFloat()).coerceIn(0f, 1f)
    } else 0f

    var mode by remember { mutableStateOf(SplitMode.EQUAL) }
    var equalParts by remember { mutableIntStateOf(2) }
    var seatCount by remember { mutableIntStateOf(3) }
    var selectedItemKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var customAmountInput by remember { mutableStateOf(BusinessRules.toRupeesString(remaining / 2)) }
    var customTipInput by remember { mutableStateOf("0") }
    var customMethod by remember { mutableStateOf("UPI") }
    var activeQrShare by remember { mutableStateOf<SplitShare?>(null) }

    var splits by remember(mode, equalParts, seatCount, remaining) {
        mutableStateOf(
            when (mode) {
                SplitMode.EQUAL -> useCase.buildEqualSplits(remaining, equalParts)
                SplitMode.BY_SEAT -> useCase.buildSeatSplits(remaining, seatCount)
                SplitMode.BY_ITEM -> emptyList()
                SplitMode.CUSTOM -> listOf(
                    SplitShare("CUST_1", "Custom Split", remaining / 2, method = "UPI")
                )
            }
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = YoDarkSurface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("Advanced Split & Partial Pay", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = YoDarkText)
                    Text("Bill ${invoice.invoiceNumber} • ${invoice.table ?: invoice.channel.label}", style = MaterialTheme.typography.labelSmall, color = YoDarkMuted)
                }
                Text(BusinessRules.formatCurrency(remaining, curr), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = YoWarning)
            }

            // Visual Paid vs Remaining Balance bar
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(YoDarkSurfaceElevated)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(paidRatio)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(999.dp))
                            .background(YoEmerald)
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Paid: ${BusinessRules.formatCurrency(invoice.paidAmountPaise, curr)}", style = MaterialTheme.typography.labelSmall, color = YoEmerald, fontWeight = FontWeight.Bold)
                    Text("Remaining: ${BusinessRules.formatCurrency(remaining, curr)}", style = MaterialTheme.typography.labelSmall, color = YoWarning, fontWeight = FontWeight.Bold)
                }
            }

            // Mode selector chips
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SplitMode.entries.forEach { m ->
                    val sel = mode == m
                    FilterChip(
                        selected = sel,
                        onClick = { mode = m },
                        label = { Text(m.label, maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = YoCrimson,
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Mode-specific controls
            when (mode) {
                SplitMode.EQUAL -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Split Parts:", color = YoDarkMuted, style = MaterialTheme.typography.labelLarge)
                        IconButton(onClick = { if (equalParts > 2) equalParts-- }) { Icon(Icons.Rounded.RemoveCircleOutline, null) }
                        Text("$equalParts", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                        IconButton(onClick = { if (equalParts < config.maxSplitParties.coerceAtLeast(8)) equalParts++ }) { Icon(Icons.Rounded.AddCircleOutline, null) }
                    }
                }
                SplitMode.BY_SEAT -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Seats:", color = YoDarkMuted, style = MaterialTheme.typography.labelLarge)
                        IconButton(onClick = { if (seatCount > 2) seatCount-- }) { Icon(Icons.Rounded.RemoveCircleOutline, null) }
                        Text("$seatCount", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                        IconButton(onClick = { if (seatCount < 10) seatCount++ }) { Icon(Icons.Rounded.AddCircleOutline, null) }
                    }
                }
                SplitMode.BY_ITEM -> {
                    Surface(shape = RoundedCornerShape(12.dp), color = YoDarkBackground, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Select items for this guest:", style = MaterialTheme.typography.labelSmall, color = YoDarkMuted)
                            invoice.items.forEach { item ->
                                val key = "${item.itemId}_${item.name}"
                                val checked = selectedItemKeys.contains(key)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            selectedItemKeys = if (checked) selectedItemKeys - key else selectedItemKeys + key
                                        },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(checked = checked, onCheckedChange = {
                                            selectedItemKeys = if (it) selectedItemKeys + key else selectedItemKeys - key
                                        })
                                        Text("${item.qty}× ${item.name}", style = MaterialTheme.typography.bodySmall)
                                    }
                                    Text(BusinessRules.formatCurrency(item.pricePaise * item.qty, curr), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                                }
                            }
                            Button(
                                enabled = selectedItemKeys.isNotEmpty(),
                                onClick = {
                                    val share = useCase.buildItemSplit(
                                        invoice.items, selectedItemKeys, invoice.subtotalPaise, remaining,
                                        label = "Items (${selectedItemKeys.size})"
                                    )
                                    splits = listOf(share) + splits
                                    selectedItemKeys = emptySet()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = YoCrimson),
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Add Item Share") }
                        }
                    }
                }
                SplitMode.CUSTOM -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = customAmountInput,
                            onValueChange = { customAmountInput = it },
                            label = { Text("Amount ($curr)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = customTipInput,
                            onValueChange = { customTipInput = it },
                            label = { Text("Tip ($curr)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(0.7f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("CASH", "UPI", "CARD").forEach { m ->
                            FilterChip(
                                selected = customMethod == m,
                                onClick = { customMethod = m },
                                label = { Text(m) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Button(
                        onClick = {
                            val base = BusinessRules.toPaise(customAmountInput.toDoubleOrNull() ?: 0.0)
                            val tip = BusinessRules.toPaise(customTipInput.toDoubleOrNull() ?: 0.0)
                            if (base > 0L) {
                                onPaySplit(customMethod, base + tip, "Custom Split (Tip ${BusinessRules.formatCurrency(tip, curr)})")
                                onDismiss()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = YoEmerald, contentColor = Color(0xFF042F1E)),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Pay Partial / Custom Now", fontWeight = FontWeight.ExtraBold) }
                }
            }

            // Splits list
            LazyColumn(modifier = Modifier.heightIn(max = 280.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(splits, key = { _, s -> s.id }) { idx, share ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = YoDarkBackground,
                        border = BorderStroke(1.dp, if (share.paid) YoEmerald.copy(alpha = 0.6f) else YoDarkLine),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column {
                                    Text(share.label, fontWeight = FontWeight.Bold, color = YoDarkText)
                                    Text(
                                        "${BusinessRules.formatCurrency(share.baseAmountPaise, curr)}" +
                                            if (share.tipPaise > 0) " + ${BusinessRules.formatCurrency(share.tipPaise, curr)} tip" else "",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = YoEmerald
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    IconButton(onClick = { activeQrShare = share }) {
                                        Icon(Icons.Rounded.QrCode2, contentDescription = "UPI QR for split", tint = YoCrimsonLight)
                                    }
                                    IconButton(onClick = {
                                        val receipt = "${config.resName}\nSplit Receipt - ${share.label}\nBill: ${invoice.invoiceNumber}\nAmount: ${BusinessRules.formatCurrency(share.totalPaise, curr)}\nMethod: ${share.method}"
                                        runCatching {
                                            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_TEXT, receipt)
                                            }, "Share Split Receipt"))
                                        }
                                    }) {
                                        Icon(Icons.Rounded.Share, contentDescription = "Share Receipt", tint = YoBlue)
                                    }
                                }
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                listOf("CASH", "UPI", "CARD").forEach { m ->
                                    FilterChip(
                                        selected = share.method == m,
                                        onClick = {
                                            splits = splits.toMutableList().also { it[idx] = share.copy(method = m) }
                                        },
                                        label = { Text(m, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                                Spacer(Modifier.weight(1f))
                                Button(
                                    enabled = !share.paid && share.totalPaise > 0L,
                                    onClick = {
                                        onPaySplit(share.method, share.totalPaise, "${share.label} (${mode.label})")
                                        splits = splits.toMutableList().also { it[idx] = share.copy(paid = true) }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = if (share.paid) YoEmerald.copy(alpha = 0.3f) else YoEmerald, contentColor = Color(0xFF042F1E)),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(if (share.paid) "PAID" else "Pay", fontWeight = FontWeight.ExtraBold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    activeQrShare?.let { share ->
        val upi = remember(share, invoice, config) {
            UpiQrGenerator.buildUpiPayload(invoice, config, share.totalPaise)
        }
        val qrBmp = remember(upi) { upi?.let { UpiQrGenerator.generateQrBitmap(it.uri, 380) } }
        AlertDialog(
            onDismissRequest = { activeQrShare = null },
            containerColor = YoDarkSurface,
            title = { Text("UPI QR • ${share.label}", fontWeight = FontWeight.Bold) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    if (qrBmp != null) {
                        Surface(color = Color.White, shape = RoundedCornerShape(14.dp)) {
                            Image(qrBmp.asImageBitmap(), null, modifier = Modifier.size(200.dp).padding(10.dp))
                        }
                    }
                    Text(BusinessRules.formatCurrency(share.totalPaise, curr), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, color = YoEmerald)
                    Text(config.upiVpa, style = MaterialTheme.typography.labelSmall, color = YoDarkMuted)
                }
            },
            confirmButton = { TextButton(onClick = { activeQrShare = null }) { Text("Done") } }
        )
    }
}
