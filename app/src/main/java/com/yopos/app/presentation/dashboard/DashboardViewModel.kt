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
    val revenuePaise: Long
)

data class TrendBucket(
    val label: String,
    val revenuePaise: Long
)

data class DashboardUiState(
    val rangePreset: DateRangePreset = DateRangePreset.TODAY,
    val revenuePaise: Long = 0L,
    val taxPaise: Long = 0L,
    val paidTickets: Int = 0,
    val openBillsCount: Int = 0,
    val activeTablesCount: Int = 0,
    val kdsNewCount: Int = 0,
    val kdsActiveCount: Int = 0,
    val kdsReadyCount: Int = 0,
    val trendBuckets: List<TrendBucket> = emptyList(),
    val topItems: List<TopSellingItem> = emptyList(),
    val waitlistActive: List<WaitlistEntry> = emptyList(),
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
                analyticsRepo.observeFeedback(orgId, outletId)
            ) { invoices, tables, kots, waitlist, feedback ->
                val openBills = invoices.count {
                    it.status == BillStatus.UNPAID || it.status == BillStatus.PARTIALLY_PAID || it.status == BillStatus.PENDING
                }
                val activeTables = tables.count {
                    it.status == TableStatus.OCCUPIED || it.status == TableStatus.BILL_PRINTED
                }
                val wlActive = waitlist.filter { it.status == "WAITING" || it.status == "NOTIFIED" }
                val avg = if (feedback.isNotEmpty()) feedback.map { it.rating }.average() else 0.0
                _uiState.update {
                    it.copy(
                        openBillsCount = openBills,
                        activeTablesCount = activeTables,
                        kdsNewCount = kots.count { k -> k.status == KotStatus.NEW },
                        kdsActiveCount = kots.count { k -> k.status == KotStatus.PREPARING },
                        kdsReadyCount = kots.count { k -> k.status == KotStatus.READY },
                        waitlistActive = wlActive,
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

            val itemMap = linkedMapOf<String, Pair<Int, Long>>()
            paid.forEach { inv ->
                inv.items.forEach { item ->
                    val prev = itemMap[item.name] ?: (0 to 0L)
                    itemMap[item.name] = (prev.first + item.qty) to (prev.second + item.pricePaise * item.qty)
                }
            }
            val top = itemMap.entries
                .map { TopSellingItem(it.key, it.value.first, it.value.second) }
                .sortedByDescending { it.revenuePaise }
                .take(5)

            val fmt = if (preset == DateRangePreset.TODAY || preset == DateRangePreset.YESTERDAY) {
                SimpleDateFormat("HH:00", Locale.US)
            } else {
                SimpleDateFormat("dd MMM", Locale.US)
            }
            val bucketMap = linkedMapOf<String, Long>()
            paid.sortedBy { it.timestampMs }.forEach { inv ->
                val key = fmt.format(Date(inv.timestampMs))
                bucketMap[key] = (bucketMap[key] ?: 0L) + inv.grandTotalPaise
            }
            val buckets = bucketMap.entries.map { TrendBucket(it.key, it.value) }.takeLast(8)

            _uiState.update {
                it.copy(
                    revenuePaise = revenue,
                    taxPaise = tax,
                    paidTickets = paid.size,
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
