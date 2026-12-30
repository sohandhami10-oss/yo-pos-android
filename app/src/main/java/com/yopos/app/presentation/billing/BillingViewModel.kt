package com.yopos.app.presentation.billing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yopos.app.data.local.SavedPrinterConfig
import com.yopos.app.data.local.SessionPreferences
import com.yopos.app.data.repository.BillingAndTablesRepository
import com.yopos.app.data.repository.CfdDisplayState
import com.yopos.app.data.repository.OperationsRepository
import com.yopos.app.data.repository.PosRepository
import com.yopos.app.domain.model.*
import com.yopos.app.util.EscPosPrinterManager
import com.yopos.app.util.NetworkMonitor
import com.yopos.app.util.PairedPrinterDevice
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class BillFilter(val label: String) {
    ALL("All"),
    UNPAID("Unpaid"),
    PARTIAL("Partial"),
    PAID("Paid"),
    VOIDED("Voided")
}

data class BillingUiState(
    val invoices: List<Invoice> = emptyList(),
    val tables: List<TableInfo> = emptyList(),
    val filter: BillFilter = BillFilter.ALL,
    val selectedInvoice: Invoice? = null,
    val pairedPrinters: List<PairedPrinterDevice> = emptyList(),
    val savedPrinter: SavedPrinterConfig = SavedPrinterConfig(),
    val isBusy: Boolean = false,
    val message: String? = null
)

@HiltViewModel
class BillingViewModel @Inject constructor(
    private val posRepository: PosRepository,
    private val billingRepo: BillingAndTablesRepository,
    private val opsRepo: OperationsRepository,
    private val printerManager: EscPosPrinterManager,
    private val prefs: SessionPreferences,
    private val networkMonitor: NetworkMonitor
) : ViewModel() {

    private val _uiState = MutableStateFlow(BillingUiState())
    val uiState: StateFlow<BillingUiState> = _uiState.asStateFlow()

    private var currentOrgId = "default_org"
    private var currentOutletId = ""
    private var currentOperator = OperatorContext()
    private var currentConfig = OutletConfig()
    private var observeJob: Job? = null

    init {
        viewModelScope.launch {
            prefs.savedPrinterFlow.collectLatest { printer ->
                _uiState.update { it.copy(savedPrinter = printer) }
            }
        }
    }

    fun bind(orgId: String, outletId: String, operator: OperatorContext, config: OutletConfig) {
        currentOperator = operator
        currentConfig = config
        if (currentOrgId == orgId && currentOutletId == outletId && observeJob != null) return
        currentOrgId = orgId
        currentOutletId = outletId
        observeJob?.cancel()
        observeJob = viewModelScope.launch {
            combine(
                posRepository.observeRecentInvoices(outletId),
                posRepository.observeTables(outletId)
            ) { invoices, tables -> invoices to tables }
                .collectLatest { (invoices, tables) ->
                    _uiState.update { st ->
                        val refreshedSelected = st.selectedInvoice?.let { sel ->
                            invoices.firstOrNull { it.id == sel.id } ?: sel
                        }
                        st.copy(
                            invoices = invoices,
                            tables = tables,
                            selectedInvoice = refreshedSelected
                        )
                    }
                }
        }
    }

    fun setFilter(filter: BillFilter) {
        _uiState.update { it.copy(filter = filter) }
    }

    fun selectInvoice(invoice: Invoice?) {
        _uiState.update { it.copy(selectedInvoice = invoice) }
    }

    fun refreshPrinters() {
        _uiState.update { it.copy(pairedPrinters = printerManager.getPairedPrinters()) }
    }

    fun recordPayment(invoice: Invoice, method: String, amountPaise: Long, reference: String = "") {
        val tableId = _uiState.value.tables.firstOrNull { it.name == invoice.table }?.id
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val res = billingRepo.recordPayment(
                orgId = currentOrgId,
                outletId = currentOutletId,
                invoice = invoice,
                method = method,
                amountPaise = amountPaise,
                reference = reference,
                tableId = tableId,
                operator = currentOperator,
                isOnline = networkMonitor.isOnline()
            )
            res.onSuccess { updated ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        selectedInvoice = updated,
                        message = if (updated.status == BillStatus.PAID) "Payment settled (${updated.paymentMethod})"
                        else "Partial payment recorded"
                    )
                }
                if (updated.status == BillStatus.PAID) {
                    val earnedPts = if (!updated.customerId.isNullOrBlank()) {
                        ((updated.grandTotalPaise / 100.0) * (currentConfig.loyaltyEarnRate / 100.0)).toInt().coerceAtLeast(0)
                    } else 0
                    opsRepo.publishCfdState(
                        currentOrgId,
                        currentOutletId,
                        CfdDisplayState(
                            mode = "PAID",
                            table = updated.table ?: updated.channel.label,
                            channel = updated.channel.name,
                            orderRef = updated.invoiceNumber.ifBlank { updated.id },
                            items = updated.items,
                            subtotalPaise = updated.subtotalPaise,
                            discountPaise = updated.discountPaise,
                            taxPaise = updated.taxPaise,
                            grandTotalPaise = updated.grandTotalPaise,
                            earnedPoints = earnedPts,
                            customerName = updated.customerName.orEmpty()
                        )
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isBusy = false, message = err.message ?: "Payment failed") }
            }
        }
    }

    fun printDefaultThermal(invoice: Invoice) {
        val printer = _uiState.value.savedPrinter
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val res = printerManager.printInvoice(printer, invoice, currentConfig)
            _uiState.update {
                it.copy(
                    isBusy = false,
                    message = res.fold(
                        onSuccess = { "Printed on ${printer.name.ifBlank { printer.address }}" },
                        onFailure = { e -> "Print failed: ${e.message}" }
                    )
                )
            }
        }
    }

    fun printBluetooth(deviceAddress: String, invoice: Invoice) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val res = printerManager.printInvoiceToAddress(deviceAddress, invoice, currentConfig)
            _uiState.update {
                it.copy(
                    isBusy = false,
                    message = res.fold(
                        onSuccess = { "Sent to thermal printer" },
                        onFailure = { e -> "Print failed: ${e.message}" }
                    )
                )
            }
        }
    }

    fun issueRefund(invoice: Invoice, refundPaise: Long, reason: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val res = billingRepo.issueCreditNote(
                currentOrgId, currentOutletId, invoice, refundPaise, reason, currentOperator, networkMonitor.isOnline()
            )
            _uiState.update {
                it.copy(
                    isBusy = false,
                    message = res.fold(
                        onSuccess = { "Credit Note issued" },
                        onFailure = { e -> e.message ?: "Refund failed" }
                    )
                )
            }
        }
    }

    fun voidInvoice(invoice: Invoice, reason: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            val res = billingRepo.voidInvoice(currentOrgId, currentOutletId, invoice, reason, currentOperator)
            _uiState.update {
                it.copy(
                    isBusy = false,
                    selectedInvoice = null,
                    message = res.fold(onSuccess = { "Invoice voided" }, onFailure = { e -> e.message ?: "Void failed" })
                )
            }
        }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null) }
    }
}
