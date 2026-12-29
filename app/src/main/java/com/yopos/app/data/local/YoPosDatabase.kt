package com.yopos.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.yopos.app.data.local.dao.CoreDao
import com.yopos.app.data.local.dao.OperationsDao
import com.yopos.app.data.local.dao.OutboxDao
import com.yopos.app.data.local.dao.PosDao
import com.yopos.app.data.local.entities.*

@Database(
    entities = [
        OrganizationEntity::class,
        OutletEntity::class,
        OutletConfigEntity::class,
        UserStaffEntity::class,
        StaffFavoriteEntity::class,
        OutboxOpEntity::class,
        MenuItemEntity::class,
        DigitalMenuEntity::class,
        TableEntity::class,
        OrderEntity::class,
        KotTicketEntity::class,
        InvoiceEntity::class,
        CreditNoteEntity::class,
        CustomerEntity::class,
        CouponEntity::class,
        SelfOrderEntity::class,
        WaitlistEntity::class,
        ReservationEntity::class,
        IngredientEntity::class,
        PurchaseLogEntity::class,
        WastageLogEntity::class,
        ShiftEntity::class,
        AttendanceEntity::class,
        RosterEntity::class,
        ShiftTemplateEntity::class,
        LeaveRequestEntity::class,
        FeedbackEntity::class,
        AuditLogEntity::class,
        DailySummaryEntity::class
    ],
    version = 1,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class YoPosDatabase : RoomDatabase() {
    abstract fun coreDao(): CoreDao
    abstract fun outboxDao(): OutboxDao
    abstract fun posDao(): PosDao
    abstract fun operationsDao(): OperationsDao
}
