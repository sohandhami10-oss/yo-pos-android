package com.yopos.app.presentation.pos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yopos.app.data.local.SessionPreferences
import com.yopos.app.data.repository.OperationsRepository
import com.yopos.app.data.repository.OutboxSyncManager
import com.yopos.app.data.repository.PosRepository
import com.yopos.app.domain.model.*
import com.yopos.app.domain.usecase.BusinessRules
import com.yopos.app.domain.usecase.OrderTotals
import com.yopos.app.util.EscPosPrinterManager
import com.yopos.app.util.NetworkMonitor
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

enum class PosQuickShelf(val label: String) {
    MENU("Menu"),
    FAVORITES("Favorites"),
    RECENT("Recent")
}

enum class PosDietaryFilter(val label: String) {
    ALL("All"),
    VEG("Veg"),
    NON_VEG("Non-Veg"),
    IN_STOCK("In Stock")
}

data class PosUiState(
    val menuItems: List<MenuItem> = emptyList(),
    val filteredMenu: List<MenuItem> = emptyList(),
    val categories: List<String> = listOf("All"),
    val selectedCategory: String = "All",
    val quickShelf: PosQuickShelf = PosQuickShelf.MENU,
    val dietaryFilter: PosDietaryFilter = PosDietaryFilter.ALL,
    val searchQuery: String = "",
    val favoriteIds: Set<String> = emptySet(),
    val recentItemIds: Set<String> = emptySet(),
    val tables: List<TableInfo> = emptyList(),
    val openOrders: List<Order> = emptyList(),
    val customers: List<Customer> = emptyList(),
    val coupons: List<Coupon> = emptyList(),
    val activeOrder: Order = Order(),
    val totals: OrderTotals = OrderTotals(),
    val upsellItems: List<MenuItem> = emptyList(),
    val isSendingKot: Boolean = false,
    val isGeneratingBill: Boolean = false,
    val lastGeneratedInvoice: Invoice? = null,
    val toastMessage: String? = null
)

