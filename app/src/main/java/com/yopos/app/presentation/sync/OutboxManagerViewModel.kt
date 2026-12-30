package com.yopos.app.presentation.sync

import androidx.lifecycle.ViewModel
import com.yopos.app.data.sync.RealtimeSyncManager
import com.yopos.app.data.sync.RealtimeSyncSnapshot
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class OutboxManagerViewModel @Inject constructor(
    private val syncManager: RealtimeSyncManager
) : ViewModel() {

    val snapshot: StateFlow<RealtimeSyncSnapshot> = syncManager.snapshot

    fun bind(orgId: String, outletId: String, operatorRole: String) {
        syncManager.startSyncSession(orgId, outletId, operatorRole)
    }

    fun forceSyncNow() = syncManager.forceSyncNow()

    fun retryDeadLetter(opId: String) = syncManager.retryDeadLetter(opId)

    fun retryAllDeadLetters() = syncManager.retryAllDeadLetters()

    fun discardDeadLetter(opId: String) = syncManager.discardDeadLetter(opId)
}
