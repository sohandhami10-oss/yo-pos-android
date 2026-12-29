package com.yopos.app.presentation.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.yopos.app.data.local.SessionPreferences
import com.yopos.app.data.repository.AuthRepository
import com.yopos.app.data.repository.OutboxRepository
import com.yopos.app.data.repository.OutletRepository
import com.yopos.app.data.repository.PinVerifyResult
import com.yopos.app.domain.model.AuthSessionState
import com.yopos.app.domain.model.OperatorContext
import com.yopos.app.domain.model.Outlet
import com.yopos.app.domain.model.OutletConfig
import com.yopos.app.domain.model.ThemeModeOption
import com.yopos.app.domain.model.UserRole
import com.yopos.app.domain.usecase.LoadUserAndOutletsUseCase
import com.yopos.app.domain.usecase.SignInUseCase
import com.yopos.app.domain.usecase.SignOutUseCase
import com.yopos.app.domain.usecase.VerifyPinUseCase
import com.yopos.app.util.NetworkMonitor
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SessionViewModel @Inject constructor(
    private val firebaseAuth: FirebaseAuth,
    private val authRepository: AuthRepository,
    private val outletRepository: OutletRepository,
    private val outboxRepository: OutboxRepository,
    private val prefs: SessionPreferences,
    private val signInUseCase: SignInUseCase,
    private val signOutUseCase: SignOutUseCase,
    private val loadUserAndOutletsUseCase: LoadUserAndOutletsUseCase,
    private val verifyPinUseCase: VerifyPinUseCase,
    networkMonitor: NetworkMonitor
) : ViewModel() {

    private val _authState = MutableStateFlow<AuthSessionState>(AuthSessionState.Loading)
    val authState: StateFlow<AuthSessionState> = _authState.asStateFlow()

    private val _outletConfig = MutableStateFlow(OutletConfig())
    val outletConfig: StateFlow<OutletConfig> = _outletConfig.asStateFlow()

    private val _isAuthenticating = MutableStateFlow(false)
    val isAuthenticating: StateFlow<Boolean> = _isAuthenticating.asStateFlow()

    private val _loginError = MutableStateFlow<String?>(null)
    val loginError: StateFlow<String?> = _loginError.asStateFlow()

    private val _pinStatusMessage = MutableStateFlow<String?>(null)
    val pinStatusMessage: StateFlow<String?> = _pinStatusMessage.asStateFlow()

    private val _showOutletSelector = MutableStateFlow(false)
    val showOutletSelector: StateFlow<Boolean> = _showOutletSelector.asStateFlow()

    val themeMode: StateFlow<ThemeModeOption> = prefs.themeModeFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ThemeModeOption.DARK)

    val isOnline: StateFlow<Boolean> = networkMonitor.isOnlineFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val pendingOutboxCount: StateFlow<Int> = outboxRepository.observePendingCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    private var configJob: Job? = null
    private var inactivityJob: Job? = null
    private var loginLockEvaluated = false

    init {
        observeAuth()
    }

    private fun observeAuth() {
        viewModelScope.launch {
            authRepository.observeFirebaseUserUid().collectLatest { uid ->
                if (uid == null) {
                    loginLockEvaluated = false
                    configJob?.cancel()
                    inactivityJob?.cancel()
                    _showOutletSelector.value = false
                    _authState.value = AuthSessionState.Unauthenticated
                } else {
                    val email = firebaseAuth.currentUser?.email.orEmpty()
                    loadSessionForUser(uid, email)
                }
            }
        }
    }

    private suspend fun loadSessionForUser(uid: String, email: String) {
        _authState.value = AuthSessionState.Loading
        val result = loadUserAndOutletsUseCase(uid, email)
        result.onFailure { err ->
            _loginError.value = err.message ?: "Failed to load user profile"
            _authState.value = AuthSessionState.Unauthenticated
        }.onSuccess { ctx ->
            val user = ctx.user
            val outlets = ctx.accessibleOutlets
            val savedOutletId = prefs.getLastOutletForUser(user.orgId, user.uid)

            val selectedOutlet: Outlet? = when {
                !user.isSuperAdmin && outlets.size == 1 -> outlets.first()
                savedOutletId != null -> outlets.firstOrNull { it.outletId == savedOutletId }
                else -> null
            }

            val effectiveRole = if (user.isSuperAdmin) {
                UserRole.SUPER_ADMIN
            } else {
                selectedOutlet?.assignedRole ?: outlets.firstOrNull()?.assignedRole ?: user.role
            }

            val initialLock = !loginLockEvaluated &&
                selectedOutlet != null &&
                _outletConfig.value.posPinLock &&
                _outletConfig.value.lockOnLogin
            loginLockEvaluated = true

            _authState.value = AuthSessionState.Authenticated(
                user = user,
                operator = OperatorContext(
                    uid = user.uid,
                    email = user.email,
                    name = user.name,
                    role = effectiveRole
                ),
                accessibleOutlets = outlets,
                activeOutlet = selectedOutlet,
                isSuperAdmin = user.isSuperAdmin,
                isPinLocked = initialLock
            )

            if (selectedOutlet != null) {
                prefs.setLastActiveOutlet(user.orgId, user.uid, selectedOutlet.outletId)
                subscribeOutletConfig(user.orgId, selectedOutlet)
                resetInactivityTimer()
            } else {
                _showOutletSelector.value = true
            }
        }
    }

    private fun subscribeOutletConfig(orgId: String, outlet: Outlet) {
        configJob?.cancel()
        configJob = viewModelScope.launch {
            outletRepository.observeOutletConfig(orgId, outlet.outletId, outlet.name)
                .collectLatest { cfg ->
                    _outletConfig.value = cfg
                    if (cfg.syncQuickPinToCloud && cfg.quickLockPinCloud.matches(Regex("^\\d{4,6}$"))) {
                        prefs.setQuickLockPin(cfg.quickLockPinCloud)
                    }
                    resetInactivityTimer()
                }
        }
    }

    fun signIn(email: String, password: String) {
        if (email.isBlank() || password.isBlank()) {
            _loginError.value = "Enter email and password"
            return
        }
        viewModelScope.launch {
            _isAuthenticating.value = true
            _loginError.value = null
            val res = signInUseCase(email, password)
            res.onFailure {
                _loginError.value = it.localizedMessage ?: "Sign in failed"
            }
            _isAuthenticating.value = false
        }
    }

    fun sendPasswordReset(email: String) {
        viewModelScope.launch {
            runCatching { firebaseAuth.sendPasswordResetEmail(email) }
                .onSuccess { _loginError.value = "Password reset link sent to $email" }
                .onFailure { _loginError.value = it.localizedMessage ?: "Failed to send reset link" }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            inactivityJob?.cancel()
            configJob?.cancel()
            signOutUseCase()
        }
    }

    fun openOutletSelector() {
        _showOutletSelector.value = true
    }

    fun closeOutletSelector() {
        val current = _authState.value as? AuthSessionState.Authenticated ?: return
        if (current.activeOutlet != null) {
            _showOutletSelector.value = false
        }
    }

    fun selectOutlet(outlet: Outlet) {
        val current = _authState.value as? AuthSessionState.Authenticated ?: return
        viewModelScope.launch {
            prefs.setLastActiveOutlet(current.user.orgId, current.user.uid, outlet.outletId)
            val nextRole = if (current.isSuperAdmin) UserRole.SUPER_ADMIN else outlet.assignedRole
            _authState.value = current.copy(
                activeOutlet = outlet,
                operator = current.operator.copy(role = nextRole)
            )
            _showOutletSelector.value = false
            subscribeOutletConfig(current.user.orgId, outlet)
            resetInactivityTimer()
        }
    }

    fun lockTerminal() {
        val current = _authState.value as? AuthSessionState.Authenticated ?: return
        if (!_outletConfig.value.posPinLock || current.activeOutlet == null) return
        _pinStatusMessage.value = null
        _authState.value = current.copy(isPinLocked = true)
    }

    fun unlockWithPin(pin: String) {
        val current = _authState.value as? AuthSessionState.Authenticated ?: return
        val outlet = current.activeOutlet ?: return
        viewModelScope.launch {
            when (val res = verifyPinUseCase(pin, current.user.orgId, outlet.outletId, _outletConfig.value)) {
                is PinVerifyResult.Success -> {
                    _pinStatusMessage.value = null
                    _authState.value = current.copy(
                        isPinLocked = false,
                        operator = res.switchedOperator ?: current.operator
                    )
                    resetInactivityTimer()
                }
                is PinVerifyResult.Invalid -> {
                    _pinStatusMessage.value = "Invalid PIN (${res.remainingAttempts} attempts left)"
                }
                is PinVerifyResult.LockedOut -> {
                    _pinStatusMessage.value = "Locked out (${res.remainingSeconds}s remaining)"
                }
            }
        }
    }

    fun setThemeMode(mode: ThemeModeOption) {
        viewModelScope.launch { prefs.setThemeMode(mode) }
    }

    fun resetInactivityTimer() {
        inactivityJob?.cancel()
        val current = _authState.value as? AuthSessionState.Authenticated ?: return
        val cfg = _outletConfig.value
        if (!cfg.posPinLock || current.activeOutlet == null || current.isPinLocked) return
        val mins = cfg.autoLockMins.coerceIn(1, 120)
        inactivityJob = viewModelScope.launch {
            delay(mins * 60_000L)
            lockTerminal()
        }
    }
}
