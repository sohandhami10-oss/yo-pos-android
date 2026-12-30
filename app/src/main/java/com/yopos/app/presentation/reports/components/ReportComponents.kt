package com.yopos.app.presentation.reports.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yopos.app.data.model.*
import com.yopos.app.domain.usecase.BusinessRules
import com.yopos.app.presentation.common.components.YoposCard
import com.yopos.app.presentation.common.theme.*
import java.util.Locale

private fun paymentMethodColor(method: String): Color = when (method.uppercase()) {
    "CASH" -> YoEmerald
    "UPI" -> YoCrimsonLight
    "CARD" -> YoBlue
    else -> YoWarning
}

@Composable
fun ReportKpiCard(
    label: String,
    value: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    subtitle: String? = null
) {
    YoposCard(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        containerColor = YoDarkSurface,
        borderColor = YoDarkLine,
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = YoDarkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = YoDarkText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
fun ReportSummaryGrid(
    report: AggregatedReport,
    currency: String,
    taxLabel: String,
    isWide: Boolean
) {
    val cards = remember(report, currency, taxLabel) {
        listOf(
            Triple("Total Revenue", BusinessRules.formatCurrency(report.grossRevenuePaise, currency), Icons.Rounded.AccountBalanceWallet to YoCrimson),
            Triple("Total Orders", report.totalOrders.toString(), Icons.Rounded.ReceiptLong to YoBlue),
            Triple("Avg Ticket Value", BusinessRules.formatCurrency(report.avgTicketPaise, currency), Icons.Rounded.TrendingUp to YoEmerald),
            Triple("Tax ($taxLabel)", BusinessRules.formatCurrency(report.totalTaxPaise, currency), Icons.Rounded.Percent to YoWarning),
            Triple("Discounts Given", BusinessRules.formatCurrency(report.totalDiscountPaise, currency), Icons.Rounded.LocalOffer to YoCrimsonLight),
            Triple("Net Sales", BusinessRules.formatCurrency(report.netSalesPaise, currency), Icons.Rounded.CurrencyRupee to YoEmerald)
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val cols = if (isWide) 3 else 2
        cards.chunked(cols).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                row.forEach { (label, value, iconColor) ->
                    ReportKpiCard(
                        label = label,
                        value = value,
                        icon = iconColor.first,
                        accent = iconColor.second,
                        modifier = Modifier.weight(1f)
                    )
                }
                repeat(cols - row.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }

        if (report.paymentWise.isNotEmpty()) {
            PaymentBreakdownCard(rows = report.paymentWise, currency = currency)
        }
    }
}

@Composable
fun ItemSalesHeader(
    sortColumn: ItemSortColumn,
    sortAscending: Boolean,
    totalCount: Int,
    onSortClick: (ItemSortColumn) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "SKU Report ($totalCount items)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = YoDarkText
            )
            Text(
                text = if (sortAscending) "Ascending" else "Descending",
                style = MaterialTheme.typography.labelSmall,
                color = YoDarkMuted
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ItemSortColumn.entries.forEach { col ->
                val active = sortColumn == col
                Surface(
                    onClick = { onSortClick(col) },
                    shape = RoundedCornerShape(999.dp),
                    color = if (active) YoCrimson else YoDarkSurfaceElevated,
                    border = if (active) null else BorderStroke(1.dp, YoDarkLine)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = col.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (active) Color.White else YoDarkMuted
                        )
                        if (active) {
                            Icon(
                                imageVector = if (sortAscending) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ItemSalesRowCard(
    row: ItemSalesRow,
    currency: String
) {
    YoposCard(
        shape = RoundedCornerShape(14.dp),
        containerColor = YoDarkSurface,
        borderColor = YoDarkLine,
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = row.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = YoDarkText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = YoDarkSurfaceElevated
                    ) {
                        Text(
                            text = row.itemCode,
                            style = MaterialTheme.typography.labelSmall,
                            color = YoCrimsonLight,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = row.category,
                        style = MaterialTheme.typography.labelSmall,
                        color = YoDarkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = BusinessRules.formatCurrency(row.netPaise, currency),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = YoEmerald
                )
                Text(
                    text = "Qty: ${row.qty}",
                    style = MaterialTheme.typography.labelSmall,
                    color = YoDarkText,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = YoDarkLine.copy(alpha = 0.6f))
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            MiniStat("Gross", BusinessRules.formatCurrency(row.grossPaise, currency), YoDarkText)
            MiniStat("Discount", "-${BusinessRules.formatCurrency(row.discountPaise, currency)}", YoWarning)
            MiniStat("Tax", BusinessRules.formatCurrency(row.taxPaise, currency), YoBlue)
        }
    }
}

@Composable
private fun MiniStat(label: String, value: String, color: Color) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = YoDarkMuted, fontSize = 10.sp)
        Text(value, style = MaterialTheme.typography.labelMedium, color = color, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun CategorySalesCard(
    row: CategorySalesRow,
    currency: String
) {
    val pct by animateFloatAsState(
        targetValue = (row.sharePercent / 100.0).toFloat().coerceIn(0f, 1f),
        animationSpec = tween(450),
        label = "catShare"
    )
    YoposCard(
        shape = RoundedCornerShape(14.dp),
        containerColor = YoDarkSurface,
        borderColor = YoDarkLine,
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(row.category, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = YoDarkText)
                Text(
                    "${row.qty} items sold • ${String.format(Locale.US, "%.1f%%", row.sharePercent)} share",
                    style = MaterialTheme.typography.labelSmall,
                    color = YoDarkMuted
                )
            }
            Text(
                text = BusinessRules.formatCurrency(row.netPaise, currency),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.ExtraBold,
                color = YoEmerald
            )
        }
        Spacer(Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(YoDarkSurfaceElevated)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(pct)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(999.dp))
                    .background(YoCrimson)
            )
        }
    }
}

@Composable
fun StaffPerfCard(
    row: StaffSalesRow,
    currency: String,
    maxRevenuePaise: Long
) {
    val ratio = if (maxRevenuePaise > 0L) (row.revenuePaise.toFloat() / maxRevenuePaise.toFloat()).coerceIn(0.04f, 1f) else 0f
    val animRatio by animateFloatAsState(ratio, animationSpec = tween(450), label = "staffRatio")
    YoposCard(
        shape = RoundedCornerShape(14.dp),
        containerColor = YoDarkSurface,
        borderColor = YoDarkLine,
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(YoBlue.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = row.staffName.take(1).uppercase(),
                    color = YoBlue,
                    fontWeight = FontWeight.ExtraBold,
                    style = MaterialTheme.typography.titleSmall
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(row.staffName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = YoDarkText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(BusinessRules.formatCurrency(row.revenuePaise, currency), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.ExtraBold, color = YoEmerald)
                }
                Text("${row.orderCount} orders handled", style = MaterialTheme.typography.labelSmall, color = YoDarkMuted)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(YoDarkSurfaceElevated)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(animRatio)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(999.dp))
                            .background(YoBlue)
                    )
                }
            }
        }
    }
}

