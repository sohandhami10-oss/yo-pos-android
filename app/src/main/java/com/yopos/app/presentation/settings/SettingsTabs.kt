package com.yopos.app.presentation.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.yopos.app.data.local.SavedPrinterConfig
import com.yopos.app.domain.model.*
import com.yopos.app.domain.usecase.BusinessRules
import com.yopos.app.presentation.common.theme.*

// 1. Branding & Core
@Composable
fun BrandingCoreTab(
    cfg: OutletConfig,
    themeMode: ThemeModeOption,
    onSetThemeMode: (ThemeModeOption) -> Unit,
    onUpdate: ((OutletConfig) -> OutletConfig) -> Unit,
    onSetLanguage: (String) -> Unit,
    appLanguage: String
) {
    SettingSectionCard("Outlet Identity", Icons.Rounded.Store, subtitle = "Core restaurant profile & branding") {
        if (cfg.logoUrl.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color.White,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                AsyncImage(
                    model = cfg.logoUrl,
                    contentDescription = "Outlet Logo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(84.dp).padding(8.dp)
                )
            }
        }
        SettingTextField("Restaurant / Outlet Name *", cfg.resName, { v -> onUpdate { it.copy(resName = v) } }, isError = cfg.resName.isBlank())
        SettingDropdown("Business Type", cfg.businessType, listOf("QSR", "Casual Dining", "Fine Dining", "Cafe", "Cloud Kitchen", "Bakery"), { v -> onUpdate { it.copy(businessType = v) } })
        SettingTextField("Address", cfg.address, { v -> onUpdate { it.copy(address = v) } })
        SettingTextField("Phone Number", cfg.phone, { v -> onUpdate { it.copy(phone = v) } }, keyboardType = KeyboardType.Phone)
        SettingTextField("GSTIN / Tax ID", cfg.gstin, { v -> onUpdate { it.copy(gstin = v) } })
        SettingTextField("Bill Logo URL (https://...)", cfg.logoUrl, { v -> onUpdate { it.copy(logoUrl = v) } })
        SettingTextField("Favicon / App Icon URL", cfg.faviconUrl, { v -> onUpdate { it.copy(faviconUrl = v) } })
    }

    SettingSectionCard("Customer Care & Complaints", Icons.Rounded.HeadsetMic, accent = YoEmerald) {
        SettingTextField("Customer Care Email", cfg.customerCareEmail, { v -> onUpdate { it.copy(customerCareEmail = v) } }, keyboardType = KeyboardType.Email)
        SettingTextField("Customer Care Phone", cfg.customerCarePhone, { v -> onUpdate { it.copy(customerCarePhone = v) } }, keyboardType = KeyboardType.Phone)
        SettingTextField("Customer Care WhatsApp", cfg.customerCareWhatsapp, { v -> onUpdate { it.copy(customerCareWhatsapp = v) } }, keyboardType = KeyboardType.Phone)
    }

    SettingSectionCard("Colors, Theme & Language", Icons.Rounded.Palette, accent = YoCrimsonLight) {
        SettingColorPicker("Primary Color (Hex)", cfg.primaryColor) { v -> onUpdate { it.copy(primaryColor = v) } }
        SettingColorPicker("Accent Color (Hex)", cfg.accentColor) { v -> onUpdate { it.copy(accentColor = v) } }
        SettingDropdown(
            "App Theme Override",
            themeMode.key.uppercase(),
            listOf("DARK", "LIGHT", "SYSTEM"),
            { sel -> onSetThemeMode(ThemeModeOption.fromKey(sel.lowercase())) }
        )
        val langLabel = when (appLanguage) {
            "ne" -> "Nepali (नेपाली)"
            "hi" -> "Hindi (हिन्दी)"
            else -> "English"
        }
        SettingDropdown(
            label = "App Language",
            selected = langLabel,
            options = listOf("English", "Nepali (नेपाली)", "Hindi (हिन्दी)"),
            onSelected = { sel ->
                onSetLanguage(
                    when {
                        sel.startsWith("Nepali") -> "ne"
                        sel.startsWith("Hindi") -> "hi"
                        else -> "en"
                    }
                )
            }
        )
    }

    SettingSectionCard("Currency & Invoice Format", Icons.Rounded.Receipt, accent = YoEmerald) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingTextField("Currency Code", cfg.currencyCode, { v -> onUpdate { it.copy(currencyCode = v.uppercase()) } }, modifier = Modifier.weight(1f))
            SettingTextField("Symbol", cfg.currency, { v -> onUpdate { it.copy(currency = v) } }, modifier = Modifier.weight(0.7f))
        }
        SettingTextField("Invoice Template", cfg.invoiceTemplate, { v -> onUpdate { it.copy(invoiceTemplate = v) } }, placeholder = "{PREFIX}/{YYYY}/{SEQ6}")
        SettingTextField("FY Prefix", cfg.fyPrefix, { v -> onUpdate { it.copy(fyPrefix = v) } })
        SettingTextField("Bill Footer Text", cfg.billFooter, { v -> onUpdate { it.copy(billFooter = v) } })
        SettingSwitch("Show Logo on Bill", cfg.showLogoOnBill, { v -> onUpdate { it.copy(showLogoOnBill = v) } })
        SettingSwitch("Show Address on Bill", cfg.showAddressOnBill, { v -> onUpdate { it.copy(showAddressOnBill = v) } })
        SettingSwitch("Show GSTIN on Bill", cfg.showGstinOnBill, { v -> onUpdate { it.copy(showGstinOnBill = v) } })
        SettingSwitch("Show UPI ID on Bill", cfg.showUpiOnBill, { v -> onUpdate { it.copy(showUpiOnBill = v) } })
    }
}

