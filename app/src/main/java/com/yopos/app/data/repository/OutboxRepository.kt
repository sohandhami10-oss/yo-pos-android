package com.yopos.app.data.repository

import com.yopos.app.data.local.dao.OutboxDao
import com.yopos.app.data.local.entities.OutboxOpEntity
import com.yopos.app.domain.model.OutboxOpType
import kotlinx.coroutines.flow.Flow
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

interface OutboxRepository {
    fun observePendingCount(): Flow<Int>
    fun observePendingOps(): Flow<List<OutboxOpEntity>>
    fun observeDeadLetters(): Flow<List<OutboxOpEntity>>
    fun observeDeadLetterCount(): Flow<Int>
    suspend fun enqueue(orgId: String, outletId: String, type: OutboxOpType, payloadJson: String, maxOutboxSize: Int = 500): String
    suspend fun getPendingOps(): List<OutboxOpEntity>
    suspend fun markSynced(opId: String)
    suspend fun markFailed(opId: String, errorMsg: String, isPermanent: Boolean)
    suspend fun retryDeadLetter(opId: String)
    suspend fun retryAllDeadLetters()
    suspend fun discardOp(opId: String)
}

@Singleton
class OutboxRepositoryImpl @Inject constructor(
    private val outboxDao: OutboxDao
) : OutboxRepository {

    override fun observePendingCount(): Flow<Int> = outboxDao.observePendingCount()

    override fun observePendingOps(): Flow<List<OutboxOpEntity>> = outboxDao.observePending()

    override fun observeDeadLetters(): Flow<List<OutboxOpEntity>> = outboxDao.observeDeadLetters()

    override fun observeDeadLetterCount(): Flow<Int> = outboxDao.observeDeadLetterCount()

    override suspend fun enqueue(
        orgId: String,
        outletId: String,
        type: OutboxOpType,
        payloadJson: String,
        maxOutboxSize: Int
    ): String {
        val currentCount = outboxDao.getPendingCount()
        if (currentCount >= maxOutboxSize) {
            error("Outbox full ($maxOutboxSize ops). Connect & sync first.")
        }
        val opId = UUID.randomUUID().toString()
        outboxDao.enqueue(
            OutboxOpEntity(
                opId = opId,
                orgId = orgId,
                outletId = outletId,
                type = type.key,
                payloadJson = payloadJson,
                status = "PENDING",
                retries = 0,
                lastError = null,
                createdAt = System.currentTimeMillis()
            )
        )
        return opId
    }

    override suspend fun getPendingOps(): List<OutboxOpEntity> = outboxDao.getPending()

    override suspend fun markSynced(opId: String) = outboxDao.markSynced(opId)

    override suspend fun markFailed(opId: String, errorMsg: String, isPermanent: Boolean) =
        outboxDao.markFailed(opId, errorMsg.take(200), isPermanent)

    override suspend fun retryDeadLetter(opId: String) = outboxDao.retryDeadLetter(opId)

    override suspend fun retryAllDeadLetters() = outboxDao.retryAllDeadLetters()

    override suspend fun discardOp(opId: String) = outboxDao.discardOp(opId)
}
