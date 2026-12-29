package com.yopos.app.presentation.cfd

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yopos.app.data.repository.CfdDisplayState
import com.yopos.app.data.repository.OperationsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class CfdViewModel @Inject constructor(
    private val opsRepo: OperationsRepository
) : ViewModel() {

    private val _state = MutableStateFlow(CfdDisplayState())
    val state: StateFlow<CfdDisplayState> = _state.asStateFlow()

    private var job: Job? = null
    private var boundKey = ""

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
}