// 2. Security & Tutorial
@Composable
fun SecurityTutorialTab(
    cfg: OutletConfig,
    onUpdate: ((OutletConfig) -> OutletConfig) -> Unit
) {
    SettingSectionCard("PIN & Lock Security", Icons.Rounded.Security, accent = YoWarning) {
        SettingSwitch("Enable POS PIN Lock", cfg.posPinLock, { v -> onUpdate { it.copy(posPinLock = v) } })
        SettingTextField("Manager PIN (4–6 digits)", cfg.managerPin, { v -> onUpdate { it.copy(managerPin = v.filter { c -> c.isDigit() }.take(6)) } }, keyboardType = KeyboardType.NumberPassword)
        SettingTextField("Quick Lock PIN", cfg.quickLockPinCloud, { v -> onUpdate { it.copy(quickLockPinCloud = v.filter { c -> c.isDigit() }.take(6)) } }, keyboardType = KeyboardType.NumberPassword)
        SettingSwitch("Sync Quick PIN to Cloud", cfg.syncQuickPinToCloud, { v -> onUpdate { it.copy(syncQuickPinToCloud = v) } })
        SettingSlider("Auto Lock After", cfg.autoLockMins, 1f..30f, unit = " min") { v -> onUpdate { it.copy(autoLockMins = v) } }
        SettingSlider("Session Timeout", cfg.sessionTimeoutMins, 15f..240f, unit = " min") { v -> onUpdate { it.copy(sessionTimeoutMins = v) } }
        SettingSwitch("Lock on Login", cfg.lockOnLogin, { v -> onUpdate { it.copy(lockOnLogin = v) } })
        SettingSwitch("Lock When App Goes Background", cfg.lockOnTabHidden, { v -> onUpdate { it.copy(lockOnTabHidden = v) } })
    }

    SettingSectionCard("Access Controls & Force Lock", Icons.Rounded.Lock, accent = YoCrimson) {
        SettingSlider("Max Failed PIN Attempts", cfg.maxFailedPinAttempts, 3f..10f) { v -> onUpdate { it.copy(maxFailedPinAttempts = v) } }
        SettingSlider("Lockout Duration", cfg.lockoutMinutes, 1f..30f, unit = " min") { v -> onUpdate { it.copy(lockoutMinutes = v) } }
        SettingSwitch("Allow Staff PIN Switch", cfg.allowStaffPinSwitch, { v -> onUpdate { it.copy(allowStaffPinSwitch = v) } })
        SettingSwitch("Allow Quick PIN Unlock", cfg.allowQuickPinUnlock, { v -> onUpdate { it.copy(allowQuickPinUnlock = v) } })
        SettingSwitch("Force Lock All Devices", cfg.forceLockAllDevices, { v -> onUpdate { it.copy(forceLockAllDevices = v) } }, subtitle = "Remotely locks every active terminal")
        SettingSwitch("Show Tutorial / Onboarding", cfg.tutorialEnabled, { v -> onUpdate { it.copy(tutorialEnabled = v) } })
    }
}

