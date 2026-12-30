package com.yopos.app.presentation.reports

import android.content.Context
import android.widget.Toast
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yopos.app.data.model.*
import com.yopos.app.data.repository.AdminAndStaffRepository
import com.yopos.app.data.repository.AnalyticsRepository
import com.yopos.app.data.repository.PosRepository
import com.yopos.app.domain.model.BillStatus
import com.yopos.app.domain.model.OutletConfig
import com.yopos.app.domain.usecase.reports.AggregateReportsUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import javax.inject.Inject

data class ReportsUiState(
    val preset: ReportPreset = ReportPreset.TODAY,
    val customStartMs: Long = defaultStartOfTodayMs(),
    val customEndMs: Long = System.currentTimeMillis(),
    val rangeLabel: String = ReportPreset.TODAY.label,
    val activeTab: ReportSectionTab = ReportSectionTab.SUMMARY,
    val searchQuery: String = "",
    val sortColumn: ItemSortColumn = ItemSortColumn.NET_SALES,
    val sortAscending: Boolean = false,
    val savedPresets: List<SavedReportPreset> = emptyList(),
    val report: AggregatedReport = AggregatedReport(),
    val outletComparisons: List<OutletComparisonRow> = emptyList(),
    val isSuperAdmin: Boolean = false,
    val isOfflineFallback: Boolean = false,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val isExporting: Boolean = false,
    val lastSavedExport: ExportResult? = null,
    val errorMessage: String? = null
) {
    val filteredSortedItems: List<ItemSalesRow>
        get() {
            val q = searchQuery.trim().lowercase(Locale.US)
            val filtered = if (q.isEmpty()) {
                report.itemWise
            } else {
                report.itemWise.filter {
                    it.name.lowercase(Locale.US).contains(q) ||
                        it.itemCode.lowercase(Locale.US).contains(q) ||
                        it.category.lowercase(Locale.US).contains(q)
                }
            }
            val sorted = when (sortColumn) {
                ItemSortColumn.NET_SALES -> filtered.sortedBy { it.netPaise }
                ItemSortColumn.QTY -> filtered.sortedBy { it.qty }
                ItemSortColumn.GROSS -> filtered.sortedBy { it.grossPaise }
                ItemSortColumn.NAME -> filtered.sortedBy { it.name.lowercase(Locale.US) }
            }
            return if (sortAscending) sorted else sorted.reversed()
        }

    val filteredCategories: List<CategorySalesRow>
        get() {
            val q = searchQuery.trim().lowercase(Locale.US)
            return if (q.isEmpty()) report.categoryWise
            else report.categoryWise.filter { it.category.lowercase(Locale.US).contains(q) }
        }
}

private fun defaultStartOfTodayMs(): Long {
    val cal = Calendar.getInstance()
    cal.set(Calendar.HOUR_OF_DAY, 0)
    cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
    return cal.timeInMillis
}

