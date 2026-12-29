package com.yopos.app.presentation.support

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.yopos.app.data.local.SavedPrinterConfig
import com.yopos.app.data.local.SessionPreferences
import com.yopos.app.data.remote.FirebasePaths
import com.yopos.app.data.repository.OutboxRepository
import com.yopos.app.data.repository.OutboxSyncManager
import com.yopos.app.domain.model.OperatorContext
import com.yopos.app.util.NetworkMonitor
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

data class SupportUiState(
    val isOnline: Boolean = true,
    val pendingOutboxCount: Int = 0,
    val savedPrinter: SavedPrinterConfig = SavedPrinterConfig(),
    val isSubmitting: Boolean = false,
    val isSyncing: Boolean = false,
    val message: String? = null
)

@HiltViewModel
class SupportViewModel @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val outboxRepository: OutboxRepository,
    private val outboxSyncManager: OutboxSyncManager,
    private val prefs: SessionPreferences,
    networkMonitor: NetworkMonitor
) : ViewModel() {

    private val _isSubmitting = MutableStateFlow(false)
    private val _isSyncing = MutableStateFlow(false)
    private val _message = MutableStateFlow<String?>(null)

    val uiState: StateFlow<SupportUiState> = combine(
        networkMonitor.isOnlineFlow,
        outboxRepository.observePendingCount(),
        prefs.savedPrinterFlow,
        _isSubmitting,
        _isSyncing
    ) { online, pending, printer, submitting, syncing ->
        SupportUiState(
            isOnline = online,
            pendingOutboxCount = pending,
            savedPrinter = printer,
            isSubmitting = submitting,
            isSyncing = syncing,
            message = _message.value
        )
    }.combine(_message) { state, msg ->
        state.copy(message = msg)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SupportUiState())

    fun syncOutboxNow() {
        viewModelScope.launch {
            _isSyncing.value = true
            val (synced, failed) = outboxSyncManager.syncPendingOps()
            _isSyncing.value = false
            _message.value = when {
                synced == 0 && failed == 0 -> "All data is already synced"
                failed == 0 -> "Synced $synced pending operation(s)"
                else -> "Synced $synced, $failed pending retry"
            }
        }
    }

    fun submitTicket(
        orgId: String,
        outletId: String,
        operator: OperatorContext,
        category: String,
        subject: String,
        description: String
    ) {
        if (subject.isBlank() || description.isBlank()) {
            _message.value = "Please enter subject and issue details"
            return
        }
        viewModelScope.launch {
            _isSubmitting.value = true
            runCatching {
                firestore.collection(FirebasePaths.orgCollection(orgId, "supportTickets"))
                    .add(
                        mapOf(
                            "orgId" to orgId,
                            "outletId" to outletId,
                            "category" to category,
                            "subject" to subject.trim(),
                            "description" to description.trim(),
                            "submittedBy" to operator.email,
                            "submittedName" to operator.displayName,
                            "role" to operator.role.key,
                            "platform" to "ANDROID_NATIVE",
                            "status" to "OPEN",
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                    .await()
            }.onSuccess {
                _message.value = "Support ticket submitted! Our team will respond shortly."
            }.onFailure { err ->
                _message.value = err.message ?: "Failed to submit ticket"
            }
            _isSubmitting.value = false
        }
    }

    fun clearMessage() {
        _message.value = null
    }
}
