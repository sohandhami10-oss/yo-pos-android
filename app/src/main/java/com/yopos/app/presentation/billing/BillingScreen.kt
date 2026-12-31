package com.yopos.app.presentation.billing

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.yopos.app.domain.model.*
import com.yopos.app.domain.usecase.BusinessRules
import com.yopos.app.presentation.common.components.BillQrCard
import com.yopos.app.presentation.common.theme.*
import com.yopos.app.util.InvoicePdfGenerator
import com.yopos.app.util.UpiQrGenerator
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BillingScreen(
    orgId: String,
    outletId: String,
    operator: OperatorContext,
    config: OutletConfig,
    viewModel: BillingViewModel = hiltViewModel()
) {
    LaunchedEffect(orgId, outletId, operator.uid, config) {
        viewModel.bind(orgId, outletId, operator, config)
    }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(state.message) {
        val msg = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        viewModel.clearMessage()
    }

    val filteredInvoices = remember(state.invoices, state.filter) {
        val base = when (state.filter) {
            BillFilter.ALL -> state.invoices
            BillFilter.UNPAID -> state.invoices.filter { it.status == BillStatus.UNPAID || it.status == BillStatus.PENDING }
            BillFilter.PARTIAL -> state.invoices.filter { it.status == BillStatus.PARTIALLY_PAID }
            BillFilter.PAID -> state.invoices.filter { it.status == BillStatus.PAID }
            BillFilter.VOIDED -> state.invoices.filter { it.status == BillStatus.VOIDED_REOPENED }
        }
        // Unpaid & Partial bills ALWAYS stay on top; Paid & Voided move to the bottom
        base.sortedWith(
            compareBy<Invoice> { inv ->
                when (inv.status) {
                    BillStatus.UNPAID, BillStatus.PENDING, BillStatus.FAILED -> 0
                    BillStatus.PARTIALLY_PAID -> 1
                    BillStatus.PAID -> 2
                    BillStatus.VOIDED_REOPENED -> 3
                }
            }.thenByDescending { it.timestampMs }
        )
    }

    val openCount = remember(state.invoices) {
        state.invoices.count { it.status != BillStatus.PAID && it.status != BillStatus.VOIDED_REOPENED }
    }
    val totalDuePaise = remember(state.invoices) {
        state.invoices.filter { it.status != BillStatus.PAID && it.status != BillStatus.VOIDED_REOPENED }
            .sumOf { it.remainingPaise.takeIf { r -> r > 0 } ?: it.grandTotalPaise }
    }
    val paidCount = remember(state.invoices) {
        state.invoices.count { it.status == BillStatus.PAID }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Orders & Billing", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("Open Bills", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("$openCount", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = YoWarning)
                    }
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.weight(1.3f)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("Pending Due", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            BusinessRules.formatCurrency(totalDuePaise, config.currency),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = YoPurpleLight
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("Paid", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("$paidCount", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = YoEmerald)
                    }
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(BillFilter.entries) { f ->
                    val selected = state.filter == f
                    Surface(
                        onClick = { viewModel.setFilter(f) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) YoPurple else MaterialTheme.colorScheme.surface,
                        border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Text(
                            text = f.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            if (filteredInvoices.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No bills in this filter.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(filteredInvoices, key = { it.id }) { inv ->
                        val (targetPillColor, pillText) = when (inv.status) {
                            BillStatus.PAID -> YoEmerald to "Paid"
                            BillStatus.PARTIALLY_PAID -> YoBlue to "Partial"
                            BillStatus.VOIDED_REOPENED -> YoCrimson to "Voided"
                            else -> YoWarning to "Unpaid"
                        }
                        val pillColor by androidx.compose.animation.animateColorAsState(
                            targetValue = targetPillColor,
                            label = "billPillColor"
                        )
                        val isPaidOrVoid = inv.status == BillStatus.PAID || inv.status == BillStatus.VOIDED_REOPENED
                        val cardBorder by androidx.compose.animation.animateColorAsState(
                            targetValue = if (isPaidOrVoid) MaterialTheme.colorScheme.outline.copy(alpha = 0.55f) else pillColor.copy(alpha = 0.45f),
                            label = "billCardBorder"
                        )
                        val timeStr = remember(inv.timestampMs) {
                            SimpleDateFormat("hh:mm a", Locale.US).format(Date(inv.timestampMs))
                        }

                        Surface(
                            onClick = { viewModel.selectInvoice(inv) },
                            shape = RoundedCornerShape(16.dp),
                            color = if (isPaidOrVoid) MaterialTheme.colorScheme.surface.copy(alpha = 0.72f) else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(if (isPaidOrVoid) 1.dp else 1.2.dp, cardBorder),
                            modifier = Modifier.animateItem()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = inv.table?.take(5) ?: inv.channel.label.take(3),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = inv.invoiceNumber,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${inv.table ?: inv.channel.label} • ${
                                            BusinessRules.formatCurrency(inv.grandTotalPaise, config.currency)
                                        }",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                Column(
                                    horizontalAlignment = Alignment.End,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = pillColor.copy(alpha = 0.16f)
                                    ) {
                                        Text(
                                            text = pillText,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = pillColor,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                        )
                                    }
                                    Text(
                                        text = timeStr,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Selected Bill Detail & Payment Sheet (matching reference Billing UI)
    state.selectedInvoice?.let { inv ->
        var showPayDialog by remember { mutableStateOf(false) }
        var showPrinterDialog by remember { mutableStateOf(false) }
        var showUpiQrDialog by remember { mutableStateOf(false) }
        var showRefundDialog by remember { mutableStateOf(false) }
        var showSplitSheet by remember { mutableStateOf(false) }

        ModalBottomSheet(
            onDismissRequest = { viewModel.selectInvoice(null) },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (config.showLogoOnBill && config.logoUrl.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.White,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        AsyncImage(
                            model = config.logoUrl,
                            contentDescription = "Restaurant Logo",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .height(54.dp)
                                .widthIn(max = 160.dp)
                                .padding(6.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Table: ${inv.table ?: inv.channel.label}",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = inv.invoiceNumber,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = YoPurple.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = inv.status.key.replace("_", " "),
                            style = MaterialTheme.typography.labelLarge,
                            color = YoPurpleLight,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                // Itemized rows
                inv.items.forEach { item ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(item.name, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("×${item.qty}", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 12.dp))
                        Text(
                            BusinessRules.formatCurrency(item.pricePaise * item.qty, config.currency),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Sub Total", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(BusinessRules.formatCurrency(inv.subtotalPaise, config.currency))
                }
                if (inv.discountPaise > 0) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Discount", color = YoEmerald)
                        Text("-${BusinessRules.formatCurrency(inv.discountPaise, config.currency)}", color = YoEmerald)
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(config.taxLabel, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(BusinessRules.formatCurrency(inv.taxPaise, config.currency))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Total", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                    Text(
                        text = BusinessRules.formatCurrency(inv.grandTotalPaise, config.currency),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = YoWarning
                    )
                }

                if (inv.paidAmountPaise > 0 && inv.remainingPaise > 0) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Paid: ${BusinessRules.formatCurrency(inv.paidAmountPaise, config.currency)}", color = YoEmerald)
                        Text("Due: ${BusinessRules.formatCurrency(inv.remainingPaise, config.currency)}", color = YoCrimson, fontWeight = FontWeight.Bold)
                    }
                }

                // Dynamic Payment QR (unpaid/partial) -> 5-Star Rating QR (paid)
                BillQrCard(invoice = inv, config = config)

                // Print Bill & Pay Now CTA row (matching reference Billing UI)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            viewModel.refreshPrinters()
                            showPrinterDialog = true
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                    ) {
                        Icon(Icons.Rounded.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Print Bill", fontWeight = FontWeight.Bold)
                    }

                    if (inv.status != BillStatus.PAID && inv.status != BillStatus.VOIDED_REOPENED) {
                        Box(
                            modifier = Modifier
                                .weight(1.2f)
                                .height(50.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Brush.horizontalGradient(listOf(YoPurpleDeep, YoPurple)))
                        ) {
                            Button(
                                onClick = { showPayDialog = true },
                                colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Text("Pay Now", color = Color.White, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }

                // Secondary Actions: Split Pay 2.0, UPI QR, WhatsApp Share, PDF Share, Refund
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (inv.status != BillStatus.PAID && inv.status != BillStatus.VOIDED_REOPENED) {
                        AssistChip(
                            onClick = { showSplitSheet = true },
                            label = { Text("Split / Partial Pay") },
                            leadingIcon = { Icon(Icons.Rounded.CallSplit, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        )
                    }
                    AssistChip(
                        onClick = { showUpiQrDialog = true },
                        label = { Text("UPI QR") },
                        leadingIcon = { Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                    AssistChip(
                        onClick = { InvoicePdfGenerator.shareWhatsAppText(context, inv, config) },
                        label = { Text("WhatsApp") },
                        leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                    AssistChip(
                        onClick = { coroutineScope.launch { InvoicePdfGenerator.shareInvoicePdf(context, inv, config) } },
                        label = { Text("PDF") },
                        leadingIcon = { Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                    if (inv.status == BillStatus.PAID) {
                        AssistChip(
                            onClick = { showRefundDialog = true },
                            label = { Text("Refund") }
                        )
                    }
                }
            }
        }

        if (showSplitSheet) {
            SplitPaymentSheet(
                invoice = inv,
                config = config,
                onPaySplit = { method, amountPaise, ref ->
                    viewModel.recordPayment(inv, method, amountPaise, ref)
                },
                onDismiss = { showSplitSheet = false }
            )
        }

        if (showPayDialog) {
            val duePaise = inv.remainingPaise.takeIf { it > 0 } ?: inv.grandTotalPaise
            var selectedMethod by remember { mutableStateOf("CASH") }
            var amountText by remember { mutableStateOf(BusinessRules.toRupeesString(duePaise)) }
            var refText by remember { mutableStateOf("") }

            AlertDialog(
                onDismissRequest = { showPayDialog = false },
                containerColor = MaterialTheme.colorScheme.surface,
                title = { Text("Settle Payment") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("CASH", "UPI", "CARD", "OTHER").forEach { m ->
                                FilterChip(
                                    selected = selectedMethod == m,
                                    onClick = { selectedMethod = m },
                                    label = { Text(m, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = amountText,
                            onValueChange = { amountText = it },
                            label = { Text("Amount (${config.currency})") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = refText,
                            onValueChange = { refText = it },
                            label = { Text("Reference / Txn ID (Optional)") },
                            singleLine = true
                        )
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        val paise = BusinessRules.toPaise(amountText.toDoubleOrNull() ?: 0.0)
                        if (paise > 0) {
                            viewModel.recordPayment(inv, selectedMethod, paise, refText)
                            showPayDialog = false
                        }
                    }) { Text("Confirm Payment") }
                },
                dismissButton = { TextButton(onClick = { showPayDialog = false }) { Text("Cancel") } }
            )
        }

        if (showUpiQrDialog) {
            val upi = remember(inv, config) { UpiQrGenerator.buildUpiPayload(inv, config) }
            val bmp = remember(upi) { upi?.let { UpiQrGenerator.generateQrBitmap(it.uri, 512) } }
            AlertDialog(
                onDismissRequest = { showUpiQrDialog = false },
                containerColor = MaterialTheme.colorScheme.surface,
                title = { Text("Scan & Pay via UPI") },
                text = {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (bmp != null && upi != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "UPI QR",
                                modifier = Modifier.size(220.dp)
                            )
                            Text("${upi.merchantName} • ${config.currency}${upi.amountRupees}", fontWeight = FontWeight.Bold)
                            Text(upi.vpa, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            Text("Configure a valid UPI VPA in Outlet Settings.", color = YoWarning)
                        }
                    }
                },
                confirmButton = { Button(onClick = { showUpiQrDialog = false }) { Text("Close") } }
            )
        }

        if (showPrinterDialog) {
            AlertDialog(
                onDismissRequest = { showPrinterDialog = false },
                containerColor = MaterialTheme.colorScheme.surface,
                title = { Text("Print Bill") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (state.savedPrinter.isConfigured) {
                            Button(
                                onClick = {
                                    viewModel.printDefaultThermal(inv)
                                    showPrinterDialog = false
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = YoPurple),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Thermal: ${state.savedPrinter.name.ifBlank { state.savedPrinter.address }}")
                            }
                        }
                        FilledTonalButton(
                            onClick = {
                                coroutineScope.launch { InvoicePdfGenerator.printViaAndroidPrintManager(context, inv, config) }
                                showPrinterDialog = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("System / PDF Print (With Logo)")
                        }
                        HorizontalDivider()
                        Text("Bluetooth ESC/POS Printers:", style = MaterialTheme.typography.labelLarge)
                        if (state.pairedPrinters.isEmpty()) {
                            Text("No paired Bluetooth printers found. Add one in Settings → Thermal Printer Setup.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            state.pairedPrinters.forEach { dev ->
                                OutlinedButton(
                                    onClick = {
                                        viewModel.printBluetooth(dev.address, inv)
                                        showPrinterDialog = false
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("${dev.name} (${dev.address})")
                                }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showPrinterDialog = false }) { Text("Close") } }
            )
        }

        if (showRefundDialog) {
            var amountText by remember { mutableStateOf(BusinessRules.toRupeesString(inv.grandTotalPaise)) }
            var reason by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { showRefundDialog = false },
                containerColor = MaterialTheme.colorScheme.surface,
                title = { Text("Issue Credit Note / Refund") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = amountText,
                            onValueChange = { amountText = it },
                            label = { Text("Refund Amount (${config.currency})") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = reason,
                            onValueChange = { reason = it },
                            label = { Text("Reason *") },
                            singleLine = true
                        )
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        val paise = BusinessRules.toPaise(amountText.toDoubleOrNull() ?: 0.0)
                        if (paise > 0 && reason.isNotBlank()) {
                            viewModel.issueRefund(inv, paise, reason.trim())
                            showRefundDialog = false
                        }
                    }) { Text("Issue Refund") }
                },
                dismissButton = { TextButton(onClick = { showRefundDialog = false }) { Text("Cancel") } }
            )
        }
    }
}
