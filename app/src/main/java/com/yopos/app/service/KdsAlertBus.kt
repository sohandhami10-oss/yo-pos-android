package com.yopos.app.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class KdsIncomingOrderAlert(
    val kotId: String,
    val orgId: String,
    val outletId: String,
    val table: String,
    val channel: String,
    val itemsSummary: List<String>,
    val waitStaff: String,
    val receivedAtMs: Long = System.currentTimeMillis()
)

/**
 * In-process event bus connecting KdsAlertService (background) with the live popup UI in MainScaffold.
 */
object KdsAlertBus {
    private val _activeAlert = MutableStateFlow<KdsIncomingOrderAlert?>(null)
    val activeAlert: StateFlow<KdsIncomingOrderAlert?> = _activeAlert.asStateFlow()

    fun emit(alert: KdsIncomingOrderAlert) {
        _activeAlert.value = alert
    }

    fun dismiss() {
        _activeAlert.value = null
        KdsRingtonePlayer.stop()
    }
}
