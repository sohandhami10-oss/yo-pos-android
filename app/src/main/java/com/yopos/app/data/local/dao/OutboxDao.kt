package com.yopos.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.yopos.app.data.local.entities.OutboxOpEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface OutboxDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueue(op: OutboxOpEntity)

    @Query("SELECT * FROM outbox WHERE status != 'SYNCED' AND status != 'DEAD_LETTER' ORDER BY createdAt ASC")
    suspend fun getPending(): List<OutboxOpEntity>

    @Query("SELECT COUNT(*) FROM outbox WHERE status != 'SYNCED' AND status != 'DEAD_LETTER'")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT * FROM outbox WHERE status = 'DEAD_LETTER' ORDER BY createdAt DESC")
    fun observeDeadLetters(): Flow<List<OutboxOpEntity>>

    @Query("DELETE FROM outbox WHERE opId = :opId")
    suspend fun markSynced(opId: String)

    @Query("UPDATE outbox SET retries = retries + 1, lastError = :errorMsg, status = CASE WHEN :isPermanent OR retries + 1 >= 10 THEN 'DEAD_LETTER' ELSE status END WHERE opId = :opId")
    suspend fun markFailed(opId: String, errorMsg: String, isPermanent: Boolean)

    @Query("SELECT COUNT(*) FROM outbox WHERE status != 'SYNCED' AND status != 'DEAD_LETTER'")
    suspend fun getPendingCount(): Int
}
