package com.yopos.app.presentation.superadmin

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.yopos.app.data.model.Organization
import com.yopos.app.presentation.common.theme.YoEmerald
import com.yopos.app.presentation.settings.*

@Composable
fun OrgSettingsScreen(
    org: Organization,
    isBusy: Boolean,
    onSave: (Organization) -> Unit
) {
    var draft by remember(org) { mutableStateOf(org) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SuperAdminHeader("Organization Settings", "Global chain defaults saved to organizations/${org.orgId}")

        SettingSectionCard("Chain Branding & Identity", Icons.Rounded.Domain, accent = SaPurpleLight) {
            if (draft.logoUrl.isNotBlank()) {
                Surface(shape = RoundedCornerShape(14.dp), color = Color.White, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    AsyncImage(
                        model = draft.logoUrl,
                        contentDescription = "Chain Logo",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(84.dp).padding(8.dp)
                    )
                }
            }
            SettingTextField("Organization Name *", draft.name, { draft = draft.copy(name = it) }, isError = draft.name.isBlank())
            SettingTextField("Global Logo URL (https://...)", draft.logoUrl, { draft = draft.copy(logoUrl = it) })
            SettingTextField("Default GSTIN / Tax ID", draft.defaultGstin, { draft = draft.copy(defaultGstin = it) })
            SettingColorPicker("Primary Color (Hex)", draft.primaryColor) { draft = draft.copy(primaryColor = it) }
            SettingColorPicker("Accent Color (Hex)", draft.accentColor) { draft = draft.copy(accentColor = it) }
        }

        SettingSectionCard("Currency, Region & Tax Defaults", Icons.Rounded.Public, accent = YoEmerald) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingDropdown("Currency Symbol", draft.currencySymbol, listOf("₹", "रू", "Rs.", "$", "SAR", "AED"), { draft = draft.copy(currencySymbol = it) }, modifier = Modifier.weight(1f))
                SettingDropdown("ISO Code", draft.currencyCode, listOf("INR", "NPR", "USD", "SAR", "AED"), { draft = draft.copy(currencyCode = it) }, modifier = Modifier.weight(1f))
            }
            SettingDropdown("Time Zone", draft.timeZone, listOf("Asia/Kolkata", "Asia/Kathmandu", "Asia/Riyadh", "Asia/Dubai", "UTC"), { draft = draft.copy(timeZone = it) })
            SettingDropdown("Time Format", draft.timeFormat, listOf("12h", "24h"), { draft = draft.copy(timeFormat = it) })
            SettingSwitch("Default Tax Inclusive", draft.taxInclusive, { draft = draft.copy(taxInclusive = it) })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingTextField("Default GST %", draft.defaultGstPercent.toString(), { draft = draft.copy(defaultGstPercent = it.toDoubleOrNull() ?: 5.0) }, keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                SettingTextField("Invoice Prefix", draft.invoicePrefix, { draft = draft.copy(invoicePrefix = it) }, modifier = Modifier.weight(1f))
            }
        }

        Button(
            onClick = { onSave(draft) },
            enabled = !isBusy && draft.name.isNotBlank(),
            colors = ButtonDefaults.buttonColors(containerColor = SaPurple, contentColor = Color.White),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().height(50.dp)
        ) {
            if (isBusy) CircularProgressIndicator(color = Color.White, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            else {
                Icon(Icons.Rounded.Save, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Save Organization Settings", fontWeight = FontWeight.ExtraBold)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
