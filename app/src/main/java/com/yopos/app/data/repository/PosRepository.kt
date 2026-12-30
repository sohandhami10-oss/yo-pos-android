package com.yopos.app.data.repository

import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.gson.Gson
import com.yopos.app.data.local.dao.PosDao
import com.yopos.app.data.local.entities.*
import com.yopos.app.data.remote.FirebasePaths
import com.yopos.app.domain.model.*
import com.yopos.app.domain.usecase.BusinessRules
import com.yopos.app.domain.usecase.OrderTotals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

interface PosRepository {
    fun startSync(orgId: String, outletId: String, operatorUid: String)
    fun stopSync()

    fun observeMenuItems(outletId: String): Flow<List<MenuItem>>
    fun observeTables(outletId: String): Flow<List<TableInfo>>
    fun observeOpenOrders(outletId: String): Flow<List<Order>>
    fun observeCustomers(outletId: String): Flow<List<Customer>>
    fun observeCoupons(outletId: String): Flow<List<Coupon>>
    fun observeFavorites(outletId: String, operatorUid: String): Flow<Set<String>>
    fun observeRecentInvoices(outletId: String): Flow<List<Invoice>>

    suspend fun syncOrderToBackend(orgId: String, outletId: String, order: Order, operatorEmail: String, isOnline: Boolean)
    suspend fun toggleFavorite(orgId: String, outletId: String, operatorUid: String, itemId: String, currentFavs: Set<String>, isOnline: Boolean)
    suspend fun saveOrFindCustomer(orgId: String, outletId: String, name: String, phone: String, isOnline: Boolean): Customer
    suspend fun sendKot(
        orgId: String,
        outletId: String,
        order: Order,
        table: TableInfo?,
        config: OutletConfig,
        operator: OperatorContext,
        isOnline: Boolean
    ): Result<KotTicket>

    suspend fun generateBill(
        orgId: String,
        outletId: String,
        order: Order,
        totals: OrderTotals,
        table: TableInfo?,
        config: OutletConfig,
        operator: OperatorContext,
        isOnline: Boolean
    ): Result<Invoice>

    suspend fun voidOrCancelOrder(
        orgId: String,
        outletId: String,
        order: Order,
        table: TableInfo?,
        reason: String,
        operator: OperatorContext,
        isOnline: Boolean
    ): Result<Unit>
}

