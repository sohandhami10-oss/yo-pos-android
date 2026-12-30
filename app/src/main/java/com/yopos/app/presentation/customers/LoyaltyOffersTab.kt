package com.yopos.app.presentation.customers

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.yopos.app.data.model.CustomerSegment
import com.yopos.app.data.model.LoyaltyCampaign
import com.yopos.app.data.model.PersonalizedOffer
import com.yopos.app.domain.usecase.BusinessRules
import com.yopos.app.presentation.common.theme.*
import com.yopos.app.presentation.settings.SettingDropdown
import com.yopos.app.presentation.settings.SettingTextField

@Composable
fun LoyaltyOffersView(
    segmentCounts: Map<CustomerSegment, Int>,
    personalizedOffers: List<PersonalizedOffer>,
    campaigns: List<LoyaltyCampaign>,
    currency: String,
    onSaveCampaign: (LoyaltyCampaign) -> Unit,
    onDeleteCampaign: (String) -> Unit
) {
    val context = LocalContext.current
    var showCreateCampaign by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 84.dp)
    ) {
        // Segment Dashboard
        item {
            Text("Customer Segments", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = YoDarkText)
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(CustomerSegment.entries) { seg ->
                    val color = Color(seg.colorHex)
                    val count = segmentCounts[seg] ?: 0
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = color.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, color.copy(alpha = 0.45f)),
                        modifier = Modifier.width(120.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(count.toString(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, color = color)
                            Text(seg.label, style = MaterialTheme.typography.labelSmall, color = YoDarkText, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // Manual Campaigns header
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Campaigns (${campaigns.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = YoDarkText)
                Button(
                    onClick = { showCreateCampaign = true },
                    colors = ButtonDefaults.buttonColors(containerColor = YoCrimson),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("New Campaign")
                }
            }
        }

        items(campaigns, key = { it.id }) { camp ->
            val segColor = Color(camp.targetSegment.colorHex)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = YoDarkSurface,
                border = BorderStroke(1.dp, if (camp.active) segColor.copy(alpha = 0.5f) else YoDarkLine),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(modifier = Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("${camp.title} (${camp.code})", fontWeight = FontWeight.Bold, color = YoDarkText)
                        Text(
                            "${camp.targetSegment.label} • ${if (camp.discountType == "PERCENT") "${camp.discountValue}%" else "$currency${camp.discountValue}"} • ${camp.redemptions} redeemed",
                            style = MaterialTheme.typography.labelSmall,
                            color = YoDarkMuted
                        )
                        if (camp.revenueGeneratedPaise > 0) {
                            Text("Revenue: ${BusinessRules.formatCurrency(camp.revenueGeneratedPaise, currency)}", style = MaterialTheme.typography.labelSmall, color = YoEmerald, fontWeight = FontWeight.Bold)
                        }
                    }
                    IconButton(onClick = { onDeleteCampaign(camp.id) }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = YoError)
                    }
                }
            }
        }

        // Auto-Generated Personalized Offers
        item {
            Spacer(Modifier.height(6.dp))
            Text("Auto-Generated Personalized Offers (${personalizedOffers.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = YoDarkText)
        }

        items(personalizedOffers, key = { it.id }) { offer ->
            val segColor = Color(offer.segment.colorHex)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = YoDarkSurface,
                border = BorderStroke(1.dp, YoDarkLine),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Surface(shape = RoundedCornerShape(6.dp), color = segColor.copy(alpha = 0.16f)) {
                                Text(offer.segment.label, style = MaterialTheme.typography.labelSmall, color = segColor, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                            }
                            Text(offer.discountLabel, style = MaterialTheme.typography.labelSmall, color = YoEmerald, fontWeight = FontWeight.ExtraBold)
                        }
                        Text("${offer.customerName} — ${offer.headline}", fontWeight = FontWeight.Bold, color = YoDarkText)
                        Text("${offer.subtitle} • Code: ${offer.promoCode}", style = MaterialTheme.typography.bodySmall, color = YoDarkMuted)
                    }
                    IconButton(onClick = {
                        val txt = "Hi ${offer.customerName}! ${offer.headline}\n${offer.subtitle}\nUse code: ${offer.promoCode}"
                        runCatching {
                            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, txt)
                            }, "Send Personalized Offer"))
                        }
                    }) {
                        Icon(Icons.Rounded.Share, contentDescription = "Share offer", tint = YoEmerald)
                    }
                }
            }
        }
    }

    if (showCreateCampaign) {
        var title by remember { mutableStateOf("") }
        var code by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        var seg by remember { mutableStateOf(CustomerSegment.AT_RISK) }
        var discType by remember { mutableStateOf("PERCENT") }
        var discVal by remember { mutableStateOf("15") }
        var minOrd by remember { mutableStateOf("300") }

        AlertDialog(
            onDismissRequest = { showCreateCampaign = false },
            containerColor = YoDarkSurface,
            title = { Text("Create Loyalty Campaign", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingTextField("Campaign Title *", title, { title = it })
                    SettingTextField("Promo Code *", code, { code = it.uppercase() })
                    SettingTextField("Description", desc, { desc = it })
                    SettingDropdown("Target Segment", seg.label, CustomerSegment.entries.map { it.label }, { lbl ->
                        seg = CustomerSegment.entries.firstOrNull { it.label == lbl } ?: CustomerSegment.REGULAR
                    })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SettingDropdown("Type", discType, listOf("PERCENT", "FLAT"), { discType = it }, modifier = Modifier.weight(1f))
                        SettingTextField("Value", discVal, { discVal = it }, keyboardType = KeyboardType.Decimal, modifier = Modifier.weight(1f))
                    }
                    SettingTextField("Min Order ($currency)", minOrd, { minOrd = it }, keyboardType = KeyboardType.Decimal)
                }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = YoCrimson),
                    onClick = {
                        if (title.isNotBlank() && code.isNotBlank()) {
                            onSaveCampaign(
                                LoyaltyCampaign(
                                    title = title,
                                    code = code,
                                    description = desc,
                                    targetSegment = seg,
                                    discountType = discType,
                                    discountValue = discVal.toDoubleOrNull() ?: 10.0,
                                    minOrderRupees = minOrd.toDoubleOrNull() ?: 0.0
                                )
                            )
                            showCreateCampaign = false
                        }
                    }
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateCampaign = false }) { Text("Cancel") } }
        )
    }
}