@HiltViewModel
class PosViewModel @Inject constructor(
    private val posRepository: PosRepository,
    private val operationsRepository: OperationsRepository,
    private val outboxSyncManager: OutboxSyncManager,
    private val networkMonitor: NetworkMonitor,
    private val printerManager: EscPosPrinterManager,
    private val sessionPreferences: SessionPreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(PosUiState())
    val uiState: StateFlow<PosUiState> = _uiState.asStateFlow()

    private var currentOrgId: String = "default_org"
    private var currentOutletId: String = ""
    private var currentOperator: OperatorContext = OperatorContext()
    private var currentConfig: OutletConfig = OutletConfig()
    private var syncJob: Job? = null

    init {
        viewModelScope.launch {
            networkMonitor.isOnlineFlow.collectLatest { online ->
                if (online && currentOutletId.isNotBlank()) {
                    outboxSyncManager.syncPendingOps()
                }
            }
        }
    }

    fun bindSession(
        orgId: String,
        outletId: String,
        operator: OperatorContext,
        config: OutletConfig
    ) {
        currentConfig = config
        currentOperator = operator
        if (currentOrgId == orgId && currentOutletId == outletId) {
            recalculate()
            return
        }
        currentOrgId = orgId
        currentOutletId = outletId
        posRepository.startSync(orgId, outletId, operator.uid)
        operationsRepository.startSync(orgId, outletId)

        syncJob?.cancel()
        syncJob = viewModelScope.launch {
            combine(
                posRepository.observeMenuItems(outletId),
                posRepository.observeTables(outletId),
                posRepository.observeOpenOrders(outletId),
                posRepository.observeCustomers(outletId),
                posRepository.observeCoupons(outletId)
            ) { menu, tables, orders, customers, coupons ->
                DataBundle1(menu, tables, orders, customers, coupons)
            }.combine(
                combine(
                    posRepository.observeFavorites(outletId, operator.uid),
                    posRepository.observeRecentInvoices(outletId)
                ) { favs, invoices ->
                    val recentIds = invoices.take(30)
                        .flatMap { it.items }
                        .map { it.itemId }
                        .filter { it.isNotBlank() }
                        .toSet()
                    favs to recentIds
                }
            ) { b1, (favs, recentIds) ->
                val cats = listOf("All") + b1.menu.map { it.category.ifBlank { "General" } }.distinct().sorted()
                _uiState.update { cur ->
                    // Keep active order synced if it matches an open order from Firestore
                    val matchingRemote = cur.activeOrder.table?.let { tbl ->
                        b1.orders.firstOrNull { it.table == tbl }
                    }
                    val updatedOrder = if (matchingRemote != null && cur.activeOrder.items.none { it.isNew }) {
                        matchingRemote
                    } else {
                        cur.activeOrder
                    }
                    cur.copy(
                        menuItems = b1.menu,
                        categories = cats,
                        tables = b1.tables,
                        openOrders = b1.orders,
                        customers = b1.customers,
                        coupons = b1.coupons,
                        favoriteIds = favs,
                        recentItemIds = recentIds,
                        activeOrder = updatedOrder
                    )
                }
                recalculate()
            }.collect()
        }
    }

    fun setSearchQuery(q: String) {
        _uiState.update { it.copy(searchQuery = q) }
        recalculate()
    }

    fun selectCategory(cat: String) {
        _uiState.update { it.copy(selectedCategory = cat, quickShelf = PosQuickShelf.MENU) }
        recalculate()
    }

    fun setQuickShelf(shelf: PosQuickShelf) {
        _uiState.update { it.copy(quickShelf = shelf) }
        recalculate()
    }

    fun setDietaryFilter(filter: PosDietaryFilter) {
        _uiState.update { it.copy(dietaryFilter = filter) }
        recalculate()
    }

    fun setOrderChannel(channel: OrderChannel) {
        if (channel == OrderChannel.DINE_IN) {
            _uiState.update {
                it.copy(
                    activeOrder = Order(outletId = currentOutletId, channel = OrderChannel.DINE_IN)
                )
            }
        } else {
            val prefix = if (channel == OrderChannel.TAKEAWAY) "TW" else "DL"
            val token = "$prefix-${(100 + (System.currentTimeMillis() % 900)).toString().padStart(3, '0')}"
            val pkg = if (currentConfig.autoApplyPkgOnTakeawayDelivery) currentConfig.defaultPkgFeePaise else 0L
            val del = if (channel == OrderChannel.DELIVERY) currentConfig.defaultDelFeePaise else 0L
            _uiState.update {
                it.copy(
                    activeOrder = Order(
                        id = "ORD-${System.currentTimeMillis()}",
                        outletId = currentOutletId,
                        table = token,
                        channel = channel,
                        packagingPaise = pkg,
                        deliveryPaise = del
                    )
                )
            }
        }
        recalculate()
    }

    fun selectTable(table: TableInfo) {
        val existing = _uiState.value.openOrders.firstOrNull { it.table == table.name }
        val nextOrder = existing ?: Order(
            id = "ORD-${System.currentTimeMillis()}",
            outletId = currentOutletId,
            table = table.name,
            channel = OrderChannel.DINE_IN
        )
        _uiState.update { it.copy(activeOrder = nextOrder) }
        recalculate()
    }

    fun resumeOpenOrder(order: Order) {
        _uiState.update { it.copy(activeOrder = order) }
        recalculate()
    }

    fun addToCart(
        item: MenuItem,
        variant: MenuVariant? = null,
        selectedModifiers: List<MenuModifier> = emptyList()
    ) {
        val state = _uiState.value
        val order = state.activeOrder
        if (order.table.isNullOrBlank()) {
            showToast("Select a table or Takeaway/Delivery first")
            return
        }
        if (BusinessRules.isMenuItemOutOfStock(item, currentConfig)) {
            showToast("${item.name} is Out of Stock")
            return
        }
        val inCartQty = order.items.filter { it.itemId == item.id }.sumOf { it.qty }
        if (!BusinessRules.hasSufficientStock(item, inCartQty + 1, currentConfig)) {
            showToast("Insufficient stock for ${item.name}")
            return
        }

        val unitPrice = (variant?.pricePaise ?: item.pricePaise) + selectedModifiers.sumOf { it.pricePaise }
        val displayName = buildString {
            append(item.name)
            if (variant != null) append(" (${variant.name})")
            if (selectedModifiers.isNotEmpty()) {
                append(" + ")
                append(selectedModifiers.joinToString(", ") { it.name })
            }
        }
        val lineKey = "${item.id}_${variant?.name.orEmpty()}_${selectedModifiers.joinToString("_") { it.name }}"

        val items = order.items.toMutableList()
        val existingIdx = items.indexOfFirst { it.lineKey == lineKey && it.isNew }
        if (existingIdx >= 0) {
            items[existingIdx] = items[existingIdx].copy(qty = items[existingIdx].qty + 1)
        } else {
            items += CartItem(
                lineKey = lineKey.ifBlank { UUID.randomUUID().toString() },
                itemId = item.id,
                name = displayName,
                category = item.category,
                variantName = variant?.name.orEmpty(),
                modifiers = selectedModifiers,
                pricePaise = unitPrice,
                qty = 1,
                gstPercent = item.gstPercent,
                gstRateBps = item.gstRateBps,
                isNew = true,
                kotStatus = "DRAFT"
            )
        }
        updateActiveOrder(order.copy(items = items))
    }

    fun updateItemQty(index: Int, delta: Int) {
        val order = _uiState.value.activeOrder
        val items = order.items.toMutableList()
        val target = items.getOrNull(index) ?: return
        val nextQty = target.qty + delta
        if (nextQty <= 0) {
            items.removeAt(index)
        } else {
            items[index] = target.copy(qty = nextQty)
        }
        updateActiveOrder(order.copy(items = items))
    }

    fun updateItemNote(index: Int, note: String) {
        val order = _uiState.value.activeOrder
        val items = order.items.toMutableList()
        val target = items.getOrNull(index) ?: return
        items[index] = target.copy(notes = note)
        updateActiveOrder(order.copy(items = items))
    }

    fun attachGuest(name: String, phone: String) {
        val order = _uiState.value.activeOrder
        viewModelScope.launch {
            val cust = posRepository.saveOrFindCustomer(
                currentOrgId, currentOutletId, name, phone, networkMonitor.isOnline()
            )
            updateActiveOrder(
                order.copy(
                    customerId = cust.id,
                    customerName = cust.name,
                    customerPhone = cust.phone
                )
            )
            showToast("Guest attached: ${cust.name}")
        }
    }

    fun selectExistingCustomer(cust: Customer) {
        val order = _uiState.value.activeOrder
        updateActiveOrder(
            order.copy(
                customerId = cust.id,
                customerName = cust.name,
                customerPhone = cust.phone
            )
        )
    }

    fun applyCoupon(coupon: Coupon) {
        val order = _uiState.value.activeOrder
        updateActiveOrder(
            order.copy(
                manualCouponOverride = true,
                discount = OrderDiscount("COUPON", coupon.value, coupon.code)
            )
        )
        showToast("Offer ${coupon.code} applied")
    }

    fun applyManualDiscount(type: String, value: Double) {
        val order = _uiState.value.activeOrder
        updateActiveOrder(
            order.copy(
                manualCouponOverride = true,
                discount = OrderDiscount(type, value, "MANUAL")
            )
        )
    }

    fun clearDiscount() {
        val order = _uiState.value.activeOrder
        updateActiveOrder(
            order.copy(
                manualCouponOverride = true,
                discount = OrderDiscount("NONE", 0.0, ""),
                redeemPoints = 0
            )
        )
    }

    fun toggleRedeemLoyalty() {
        val state = _uiState.value
        val order = state.activeOrder
        val cust = state.customers.firstOrNull { it.id == order.customerId } ?: return
        if (order.redeemPoints > 0) {
            updateActiveOrder(order.copy(redeemPoints = 0))
        } else {
            val baseTotals = BusinessRules.calculateTotals(
                order.copy(redeemPoints = 0), currentConfig, state.coupons, cust
            )
            val afterPromo = (baseTotals.subtotalPaise - baseTotals.discountPaise).coerceAtLeast(0L)
            val maxPaise = ((afterPromo * currentConfig.maxRedeemPercentOfBill.coerceIn(0.0, 100.0)) / 100.0).toLong()
            val ptValPaise = BusinessRules.toPaise(currentConfig.loyaltyPointValue).coerceAtLeast(100L)
            val pts = minOf(cust.loyaltyPoints, (maxPaise / ptValPaise).toInt())
            updateActiveOrder(order.copy(redeemPoints = pts))
        }
    }

    fun updateCharges(packagingPaise: Long, deliveryPaise: Long, tipPaise: Long) {
        val order = _uiState.value.activeOrder
        updateActiveOrder(
            order.copy(
                packagingPaise = packagingPaise.coerceAtLeast(0L),
                deliveryPaise = deliveryPaise.coerceAtLeast(0L),
                tipPaise = tipPaise.coerceAtLeast(0L)
            )
        )
    }

    fun toggleFavorite(itemId: String) {
        viewModelScope.launch {
            posRepository.toggleFavorite(
                currentOrgId,
                currentOutletId,
                currentOperator.uid,
                itemId,
                _uiState.value.favoriteIds,
                networkMonitor.isOnline()
            )
        }
    }

    fun sendKot() {
        val state = _uiState.value
        if (state.isSendingKot) return
        val order = state.activeOrder
        if (order.items.none { it.isNew }) {
            showToast("No un-fired items to send")
            return
        }
        val table = state.tables.firstOrNull { it.name == order.table }
        viewModelScope.launch {
            _uiState.update { it.copy(isSendingKot = true) }
            val res = posRepository.sendKot(
                orgId = currentOrgId,
                outletId = currentOutletId,
                order = order,
                table = table,
                config = currentConfig,
                operator = currentOperator,
                isOnline = networkMonitor.isOnline()
            )
            res.onSuccess { kotTicket ->
                val updatedItems = order.items.map {
                    if (it.isNew) it.copy(isNew = false, kotStatus = "SENT") else it
                }
                val savedPrinter = sessionPreferences.savedPrinterFlow.first()
                var printNote = ""
                if (savedPrinter.isConfigured && savedPrinter.autoPrintKot) {
                    val printRes = printerManager.printKot(savedPrinter, kotTicket, currentConfig)
                    printNote = if (printRes.isSuccess) {
                        " & printed"
                    } else {
                        " (Print failed: ${printRes.exceptionOrNull()?.message ?: "printer error"})"
                    }
                }
                _uiState.update {
                    it.copy(
                        isSendingKot = false,
                        activeOrder = order.copy(status = OrderState.SENT_TO_KITCHEN, items = updatedItems),
                        toastMessage = if (networkMonitor.isOnline()) {
                            "KOT ${kotTicket.id} sent to Kitchen$printNote"
                        } else {
                            "Offline: KOT ${kotTicket.id} queued in Outbox$printNote"
                        }
                    )
                }
                recalculate()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isSendingKot = false, toastMessage = err.message ?: "Failed to send KOT")
                }
            }
        }
    }

    fun generateBill() {
        val state = _uiState.value
        if (state.isGeneratingBill) return
        val order = state.activeOrder
        if (order.table.isNullOrBlank() || order.items.isEmpty()) {
            showToast("Cart is empty")
            return
        }
        val table = state.tables.firstOrNull { it.name == order.table }
        viewModelScope.launch {
            _uiState.update { it.copy(isGeneratingBill = true) }
            var orderForBill = order
            var kotNote = ""
            if (orderForBill.items.any { it.isNew }) {
                val kotRes = posRepository.sendKot(
                    orgId = currentOrgId,
                    outletId = currentOutletId,
                    order = orderForBill,
                    table = table,
                    config = currentConfig,
                    operator = currentOperator,
                    isOnline = networkMonitor.isOnline()
                )
                val kotTicket = kotRes.getOrElse { err ->
                    _uiState.update {
                        it.copy(isGeneratingBill = false, toastMessage = err.message ?: "Failed to send KOT")
                    }
                    return@launch
                }
                orderForBill = orderForBill.copy(
                    status = OrderState.SENT_TO_KITCHEN,
                    items = orderForBill.items.map { item ->
                        if (item.isNew) item.copy(isNew = false, kotStatus = "SENT") else item
                    }
                )
                val savedPrinter = sessionPreferences.savedPrinterFlow.first()
                if (savedPrinter.isConfigured && savedPrinter.autoPrintKot) {
                    val printRes = printerManager.printKot(savedPrinter, kotTicket, currentConfig)
                    kotNote = if (printRes.isSuccess) {
                        " • KOT printed"
                    } else {
                        " • KOT print failed"
                    }
                }
            }
            val res = posRepository.generateBill(
                orgId = currentOrgId,
                outletId = currentOutletId,
                order = orderForBill,
                totals = state.totals,
                table = table,
                config = currentConfig,
                operator = currentOperator,
                isOnline = networkMonitor.isOnline()
            )
            res.onSuccess { inv ->
                _uiState.update {
                    it.copy(
                        isGeneratingBill = false,
                        activeOrder = Order(outletId = currentOutletId, channel = OrderChannel.DINE_IN),
                        lastGeneratedInvoice = inv,
                        toastMessage = if (networkMonitor.isOnline()) {
                            "Bill ${inv.invoiceNumber} generated$kotNote"
                        } else {
                            "Offline: Bill queued in Outbox$kotNote"
                        }
                    )
                }
                viewModelScope.launch {
                    val savedPrinter = sessionPreferences.savedPrinterFlow.first()
                    if (savedPrinter.isConfigured && savedPrinter.autoPrintBill) {
                        printerManager.printInvoice(savedPrinter, inv, currentConfig)
                    }
                    val upi = com.yopos.app.util.UpiQrGenerator.buildUpiPayload(inv, currentConfig)
                    operationsRepository.publishCfdState(
                        currentOrgId,
                        currentOutletId,
                        com.yopos.app.data.repository.CfdDisplayState(
                            mode = "PAYMENT",
                            table = inv.table ?: inv.channel.label,
                            channel = inv.channel.name,
                            orderRef = inv.invoiceNumber.ifBlank { inv.id },
                            items = inv.items,
                            subtotalPaise = inv.subtotalPaise,
                            discountPaise = inv.discountPaise,
                            taxPaise = inv.taxPaise,
                            grandTotalPaise = inv.grandTotalPaise,
                            upiUri = upi?.uri.orEmpty(),
                            upiPa = upi?.vpa.orEmpty(),
                            upiMerchantName = upi?.merchantName.orEmpty(),
                            customerName = inv.customerName.orEmpty()
                        )
                    )
                }
                recalculate()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(isGeneratingBill = false, toastMessage = err.message ?: "Bill generation failed")
                }
            }
        }
    }

    fun dismissGeneratedBill() {
        _uiState.update { it.copy(lastGeneratedInvoice = null) }
    }

    fun printGeneratedInvoice(invoice: Invoice) {
        viewModelScope.launch {
            val savedPrinter = sessionPreferences.savedPrinterFlow.first()
            if (!savedPrinter.isConfigured) {
                showToast("Configure a thermal printer in Settings first")
                return@launch
            }
            val res = printerManager.printInvoice(savedPrinter, invoice, currentConfig)
            res.onSuccess {
                showToast("Bill ${invoice.invoiceNumber} printed with QR")
            }.onFailure { err ->
                showToast(err.message ?: "Print failed")
            }
        }
    }

    fun voidActiveOrder(reason: String) {
        val state = _uiState.value
        val order = state.activeOrder
        if (order.table.isNullOrBlank()) return
        val table = state.tables.firstOrNull { it.name == order.table }
        viewModelScope.launch {
            posRepository.voidOrCancelOrder(
                currentOrgId, currentOutletId, order, table, reason, currentOperator, networkMonitor.isOnline()
            )
            _uiState.update {
                it.copy(
                    activeOrder = Order(outletId = currentOutletId, channel = OrderChannel.DINE_IN),
                    toastMessage = "Order voided"
                )
            }
            operationsRepository.publishCfdState(
                currentOrgId,
                currentOutletId,
                com.yopos.app.data.repository.CfdDisplayState(mode = "IDLE")
            )
            recalculate()
        }
    }

    fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    private fun showToast(msg: String) {
        _uiState.update { it.copy(toastMessage = msg) }
    }

    private fun updateActiveOrder(next: Order) {
        _uiState.update { it.copy(activeOrder = next) }
        recalculate()
        viewModelScope.launch {
            posRepository.syncOrderToBackend(
                currentOrgId, currentOutletId, next, currentOperator.email, networkMonitor.isOnline()
            )
            val totals = _uiState.value.totals
            val cfd = if (next.items.isEmpty()) {
                com.yopos.app.data.repository.CfdDisplayState(mode = "IDLE")
            } else {
                com.yopos.app.data.repository.CfdDisplayState(
                    mode = "CART",
                    table = next.table ?: next.channel.label,
                    channel = next.channel.name,
                    orderRef = next.id.ifBlank { "ORD-${next.table ?: "LIVE"}" },
                    items = next.items,
                    subtotalPaise = totals.subtotalPaise,
                    discountPaise = totals.discountPaise,
                    taxPaise = totals.totalTaxPaise,
                    grandTotalPaise = totals.grandTotalPaise,
                    customerName = next.customerName.orEmpty()
                )
            }
            operationsRepository.publishCfdState(currentOrgId, currentOutletId, cfd)
        }
    }

    private fun recalculate() {
        _uiState.update { st ->
            val q = st.searchQuery.trim().lowercase()
            var list = st.menuItems
            list = when (st.quickShelf) {
                PosQuickShelf.FAVORITES -> list.filter { st.favoriteIds.contains(it.id) }
                PosQuickShelf.RECENT -> list.filter { st.recentItemIds.contains(it.id) }
                PosQuickShelf.MENU -> if (st.selectedCategory == "All") list
                else list.filter { it.category.equals(st.selectedCategory, ignoreCase = true) }
            }
            if (q.isNotEmpty()) {
                list = list.filter {
                    it.name.lowercase().contains(q) || it.category.lowercase().contains(q)
                }
            }
            list = when (st.dietaryFilter) {
                PosDietaryFilter.ALL -> list
                PosDietaryFilter.VEG -> list.filter { it.dietaryTag.equals("VEG", ignoreCase = true) }
                PosDietaryFilter.NON_VEG -> list.filter { it.dietaryTag.equals("NON_VEG", ignoreCase = true) }
                PosDietaryFilter.IN_STOCK -> list.filter { !BusinessRules.isMenuItemOutOfStock(it, currentConfig) }
            }

            val cust = st.customers.firstOrNull { it.id == st.activeOrder.customerId }
            val totals = BusinessRules.calculateTotals(st.activeOrder, currentConfig, st.coupons, cust)
            val inCartIds = st.activeOrder.items.map { it.itemId }.toSet()
            val upsell = st.menuItems
                .filter { !BusinessRules.isMenuItemOutOfStock(it, currentConfig) && !inCartIds.contains(it.id) }
                .take(4)

            st.copy(
                filteredMenu = list,
                totals = totals,
                upsellItems = upsell
            )
        }
    }

    private data class DataBundle1(
        val menu: List<MenuItem>,
        val tables: List<TableInfo>,
        val orders: List<Order>,
        val customers: List<Customer>,
        val coupons: List<Coupon>
    )
}
