package com.yopos.app.presentation.reports

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yopos.app.data.repository.AnalyticsRepository
import com.yopos.app.domain.model.BillStatus
import com.yopos.app.domain.model.Invoice
import com.yopos.app.domain.model.OutletConfig
import com.yopos.app.domain.usecase.BusinessRules
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.Calendar
import javax.inject.Inject

enum class ReportPreset(val label: String) {
    TODAY("Today"),
    YESTERDAY("Yesterday"),
    LAST_7D("Last 7D"),
    LAST_30D("Last 30D")
}

data class ReportRow(
    val name: String,
    val count: Int,
    val amountPaise: Long
)

data class ReportsUiState(
    val preset: ReportPreset = ReportPreset.TODAY,
    val invoices: List<Invoice> = emptyList(),
    val grossPaise: Long = 0L,
    val discountPaise: Long = 0L,
    val taxPaise: Long = 0L,
    val netPaise: Long = 0L,
    val ticketCount: Int = 0,
    val itemWise: List<ReportRow> = emptyList(),
    val categoryWise: List<ReportRow> = emptyList(),
    val paymentWise: List<ReportRow> = emptyList(),
    val isLoading: Boolean = false
)

@HiltViewModel
class ReportsViewModel @Inject constructor(
    private val analyticsRepo: AnalyticsRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ReportsUiState())
    val uiState: StateFlow<ReportsUiState> = _uiState.asStateFlow()

    private var currentOrgId = "default_org"
    private var currentOutletId = ""

    fun bind(orgId: String, outletId: String) {
        if (currentOrgId == orgId && currentOutletId == outletId && _uiState.value.invoices.isNotEmpty()) return
        currentOrgId = orgId
        currentOutletId = outletId
        loadPreset(_uiState.value.preset)
    }

    fun loadPreset(preset: ReportPreset) {
        _uiState.update { it.copy(preset = preset, isLoading = true) }
        val (startMs, endMs) = boundsFor(preset)
        viewModelScope.launch {
            val all = analyticsRepo.fetchInvoicesInRange(currentOrgId, currentOutletId, startMs, endMs)
            val paid = all.filter { it.status == BillStatus.PAID || it.status == BillStatus.PARTIALLY_PAID }

            val gross = paid.sumOf { it.subtotalPaise }
            val disc = paid.sumOf { it.discountPaise }
            val tax = paid.sumOf { it.taxPaise }
            val net = paid.sumOf { it.grandTotalPaise }

            val itemMap = linkedMapOf<String, Pair<Int, Long>>()
            val catMap = linkedMapOf<String, Pair<Int, Long>>()
            val payMap = linkedMapOf<String, Pair<Int, Long>>()

            paid.forEach { inv ->
                inv.items.forEach { it ->
                    val prevI = itemMap[it.name] ?: (0 to 0L)
                    itemMap[it.name] = (prevI.first + it.qty) to (prevI.second + it.pricePaise * it.qty)

                    val cat = it.category.ifBlank { "General" }
                    val prevC = catMap[cat] ?: (0 to 0L)
                    catMap[cat] = (prevC.first + it.qty) to (prevC.second + it.pricePaise * it.qty)
                }

                if (inv.payments.isNotEmpty()) {
                    inv.payments.forEach { p ->
                        val prevP = payMap[p.method] ?: (0 to 0L)
                        payMap[p.method] = (prevP.first + 1) to (prevP.second + p.amountPaise)
                    }
                } else {
                    val m = inv.paymentMethod.ifBlank { "UNSPECIFIED" }
                    val prevP = payMap[m] ?: (0 to 0L)
                    payMap[m] = (prevP.first + 1) to (prevP.second + inv.grandTotalPaise)
                }
            }

            _uiState.update {
                it.copy(
                    invoices = paid,
                    grossPaise = gross,
                    discountPaise = disc,
                    taxPaise = tax,
                    netPaise = net,
                    ticketCount = paid.size,
                    itemWise = itemMap.entries.map { e -> ReportRow(e.key, e.value.first, e.value.second) }
                        .sortedByDescending { r -> r.amountPaise },
                    categoryWise = catMap.entries.map { e -> ReportRow(e.key, e.value.first, e.value.second) }
                        .sortedByDescending { r -> r.amountPaise },
                    paymentWise = payMap.entries.map { e -> ReportRow(e.key, e.value.first, e.value.second) }
                        .sortedByDescending { r -> r.amountPaise },
                    isLoading = false
                )
            }
        }
    }

    fun exportCsv(context: Context, config: OutletConfig) {
        val st = _uiState.value
        val dir = File(context.cacheDir, "invoices").apply { mkdirs() }
        val file = File(dir, "yopos_report_${st.preset.name.lowercase()}.csv")
        val sb = StringBuilder()
        sb.appendLine("Invoice,Table,Channel,Subtotal,Discount,Tax,Total,Method")
        st.invoices.forEach { inv ->
            sb.appendLine(
                "${inv.invoiceNumber},${inv.table ?: ""},${inv.channel.key}," +
                    "${BusinessRules.toRupeesString(inv.subtotalPaise)}," +
                    "${BusinessRules.toRupeesString(inv.discountPaise)}," +
                    "${BusinessRules.toRupeesString(inv.taxPaise)}," +
                    "${BusinessRules.toRupeesString(inv.grandTotalPaise)}," +
                    inv.paymentMethod
            )
        }
        file.writeText(sb.toString())
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "${config.resName} Sales Report (${st.preset.label})")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, "Export Sales CSV"))
        }
    }

    private fun boundsFor(preset: ReportPreset): Pair<Long, Long> {
        val cal = Calendar.getInstance()
        return when (preset) {
            ReportPreset.TODAY -> {
                cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0)
                cal.timeInMillis to System.currentTimeMillis()
            }
            ReportPreset.YESTERDAY -> {
                cal.add(Calendar.DAY_OF_YEAR, -1)
                cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0)
                val s = cal.timeInMillis
                cal.set(Calendar.HOUR_OF_DAY, 23); cal.set(Calendar.MINUTE, 59); cal.set(Calendar.SECOND, 59)
                s to cal.timeInMillis
            }
            ReportPreset.LAST_7D -> {
                cal.add(Calendar.DAY_OF_YEAR, -6)
                cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0)
                cal.timeInMillis to System.currentTimeMillis()
            }
            ReportPreset.LAST_30D -> {
                cal.add(Calendar.DAY_OF_YEAR, -29)
                cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0)
                cal.timeInMillis to System.currentTimeMillis()
            }
        }
    }
}