// 3. Role Permissions Matrix
private val PERMISSION_KEYS = listOf(
    "kot.send" to "Send KOT",
    "bill.create" to "Create Bill",
    "bill.pay" to "Accept Payment",
    "bill.void" to "Void Bill",
    "bill.refund" to "Issue Refund",
    "discount.manual" to "Apply Discount",
    "table.transfer" to "Transfer Table",
    "kds.update" to "Update KDS",
    "menu.edit" to "Edit Menu",
    "inventory.adjust" to "Adjust Stock",
    "shift.open" to "Open Shift",
    "shift.close" to "Close Shift",
    "reports.export" to "Export Reports",
    "settings.edit" to "Access Settings"
)

@Composable
fun RolePermissionsTab(
    cfg: OutletConfig,
    onUpdate: ((OutletConfig) -> OutletConfig) -> Unit
) {
    val editableRoles = listOf("OUTLET_ADMIN", "ADMIN", "CASHIER", "WAITER", "KITCHEN")
    var activeRole by remember { mutableStateOf("CASHIER") }
    val currentPerms = cfg.rolePermissions[activeRole] ?: RolePermissions.DEFAULT_ROLE_PERMS[activeRole].orEmpty()

    SettingSectionCard("Role Permission Matrix", Icons.Rounded.AdminPanelSettings, accent = YoBlue, subtitle = "Super Admin always has full access") {
        SettingDropdown("Select Role", activeRole, editableRoles, { activeRole = it })
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
        PERMISSION_KEYS.forEach { (key, label) ->
            val enabled = currentPerms.contains(key)
            SettingSwitch(
                title = label,
                subtitle = key,
                checked = enabled,
                onCheckedChange = { checked ->
                    val nextSet = currentPerms.toMutableSet()
                    if (checked) nextSet.add(key) else nextSet.remove(key)
                    onUpdate { st ->
                        st.copy(rolePermissions = st.rolePermissions + (activeRole to nextSet.toList()))
                    }
                }
            )
        }
    }
}

// 4. Outlet Staff
@Composable
fun OutletStaffTab(
    staffList: List<UserStaff>,
    onUpdateRole: (String, UserRole) -> Unit,
    onToggleActive: (UserStaff) -> Unit
) {
    SettingSectionCard("Assigned Staff (${staffList.size})", Icons.Rounded.Groups, accent = YoEmerald, subtitle = "Manage outlet roles & active status") {
        if (staffList.isEmpty()) {
            Text("No staff members found in this organization.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            staffList.forEach { member ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                modifier = Modifier.size(38.dp).clip(CircleShape).background(if (member.active) YoEmerald.copy(alpha = 0.2f) else YoError.copy(alpha = 0.2f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(member.name.firstOrNull()?.uppercase() ?: "S", fontWeight = FontWeight.ExtraBold, color = if (member.active) YoEmerald else YoError)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(member.name.ifBlank { member.email }, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(member.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Switch(
                                checked = member.active,
                                onCheckedChange = { onToggleActive(member) },
                                colors = SwitchDefaults.colors(checkedTrackColor = YoEmerald, checkedThumbColor = Color.White)
                            )
                        }
                        SettingDropdown(
                            label = "Assigned Role",
                            selected = member.role.key,
                            options = UserRole.entries.map { it.key },
                            onSelected = { newRole -> onUpdateRole(member.uid, UserRole.fromKey(newRole)) }
                        )
                    }
                }
            }
        }
    }
}

