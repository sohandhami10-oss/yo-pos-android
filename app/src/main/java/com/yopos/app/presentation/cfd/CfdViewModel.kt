package com.yopos.app.presentation.cfd

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yopos.app.data.repository.CfdDisplayState
import com.yopos.app.data.repository.OperationsRepository
import com.yopos.app.domain.model.CartItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class CfdPreviewOverride(val label: String) {
    LIVE("Live Sync"),
    IDLE("Welcome"),
    CART("Preparing"),
    PAYMENT("Final Bill"),
    PAID("Paid")
}

@HiltViewModel
class CfdViewModel @Inject constructor(
    private val opsRepo: OperationsRepository
) : ViewModel() {

    private val _state = MutableStateFlow(CfdDisplayState())
    val state: StateFlow<CfdDisplayState> = _state.asStateFlow()

    private val _nowMs = MutableStateFlow(System.currentTimeMillis())
    val nowMs: StateFlow<Long> = _nowMs.asStateFlow()

    private val _previewOverride = MutableStateFlow(CfdPreviewOverride.LIVE)
    val previewOverride: StateFlow<CfdPreviewOverride> = _previewOverride.asStateFlow()

    private var job: Job? = null
    private var boundKey = ""

    init {
        viewModelScope.launch {
            while (true) {
                delay(1_000L)
                _nowMs.value = System.currentTimeMillis()
            }
        }
    }

    fun bind(orgId: String, outletId: String) {
        val key = "${orgId}_$outletId"
        if (boundKey == key && job != null) return
        boundKey = key
        job?.cancel()
        job = viewModelScope.launch {
            opsRepo.observeCfdState(orgId, outletId).collectLatest {
                _state.value = it
            }
        }
    }

    fun setPreviewOverride(override: CfdPreviewOverride) {
        _previewOverride.update { override }
    }
}