@Composable
fun PaymentBreakdownCard(
    rows: List<PaymentBreakdownRow>,
    currency: String
) {
    YoposCard(
        shape = RoundedCornerShape(16.dp),
        containerColor = YoDarkSurface,
        borderColor = YoDarkLine,
        contentPadding = PaddingValues(16.dp)
    ) {
        Text(
            text = "Payment Method Breakdown",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = YoDarkText
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(YoDarkSurfaceElevated)
        ) {
            rows.forEach { p ->
                val w = (p.sharePercent / 100.0).toFloat().coerceAtLeast(0.02f)
                Box(
                    modifier = Modifier
                        .weight(w)
                        .fillMaxHeight()
                        .background(paymentMethodColor(p.method))
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            rows.forEach { p ->
                val color = paymentMethodColor(p.method)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(color)
                        )
                        Column {
                            Text(p.method, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = YoDarkText)
                            Text("${p.txnCount} txns", style = MaterialTheme.typography.labelSmall, color = YoDarkMuted)
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(BusinessRules.formatCurrency(p.amountPaise, currency), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold, color = YoDarkText)
                        Text(String.format(Locale.US, "%.1f%%", p.sharePercent), style = MaterialTheme.typography.labelSmall, color = color, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
fun HourlyPeakChart(
    rows: List<HourlySalesRow>,
    currency: String
) {
    val peak = rows.maxByOrNull { it.revenuePaise }
    val maxRev = (peak?.revenuePaise ?: 1L).coerceAtLeast(1L)

    YoposCard(
        shape = RoundedCornerShape(16.dp),
        containerColor = YoDarkSurface,
        borderColor = YoDarkLine,
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Hourly / Peak Time Analysis", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = YoDarkText)
                if (peak != null) {
                    Text(
                        "Peak: ${peak.label} (${BusinessRules.formatCurrency(peak.revenuePaise, currency)} • ${peak.orderCount} orders)",
                        style = MaterialTheme.typography.labelSmall,
                        color = YoEmerald
                    )
                }
            }
            Icon(Icons.Rounded.Schedule, contentDescription = null, tint = YoCrimsonLight)
        }
        Spacer(Modifier.height(16.dp))

        if (rows.isNotEmpty()) {
            val barColor = YoCrimson
            val peakColor = YoEmerald
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
            ) {
                val count = rows.size
                val slotW = size.width / count.coerceAtLeast(1)
                val barW = (slotW * 0.62f).coerceAtLeast(8f)
                rows.forEachIndexed { idx, r ->
                    val frac = (r.revenuePaise.toFloat() / maxRev.toFloat()).coerceIn(0.05f, 1f)
                    val barH = size.height * frac
                    val x = idx * slotW + (slotW - barW) / 2f
                    val y = size.height - barH
                    drawRoundRect(
                        color = if (r.hourOfDay == peak?.hourOfDay) peakColor else barColor,
                        topLeft = Offset(x, y),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(6f, 6f)
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                rows.forEach { r ->
                    Text(
                        text = r.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        color = if (r.hourOfDay == peak?.hourOfDay) YoEmerald else YoDarkMuted,
                        fontWeight = if (r.hourOfDay == peak?.hourOfDay) FontWeight.Bold else FontWeight.Normal,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                        maxLines = 1
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = YoDarkLine.copy(alpha = 0.6f))
            Spacer(Modifier.height(8.dp))
            rows.sortedByDescending { it.revenuePaise }.take(6).forEach { r ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("${r.label}  (${r.orderCount} orders)", style = MaterialTheme.typography.bodySmall, color = YoDarkMuted)
                    Text(BusinessRules.formatCurrency(r.revenuePaise, currency), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = YoDarkText)
                }
            }
        }
    }
}

@Composable
fun TaxBreakdownCard(
    tax: TaxReportRow,
    currency: String,
    splitHalf: Boolean
) {
    YoposCard(
        shape = RoundedCornerShape(16.dp),
        containerColor = YoDarkSurface,
        borderColor = YoDarkLine,
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Tax Summary (${tax.taxLabel})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = YoDarkText)
            Surface(shape = RoundedCornerShape(999.dp), color = YoWarning.copy(alpha = 0.16f)) {
                Text(
                    text = if (splitHalf) "CGST / SGST Split" else "Single Slab",
                    style = MaterialTheme.typography.labelSmall,
                    color = YoWarning,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        TaxRow("Taxable Amount", BusinessRules.formatCurrency(tax.taxablePaise, currency), YoDarkText)
        Spacer(Modifier.height(8.dp))
        TaxRow("Total ${tax.taxLabel} Collected", BusinessRules.formatCurrency(tax.taxPaise, currency), YoEmerald, bold = true)
        if (splitHalf) {
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = YoDarkLine.copy(alpha = 0.6f))
            Spacer(Modifier.height(10.dp))
            TaxRow("CGST (50%)", BusinessRules.formatCurrency(tax.cgstPaise, currency), YoBlue)
            Spacer(Modifier.height(6.dp))
            TaxRow("SGST (50%)", BusinessRules.formatCurrency(tax.sgstPaise, currency), YoBlue)
        }
    }
}

@Composable
private fun TaxRow(label: String, value: String, color: Color, bold: Boolean = false) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = YoDarkMuted, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
        Text(value, style = MaterialTheme.typography.titleSmall, color = color, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
fun OutletComparisonCard(
    rows: List<OutletComparisonRow>,
    currency: String
) {
    val maxRev = (rows.maxOfOrNull { it.revenuePaise } ?: 1L).coerceAtLeast(1L)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        rows.forEachIndexed { idx, r ->
            val frac by animateFloatAsState(
                targetValue = (r.revenuePaise.toFloat() / maxRev.toFloat()).coerceIn(0.03f, 1f),
                animationSpec = tween(450),
                label = "outletRev"
            )
            YoposCard(
                shape = RoundedCornerShape(14.dp),
                containerColor = YoDarkSurface,
                borderColor = if (idx == 0) YoEmerald.copy(alpha = 0.55f) else YoDarkLine,
                contentPadding = PaddingValues(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = r.outletName.ifBlank { r.outletId },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = YoDarkText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (idx == 0) {
                                Surface(shape = RoundedCornerShape(6.dp), color = YoEmerald.copy(alpha = 0.16f)) {
                                    Text("TOP", style = MaterialTheme.typography.labelSmall, color = YoEmerald, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                }
                            }
                        }
                        Text("${r.orderCount} paid orders", style = MaterialTheme.typography.labelSmall, color = YoDarkMuted)
                    }
                    Text(
                        text = BusinessRules.formatCurrency(r.revenuePaise, currency),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = YoEmerald
                    )
                }
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(YoDarkSurfaceElevated)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(frac)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (idx == 0) YoEmerald else YoCrimson)
                    )
                }
            }
        }
    }
}

@Composable
fun SavedPresetChip(
    preset: SavedReportPreset,
    onApply: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = YoDarkSurfaceElevated,
        border = BorderStroke(1.dp, YoDarkLine)
    ) {
        Row(
            modifier = Modifier
                .clickable(onClick = onApply)
                .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Rounded.Bookmark, contentDescription = null, tint = YoCrimsonLight, modifier = Modifier.size(14.dp))
            Text(preset.name, style = MaterialTheme.typography.labelSmall, color = YoDarkText, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Icon(
                Icons.Rounded.Close,
                contentDescription = "Delete preset",
                tint = YoDarkMuted,
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDelete)
                    .padding(1.dp)
            )
        }
    }
}
