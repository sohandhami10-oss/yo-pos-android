package com.yopos.app.presentation.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yopos.app.data.local.SessionPreferences
import com.yopos.app.data.repository.AnalyticsRepository
import com.yopos.app.data.repository.OperationsRepository
import com.yopos.app.data.repository.PosRepository
import com.yopos.app.domain.model.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import javax.inject.Inject

enum class DateRangePreset(val label: String) {
    TODAY("Today"),
    YESTERDAY("Yesterday"),
    LAST_7D("Last 7D"),
    CUSTOM("Custom")
}

data class TopSellingItem(
    val name: String,
    val qty: Int,
    val revenuePaise: Long,
    val category: String = "Popular"
)

data class TrendBucket(
    val label: String,
    val revenuePaise: Long,
    val isCurrent: Boolean = false
)

data class DashboardUiState(
    val rangePreset: DateRangePreset = DateRangePreset.TODAY,
    val revenuePaise: Long = 0L,
    val taxPaise: Long = 0L,
    val paidTickets: Int = 0,
    val avgTicketPaise: Long = 0L,
    val openBillsCount: Int = 0,
    val openBalancePaise: Long = 0L,
    val activeTablesCount: Int = 0,
    val totalTablesCount: Int = 0,
    val lowStockCount: Int = 0,
    val kdsNewCount: Int = 0,
    val kdsActiveCount: Int = 0,
    val kdsReadyCount: Int = 0,
    val trendBuckets: List<TrendBucket> = emptyList(),
    val topItems: List<TopSellingItem> = emptyList(),
    val waitlistActive: List<WaitlistEntry> = emptyList(),
    val waitlistWaitingCount: Int = 0,
    val waitlistNotifiedCount: Int = 0,
    val recentFeedback: List<FeedbackEntry> = emptyList(),
    val avgRating: Double = 0.0,
    val onShiftStaff: List<AttendanceRecord> = emptyList(),
    val isLoading: Boolean = false
)