// 5. Tax, Fees & Bill
@Composable
fun TaxFeesBillTab(
    cfg: OutletConfig,
    onUpdate: ((OutletConfig) -> OutletConfig) -> Unit
) {
    SettingSectionCard("Tax & Charges", Icons.Rounded.Percent, accent = YoWarning) {
        SettingTextField("Tax Label (GST / VAT)", cfg.taxLabel, { v -> onUpdate { it.copy(taxLabel = v) } })
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingTextField(
                "Default Tax %",
                cfg.defaultGstPercent.toString(),
                { v -> onUpdate { it.copy(defaultGstPercent = v.toDoubleOrNull() ?: 0.0) } },
                keyboardType = KeyboardType.Decimal,
                modifier = Modifier.weight(1f)
            )
            SettingTextField(
                "Service Charge %",
                cfg.serviceChargePercent.toString(),
                { v -> onUpdate { it.copy(serviceChargePercent = v.toDoubleOrNull() ?: 0.0) } },
                keyboardType = KeyboardType.Decimal,
                modifier = Modifier.weight(1f)
            )
        }
        SettingSwitch("Prices are Tax Inclusive", cfg.taxInclusive, { v -> onUpdate { it.copy(taxInclusive = v) } })
        SettingSwitch("Split Tax 50/50 (CGST + SGST)", cfg.splitTaxHalf, { v -> onUpdate { it.copy(splitTaxHalf = v) } })
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingTextField(
                "Packaging Fee (${cfg.currency})",
                BusinessRules.toRupeesString(cfg.defaultPkgFeePaise),
                { v -> onUpdate { it.copy(defaultPkgFeePaise = BusinessRules.toPaise(v.toDoubleOrNull() ?: 0.0)) } },
                keyboardType = KeyboardType.Decimal,
                modifier = Modifier.weight(1f)
            )
            SettingTextField(
                "Delivery Fee (${cfg.currency})",
                BusinessRules.toRupeesString(cfg.defaultDelFeePaise),
                { v -> onUpdate { it.copy(defaultDelFeePaise = BusinessRules.toPaise(v.toDoubleOrNull() ?: 0.0)) } },
                keyboardType = KeyboardType.Decimal,
                modifier = Modifier.weight(1f)
            )
        }
        SettingSwitch("Auto-apply Packaging on Takeaway/Delivery", cfg.autoApplyPkgOnTakeawayDelivery, { v -> onUpdate { it.copy(autoApplyPkgOnTakeawayDelivery = v) } })
        SettingTextField("Tip Suggestions % (CSV)", cfg.tipSuggestionsCsv, { v -> onUpdate { it.copy(tipSuggestionsCsv = v) } }, placeholder = "5,10,15")
    }

    SettingSectionCard("Bill Paper & Copies", Icons.Rounded.ReceiptLong, accent = YoCrimson) {
        SettingDropdown("Paper Size", cfg.defaultPaperWidth, listOf("80mm", "58mm"), { v -> onUpdate { it.copy(defaultPaperWidth = v) } })
        SettingSlider("Bill Print Copies", cfg.billCopies, 1f..5f, steps = 3) { v -> onUpdate { it.copy(billCopies = v) } }
        SettingSlider("KOT Print Copies", cfg.kotCopies, 1f..5f, steps = 3) { v -> onUpdate { it.copy(kotCopies = v) } }
        SettingSwitch("Show QR on Invoice Preview", cfg.showQrOnInvoicePreview, { v -> onUpdate { it.copy(showQrOnInvoicePreview = v) } })
        SettingSwitch("Show QR on Printed Bill", cfg.showQrOnPrintedBill, { v -> onUpdate { it.copy(showQrOnPrintedBill = v) } })
        SettingSwitch("Show Tax Breakdown on Bill", cfg.showTaxBreakdownOnBill, { v -> onUpdate { it.copy(showTaxBreakdownOnBill = v) } })
        SettingSwitch("Show Payment UPI QR on Unpaid Bills", cfg.showPaymentQrOnBill, { v -> onUpdate { it.copy(showPaymentQrOnBill = v) } })
        SettingSwitch("Show 5-Star Rating QR on Paid Bills", cfg.showRatingQrOnPaidBill, { v -> onUpdate { it.copy(showRatingQrOnPaidBill = v) } })
        SettingTextField("Rating / Google Review URL (Optional)", cfg.ratingQrUrl, { v -> onUpdate { it.copy(ratingQrUrl = v) } }, placeholder = "Blank = dosapodipointinventory.free.nf/?mode=feedback")
    }
}

