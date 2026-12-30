package com.yopos.app.presentation.superadmin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yopos.app.domain.model.OutletConfig
import com.yopos.app.presentation.common.theme.YoDarkLine
import com.yopos.app.presentation.common.theme.YoDarkMuted
import com.yopos.app.presentation.common.theme.YoDarkSurface
import com.yopos.app.presentation.common.theme.YoDarkText
import com.yopos.app.presentation.navigation.AppDestination
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SuperAdminHostScreen(
    destination: AppDestination,
    orgId: String,
    activeOutletId: String?,
    config: OutletConfig,
    viewModel: SuperAdminViewModel = hiltViewModel()
) {
    LaunchedEffect(orgId, activeOutletId, config.currency) {
        viewModel.bind(orgId, activeOutletId, config.currency)
    }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.message) {
        val msg = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
        viewModel.clearMessage()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            when (destination) {
                AppDestination.SA_DASHBOARD, AppDestination.SA_REPORTS -> SaDashboardScreen(
                    state = state,
                    currency = config.currency
                )

                AppDestination.SA_ORG_SETTINGS -> OrgSettingsScreen(
                    org = state.organization,
                    isBusy = state.isBusy,
                    onSave = viewModel::saveOrganization
                )

                AppDestination.SA_OUTLETS -> OutletsScreen(
                    orgId = orgId,
                    state = state,
                    currency = config.currency,
                    onSaveOutlet = viewModel::saveOutletDetail,
                    onArchiveOutlet = viewModel::archiveOutlet
                )

                AppDestination.SA_STAFF -> OrgStaffScreen(
                    state = state,
                    onAssignStaff = viewModel::assignStaff,
                    onUpdateRole = viewModel::updateUserRole,
                    onToggleActive = viewModel::toggleUserActive,
                    onRemoveStaff = viewModel::removeStaff
                )

                AppDestination.SA_MENU_COPY -> MenuCopyScreen(
                    state = state,
                    onCopy = viewModel::copyMenuAdvanced
                )

                AppDestination.SA_AUDIT -> {
                    val fmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.US) }
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SuperAdminHeader("Chain Audit Log", "${state.auditLogs.size} recent action(s)")
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                            items(state.auditLogs, key = { it.id }) { log ->
                                Surface(shape = RoundedCornerShape(12.dp), color = YoDarkSurface, border = BorderStroke(1.dp, YoDarkLine)) {
                                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                                        Text(log.action, fontWeight = FontWeight.Bold, color = YoDarkText)
                                        if (log.details.isNotBlank()) Text(log.details, style = MaterialTheme.typography.bodySmall, color = YoDarkMuted)
                                        Text("${log.actor} • ${fmt.format(Date(log.timestampMs))}", style = MaterialTheme.typography.labelSmall, color = SaPurpleLight)
                                    }
                                }
                            }
                        }
                    }
                }

                else -> Unit
            }
        }
    }
}
