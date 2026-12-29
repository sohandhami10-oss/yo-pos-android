package com.yopos.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yopos.app.domain.model.AuthSessionState
import com.yopos.app.domain.model.ThemeModeOption
import com.yopos.app.presentation.auth.LoginScreen
import com.yopos.app.presentation.auth.OutletSelectorScreen
import com.yopos.app.presentation.auth.PinLockOverlay
import com.yopos.app.presentation.auth.SessionViewModel
import com.yopos.app.presentation.common.theme.YoPosTheme
import com.yopos.app.presentation.navigation.MainScaffold
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val sessionViewModel: SessionViewModel = hiltViewModel()
            val authState by sessionViewModel.authState.collectAsStateWithLifecycle()
            val config by sessionViewModel.outletConfig.collectAsStateWithLifecycle()
            val themeMode by sessionViewModel.themeMode.collectAsStateWithLifecycle()
            val isOnline by sessionViewModel.isOnline.collectAsStateWithLifecycle()
            val pendingOutboxCount by sessionViewModel.pendingOutboxCount.collectAsStateWithLifecycle()
            val isAuthenticating by sessionViewModel.isAuthenticating.collectAsStateWithLifecycle()
            val loginError by sessionViewModel.loginError.collectAsStateWithLifecycle()
            val pinStatus by sessionViewModel.pinStatusMessage.collectAsStateWithLifecycle()
            val showOutletSelector by sessionViewModel.showOutletSelector.collectAsStateWithLifecycle()

            val windowSizeClass = calculateWindowSizeClass(this)

            YoPosTheme(themeMode = themeMode) {
                when (val state = authState) {
                    AuthSessionState.Loading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.background),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        }
                    }

                    AuthSessionState.Unauthenticated -> {
                        LoginScreen(
                            isLoading = isAuthenticating,
                            errorMessage = loginError,
                            onSignIn = sessionViewModel::signIn,
                            onForgotPassword = sessionViewModel::sendPasswordReset
                        )
                    }

                    is AuthSessionState.Authenticated -> {
                        if (showOutletSelector || state.activeOutlet == null) {
                            OutletSelectorScreen(
                                outlets = state.accessibleOutlets,
                                activeOutletId = state.activeOutlet?.outletId,
                                isSuperAdmin = state.isSuperAdmin,
                                canDismiss = state.activeOutlet != null,
                                onSelectOutlet = sessionViewModel::selectOutlet,
                                onDismiss = sessionViewModel::closeOutletSelector,
                                onSignOut = sessionViewModel::signOut
                            )
                        } else {
                            Box(modifier = Modifier.fillMaxSize()) {
                                MainScaffold(
                                    session = state,
                                    config = config,
                                    isOnline = isOnline,
                                    pendingOutboxCount = pendingOutboxCount,
                                    themeMode = themeMode,
                                    widthSizeClass = windowSizeClass.widthSizeClass,
                                    onOpenOutletSelector = sessionViewModel::openOutletSelector,
                                    onLockTerminal = sessionViewModel::lockTerminal,
                                    onToggleTheme = {
                                        val next = if (themeMode == ThemeModeOption.DARK) {
                                            ThemeModeOption.LIGHT
                                        } else {
                                            ThemeModeOption.DARK
                                        }
                                        sessionViewModel.setThemeMode(next)
                                    },
                                    onSetThemeMode = sessionViewModel::setThemeMode,
                                    onSignOut = sessionViewModel::signOut,
                                    onUserInteraction = sessionViewModel::resetInactivityTimer
                                )

                                if (state.isPinLocked) {
                                    PinLockOverlay(
                                        outletName = state.activeOutlet.name,
                                        operatorName = state.operator.displayName,
                                        statusMessage = pinStatus,
                                        onSubmitPin = sessionViewModel::unlockWithPin,
                                        onSignOut = sessionViewModel::signOut
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