@HiltViewModel
class ReportsViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val analyticsRepo: AnalyticsRepository,
    private val posRepo: PosRepository,
    private val adminRepo: AdminAndStaffRepository,
    private val aggregateReportsUseCase: AggregateReportsUseCase
) : ViewModel() {

    private val prefs by lazy {
        appContext.getSharedPreferences("yopos_report_presets", Context.MODE_PRIVATE)
    }

    private val _uiState = MutableStateFlow(ReportsUiState(savedPresets = loadSavedPresets()))
    val uiState: StateFlow<ReportsUiState> = _uiState.asStateFlow()

    private var currentOrgId = "default_org"
    private var currentOutletId = ""
    private var currentConfig = OutletConfig()
    private var hasBound = false
    private var loadJob: Job? = null

    fun dismissSavedExport() {
        _uiState.update { it.copy(lastSavedExport = null) }
    }

    fun bind(orgId: String, outletId: String, config: OutletConfig, isSuperAdmin: Boolean) {
        val changed = !hasBound || currentOrgId != orgId || currentOutletId != outletId || _uiState.value.isSuperAdmin != isSuperAdmin
        currentOrgId = orgId
        currentOutletId = outletId
        currentConfig = config
        if (!changed) return
        hasBound = true
        _uiState.update { it.copy(isSuperAdmin = isSuperAdmin) }
        loadReport(isRefresh = false)
    }

    fun selectPreset(preset: ReportPreset) {
        _uiState.update { it.copy(preset = preset) }
        if (preset != ReportPreset.CUSTOM) {
            loadReport(isRefresh = false)
        }
    }

    fun setCustomRange(startMs: Long, endMs: Long) {
        val s = minOf(startMs, endMs)
        val e = maxOf(startMs, endMs)
        val cal = Calendar.getInstance().apply {
            timeInMillis = e
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }
        val startCal = Calendar.getInstance().apply {
            timeInMillis = s
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        _uiState.update {
            it.copy(
                preset = ReportPreset.CUSTOM,
                customStartMs = startCal.timeInMillis,
                customEndMs = cal.timeInMillis
            )
        }
        loadReport(isRefresh = false)
    }

    fun selectTab(tab: ReportSectionTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun toggleSort(column: ItemSortColumn) {
        _uiState.update { st ->
            if (st.sortColumn == column) st.copy(sortAscending = !st.sortAscending)
            else st.copy(sortColumn = column, sortAscending = column == ItemSortColumn.NAME)
        }
    }

    fun saveCurrentPreset(name: String) {
        val clean = name.trim()
        if (clean.isBlank()) return
        val st = _uiState.value
        val newPreset = SavedReportPreset(
            id = UUID.randomUUID().toString(),
            name = clean,
            preset = st.preset,
            customStartMs = st.customStartMs,
            customEndMs = st.customEndMs,
            searchQuery = st.searchQuery
        )
        val updated = (listOf(newPreset) + st.savedPresets).take(12)
        persistSavedPresets(updated)
        _uiState.update { it.copy(savedPresets = updated) }
        Toast.makeText(appContext, "Saved preset \"$clean\"", Toast.LENGTH_SHORT).show()
    }

    fun applySavedPreset(preset: SavedReportPreset) {
        _uiState.update {
            it.copy(
                preset = preset.preset,
                customStartMs = if (preset.customStartMs > 0L) preset.customStartMs else it.customStartMs,
                customEndMs = if (preset.customEndMs > 0L) preset.customEndMs else it.customEndMs,
                searchQuery = preset.searchQuery
            )
        }
        loadReport(isRefresh = false)
    }

    fun deleteSavedPreset(id: String) {
        val updated = _uiState.value.savedPresets.filterNot { it.id == id }
        persistSavedPresets(updated)
        _uiState.update { it.copy(savedPresets = updated) }
    }

    fun refresh() {
        loadReport(isRefresh = true)
    }

    private fun loadReport(isRefresh: Boolean) {
        val st = _uiState.value
        val (startMs, endMs) = boundsFor(st.preset, st.customStartMs, st.customEndMs)
        val label = formatRangeLabel(st.preset, startMs, endMs)

        _uiState.update {
            it.copy(
                rangeLabel = label,
                isLoading = !isRefresh,
                isRefreshing = isRefresh,
                errorMessage = null
            )
        }

        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            try {
                var offlineFallback = false
                var invoices = analyticsRepo.fetchInvoicesInRange(currentOrgId, currentOutletId, startMs, endMs)
                if (invoices.isEmpty()) {
                    val cached = runCatching {
                        posRepo.observeRecentInvoices(currentOutletId).first()
                    }.getOrDefault(emptyList())
                        .filter { it.timestampMs in startMs..endMs }
                    if (cached.isNotEmpty()) {
                        invoices = cached
                        offlineFallback = true
                    }
                }

                // Heavy aggregation off main thread for smooth 60fps UI
                val aggregated = withContext(Dispatchers.Default) {
                    aggregateReportsUseCase(invoices, currentConfig)
                }

                // Fetch multi-outlet comparisons in parallel instead of sequential N+1
                val outletRows = if (st.isSuperAdmin) {
                    runCatching {
                        val outlets = adminRepo.observeAllOrgOutlets(currentOrgId).first()
                        coroutineScope {
                            outlets.map { o ->
                                async(Dispatchers.IO) {
                                    val oInvs = analyticsRepo.fetchInvoicesInRange(currentOrgId, o.outletId, startMs, endMs)
                                        .filter { it.status == BillStatus.PAID || it.status == BillStatus.PARTIALLY_PAID }
                                    OutletComparisonRow(
                                        outletId = o.outletId,
                                        outletName = o.name.ifBlank { o.outletId },
                                        orderCount = oInvs.size,
                                        revenuePaise = oInvs.sumOf { it.grandTotalPaise }
                                    )
                                }
                            }.awaitAll().sortedByDescending { it.revenuePaise }
                        }
                    }.getOrDefault(emptyList())
                } else {
                    emptyList()
                }

                _uiState.update {
                    it.copy(
                        report = aggregated,
                        outletComparisons = outletRows,
                        isOfflineFallback = offlineFallback,
                        isLoading = false,
                        isRefreshing = false
                    )
                }
            } catch (t: kotlinx.coroutines.CancellationException) {
                throw t
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        errorMessage = t.message ?: "Failed to load report"
                    )
                }
            }
        }
    }

    fun exportCsv(context: Context, config: OutletConfig) {
        val st = _uiState.value
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true) }
            ReportsExportHelper.exportCsv(context, config, st.rangeLabel, st.report)
            _uiState.update { it.copy(isExporting = false) }
        }
    }

    fun exportXlsx(context: Context, config: OutletConfig) {
        val st = _uiState.value
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true) }
            ReportsExportHelper.exportXlsx(context, config, st.rangeLabel, st.report)
            _uiState.update { it.copy(isExporting = false) }
        }
    }

    fun sharePdf(context: Context, config: OutletConfig) {
        val st = _uiState.value
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true) }
            ReportsExportHelper.sharePdfReport(context, config, st.rangeLabel, st.report)
            _uiState.update { it.copy(isExporting = false) }
        }
    }

    fun downloadPdf(context: Context, config: OutletConfig) {
        val st = _uiState.value
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true) }
            val res = ReportsExportHelper.downloadPdfReport(context, config, st.rangeLabel, st.report)
            _uiState.update { it.copy(isExporting = false, lastSavedExport = res.getOrNull()) }
            res.onSuccess {
                Toast.makeText(context, "Saved PDF: ${it.displayPath}", Toast.LENGTH_LONG).show()
            }.onFailure {
                Toast.makeText(context, "PDF download failed: ${it.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun downloadXlsx(context: Context, config: OutletConfig) {
        val st = _uiState.value
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true) }
            val res = ReportsExportHelper.downloadXlsx(context, config, st.rangeLabel, st.report)
            _uiState.update { it.copy(isExporting = false, lastSavedExport = res.getOrNull()) }
            res.onSuccess {
                Toast.makeText(context, "Saved Excel: ${it.displayPath}", Toast.LENGTH_LONG).show()
            }.onFailure {
                Toast.makeText(context, "Excel download failed: ${it.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun downloadCsv(context: Context, config: OutletConfig) {
        val st = _uiState.value
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true) }
            val res = ReportsExportHelper.downloadCsv(context, config, st.rangeLabel, st.report)
            _uiState.update { it.copy(isExporting = false, lastSavedExport = res.getOrNull()) }
            res.onSuccess {
                Toast.makeText(context, "Saved CSV: ${it.displayPath}", Toast.LENGTH_LONG).show()
            }.onFailure {
                Toast.makeText(context, "CSV download failed: ${it.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun printPdf(context: Context, config: OutletConfig) {
        val st = _uiState.value
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true) }
            ReportsExportHelper.printPdfReport(context, config, st.rangeLabel, st.report)
            _uiState.update { it.copy(isExporting = false) }
        }
    }

    private fun boundsFor(preset: ReportPreset, customStart: Long, customEnd: Long): Pair<Long, Long> {
        val cal = Calendar.getInstance()
        val now = System.currentTimeMillis()
        fun startOfDay(c: Calendar): Long {
            c.set(Calendar.HOUR_OF_DAY, 0)
            c.set(Calendar.MINUTE, 0)
            c.set(Calendar.SECOND, 0)
            c.set(Calendar.MILLISECOND, 0)
            return c.timeInMillis
        }
        return when (preset) {
            ReportPreset.TODAY -> startOfDay(cal) to now
            ReportPreset.YESTERDAY -> {
                cal.add(Calendar.DAY_OF_YEAR, -1)
                val s = startOfDay(cal)
                cal.set(Calendar.HOUR_OF_DAY, 23)
                cal.set(Calendar.MINUTE, 59)
                cal.set(Calendar.SECOND, 59)
                cal.set(Calendar.MILLISECOND, 999)
                s to cal.timeInMillis
            }
            ReportPreset.THIS_WEEK -> {
                cal.firstDayOfWeek = Calendar.MONDAY
                cal.set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
                startOfDay(cal) to now
            }
            ReportPreset.THIS_MONTH -> {
                cal.set(Calendar.DAY_OF_MONTH, 1)
                startOfDay(cal) to now
            }
            ReportPreset.QUARTER -> {
                val qMonth = (cal.get(Calendar.MONTH) / 3) * 3
                cal.set(Calendar.MONTH, qMonth)
                cal.set(Calendar.DAY_OF_MONTH, 1)
                startOfDay(cal) to now
            }
            ReportPreset.LAST_30D -> {
                cal.add(Calendar.DAY_OF_YEAR, -29)
                startOfDay(cal) to now
            }
            ReportPreset.CUSTOM -> customStart to customEnd
        }
    }

    private fun formatRangeLabel(preset: ReportPreset, startMs: Long, endMs: Long): String {
        if (preset != ReportPreset.CUSTOM) return preset.label
        val fmt = SimpleDateFormat("dd MMM", Locale.US)
        return "${fmt.format(Date(startMs))} - ${fmt.format(Date(endMs))}"
    }

    private fun loadSavedPresets(): List<SavedReportPreset> = runCatching {
        val raw = prefs.getString("presets_json", null) ?: return@runCatching emptyList()
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val pName = o.optString("preset", ReportPreset.TODAY.name)
                val enumVal = runCatching { ReportPreset.valueOf(pName) }.getOrDefault(ReportPreset.TODAY)
                add(
                    SavedReportPreset(
                        id = o.optString("id", UUID.randomUUID().toString()),
                        name = o.optString("name", "Preset"),
                        preset = enumVal,
                        customStartMs = o.optLong("customStartMs", 0L),
                        customEndMs = o.optLong("customEndMs", 0L),
                        searchQuery = o.optString("searchQuery", "")
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun persistSavedPresets(list: List<SavedReportPreset>) {
        runCatching {
            val arr = JSONArray()
            list.forEach { p ->
                arr.put(
                    JSONObject().apply {
                        put("id", p.id)
                        put("name", p.name)
                        put("preset", p.preset.name)
                        put("customStartMs", p.customStartMs)
                        put("customEndMs", p.customEndMs)
                        put("searchQuery", p.searchQuery)
                    }
                )
            }
            prefs.edit().putString("presets_json", arr.toString()).apply()
        }
    }
}