// 6. Payments
@Composable
fun PaymentsTab(
    cfg: OutletConfig,
    onUpdate: ((OutletConfig) -> OutletConfig) -> Unit
) {
    SettingSectionCard("Payment Rules", Icons.Rounded.Payments, accent = YoEmerald) {
        SettingSwitch("Allow Partial Payments", cfg.allowPartialPayments, { v -> onUpdate { it.copy(allowPartialPayments = v) } })
        SettingSwitch("Auto Settle Exact Cash", cfg.autoSettleExactCash, { v -> onUpdate { it.copy(autoSettleExactCash = v) } })
        SettingSwitch("Open Cash Drawer on Cash Payment", cfg.openDrawerOnCash, { v -> onUpdate { it.copy(openDrawerOnCash = v) } })
        SettingTextField(
            "High Discount Threshold % (PIN Required)",
            cfg.highDiscountThresholdPercent.toString(),
            { v -> onUpdate { it.copy(highDiscountThresholdPercent = v.toDoubleOrNull() ?: 15.0) } },
            keyboardType = KeyboardType.Decimal
        )
        SettingSlider("Max Split Bill Parties", cfg.maxSplitParties, 2f..16f) { v -> onUpdate { it.copy(maxSplitParties = v) } }
    }

    SettingSectionCard("UPI Configuration", Icons.Rounded.QrCode2, accent = YoBlue) {
        SettingSwitch("Enable UPI QR Payments", cfg.upiQrEnabled, { v -> onUpdate { it.copy(upiQrEnabled = v) } })
        SettingTextField("UPI VPA ID", cfg.upiVpa, { v -> onUpdate { it.copy(upiVpa = v) } }, placeholder = "merchant@upi")
        SettingTextField("UPI Merchant Name", cfg.upiMerchantName, { v -> onUpdate { it.copy(upiMerchantName = v) } })
    }
}

