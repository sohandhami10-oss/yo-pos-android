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

    @Query("SELECT * FROM outbox WHERE status != 'SYNCED' AND status != 'DEAD_LETTER' ORDER BY createdAt ASC")
    fun observePending(): Flow<List<OutboxOpEntity>>

    @Query("SELECT COUNT(*) FROM outbox WHERE status != 'SYNCED' AND status != 'DEAD_LETTER'")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT * FROM outbox WHERE status = 'DEAD_LETTER' ORDER BY createdAt DESC")
    fun observeDeadLetters(): Flow<List<OutboxOpEntity>>

    @Query("SELECT COUNT(*) FROM outbox WHERE status = 'DEAD_LETTER'")
    fun observeDeadLetterCount(): Flow<Int>

    @Query("DELETE FROM outbox WHERE opId = :opId")
    suspend fun markSynced(opId: String)

    @Query("UPDATE outbox SET retries = retries + 1, lastError = :errorMsg, status = CASE WHEN :isPermanent OR retries + 1 >= 10 THEN 'DEAD_LETTER' ELSE 'RETRYING' END WHERE opId = :opId")
    suspend fun markFailed(opId: String, errorMsg: String, isPermanent: Boolean)

    @Query("UPDATE outbox SET status = 'PENDING', retries = 0, lastError = NULL WHERE opId = :opId")
    suspend fun retryDeadLetter(opId: String)

    @Query("UPDATE outbox SET status = 'PENDING', retries = 0, lastError = NULL WHERE status = 'DEAD_LETTER'")
    suspend fun retryAllDeadLetters()

    @Query("DELETE FROM outbox WHERE opId = :opId")
    suspend fun discardOp(opId: String)

    @Query("SELECT COUNT(*) FROM outbox WHERE status != 'SYNCED' AND status != 'DEAD_LETTER'")
    suspend fun getPendingCount(): Int
}