@Singleton
class PosRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val posDao: PosDao,
    private val outboxRepository: OutboxRepository,
    private val outboxSyncManager: OutboxSyncManager
) : PosRepository {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gson = Gson()
    private val listeners = mutableListOf<ListenerRegistration>()

    override fun startSync(orgId: String, outletId: String, operatorUid: String) {
        stopSync()
        fun col(name: String) = firestore.collection(FirebasePaths.outletCollection(orgId, outletId, name))

        // 1. Menu Items
        listeners += col(FirebasePaths.COL_MENU_ITEMS).addSnapshotListener { snap, _ ->
            snap ?: return@addSnapshotListener
            val items = snap.documents.mapNotNull { d ->
                if (d.getBoolean("archived") == true) return@mapNotNull null
                @Suppress("UNCHECKED_CAST")
                val rawVariants = d.get("variants") as? List<Map<String, Any?>> ?: emptyList()
                val variants = rawVariants.map {
                    MenuVariant(
                        name = it["name"] as? String ?: "",
                        pricePaise = (it["pricePaise"] as? Number)?.toLong() ?: 0L
                    )
                }
                @Suppress("UNCHECKED_CAST")
                val rawMods = d.get("modifiers") as? List<Map<String, Any?>> ?: emptyList()
                val mods = rawMods.map {
                    MenuModifier(
                        name = it["name"] as? String ?: "",
                        pricePaise = (it["pricePaise"] as? Number)?.toLong() ?: 0L
                    )
                }
                MenuItemEntity(
                    id = d.id,
                    outletId = outletId,
                    name = d.getString("name") ?: "",
                    category = d.getString("category") ?: "General",
                    pricePaise = d.getLong("pricePaise") ?: 0L,
                    imageUrl = d.getString("imageUrl") ?: "",
                    description = d.getString("description") ?: "",
                    dietaryTag = d.getString("vegType") ?: d.getString("dietaryTag") ?: "VEG",
                    isAvailable = d.getBoolean("isAvailable") ?: true,
                    outOfStock = d.getBoolean("outOfStock") ?: false,
                    trackStock = d.getBoolean("trackStock") ?: false,
                    stockQty = d.getDouble("stockQty") ?: 0.0,
                    gstPercent = d.getDouble("gstPercent"),
                    variants = variants,
                    modifiers = mods,
                    archived = false
                )
            }
            scope.launch { posDao.upsertMenuItems(items) }
        }

        // 2. Tables
        listeners += col(FirebasePaths.COL_TABLES).orderBy("name").addSnapshotListener { snap, _ ->
            snap ?: return@addSnapshotListener
            val list = snap.documents.map { d ->
                TableEntity(
                    id = d.id,
                    outletId = outletId,
                    name = d.getString("name") ?: d.id,
                    section = d.getString("floor") ?: d.getString("zone") ?: d.getString("section") ?: "Main Hall",
                    capacity = (d.getLong("capacity") ?: 4L).toInt(),
                    status = d.getString("status") ?: "FREE",
                    billPrinted = d.getBoolean("billPrinted") ?: false,
                    occupiedSinceMs = d.getTimestamp("occupiedSince")?.toDate()?.time
                )
            }
            scope.launch { posDao.upsertTables(list) }
        }

        // 3. Open Orders
        listeners += col(FirebasePaths.COL_ORDERS).addSnapshotListener { snap, _ ->
            snap ?: return@addSnapshotListener
            val list = snap.documents.map { d ->
                @Suppress("UNCHECKED_CAST")
                val rawItems = d.get("items") as? List<Map<String, Any?>> ?: emptyList()
                val cartItems = rawItems.map { m ->
                    CartItem(
                        lineKey = m["lineKey"] as? String ?: UUID.randomUUID().toString(),
                        itemId = m["id"] as? String ?: m["itemId"] as? String ?: "",
                        name = m["name"] as? String ?: "",
                        category = m["category"] as? String ?: "",
                        pricePaise = (m["pricePaise"] as? Number)?.toLong() ?: 0L,
                        qty = (m["qty"] as? Number)?.toInt() ?: 1,
                        notes = m["instructions"] as? String ?: m["notes"] as? String ?: "",
                        gstRateBps = (m["gstRateBps"] as? Number)?.toInt() ?: 0,
                        isNew = m["isNew"] as? Boolean ?: false,
                        kotStatus = m["kotStatus"] as? String ?: "SENT"
                    )
                }
                @Suppress("UNCHECKED_CAST")
                val discMap = d.get("discount") as? Map<String, Any?>
                @Suppress("UNCHECKED_CAST")
                val custMap = d.get("customer") as? Map<String, Any?>
                @Suppress("UNCHECKED_CAST")
                val delMap = d.get("deliveryMeta") as? Map<String, Any?>
                OrderEntity(
                    id = d.getString("orderId") ?: d.id,
                    outletId = outletId,
                    table = d.getString("table") ?: d.id,
                    status = d.getString("status") ?: "DRAFT",
                    channel = d.getString("channel") ?: "DINE_IN",
                    deliveryAddress = delMap?.get("address") as? String ?: "",
                    deliveryPhone = delMap?.get("phone") as? String ?: "",
                    deliveryPartner = delMap?.get("partner") as? String ?: "DIRECT",
                    items = cartItems,
                    discountType = discMap?.get("type") as? String ?: "NONE",
                    discountValue = (discMap?.get("value") as? Number)?.toDouble() ?: 0.0,
                    discountCode = discMap?.get("code") as? String ?: "",
                    manualCouponOverride = d.getBoolean("manualCouponOverride") ?: false,
                    redeemPoints = (d.getLong("redeemPoints") ?: 0L).toInt(),
                    packagingPaise = d.getLong("packagingPaise") ?: 0L,
                    deliveryPaise = d.getLong("deliveryPaise") ?: 0L,
                    tipPaise = d.getLong("tipPaise") ?: 0L,
                    customerId = custMap?.get("id") as? String,
                    customerName = custMap?.get("name") as? String ?: d.getString("guestName"),
                    customerPhone = custMap?.get("phone") as? String ?: d.getString("guestPhone"),
                    updatedAtMs = d.getTimestamp("updatedAt")?.toDate()?.time ?: System.currentTimeMillis()
                )
            }
            scope.launch {
                posDao.clearOrders(outletId)
                posDao.upsertOrders(list)
            }
        }

        // 4. Customers
        listeners += col(FirebasePaths.COL_CUSTOMERS).addSnapshotListener { snap, _ ->
            snap ?: return@addSnapshotListener
            val list = snap.documents.map { d ->
                CustomerEntity(
                    id = d.id,
                    outletId = outletId,
                    name = d.getString("name") ?: "",
                    phone = d.getString("phone") ?: "",
                    email = d.getString("email") ?: "",
                    dob = d.getString("dob") ?: "",
                    visits = (d.getLong("visits") ?: 0L).toInt(),
                    totalSpentPaise = d.getLong("totalSpentPaise") ?: 0L,
                    loyaltyPoints = (d.getLong("loyaltyPoints") ?: 0L).toInt(),
                    lastVisitMs = d.getTimestamp("lastVisit")?.toDate()?.time ?: 0L
                )
            }
            scope.launch { posDao.upsertCustomers(list) }
        }

        // 5. Coupons
        listeners += col(FirebasePaths.COL_COUPONS).addSnapshotListener { snap, _ ->
            snap ?: return@addSnapshotListener
            val list = snap.documents.map { d ->
                CouponEntity(
                    id = d.id,
                    outletId = outletId,
                    code = d.getString("code") ?: d.id,
                    title = d.getString("description") ?: d.getString("title") ?: "",
                    type = d.getString("type") ?: "PERCENT",
                    value = d.getDouble("value") ?: 0.0,
                    maxDiscountPaise = d.getLong("maxDiscountPaise")
                        ?: BusinessRules.toPaise(d.getDouble("maxDiscount") ?: 0.0),
                    minOrder = d.getDouble("minOrder") ?: 0.0,
                    active = d.getBoolean("active") ?: true,
                    startDate = d.getString("startDate") ?: "",
                    endDate = d.getString("endDate") ?: "",
                    usageLimit = (d.getLong("usageLimit") ?: 0L).toInt(),
                    usedCount = (d.getLong("usedCount") ?: 0L).toInt(),
                    firstOrderOnly = d.getBoolean("firstOrderOnly") ?: false,
                    birthdayOnly = d.getBoolean("birthdayOnly") ?: false
                )
            }
            scope.launch { posDao.upsertCoupons(list) }
        }

        // 6. Staff Favorites
        listeners += col(FirebasePaths.COL_STAFF_FAVORITES).document(operatorUid)
            .addSnapshotListener { snap, _ ->
                if (snap != null && snap.exists()) {
                    @Suppress("UNCHECKED_CAST")
                    val ids = snap.get("itemIds") as? List<String> ?: emptyList()
                    scope.launch {
                        posDao.upsertStaffFavorites(
                            StaffFavoriteEntity(
                                compositeKey = "${outletId}_$operatorUid",
                                outletId = outletId,
                                uid = operatorUid,
                                itemIds = ids
                            )
                        )
                    }
                }
            }

        // 7. Recent Invoices (for Recent items & Quick Pay)
        listeners += col(FirebasePaths.COL_INVOICES)
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .limit(100)
            .addSnapshotListener { snap, _ ->
                snap ?: return@addSnapshotListener
                val list = snap.documents.map { d ->
                    @Suppress("UNCHECKED_CAST")
                    val rawItems = d.get("items") as? List<Map<String, Any?>> ?: emptyList()
                    val items = rawItems.map { m ->
                        CartItem(
                            itemId = m["id"] as? String ?: m["itemId"] as? String ?: "",
                            name = m["name"] as? String ?: "",
                            category = m["category"] as? String ?: "",
                            pricePaise = (m["pricePaise"] as? Number)?.toLong() ?: 0L,
                            qty = (m["qty"] as? Number)?.toInt() ?: 1
                        )
                    }
                    InvoiceEntity(
                        id = d.id,
                        outletId = outletId,
                        invoiceNumber = d.getString("invoiceNumber") ?: d.id,
                        orderId = d.getString("orderId"),
                        table = d.getString("table"),
                        channel = d.getString("channel") ?: "DINE_IN",
                        items = items,
                        subtotalPaise = d.getLong("subtotalPaise") ?: 0L,
                        discountPaise = d.getLong("discountPaise") ?: 0L,
                        taxPaise = d.getLong("totalTaxPaise") ?: d.getLong("taxPaise") ?: 0L,
                        serviceChargePaise = d.getLong("serviceChargePaise") ?: 0L,
                        packagingPaise = d.getLong("packagingPaise") ?: 0L,
                        deliveryPaise = d.getLong("deliveryPaise") ?: 0L,
                        tipPaise = d.getLong("tipPaise") ?: 0L,
                        grandTotalPaise = d.getLong("grandTotalPaise") ?: 0L,
                        paidAmountPaise = d.getLong("paidAmountPaise") ?: 0L,
                        remainingPaise = d.getLong("remainingPaise") ?: 0L,
                        status = d.getString("status") ?: "UNPAID",
                        paymentMethod = d.getString("paymentMethod") ?: "",
                        customerId = d.getString("customerId"),
                        customerName = d.getString("customerName"),
                        customerPhone = d.getString("customerPhone"),
                        createdBy = d.getString("createdBy")?.takeIf { it.isNotBlank() }
                            ?: d.getString("servedBy")
                            ?: "",
                        timestampMs = d.getTimestamp("timestamp")?.toDate()?.time ?: System.currentTimeMillis()
                    )
                }
                scope.launch { posDao.upsertInvoices(list) }
            }
    }

    override fun stopSync() {
        listeners.forEach { runCatching { it.remove() } }
        listeners.clear()
    }

    override fun observeMenuItems(outletId: String): Flow<List<MenuItem>> =
        posDao.observeMenuItems(outletId).map { list ->
            list.map {
                MenuItem(
                    id = it.id,
                    outletId = it.outletId,
                    name = it.name,
                    category = it.category,
                    pricePaise = it.pricePaise,
                    imageUrl = it.imageUrl,
                    description = it.description,
                    dietaryTag = it.dietaryTag,
                    isAvailable = it.isAvailable,
                    outOfStock = it.outOfStock,
                    trackStock = it.trackStock,
                    stockQty = it.stockQty,
                    gstPercent = it.gstPercent,
                    variants = it.variants,
                    modifiers = it.modifiers,
                    archived = it.archived
                )
            }
        }

    override fun observeTables(outletId: String): Flow<List<TableInfo>> =
        posDao.observeTables(outletId).map { list ->
            list.map {
                TableInfo(
                    id = it.id,
                    outletId = it.outletId,
                    name = it.name,
                    section = it.section,
                    capacity = it.capacity,
                    status = TableStatus.fromKey(it.status),
                    billPrinted = it.billPrinted,
                    occupiedSinceMs = it.occupiedSinceMs
                )
            }
        }

    override fun observeOpenOrders(outletId: String): Flow<List<Order>> =
        posDao.observeOpenOrders(outletId).map { list ->
            list.map {
                Order(
                    id = it.id,
                    outletId = it.outletId,
                    table = it.table,
                    status = OrderState.fromKey(it.status),
                    channel = OrderChannel.fromKey(it.channel),
                    deliveryMeta = DeliveryMeta(it.deliveryAddress, it.deliveryPhone, it.deliveryPartner),
                    items = it.items,
                    discount = OrderDiscount(it.discountType, it.discountValue, it.discountCode),
                    manualCouponOverride = it.manualCouponOverride,
                    redeemPoints = it.redeemPoints,
                    packagingPaise = it.packagingPaise,
                    deliveryPaise = it.deliveryPaise,
                    tipPaise = it.tipPaise,
                    customerId = it.customerId,
                    customerName = it.customerName,
                    customerPhone = it.customerPhone,
                    updatedAtMs = it.updatedAtMs
                )
            }
        }

    override fun observeCustomers(outletId: String): Flow<List<Customer>> =
        posDao.observeCustomers(outletId).map { list ->
            list.map {
                Customer(
                    id = it.id,
                    outletId = it.outletId,
                    name = it.name,
                    phone = it.phone,
                    email = it.email,
                    dob = it.dob,
                    visits = it.visits,
                    totalSpentPaise = it.totalSpentPaise,
                    loyaltyPoints = it.loyaltyPoints,
                    lastVisitMs = it.lastVisitMs
                )
            }
        }

    override fun observeCoupons(outletId: String): Flow<List<Coupon>> =
        posDao.observeCoupons(outletId).map { list ->
            list.map {
                Coupon(
                    id = it.id,
                    outletId = it.outletId,
                    code = it.code,
                    title = it.title,
                    type = it.type,
                    value = it.value,
                    maxDiscountPaise = it.maxDiscountPaise,
                    minOrder = it.minOrder,
                    active = it.active,
                    startDate = it.startDate,
                    endDate = it.endDate,
                    usageLimit = it.usageLimit,
                    usedCount = it.usedCount,
                    firstOrderOnly = it.firstOrderOnly,
                    birthdayOnly = it.birthdayOnly
                )
            }
        }

    override fun observeFavorites(outletId: String, operatorUid: String): Flow<Set<String>> =
        posDao.observeStaffFavorites("${outletId}_$operatorUid")
            .map { it?.itemIds?.toSet() ?: emptySet() }

    override fun observeRecentInvoices(outletId: String): Flow<List<Invoice>> =
        posDao.observeInvoices(outletId).map { list ->
            list.map {
                Invoice(
                    id = it.id,
                    outletId = it.outletId,
                    invoiceNumber = it.invoiceNumber,
                    orderId = it.orderId,
                    table = it.table,
                    channel = OrderChannel.fromKey(it.channel),
                    items = it.items,
                    subtotalPaise = it.subtotalPaise,
                    discountPaise = it.discountPaise,
                    taxPaise = it.taxPaise,
                    serviceChargePaise = it.serviceChargePaise,
                    packagingPaise = it.packagingPaise,
                    deliveryPaise = it.deliveryPaise,
                    tipPaise = it.tipPaise,
                    grandTotalPaise = it.grandTotalPaise,
                    paidAmountPaise = it.paidAmountPaise,
                    remainingPaise = it.remainingPaise,
                    status = BillStatus.fromKey(it.status),
                    paymentMethod = it.paymentMethod,
                    payments = it.payments,
                    customerId = it.customerId,
                    customerName = it.customerName,
                    customerPhone = it.customerPhone,
                    createdBy = it.createdBy,
                    timestampMs = it.timestampMs
                )
            }
        }

    override suspend fun syncOrderToBackend(
        orgId: String,
        outletId: String,
        order: Order,
        operatorEmail: String,
        isOnline: Boolean
    ) {
        val table = order.table ?: return
        val orderId = order.id.ifBlank { "ORD-${System.currentTimeMillis()}" }
        val entity = OrderEntity(
            id = orderId,
            outletId = outletId,
            table = table,
            status = order.status.key,
            channel = order.channel.key,
            deliveryAddress = order.deliveryMeta.address,
            deliveryPhone = order.deliveryMeta.phone,
            deliveryPartner = order.deliveryMeta.partner,
            items = order.items,
            discountType = order.discount.type,
            discountValue = order.discount.value,
            discountCode = order.discount.code,
            manualCouponOverride = order.manualCouponOverride,
            redeemPoints = order.redeemPoints,
            packagingPaise = order.packagingPaise,
            deliveryPaise = order.deliveryPaise,
            tipPaise = order.tipPaise,
            customerId = order.customerId,
            customerName = order.customerName,
            customerPhone = order.customerPhone,
            updatedAtMs = System.currentTimeMillis()
        )
        posDao.upsertOrder(entity)

        if (!isOnline) return

        val itemsPayload = order.items.map {
            mapOf(
                "id" to it.itemId,
                "lineKey" to it.lineKey,
                "name" to it.name,
                "category" to it.category,
                "pricePaise" to it.pricePaise,
                "gstRateBps" to it.gstRateBps,
                "qty" to it.qty,
                "instructions" to it.notes,
                "isNew" to it.isNew,
                "kotStatus" to it.kotStatus
            )
        }
        val payload = hashMapOf<String, Any?>(
            "outletId" to outletId,
            "orderId" to orderId,
            "table" to table,
            "status" to order.status.key,
            "channel" to order.channel.key,
            "deliveryMeta" to mapOf(
                "address" to order.deliveryMeta.address,
                "phone" to order.deliveryMeta.phone,
                "partner" to order.deliveryMeta.partner
            ),
            "items" to itemsPayload,
            "discount" to mapOf(
                "type" to order.discount.type,
                "value" to order.discount.value,
                "code" to order.discount.code
            ),
            "manualCouponOverride" to order.manualCouponOverride,
            "redeemPoints" to order.redeemPoints,
            "packagingPaise" to order.packagingPaise,
            "deliveryPaise" to order.deliveryPaise,
            "tipPaise" to order.tipPaise,
            "customer" to if (order.customerId != null || !order.customerName.isNullOrBlank()) {
                mapOf(
                    "id" to order.customerId,
                    "name" to (order.customerName ?: "Guest"),
                    "phone" to (order.customerPhone ?: "")
                )
            } else null,
            "guestName" to order.customerName,
            "guestPhone" to order.customerPhone,
            "updatedAt" to FieldValue.serverTimestamp(),
            "updatedBy" to operatorEmail
        )

        runCatching {
            firestore.collection(FirebasePaths.outletCollection(orgId, outletId, FirebasePaths.COL_ORDERS))
                .document(table)
                .set(payload, SetOptions.merge())
                .await()
        }
    }

    override suspend fun toggleFavorite(
        orgId: String,
        outletId: String,
        operatorUid: String,
        itemId: String,
        currentFavs: Set<String>,
        isOnline: Boolean
    ) {
        val next = if (currentFavs.contains(itemId)) currentFavs - itemId else currentFavs + itemId
        posDao.upsertStaffFavorites(
            StaffFavoriteEntity(
                compositeKey = "${outletId}_$operatorUid",
                outletId = outletId,
                uid = operatorUid,
                itemIds = next.toList()
            )
        )
        if (isOnline) {
            runCatching {
                firestore.collection(FirebasePaths.outletCollection(orgId, outletId, FirebasePaths.COL_STAFF_FAVORITES))
                    .document(operatorUid)
                    .set(
                        mapOf("itemIds" to next.toList(), "updatedAt" to FieldValue.serverTimestamp()),
                        SetOptions.merge()
                    )
                    .await()
            }
        }
    }

    override suspend fun saveOrFindCustomer(
        orgId: String,
        outletId: String,
        name: String,
        phone: String,
        isOnline: Boolean
    ): Customer {
        val cleanPhone = phone.filter { it.isDigit() }.takeLast(10)
        val id = "CUST_${cleanPhone.ifBlank { UUID.randomUUID().toString().take(8) }}"
        val customer = Customer(
            id = id,
            outletId = outletId,
            name = name.ifBlank { "Guest ${cleanPhone.takeLast(4)}" },
            phone = cleanPhone.ifBlank { phone }
        )
        posDao.upsertCustomer(
            CustomerEntity(
                id = customer.id,
                outletId = outletId,
                name = customer.name,
                phone = customer.phone
            )
        )
        if (isOnline) {
            runCatching {
                firestore.collection(FirebasePaths.outletCollection(orgId, outletId, FirebasePaths.COL_CUSTOMERS))
                    .document(id)
                    .set(
                        mapOf(
                            "name" to customer.name,
                            "phone" to customer.phone,
                            "createdAt" to FieldValue.serverTimestamp()
                        ),
                        SetOptions.merge()
                    )
                    .await()
            }
        }
        return customer
    }

    override suspend fun sendKot(
        orgId: String,
        outletId: String,
        order: Order,
        table: TableInfo?,
        config: OutletConfig,
        operator: OperatorContext,
        isOnline: Boolean
    ): Result<KotTicket> = runCatching {
        val newItems = order.items.filter { it.isNew }
        require(newItems.isNotEmpty()) { "No un-fired items to send" }
        val tableName = order.table ?: error("Assign a table or channel first")
        val orderId = order.id.ifBlank { "ORD-${System.currentTimeMillis()}" }
        val kotId = "KOT-${System.currentTimeMillis().toString().takeLast(5)}"
        val nowMs = System.currentTimeMillis()

        val firedItems = newItems.map { it.copy(isNew = false, kotStatus = "SENT") }
        val updatedItems = order.items.map {
            if (it.isNew) it.copy(isNew = false, kotStatus = "SENT") else it
        }

        // Update local Room immediately (optimistic)
        val updatedOrder = order.copy(id = orderId, status = OrderState.SENT_TO_KITCHEN, items = updatedItems)
        posDao.upsertOrder(
            OrderEntity(
                id = orderId,
                outletId = outletId,
                table = tableName,
                status = OrderState.SENT_TO_KITCHEN.key,
                channel = order.channel.key,
                items = updatedItems,
                discountType = order.discount.type,
                discountValue = order.discount.value,
                discountCode = order.discount.code,
                packagingPaise = order.packagingPaise,
                deliveryPaise = order.deliveryPaise,
                tipPaise = order.tipPaise,
                customerId = order.customerId,
                customerName = order.customerName,
                customerPhone = order.customerPhone,
                updatedAtMs = nowMs
            )
        )
        posDao.upsertKotTicket(
            KotTicketEntity(
                id = kotId,
                outletId = outletId,
                orderId = orderId,
                table = tableName,
                channel = order.channel.key,
                items = firedItems,
                status = "NEW",
                orderState = OrderState.SENT_TO_KITCHEN.key,
                createdBy = operator.email,
                timestampMs = nowMs,
                updatedAtMs = nowMs
            )
        )
        if (table != null && order.channel == OrderChannel.DINE_IN) {
            posDao.updateTableStatus(table.id, "OCCUPIED", false, table.occupiedSinceMs ?: nowMs)
        }

        val kotItemsPayload = firedItems.map {
            mapOf(
                "id" to it.itemId,
                "name" to it.name,
                "category" to it.category,
                "pricePaise" to it.pricePaise,
                "qty" to it.qty,
                "instructions" to it.notes,
                "isNew" to false,
                "kotStatus" to "SENT"
            )
        }
        val kotPayload = mapOf(
            "kotId" to kotId,
            "outletId" to outletId,
            "orderId" to orderId,
            "table" to tableName,
            "channel" to order.channel.key,
            "items" to kotItemsPayload,
            "status" to "NEW",
            "orderState" to OrderState.SENT_TO_KITCHEN.key,
            "user" to operator.email,
            "servedBy" to operator.displayName
        )

        if (!isOnline) {
            val outboxPayload = gson.toJson(
                mapOf(
                    "kotId" to kotId,
                    "kotPayload" to kotPayload,
                    "tableId" to table?.id,
                    "stockDeductions" to emptyList<Map<String, Any>>()
                )
            )
            outboxRepository.enqueue(orgId, outletId, OutboxOpType.KOT, outboxPayload, config.maxOutboxSize)
            outboxSyncManager.scheduleBackgroundSync()
        } else {
            val col = { c: String -> firestore.collection(FirebasePaths.outletCollection(orgId, outletId, c)) }
            val batch = firestore.batch()
            batch.set(
                col(FirebasePaths.COL_KOT_TICKETS).document(kotId),
                kotPayload + ("timestamp" to FieldValue.serverTimestamp())
            )
            batch.set(
                col(FirebasePaths.COL_ORDERS).document(tableName),
                mapOf(
                    "outletId" to outletId,
                    "orderId" to orderId,
                    "table" to tableName,
                    "status" to OrderState.SENT_TO_KITCHEN.key,
                    "channel" to order.channel.key,
                    "items" to updatedOrder.items.map {
                        mapOf(
                            "id" to it.itemId,
                            "name" to it.name,
                            "category" to it.category,
                            "pricePaise" to it.pricePaise,
                            "qty" to it.qty,
                            "instructions" to it.notes,
                            "isNew" to false,
                            "kotStatus" to "SENT"
                        )
                    },
                    "updatedAt" to FieldValue.serverTimestamp(),
                    "updatedBy" to operator.email
                ),
                SetOptions.merge()
            )
            if (table != null && order.channel == OrderChannel.DINE_IN) {
                batch.update(
                    col(FirebasePaths.COL_TABLES).document(table.id),
                    mapOf("status" to "OCCUPIED", "billPrinted" to false)
                )
            }
            batch.commit().await()
        }
        KotTicket(
            id = kotId,
            outletId = outletId,
            orderId = orderId,
            table = tableName,
            channel = order.channel,
            items = firedItems,
            status = KotStatus.NEW,
            orderState = OrderState.SENT_TO_KITCHEN,
            createdBy = operator.email,
            timestampMs = nowMs,
            updatedAtMs = nowMs
        )
    }

    override suspend fun generateBill(
        orgId: String,
        outletId: String,
        order: Order,
        totals: OrderTotals,
        table: TableInfo?,
        config: OutletConfig,
        operator: OperatorContext,
        isOnline: Boolean
    ): Result<Invoice> = runCatching {
        val tableName = order.table ?: error("No active table/order")
        require(order.items.isNotEmpty()) { "Cart is empty" }
        val invoiceId = "INV-${System.currentTimeMillis()}"
        val prefix = config.fyPrefix.ifBlank { "YO/26-27" }
        val offlineNum = "$prefix/OFF-${System.currentTimeMillis().toString().takeLast(4)}"
        val earnedPoints = if (order.customerId != null) {
            BusinessRules.calcLoyaltyPointsToEarn(totals.grandTotalPaise, config)
        } else 0

        val invoice = Invoice(
            id = invoiceId,
            outletId = outletId,
            invoiceNumber = offlineNum,
            orderId = order.id,
            table = tableName,
            channel = order.channel,
            items = order.items,
            subtotalPaise = totals.subtotalPaise,
            discountPaise = totals.discountPaise,
            taxPaise = totals.totalTaxPaise,
            serviceChargePaise = totals.serviceChargePaise,
            packagingPaise = totals.packagingPaise,
            deliveryPaise = totals.deliveryPaise,
            tipPaise = totals.tipPaise,
            grandTotalPaise = totals.grandTotalPaise,
            paidAmountPaise = 0L,
            remainingPaise = totals.grandTotalPaise,
            status = BillStatus.UNPAID,
            customerId = order.customerId,
            customerName = order.customerName,
            customerPhone = order.customerPhone,
            createdBy = operator.email,
            timestampMs = System.currentTimeMillis()
        )

        // Optimistic local Room update
        posDao.upsertInvoice(
            InvoiceEntity(
                id = invoice.id,
                outletId = outletId,
                invoiceNumber = invoice.invoiceNumber,
                orderId = invoice.orderId,
                table = invoice.table,
                channel = invoice.channel.key,
                items = invoice.items,
                subtotalPaise = invoice.subtotalPaise,
                discountPaise = invoice.discountPaise,
                taxPaise = invoice.taxPaise,
                serviceChargePaise = invoice.serviceChargePaise,
                packagingPaise = invoice.packagingPaise,
                deliveryPaise = invoice.deliveryPaise,
                tipPaise = invoice.tipPaise,
                grandTotalPaise = invoice.grandTotalPaise,
                paidAmountPaise = 0L,
                remainingPaise = invoice.grandTotalPaise,
                status = BillStatus.UNPAID.key,
                customerId = invoice.customerId,
                customerName = invoice.customerName,
                customerPhone = invoice.customerPhone,
                createdBy = invoice.createdBy,
                timestampMs = invoice.timestampMs
            )
        )
        posDao.deleteOrderForTable(outletId, tableName)
        if (table != null && order.channel == OrderChannel.DINE_IN) {
            posDao.updateTableStatus(table.id, "BILL_PRINTED", true, table.occupiedSinceMs)
        }

        val invoiceDataMap = mapOf(
            "id" to invoiceId,
            "outletId" to outletId,
            "invoiceNumber" to offlineNum,
            "billId" to invoiceId,
            "orderId" to order.id,
            "table" to tableName,
            "channel" to order.channel.key,
            "customerId" to order.customerId,
            "customerName" to order.customerName,
            "customerPhone" to order.customerPhone,
            "items" to order.items.map {
                mapOf(
                    "id" to it.itemId,
                    "name" to it.name,
                    "category" to it.category,
                    "pricePaise" to it.pricePaise,
                    "qty" to it.qty
                )
            },
            "subtotalPaise" to totals.subtotalPaise,
            "discountPaise" to totals.discountPaise,
            "loyaltyDiscPaise" to totals.loyaltyDiscPaise,
            "serviceChargePaise" to totals.serviceChargePaise,
            "packagingPaise" to totals.packagingPaise,
            "deliveryPaise" to totals.deliveryPaise,
            "totalTaxPaise" to totals.totalTaxPaise,
            "cgstPaise" to totals.cgstPaise,
            "sgstPaise" to totals.sgstPaise,
            "tipPaise" to totals.tipPaise,
            "grandTotalPaise" to totals.grandTotalPaise,
            "paidAmountPaise" to 0L,
            "remainingPaise" to totals.grandTotalPaise,
            "payments" to emptyList<Any>(),
            "status" to BillStatus.UNPAID.key,
            "orderState" to OrderState.BILLED.key,
            "earnedPoints" to earnedPoints,
            "redeemedPoints" to order.redeemPoints,
            "createdBy" to operator.email,
            "servedBy" to operator.displayName
        )

        val bundlePayload = gson.toJson(
            mapOf(
                "invoiceId" to invoiceId,
                "invoiceData" to invoiceDataMap,
                "prefix" to prefix,
                "tableName" to tableName,
                "tableId" to table?.id,
                "stockDeductions" to emptyList<Map<String, Any>>(),
                "couponDelta" to if (totals.appliedCouponId != null && totals.discountPaise > 0) {
                    mapOf(
                        "couponId" to totals.appliedCouponId,
                        "discountPaise" to totals.discountPaise,
                        "grandTotalPaise" to totals.grandTotalPaise,
                        "customerId" to order.customerId
                    )
                } else null,
                "loyaltyDelta" to if (order.customerId != null) {
                    mapOf(
                        "customerId" to order.customerId,
                        "spentPaise" to totals.grandTotalPaise,
                        "earnedPoints" to earnedPoints,
                        "redeemedPoints" to order.redeemPoints
                    )
                } else null
            )
        )

        val opId = outboxRepository.enqueue(
            orgId, outletId, OutboxOpType.INVOICE_SETTLE_BUNDLE, bundlePayload, config.maxOutboxSize
        )
        if (isOnline) {
            val (_, failed) = outboxSyncManager.syncPendingOps()
            if (failed > 0) outboxSyncManager.scheduleBackgroundSync()
        } else {
            outboxSyncManager.scheduleBackgroundSync()
        }
        invoice
    }

    override suspend fun voidOrCancelOrder(
        orgId: String,
        outletId: String,
        order: Order,
        table: TableInfo?,
        reason: String,
        operator: OperatorContext,
        isOnline: Boolean
    ): Result<Unit> = runCatching {
        val tableName = order.table ?: return@runCatching
        posDao.deleteOrderForTable(outletId, tableName)
        if (table != null && order.channel == OrderChannel.DINE_IN) {
            posDao.updateTableStatus(table.id, "FREE", false, null)
        }
        val payload = gson.toJson(
            mapOf(
                "orderId" to order.id,
                "table" to tableName,
                "tableId" to table?.id,
                "channel" to order.channel.key,
                "reason" to reason,
                "kotIds" to emptyList<String>()
            )
        )
        outboxRepository.enqueue(orgId, outletId, OutboxOpType.VOID_ORDER, payload)
        if (isOnline) {
            outboxSyncManager.syncPendingOps()
        } else {
            outboxSyncManager.scheduleBackgroundSync()
        }
    }
}
