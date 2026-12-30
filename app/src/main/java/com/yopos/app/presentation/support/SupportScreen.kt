package com.yopos.app.presentation.support

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yopos.app.BuildConfig
import com.yopos.app.domain.model.OperatorContext
import com.yopos.app.presentation.common.theme.*

@Composable
fun SupportScreen(
    orgId: String,
    outletId: String,
    operator: OperatorContext,
    config: com.yopos.app.domain.model.OutletConfig = com.yopos.app.domain.model.OutletConfig(),
    viewModel: SupportViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    val careEmail = config.customerCareEmail.trim().ifBlank { "kulbdrbudha817@gmail.com" }
    val carePhone = config.customerCarePhone.trim().ifBlank { "+919913536550" }
    val careWhatsapp = config.customerCareWhatsapp.trim().ifBlank { "+919913536550" }
    val careWaDigits = careWhatsapp.filter { it.isDigit() }

    LaunchedEffect(state.message) {
        val msg = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        viewModel.clearMessage()
    }

    var selectedCategory by remember { mutableStateOf("Thermal Printer") }
    var subject by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }

    val faqs = remember {
        listOf(
            "How to add a Thermal Printer (Bluetooth / Wi-Fi / USB)?" to
                "Go to Settings → Thermal Printer Setup. Choose Bluetooth (pair via Android Settings then tap Refresh), Wi-Fi/LAN (enter IP & port 9100), or USB OTG (plug in printer cable). Tap Test Print to verify.",
            "Why is my Bill Logo not printing?" to
                "Ensure a valid HTTPS Logo URL is saved in Settings → Outlet, Bill Logo & UPI, and 'Print Logo on Bills & PDFs' is checked. Both ESC/POS thermal and PDF bills will print your logo.",
            "How does Offline Mode & Outbox Sync work?" to
                "When internet drops, KOTs, Bills, and Payments are saved safely in the local Room Outbox. As soon as connectivity returns, WorkManager syncs everything automatically. You can also tap 'Sync Now' below.",
            "How do I set up UPI QR Payments?" to
                "Open Settings → Outlet, Bill Logo & UPI and enter your merchant UPI VPA (e.g. merchant@upi). All generated bills and Customer Facing Displays will show a scannable dynamic UPI QR."
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Hero Support Banner
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(
                            Brush.horizontalGradient(listOf(YoPurpleDeep, YoPurple, Color(0xFF4C1D95)))
                        )
                        .padding(18.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color.White.copy(alpha = 0.16f),
                            modifier = Modifier.size(48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.SupportAgent, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                            }
                        }
                        Column {
                            Text("YO POS Support Center", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = Color.White)
                            Text("24/7 Customer Care, Complaints & Support", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f))
                        }
                    }
                }
            }

            // System Diagnostics Card
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("System Diagnostics", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        DiagRow("Network Status", if (state.isOnline) "ONLINE" else "OFFLINE", if (state.isOnline) YoEmerald else YoWarning)
                        DiagRow("Pending Outbox Ops", "${state.pendingOutboxCount}", if (state.pendingOutboxCount == 0) YoEmerald else YoWarning)
                        DiagRow(
                            "Default Printer",
                            if (state.savedPrinter.isConfigured) "${state.savedPrinter.mode} • ${state.savedPrinter.name.ifBlank { state.savedPrinter.address }}" else "Not Set",
                            if (state.savedPrinter.isConfigured) YoEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        DiagRow("App Version", "v${BuildConfig.VERSION_NAME}", YoPurpleLight)

                        if (state.pendingOutboxCount > 0 || !state.isOnline) {
                            Button(
                                onClick = viewModel::syncOutboxNow,
                                enabled = state.isOnline && !state.isSyncing,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (state.isSyncing) "Syncing..." else "Sync Outbox Now")
                            }
                        }
                    }
                }
            }

            // Customer Care & Complaints Contact Card
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, YoEmerald.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.HeadsetMic, contentDescription = null, tint = YoEmerald)
                            Column {
                                Text("Customer Care & Complaints", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                                Text("For any issue, feedback, or complaint contact us directly", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        DiagRow("Phone", carePhone, YoEmerald)
                        DiagRow("WhatsApp", careWhatsapp, YoEmerald)
                        DiagRow("Email", careEmail, YoPurpleLight)

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = {
                                    val msg = "Hi Customer Care, I have a complaint/query. Outlet: ${config.resName} ($outletId), User: ${operator.email}"
                                    val url = "https://wa.me/$careWaDigits?text=${Uri.encode(msg)}"
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Chat, contentDescription = null, tint = YoEmerald, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("WhatsApp", maxLines = 1)
                            }
                            FilledTonalButton(
                                onClick = {
                                    val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$carePhone"))
                                    runCatching { context.startActivity(intent) }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Call, contentDescription = null, tint = YoBlue, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Call", maxLines = 1)
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                val intent = Intent(Intent.ACTION_SENDTO).apply {
                                    data = Uri.parse("mailto:$careEmail")
                                    putExtra(Intent.EXTRA_SUBJECT, "YO POS Customer Care / Complaint ($outletId)")
                                    putExtra(Intent.EXTRA_TEXT, "Outlet: ${config.resName} ($outletId)\nUser: ${operator.email}\n\nComplaint / Issue:\n")
                                }
                                runCatching { context.startActivity(intent) }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Email, contentDescription = null, tint = YoPurpleLight, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Email Complaint ($careEmail)", maxLines = 1)
                        }
                    }
                }
            }

            // FAQs
            item {
                Text("Quick Help & Setup Guides", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            faqs.forEach { (question, answer) ->
                item {
                    var expanded by remember { mutableStateOf(false) }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { expanded = !expanded }
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(question, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                Icon(
                                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = null
                                )
                            }
                            AnimatedVisibility(visible = expanded) {
                                Text(answer, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            // Submit Support Ticket Form
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Submit a Support Ticket", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("Thermal Printer", "Billing / UPI", "KDS / Sync", "Other").forEach { cat ->
                                FilterChip(
                                    selected = selectedCategory == cat,
                                    onClick = { selectedCategory = cat },
                                    label = { Text(cat, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = subject,
                            onValueChange = { subject = it },
                            label = { Text("Subject *") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = description,
                            onValueChange = { description = it },
                            label = { Text("Describe the issue *") },
                            minLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                viewModel.submitTicket(orgId, outletId, operator, selectedCategory, subject, description)
                                subject = ""
                                description = ""
                            },
                            enabled = !state.isSubmitting,
                            colors = ButtonDefaults.buttonColors(containerColor = YoPurple),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (state.isSubmitting) "Submitting..." else "Submit Ticket", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun DiagRow(label: String, value: String, color: Color) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = color)
    }
}
