package com.yopos.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.yopos.app.data.local.entities.*
import kotlinx.coroutines.flow.Flow

@Dao
interface PosDao {
    // Menu Items
    @Query("SELECT * FROM menu_items WHERE outletId = :outletId AND archived = 0 ORDER BY name ASC")
    fun observeMenuItems(outletId: String): Flow<List<MenuItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMenuItems(items: List<MenuItemEntity>)

    @Query("DELETE FROM menu_items WHERE outletId = :outletId")
    suspend fun clearMenuItems(outletId: String)

    // Staff Favorites
    @Query("SELECT * FROM staff_favorites WHERE compositeKey = :compositeKey LIMIT 1")
    fun observeStaffFavorites(compositeKey: String): Flow<StaffFavoriteEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStaffFavorites(fav: StaffFavoriteEntity)

    // Tables
    @Query("SELECT * FROM tables WHERE outletId = :outletId ORDER BY name ASC")
    fun observeTables(outletId: String): Flow<List<TableEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTables(tables: List<TableEntity>)

    @Query("DELETE FROM tables WHERE outletId = :outletId")
    suspend fun clearTables(outletId: String)

    @Query("UPDATE tables SET status = :status, billPrinted = :billPrinted, occupiedSinceMs = :occupiedSinceMs WHERE id = :tableId")
    suspend fun updateTableStatus(tableId: String, status: String, billPrinted: Boolean, occupiedSinceMs: Long?)

    // Open Orders
    @Query("SELECT * FROM orders WHERE outletId = :outletId ORDER BY updatedAtMs DESC")
    fun observeOpenOrders(outletId: String): Flow<List<OrderEntity>>

    @Query("SELECT * FROM orders WHERE outletId = :outletId AND `table` = :tableName LIMIT 1")
    fun observeOrderForTable(outletId: String, tableName: String): Flow<OrderEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOrders(orders: List<OrderEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOrder(order: OrderEntity)

    @Query("DELETE FROM orders WHERE outletId = :outletId")
    suspend fun clearOrders(outletId: String)

    @Query("DELETE FROM orders WHERE outletId = :outletId AND `table` = :tableName")
    suspend fun deleteOrderForTable(outletId: String, tableName: String)

    // KOT Tickets
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertKotTicket(kot: KotTicketEntity)

    @Query("SELECT * FROM kot_tickets WHERE outletId = :outletId ORDER BY timestampMs DESC")
    fun observeKotTickets(outletId: String): Flow<List<KotTicketEntity>>

    // Invoices
    @Query("SELECT * FROM invoices WHERE outletId = :outletId ORDER BY timestampMs DESC LIMIT 150")
    fun observeInvoices(outletId: String): Flow<List<InvoiceEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInvoices(invoices: List<InvoiceEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInvoice(invoice: InvoiceEntity)

    // Customers
    @Query("SELECT * FROM customers WHERE outletId = :outletId ORDER BY name ASC")
    fun observeCustomers(outletId: String): Flow<List<CustomerEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomers(customers: List<CustomerEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomer(customer: CustomerEntity)

    // Coupons
    @Query("SELECT * FROM coupons WHERE outletId = :outletId")
    fun observeCoupons(outletId: String): Flow<List<CouponEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCoupons(coupons: List<CouponEntity>)
}