@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val analyticsRepo: AnalyticsRepository,
    private val posRepo: PosRepository,
    private val opsRepo: OperationsRepository,
    private val prefs: SessionPreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(DashboardUiState())
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    val privacyMode: StateFlow<Boolean> = prefs.privacyModeFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private var currentOrgId = "default_org"
    private var currentOutletId = ""
    private var observeJob: Job? = null
    private var customStartMs: Long = 0L
    private var customEndMs: Long = 0L
    private var itemCategoryLookup: Map<String, String> = emptyMap()

    fun bind(orgId: String, outletId: String) {
        if (currentOrgId == orgId && currentOutletId == outletId && observeJob != null) return
        currentOrgId = orgId
        currentOutletId = outletId
        opsRepo.startSync(orgId, outletId)

        observeJob?.cancel()
        observeJob = viewModelScope.launch {
            combine(
                posRepo.observeRecentInvoices(outletId),
                posRepo.observeTables(outletId),
                opsRepo.observeActiveKots(outletId),
                opsRepo.observeWaitlist(outletId),
                analyticsRepo.observeFeedback(orgId, outletId),
                posRepo.observeMenuItems(outletId)
            ) { values ->
                @Suppress("UNCHECKED_CAST")
                val invoices = values[0] as List<Invoice>
                @Suppress("UNCHECKED_CAST")
                val tables = values[1] as List<TableInfo>
                @Suppress("UNCHECKED_CAST")
                val kots = values[2] as List<KotTicket>
                @Suppress("UNCHECKED_CAST")
                val waitlist = values[3] as List<WaitlistEntry>
                @Suppress("UNCHECKED_CAST")
                val feedback = values[4] as List<FeedbackEntry>
                @Suppress("UNCHECKED_CAST")
                val menuItems = values[5] as List<MenuItem>

                itemCategoryLookup = menuItems.associate { it.name to it.category.ifBlank { "Menu" } }
                val lowStock = menuItems.count { it.trackStock && it.stockQty <= (it.lowStockAt ?: 5.0) }

                val openInvoices = invoices.filter {
                    it.status == BillStatus.UNPAID || it.status == BillStatus.PARTIALLY_PAID || it.status == BillStatus.PENDING
                }
                val openBalance = openInvoices.sumOf {
                    it.remainingPaise.takeIf { r -> r > 0 } ?: it.grandTotalPaise
                }
                val activeTables = tables.count {
                    it.status == TableStatus.OCCUPIED || it.status == TableStatus.BILL_PRINTED
                }
                val waitingList = waitlist.filter { it.status == "WAITING" }
                val notifiedList = waitlist.filter { it.status == "NOTIFIED" }
                val wlActive = (waitingList + notifiedList).sortedBy { it.createdAtMs }
                val avg = if (feedback.isNotEmpty()) feedback.map { it.rating }.average() else 0.0
                _uiState.update {
                    it.copy(
                        openBillsCount = openInvoices.size,
                        openBalancePaise = openBalance,
                        activeTablesCount = activeTables,
                        totalTablesCount = tables.size,
                        lowStockCount = lowStock,
                        kdsNewCount = kots.count { k -> k.status == KotStatus.NEW },
                        kdsActiveCount = kots.count { k -> k.status == KotStatus.PREPARING },
                        kdsReadyCount = kots.count { k -> k.status == KotStatus.READY },
                        waitlistActive = wlActive,
                        waitlistWaitingCount = waitingList.size,
                        waitlistNotifiedCount = notifiedList.size,
                        recentFeedback = feedback.take(5),
                        avgRating = avg
                    )
                }
            }.collect()
        }

        viewModelScope.launch {
            val todayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            analyticsRepo.observeAttendance(orgId, outletId).collectLatest { records ->
                val onShift = records.filter {
                    it.date == todayKey && (it.status == "PRESENT" || it.status == "LATE")
                }
                _uiState.update { it.copy(onShiftStaff = onShift) }
            }
        }

        selectRange(DateRangePreset.TODAY)
    }

    fun togglePrivacy() {
        viewModelScope.launch { prefs.setPrivacyMode(!privacyMode.value) }
    }

    fun refresh() {
        selectRange(_uiState.value.rangePreset)
    }

    fun selectRange(preset: DateRangePreset, startMs: Long? = null, endMs: Long? = null) {
        if (preset == DateRangePreset.CUSTOM && startMs != null && endMs != null) {
            customStartMs = startMs
            customEndMs = endMs
        }
        _uiState.update { it.copy(rangePreset = preset, isLoading = true) }

        val (rangeStart, rangeEnd) = computeBounds(preset)
        viewModelScope.launch {
            val list = analyticsRepo.fetchInvoicesInRange(currentOrgId, currentOutletId, rangeStart, rangeEnd)
            val paid = list.filter { it.status == BillStatus.PAID || it.status == BillStatus.PARTIALLY_PAID }

            val revenue = paid.sumOf { if (it.status == BillStatus.PAID) it.grandTotalPaise else it.paidAmountPaise }
            val tax = paid.sumOf { it.taxPaise }
            val avgTicket = if (paid.isNotEmpty()) revenue / paid.size else 0L

            val itemMap = linkedMapOf<String, Pair<Int, Long>>()
            paid.forEach { inv ->
                inv.items.forEach { item ->
                    val prev = itemMap[item.name] ?: (0 to 0L)
                    itemMap[item.name] = (prev.first + item.qty) to (prev.second + item.pricePaise * item.qty)
                }
            }
            val top = itemMap.entries
                .map {
                    TopSellingItem(
                        name = it.key,
                        qty = it.value.first,
                        revenuePaise = it.value.second,
                        category = itemCategoryLookup[it.key] ?: "Popular"
                    )
                }
                .sortedByDescending { it.revenuePaise }
                .take(4)

            val isHourly = preset == DateRangePreset.TODAY || preset == DateRangePreset.YESTERDAY
            val fmt = if (isHourly) {
                SimpleDateFormat("ha", Locale.US)
            } else {
                SimpleDateFormat("dd MMM", Locale.US)
            }
            val bucketMap = linkedMapOf<String, Long>()
            paid.sortedBy { it.timestampMs }.forEach { inv ->
                val raw = fmt.format(Date(inv.timestampMs)).lowercase(Locale.US)
                val key = if (isHourly) raw.replace("am", "a").replace("pm", "p") else raw
                bucketMap[key] = (bucketMap[key] ?: 0L) + inv.grandTotalPaise
            }
            val rawBuckets = bucketMap.entries.map { TrendBucket(it.key, it.value) }.takeLast(8)
            val buckets = if (rawBuckets.isNotEmpty() && preset == DateRangePreset.TODAY) {
                rawBuckets.mapIndexed { idx, b ->
                    if (idx == rawBuckets.lastIndex) b.copy(label = "Now", isCurrent = true) else b
                }
            } else {
                rawBuckets
            }

            _uiState.update {
                it.copy(
                    revenuePaise = revenue,
                    taxPaise = tax,
                    paidTickets = paid.size,
                    avgTicketPaise = avgTicket,
                    topItems = top,
                    trendBuckets = buckets,
                    isLoading = false
                )
            }
        }
    }

    private fun computeBounds(preset: DateRangePreset): Pair<Long, Long> {
        val cal = Calendar.getInstance()
        return when (preset) {
            DateRangePreset.TODAY -> {
                cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0)
                val s = cal.timeInMillis
                s to System.currentTimeMillis()
            }
            DateRangePreset.YESTERDAY -> {
                cal.add(Calendar.DAY_OF_YEAR, -1)
                cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0)
                val s = cal.timeInMillis
                cal.set(Calendar.HOUR_OF_DAY, 23); cal.set(Calendar.MINUTE, 59); cal.set(Calendar.SECOND, 59)
                s to cal.timeInMillis
            }
            DateRangePreset.LAST_7D -> {
                cal.add(Calendar.DAY_OF_YEAR, -6)
                cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0)
                cal.timeInMillis to System.currentTimeMillis()
            }
            DateRangePreset.CUSTOM -> {
                if (customStartMs > 0 && customEndMs >= customStartMs) customStartMs to customEndMs
                else computeBounds(DateRangePreset.TODAY)
            }
        }
    }
}