// 7. Hardware & Printers (keeps full in-app Bluetooth discovery!)
@Composable
fun HardwarePrintersTab(
    state: SettingsUiState,
    viewModel: SettingsViewModel,
    onRequestBtScan: () -> Unit
) {
    val saved = state.savedPrinter
    var mode by remember(saved.mode) { mutableStateOf(saved.mode.ifBlank { "BLUETOOTH" }) }
    var paperWidth by remember(saved.paperWidth) { mutableStateOf(saved.paperWidth.ifBlank { "80mm" }) }
    var autoBill by remember(saved.autoPrintBill) { mutableStateOf(saved.autoPrintBill) }
    var autoKot by remember(saved.autoPrintKot) { mutableStateOf(saved.autoPrintKot) }
    var tcpHost by remember(saved.address, saved.mode) { mutableStateOf(if (saved.mode == "NETWORK") saved.address else "") }
    var tcpPort by remember(saved.port) { mutableStateOf(saved.port.toString()) }

    SettingSectionCard(
        "Thermal Printer Setup",
        Icons.Rounded.Print,
        accent = YoBlue,
        subtitle = if (saved.isConfigured) {
            "Saved: ${saved.name.ifBlank { saved.address }} • ${saved.mode} • ${saved.paperWidth}"
        } else {
            "No default printer saved yet"
        }
    ) {
        if (saved.isConfigured) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = YoEmerald.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, YoEmerald.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Active: ${saved.name.ifBlank { saved.address }} • ${saved.paperWidth} • KOT ${if (saved.autoPrintKot) "ON" else "OFF"} • Bill ${if (saved.autoPrintBill) "ON" else "OFF"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = YoEmerald,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            viewModel.savePrinterConfig(
                                SavedPrinterConfig(
                                    mode = "NONE",
                                    name = "",
                                    address = "",
                                    paperWidth = paperWidth,
                                    autoPrintBill = false,
                                    autoPrintKot = false
                                )
                            )
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Text("Clear", color = YoError, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        SettingDropdown("Default Printer Mode", mode, listOf("BLUETOOTH", "USB", "NETWORK", "NONE"), { mode = it })
        SettingDropdown("Paper Width", paperWidth, listOf("80mm", "58mm"), { paperWidth = it })
        SettingSwitch("Auto-Print Bill on Generate", autoBill, { autoBill = it })
        SettingSwitch("Auto-Print KOT on Send Order", autoKot, { autoKot = it })
        SettingSwitch("Open Cash Drawer on Cash Payment", state.draftConfig.openDrawerOnCash, { v -> viewModel.updateDraft { it.copy(openDrawerOnCash = v) } })
        SettingSwitch("Auto-Reconnect Printer", state.draftConfig.autoReconnectPrinter, { v -> viewModel.updateDraft { it.copy(autoReconnectPrinter = v) } })

        if (mode == "NETWORK") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SettingTextField("Printer IP", tcpHost, { tcpHost = it }, modifier = Modifier.weight(1.4f))
                SettingTextField("Port", tcpPort, { tcpPort = it }, keyboardType = KeyboardType.Number, modifier = Modifier.weight(0.7f))
            }
        }

        // Prominent Manual Save Button — works for ALL modes (80mm / 58mm, BT / USB / LAN / NONE)!
        Button(
            onClick = {
                val targetName = when (mode) {
                    "NETWORK" -> "LAN ${tcpHost.trim()}"
                    "NONE" -> ""
                    else -> saved.name
                }
                val targetAddress = when (mode) {
                    "NETWORK" -> tcpHost.trim()
                    "NONE" -> ""
                    else -> saved.address
                }
                viewModel.savePrinterConfig(
                    SavedPrinterConfig(
                        mode = mode,
                        name = targetName,
                        address = targetAddress,
                        port = tcpPort.toIntOrNull() ?: 9100,
                        paperWidth = paperWidth,
                        autoPrintBill = autoBill,
                        autoPrintKot = autoKot
                    )
                )
                viewModel.updateDraft { it.copy(defaultPaperWidth = paperWidth) }
            },
            colors = ButtonDefaults.buttonColors(containerColor = YoEmerald, contentColor = Color(0xFF042F1E)),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().height(46.dp)
        ) {
            Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Save Printer Settings ($paperWidth)", fontWeight = FontWeight.ExtraBold)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = onRequestBtScan,
                colors = ButtonDefaults.buttonColors(containerColor = YoCrimson),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.BluetoothSearching, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (state.isScanningBt) "Scanning..." else "Scan BT Printers")
            }
            OutlinedButton(
                onClick = {
                    viewModel.testPrint(
                        saved.copy(paperWidth = paperWidth, autoPrintBill = autoBill, autoPrintKot = autoKot),
                        state.draftConfig
                    )
                },
                enabled = saved.isConfigured && !state.isBusy,
                modifier = Modifier.weight(0.9f)
            ) {
                if (state.isBusy) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text("Test Print")
                }
            }
        }

        OutlinedButton(
            onClick = {
                viewModel.testQrPrint(
                    saved.copy(paperWidth = paperWidth, autoPrintBill = autoBill, autoPrintKot = autoKot),
                    state.draftConfig
                )
            },
            enabled = saved.isConfigured && !state.isBusy,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().height(44.dp)
        ) {
            Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp), tint = YoEmerald)
            Spacer(Modifier.width(6.dp))
            Text("Test QR Print ($paperWidth)", fontWeight = FontWeight.Bold, color = YoEmerald)
        }
    }

    if (state.usbPrinters.isNotEmpty()) {
        SettingSectionCard("USB Printers Detected", Icons.Rounded.Usb, accent = YoWarning) {
            state.usbPrinters.forEach { dev ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    border = BorderStroke(1.dp, if (saved.address == dev.address) YoEmerald else MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(dev.name, fontWeight = FontWeight.Bold)
                            Text("USB • ${dev.address}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Button(
                            onClick = {
                                viewModel.savePrinterConfig(
                                    SavedPrinterConfig(
                                        mode = "USB", name = dev.name, address = dev.address,
                                        paperWidth = paperWidth, autoPrintBill = autoBill, autoPrintKot = autoKot
                                    )
                                )
                            }
                        ) { Text(if (saved.address == dev.address) "Active" else "Use USB") }
                    }
                }
            }
        }
    }

    if (state.pairedPrinters.isNotEmpty() || state.discoveredPrinters.isNotEmpty()) {
        SettingSectionCard("Bluetooth Printers Found", Icons.Rounded.BluetoothConnected, accent = YoEmerald) {
            state.pairedPrinters.forEach { dev ->
                val isConnecting = state.connectingAddress == dev.address
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    border = BorderStroke(1.dp, if (saved.address == dev.address) YoEmerald else MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(dev.name, fontWeight = FontWeight.Bold)
                            Text("Paired • ${dev.address}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Button(
                            onClick = { viewModel.connectAndSaveBluetoothPrinter(dev, paperWidth, autoBill, autoKot) },
                            enabled = state.connectingAddress == null,
                            colors = ButtonDefaults.buttonColors(containerColor = if (saved.address == dev.address) YoEmerald else YoCrimson)
                        ) {
                            if (isConnecting) {
                                CircularProgressIndicator(color = Color.White, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Text(if (saved.address == dev.address) "Active" else "Connect")
                            }
                        }
                    }
                }
            }
            state.discoveredPrinters.forEach { dev ->
                val isConnecting = state.connectingAddress == dev.address
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(dev.name, fontWeight = FontWeight.Bold)
                            Text("Nearby • ${dev.address}", style = MaterialTheme.typography.bodySmall, color = YoWarning)
                        }
                        OutlinedButton(
                            onClick = { viewModel.connectAndSaveBluetoothPrinter(dev, paperWidth, autoBill, autoKot) },
                            enabled = state.connectingAddress == null
                        ) {
                            if (isConnecting) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Text("Pair & Save")
                            }
                        }
                    }
                }
            }
        }
    }
}

