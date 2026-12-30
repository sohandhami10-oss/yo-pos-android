package com.yopos.app.presentation.reports

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yopos.app.data.model.ReportPreset
import com.yopos.app.data.model.ReportSectionTab
import com.yopos.app.domain.model.OutletConfig
import com.yopos.app.presentation.common.components.YoposChip
import com.yopos.app.presentation.common.components.YoposEmptyState
import com.yopos.app.presentation.common.components.YoposShimmer
import com.yopos.app.presentation.common.theme.*
import com.yopos.app.presentation.reports.components.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen(
    orgId: String,
    outletId: String,
    config: OutletConfig,
    isSuperAdmin: Boolean = false,
    viewModel: ReportsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val configUi = LocalConfiguration.current
    val isWide = configUi.screenWidthDp >= 720

    var showDatePicker by remember { mutableStateOf(false) }
    var showSavePresetDialog by remember { mutableStateOf(false) }
    var presetNameInput by remember { mutableStateOf("") }

    LaunchedEffect(orgId, outletId, isSuperAdmin, config) {
        viewModel.bind(orgId, outletId, config, isSuperAdmin)
    }

    val visibleTabs = remember(state.isSuperAdmin) {
        if (state.isSuperAdmin) ReportSectionTab.entries
        else ReportSectionTab.entries.filterNot { it == ReportSectionTab.OUTLETS }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(YoDarkBackground)
    ) {
        // Sticky header & filters
        Surface(
            color = YoDarkSurface,
            border = BorderStroke(1.dp, YoDarkLine.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Enterprise Reports & Item-wise Sales",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = YoDarkText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = state.rangeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = YoCrimsonLight,
                                fontWeight = FontWeight.Bold
                            )
                            if (state.isOfflineFallback) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = YoWarning.copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        text = "Offline Cache",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = YoWarning,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                    if (state.isExporting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = YoCrimson
                        )
                    }
                }

                // Download & Export Actions Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ExportActionButton("Download PDF", Icons.Rounded.Download, YoCrimson) {
                        viewModel.downloadPdf(context, config)
                    }
                    ExportActionButton("Download Excel", Icons.Rounded.GridOn, YoBlue) {
                        viewModel.downloadXlsx(context, config)
                    }
                    ExportActionButton("Download CSV", Icons.Rounded.TableChart, YoEmerald) {
                        viewModel.downloadCsv(context, config)
                    }
                    ExportActionButton("Print PDF", Icons.Rounded.Print, YoCrimsonLight) {
                        viewModel.printPdf(context, config)
                    }
                    ExportActionButton("Share PDF", Icons.Rounded.Share, YoEmerald) {
                        viewModel.sharePdf(context, config)
                    }
                    ExportActionButton("Share Excel", Icons.Rounded.IosShare, YoBlue) {
                        viewModel.exportXlsx(context, config)
                    }
                    ExportActionButton("Save Preset", Icons.Rounded.BookmarkAdd, YoWarning) {
                        presetNameInput = "${state.rangeLabel} View"
                        showSavePresetDialog = true
                    }
                }

                // One-tap Open banner after saving report to Downloads/YO_POS/
                state.lastSavedExport?.let { saved ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = YoEmerald.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, YoEmerald.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = YoEmerald, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Saved: ${saved.displayPath}",
                                style = MaterialTheme.typography.labelSmall,
                                color = YoDarkText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = { ReportsExportHelper.openExportedFile(context, saved) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text("Open", color = YoEmerald, fontWeight = FontWeight.Bold)
                            }
                            IconButton(
                                onClick = viewModel::dismissSavedExport,
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "Dismiss", tint = YoDarkMuted, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                // Date Preset Chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ReportPreset.entries.forEach { preset ->
                        YoposChip(
                            label = preset.label,
                            selected = state.preset == preset,
                            leadingIcon = if (preset == ReportPreset.CUSTOM) Icons.Rounded.DateRange else null,
                            onClick = {
                                if (preset == ReportPreset.CUSTOM) {
                                    showDatePicker = true
                                } else {
                                    viewModel.selectPreset(preset)
                                }
                            }
                        )
                    }
                }

                // Saved Presets Strip
                if (state.savedPresets.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Saved:",
                            style = MaterialTheme.typography.labelSmall,
                            color = YoDarkMuted
                        )
                        state.savedPresets.forEach { sp ->
                            SavedPresetChip(
                                preset = sp,
                                onApply = { viewModel.applySavedPreset(sp) },
                                onDelete = { viewModel.deleteSavedPreset(sp.id) }
                            )
                        }
                    }
                }

                // Search Box
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = viewModel::updateSearchQuery,
                    placeholder = { Text("Search item code, name, or category...", style = MaterialTheme.typography.bodySmall) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    trailingIcon = if (state.searchQuery.isNotEmpty()) {
                        {
                            IconButton(onClick = { viewModel.updateSearchQuery("") }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search", modifier = Modifier.size(18.dp))
                            }
                        }
                    } else null,
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = YoCrimson,
                        unfocusedBorderColor = YoDarkLine,
                        focusedContainerColor = YoDarkSurfaceElevated,
                        unfocusedContainerColor = YoDarkBackground.copy(alpha = 0.7f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                // Section Tabs
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    visibleTabs.forEach { tab ->
                        val selected = state.activeTab == tab
                        Surface(
                            onClick = { viewModel.selectTab(tab) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) YoCrimson.copy(alpha = 0.2f) else Color.Transparent,
                            border = BorderStroke(
                                1.dp,
                                if (selected) YoCrimson else YoDarkLine
                            )
                        ) {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
                                color = if (selected) YoCrimsonLight else YoDarkMuted,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }
        }

        // Body with Pull to Refresh
        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = viewModel::refresh,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            when {
                state.isLoading -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            YoposShimmer(modifier = Modifier.weight(1f), height = 88.dp)
                            YoposShimmer(modifier = Modifier.weight(1f), height = 88.dp)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            YoposShimmer(modifier = Modifier.weight(1f), height = 88.dp)
                            YoposShimmer(modifier = Modifier.weight(1f), height = 88.dp)
                        }
                        YoposShimmer(height = 140.dp)
                        YoposShimmer(height = 96.dp)
                    }
                }

                !state.errorMessage.isNullOrBlank() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        YoposEmptyState(
                            icon = Icons.Rounded.ErrorOutline,
                            title = "Could not load report",
                            subtitle = state.errorMessage.orEmpty(),
                            actionLabel = "Retry",
                            onAction = viewModel::refresh
                        )
                    }
                }

                state.report.totalOrders == 0 && state.activeTab != ReportSectionTab.OUTLETS -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        YoposEmptyState(
                            icon = Icons.Rounded.Assessment,
                            title = "No paid sales in this range",
                            subtitle = "Try selecting another date preset or pulling down to refresh.",
                            actionLabel = "Load Last 30 Days",
                            onAction = { viewModel.selectPreset(ReportPreset.LAST_30D) }
                        )
                    }
                }

                else -> {
                    AnimatedContent(
                        targetState = state.activeTab,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "reportTab"
                    ) { tab ->
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            when (tab) {
                                ReportSectionTab.SUMMARY -> {
                                    item {
                                        ReportSummaryGrid(
                                            report = state.report,
                                            currency = config.currency,
                                            taxLabel = config.taxLabel.ifBlank { "GST" },
                                            isWide = isWide
                                        )
                                    }
                                    if (state.report.hourlyWise.isNotEmpty()) {
                                        item {
                                            HourlyPeakChart(rows = state.report.hourlyWise, currency = config.currency)
                                        }
                                    }
                                    item {
                                        TaxBreakdownCard(
                                            tax = state.report.taxSummary,
                                            currency = config.currency,
                                            splitHalf = config.splitTaxHalf
                                        )
                                    }
                                }

                                ReportSectionTab.ITEMS -> {
                                    val itemsList = state.filteredSortedItems
                                    item {
                                        ItemSalesHeader(
                                            sortColumn = state.sortColumn,
                                            sortAscending = state.sortAscending,
                                            totalCount = itemsList.size,
                                            onSortClick = viewModel::toggleSort
                                        )
                                    }
                                    if (itemsList.isEmpty()) {
                                        item {
                                            YoposEmptyState(
                                                icon = Icons.Rounded.SearchOff,
                                                title = "No matching items",
                                                subtitle = "No SKUs match \"${state.searchQuery}\"."
                                            )
                                        }
                                    } else {
                                        items(itemsList, key = { "${it.itemCode}_${it.name}_${it.category}" }) { row ->
                                            ItemSalesRowCard(row = row, currency = config.currency)
                                        }
                                    }
                                }

                                ReportSectionTab.CATEGORIES -> {
                                    val cats = state.filteredCategories
                                    if (cats.isEmpty()) {
                                        item {
                                            YoposEmptyState(
                                                icon = Icons.Rounded.Category,
                                                title = "No category data",
                                                subtitle = "Try clearing the search box."
                                            )
                                        }
                                    } else {
                                        items(cats, key = { it.category }) { row ->
                                            CategorySalesCard(row = row, currency = config.currency)
                                        }
                                    }
                                }

                                ReportSectionTab.STAFF -> {
                                    val maxStaffRev = state.report.staffWise.maxOfOrNull { it.revenuePaise } ?: 1L
                                    items(state.report.staffWise, key = { it.staffName }) { row ->
                                        StaffPerfCard(row = row, currency = config.currency, maxRevenuePaise = maxStaffRev)
                                    }
                                }

                                ReportSectionTab.PAYMENTS -> {
                                    item {
                                        PaymentBreakdownCard(rows = state.report.paymentWise, currency = config.currency)
                                    }
                                }

                                ReportSectionTab.HOURLY -> {
                                    item {
                                        HourlyPeakChart(rows = state.report.hourlyWise, currency = config.currency)
                                    }
                                }

                                ReportSectionTab.TAX -> {
                                    item {
                                        TaxBreakdownCard(
                                            tax = state.report.taxSummary,
                                            currency = config.currency,
                                            splitHalf = config.splitTaxHalf
                                        )
                                    }
                                }

                                ReportSectionTab.OUTLETS -> {
                                    if (state.outletComparisons.isEmpty()) {
                                        item {
                                            YoposEmptyState(
                                                icon = Icons.Rounded.Store,
                                                title = "No outlet comparison data",
                                                subtitle = "No multi-outlet sales found for this range."
                                            )
                                        }
                                    } else {
                                        item {
                                            OutletComparisonCard(
                                                rows = state.outletComparisons,
                                                currency = config.currency
                                            )
                                        }
                                    }
                                }
                            }
                            item { Spacer(Modifier.height(24.dp)) }
                        }
                    }
                }
            }
        }
    }

    // Custom Date Range Picker Dialog
    if (showDatePicker) {
        val dateRangeState = rememberDateRangePickerState(
            initialSelectedStartDateMillis = state.customStartMs,
            initialSelectedEndDateMillis = state.customEndMs
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val s = dateRangeState.selectedStartDateMillis
                        val e = dateRangeState.selectedEndDateMillis ?: s
                        if (s != null && e != null) {
                            viewModel.setCustomRange(s, e)
                        }
                        showDatePicker = false
                    }
                ) {
                    Text("Apply", color = YoCrimson, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancel", color = YoDarkMuted)
                }
            }
        ) {
            DateRangePicker(
                state = dateRangeState,
                title = {
                    Text(
                        text = "Select Date Range (From - To)",
                        modifier = Modifier.padding(start = 20.dp, top = 16.dp),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                },
                modifier = Modifier.heightIn(max = 460.dp)
            )
        }
    }

    // Save Preset Dialog
    if (showSavePresetDialog) {
        AlertDialog(
            onDismissRequest = { showSavePresetDialog = false },
            containerColor = YoDarkSurface,
            title = { Text("Save Report Preset", fontWeight = FontWeight.Bold, color = YoDarkText) },
            text = {
                OutlinedTextField(
                    value = presetNameInput,
                    onValueChange = { presetNameInput = it },
                    label = { Text("Preset Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.saveCurrentPreset(presetNameInput)
                        showSavePresetDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = YoCrimson)
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSavePresetDialog = false }) {
                    Text("Cancel", color = YoDarkMuted)
                }
            }
        )
    }
}

@Composable
private fun ExportActionButton(
    label: String,
    icon: ImageVector,
    color: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = color,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}
