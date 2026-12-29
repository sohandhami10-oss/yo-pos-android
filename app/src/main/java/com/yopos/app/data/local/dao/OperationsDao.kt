package com.yopos.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.yopos.app.data.local.entities.KotTicketEntity
import com.yopos.app.data.local.entities.ReservationEntity
import com.yopos.app.data.local.entities.WaitlistEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface OperationsDao {
    @Query("SELECT * FROM kot_tickets WHERE outletId = :outletId AND status IN ('NEW', 'PREPARING', 'READY') ORDER BY timestampMs ASC")
    fun observeActiveKots(outletId: String): Flow<List<KotTicketEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertKots(kots: List<KotTicketEntity>)

    @Query("DELETE FROM kot_tickets WHERE outletId = :outletId")
    suspend fun clearKots(outletId: String)

    @Query("SELECT * FROM waitlist WHERE outletId = :outletId ORDER BY createdAtMs DESC")
    fun observeWaitlist(outletId: String): Flow<List<WaitlistEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWaitlist(items: List<WaitlistEntity>)

    @Query("DELETE FROM waitlist WHERE outletId = :outletId")
    suspend fun clearWaitlist(outletId: String)

    @Query("SELECT * FROM reservations WHERE outletId = :outletId ORDER BY createdAtMs DESC")
    fun observeReservations(outletId: String): Flow<List<ReservationEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReservations(items: List<ReservationEntity>)

    @Query("DELETE FROM reservations WHERE outletId = :outletId")
    suspend fun clearReservations(outletId: String)
}