// 8. Displays (CFD + Token)
@Composable
fun DisplaysTab(
    cfg: OutletConfig,
    onUpdate: ((OutletConfig) -> OutletConfig) -> Unit,
    onTestCfd: () -> Unit,
    onOpenCfd: () -> Unit
) {
    SettingSectionCard("Customer Facing Display (CFD)", Icons.Rounded.Tv, accent = YoCrimsonLight) {
        SettingTextField("Welcome Greeting / Tagline", cfg.cfdTagline, { v -> onUpdate { it.copy(cfdTagline = v) } })
        SettingDropdown("Default Display Density", cfg.cfdDefaultDensity, listOf("COMFORT", "MEDIUM", "COMPACT"), { v -> onUpdate { it.copy(cfdDefaultDensity = v) } })
        SettingSlider("CFD Idle Timeout", cfg.cfdIdleTimeoutSec, 15f..300f, unit = "s") { v -> onUpdate { it.copy(cfdIdleTimeoutSec = v) } }
        SettingSlider("Auto-Clear Paid Screen After", cfg.cfdPaidClearSec, 3f..60f, unit = "s") { v -> onUpdate { it.copy(cfdPaidClearSec = v) } }
        SettingSwitch("Auto-Show CFD on Order Start", cfg.cfdAutoShowOnOrderStart, { v -> onUpdate { it.copy(cfdAutoShowOnOrderStart = v) } })
        SettingSwitch("Show Menu QR on Welcome Screen", cfg.cfdShowQrOnWelcome, { v -> onUpdate { it.copy(cfdShowQrOnWelcome = v) } })
        SettingSwitch("Enable Welcome Glow Animation", cfg.cfdShowWelcomeAnimation, { v -> onUpdate { it.copy(cfdShowWelcomeAnimation = v) } })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = onTestCfd,
                colors = ButtonDefaults.buttonColors(containerColor = YoCrimson),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Cast, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Test CFD")
            }
            OutlinedButton(onClick = onOpenCfd, modifier = Modifier.weight(1f)) {
                Text("Open CFD")
            }
        }
    }

    SettingSectionCard("Token TV & KDS Timers", Icons.Rounded.ConfirmationNumber, accent = YoEmerald) {
        SettingSlider("KDS Warning Threshold", cfg.kdsWarnMins, 3f..30f, unit = " min") { v -> onUpdate { it.copy(kdsWarnMins = v) } }
        SettingSlider("KDS Critical SLA Threshold", cfg.kdsCritMins, 5f..60f, unit = " min") { v -> onUpdate { it.copy(kdsCritMins = v) } }
        SettingSwitch("Voice Announcements on Token/KDS", cfg.voiceEnabled, { v -> onUpdate { it.copy(voiceEnabled = v) } })
    }
}

