package com.yopos.app.data.repository

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
class OutboxSyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val outboxSyncManager: OutboxSyncManager
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val (_, failed) = outboxSyncManager.syncPendingOps()
        return if (failed > 0) Result.retry() else Result.success()
    }
}