// 9. Menu Management
@Composable
fun MenuManagementTab(
    items: List<MenuItem>,
    currency: String,
    onSave: (MenuItem) -> Unit,
    onDelete: (String) -> Unit,
    onToggleAvailable: (MenuItem) -> Unit
) {
    var editing by remember { mutableStateOf<MenuItem?>(null) }
    var search by remember { mutableStateOf("") }
    val filtered = remember(items, search) {
        if (search.isBlank()) items else items.filter { it.name.contains(search, true) || it.category.contains(search, true) }
    }

    SettingSectionCard("Menu Items (${items.size})", Icons.Rounded.RestaurantMenu, accent = YoWarning) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SettingTextField("Search menu...", search, { search = it }, modifier = Modifier.weight(1f))
            Button(
                onClick = { editing = MenuItem(isAvailable = true) },
                colors = ButtonDefaults.buttonColors(containerColor = YoCrimson),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.height(52.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Add")
            }
        }

        filtered.forEach { item ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth().clickable { editing = item }
            ) {
                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${item.category} • ${BusinessRules.formatCurrency(item.pricePaise, currency)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = item.isAvailable, onCheckedChange = { onToggleAvailable(item) })
                    IconButton(onClick = { onDelete(item.id) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = YoError, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }

    editing?.let { current ->
        var name by remember { mutableStateOf(current.name) }
        var cat by remember { mutableStateOf(current.category) }
        var price by remember { mutableStateOf(BusinessRules.toRupeesString(current.pricePaise)) }
        var img by remember { mutableStateOf(current.imageUrl) }
        var tag by remember { mutableStateOf(current.dietaryTag.ifBlank { "VEG" }) }
        var stock by remember { mutableStateOf(current.stockQty.toString()) }
        var trackStock by remember { mutableStateOf(current.trackStock) }

        AlertDialog(
            onDismissRequest = { editing = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(if (current.id.isBlank()) "Add Menu Item" else "Edit Menu Item") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingTextField("Item Name *", name, { name = it })
                    SettingTextField("Category", cat, { cat = it })
                    SettingTextField("Price ($currency)", price, { price = it }, keyboardType = KeyboardType.Decimal)
                    SettingTextField("Image URL", img, { img = it })
                    SettingDropdown("Dietary Tag", tag, listOf("VEG", "NON_VEG", "EGG", "VEGAN"), { tag = it })
                    SettingSwitch("Track Stock", trackStock, { trackStock = it })
                    if (trackStock) SettingTextField("Stock Qty", stock, { stock = it }, keyboardType = KeyboardType.Decimal)
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) {
                        onSave(current.copy(name = name, category = cat, pricePaise = BusinessRules.toPaise(price.toDoubleOrNull() ?: 0.0), imageUrl = img, dietaryTag = tag, trackStock = trackStock, stockQty = stock.toDoubleOrNull() ?: 0.0))
                        editing = null
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } }
        )
    }
}

// 10. Digital Menu Board & Self-Order QR
@Composable
fun DigitalMenuBoardTab(
    cfg: OutletConfig,
    onUpdate: ((OutletConfig) -> OutletConfig) -> Unit,
    onOpenDigitalMenuBoard: () -> Unit
) {
    var showCounterQr by remember { mutableStateOf(false) }
    val selfOrderEnabled = cfg.featureFlags["selfOrdering"] ?: true

    SettingSectionCard("Guest Self-Ordering (QR)", Icons.Rounded.QrCode2, accent = YoCrimson) {
        SettingSwitch(
            "Enable Guest Self-Ordering (QR)",
            selfOrderEnabled,
            { v -> onUpdate { it.copy(featureFlags = it.featureFlags + ("selfOrdering" to v)) } }
        )
        SettingSwitch(
            "Auto-Accept Self-Orders (Skip Approval)",
            cfg.selfOrderAutoAccept,
            { v -> onUpdate { it.copy(selfOrderAutoAccept = v) } }
        )
        SettingDropdown(
            "Guest Info Fields on Self-Order",
            cfg.selfOrderGuestFields,
            listOf("OPTIONAL", "REQUIRED", "HIDDEN"),
            { v -> onUpdate { it.copy(selfOrderGuestFields = v) } }
        )
        Button(
            onClick = { showCounterQr = true },
            colors = ButtonDefaults.buttonColors(containerColor = YoCrimson),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Download / Share Self-Order QR", fontWeight = FontWeight.ExtraBold)
        }
    }

    SettingSectionCard("Digital Menu Board", Icons.Rounded.MenuBook, accent = YoEmerald) {
        SettingSwitch("Enable Digital Menu Board", cfg.digitalMenuEnabled, { v -> onUpdate { it.copy(digitalMenuEnabled = v) } })
        SettingDropdown("Board Layout", cfg.digitalMenuLayout, listOf("GRID", "LIST", "CARDS"), { v -> onUpdate { it.copy(digitalMenuLayout = v) } })
        SettingSwitch("Show Dietary Tags (Veg / Non-Veg)", cfg.digitalMenuShowDietaryTags, { v -> onUpdate { it.copy(digitalMenuShowDietaryTags = v) } })
        Button(
            onClick = onOpenDigitalMenuBoard,
            colors = ButtonDefaults.buttonColors(containerColor = YoEmerald, contentColor = Color(0xFF042F1E)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Launch Digital Menu Board", fontWeight = FontWeight.ExtraBold)
        }
    }

    if (showCounterQr) {
        com.yopos.app.presentation.common.components.TableQrDialog(
            config = cfg,
            orgId = cfg.orgId,
            outletId = cfg.outletId,
            tableName = null,
            onDismiss = { showCounterQr = false }
        )
    }
}
