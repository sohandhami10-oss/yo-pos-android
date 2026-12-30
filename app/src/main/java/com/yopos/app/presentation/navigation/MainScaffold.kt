package com.yopos.app.presentation.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yopos.app.R
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yopos.app.domain.model.AuthSessionState
import com.yopos.app.domain.model.OutletConfig
import com.yopos.app.domain.model.ThemeModeOption
import com.yopos.app.presentation.billing.BillingScreen
import com.yopos.app.presentation.cfd.CfdScreen
import com.yopos.app.presentation.common.YoPosWordmark
import com.yopos.app.presentation.common.theme.YoBlue
import com.yopos.app.presentation.common.theme.YoEmerald
import com.yopos.app.presentation.common.theme.YoError
import com.yopos.app.presentation.common.theme.YoWarning
import com.yopos.app.presentation.customers.CustomersScreen
import com.yopos.app.presentation.dashboard.DashboardScreen
import com.yopos.app.presentation.kds.KdsScreen
import com.yopos.app.presentation.pos.PosScreen
import com.yopos.app.presentation.pos.PosViewModel
import com.yopos.app.presentation.reports.ReportsScreen
import com.yopos.app.presentation.settings.DigitalMenuBoardScreen
import com.yopos.app.presentation.settings.QuickPrinterSheet
import com.yopos.app.presentation.settings.SettingsScreen
import com.yopos.app.presentation.staff.StaffAndShiftsScreen
import com.yopos.app.presentation.superadmin.SuperAdminHostScreen
import com.yopos.app.presentation.support.SupportScreen
import com.yopos.app.presentation.common.components.SelfOrdersSheet
import com.yopos.app.presentation.common.components.SelfOrdersViewModel
import com.yopos.app.presentation.common.components.TableQrDialog
import com.yopos.app.presentation.tables.TablesScreen
import com.yopos.app.presentation.waitlist.WaitlistAndReservationsScreen
import com.yopos.app.presentation.memberships.MembershipsScreen
import com.yopos.app.presentation.tracking.LiveOrderTrackingScreen
import com.yopos.app.data.sync.SyncHealthState
import com.yopos.app.presentation.sync.OutboxManagerSheet
import com.yopos.app.presentation.sync.OutboxManagerViewModel
import com.yopos.app.domain.model.UserRole
import com.yopos.app.service.KdsAlertBus
import com.yopos.app.service.KdsAlertService
import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScaffold(
    session: AuthSessionState.Authenticated,
    config: OutletConfig,
    isOnline: Boolean,
    pendingOutboxCount: Int,
    themeMode: ThemeModeOption,
    widthSizeClass: WindowWidthSizeClass,
    onOpenOutletSelector: () -> Unit,
    onLockTerminal: () -> Unit,
    onToggleTheme: () -> Unit,
    onSetThemeMode: (ThemeModeOption) -> Unit,
    onSignOut: () -> Unit,
    onUserInteraction: () -> Unit
) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route

    val role = session.operator.role
    val primaryTabs = remember(role) { AppDestination.accessiblePrimaryTabs(role) }
    val moreModules = remember(role, config.featureFlags) {
        AppDestination.accessibleMoreModules(role, config.featureFlags)
    }
    val startRoute = remember(primaryTabs) {
        primaryTabs.firstOrNull()?.route ?: AppDestination.KDS.route
    }

    var showMoreSheet by remember { mutableStateOf(false) }
    var showQuickPrinterSheet by remember { mutableStateOf(false) }
    var showSelfOrdersSheet by remember { mutableStateOf(false) }
    var showCounterQrDialog by remember { mutableStateOf(false) }
    var showSyncSheet by remember { mutableStateOf(false) }
    val useNavRail = widthSizeClass != WindowWidthSizeClass.Compact

    val context = LocalContext.current
    val selfOrdersViewModel: SelfOrdersViewModel = hiltViewModel()
    val outboxManagerViewModel: OutboxManagerViewModel = hiltViewModel()
    val syncSnapshot by outboxManagerViewModel.snapshot.collectAsStateWithLifecycle()
    val pendingSelfOrders by selfOrdersViewModel.pendingOrders.collectAsStateWithLifecycle()
    val tableAlerts by selfOrdersViewModel.tableAlerts.collectAsStateWithLifecycle()
    val selfOrderMsg by selfOrdersViewModel.message.collectAsStateWithLifecycle()

    LaunchedEffect(session.user.orgId, session.activeOutlet?.outletId, config.selfOrderAutoAccept) {
        val activeOutletId = session.activeOutlet?.outletId.orEmpty()
        selfOrdersViewModel.bind(
            newOrgId = session.user.orgId,
            newOutletId = activeOutletId,
            operator = session.operator,
            autoAcceptEnabled = config.selfOrderAutoAccept
        )
        outboxManagerViewModel.bind(
            orgId = session.user.orgId,
            outletId = activeOutletId,
            operatorRole = session.operator.role.key
        )
    }

    // KDS-Only Custom Ringtone + Background Service + Live Popup
    val shouldRunKdsAlerts = (session.operator.role == UserRole.KITCHEN || !config.kdsRingOnlyKitchenRole) &&
        config.kdsBackgroundAlertEnabled && config.notifyNewKot
    val incomingKdsAlert by KdsAlertBus.activeAlert.collectAsStateWithLifecycle()
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* Service still plays ringtone & shows in-app popup even if user denies notification */ }

    LaunchedEffect(
        shouldRunKdsAlerts,
        session.user.orgId,
        session.activeOutlet?.outletId,
        config.kdsRingtoneUrl,
        config.kdsVolumePercent,
        config.kdsRingtoneLoop,
        config.kdsPopupAlertEnabled
    ) {
        val activeOutletId = session.activeOutlet?.outletId.orEmpty()
        if (shouldRunKdsAlerts && activeOutletId.isNotBlank()) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                runCatching { notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
            }
            KdsAlertService.start(
                context = context,
                orgId = session.user.orgId,
                outletId = activeOutletId,
                ringtoneUrl = config.kdsRingtoneUrl,
                volumePercent = config.kdsVolumePercent,
                loop = config.kdsRingtoneLoop,
                popupEnabled = config.kdsPopupAlertEnabled
            )
        } else {
            KdsAlertService.stop(context)
        }
    }
    LaunchedEffect(selfOrderMsg) {
        val m = selfOrderMsg ?: return@LaunchedEffect
        Toast.makeText(context, m, Toast.LENGTH_SHORT).show()
        selfOrdersViewModel.clearMessage()
    }

    fun navigateTo(dest: AppDestination) {
        onUserInteraction()
        navController.navigate(dest.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    ),
                    navigationIcon = {
                        IconButton(onClick = {
                            onUserInteraction()
                            showMoreSheet = true
                        }) {
                            Icon(
                                imageVector = Icons.Rounded.Menu,
                                contentDescription = "Menu"
                            )
                        }
                    },
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onUserInteraction()
                                    onOpenOutletSelector()
                                }
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.yopos_brand_logo),
                                contentDescription = "YO POS",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size(30.dp)
                            )
                            Column {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    YoPosWordmark(textStyle = MaterialTheme.typography.titleMedium)
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowDropDown,
                                        contentDescription = "Switch Outlet",
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = "${session.activeOutlet?.name ?: config.resName} • ${session.operator.displayName}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    },
                actions = {
                    // Interactive Realtime Sync / Outbox / DLQ badge pill
                    val pillColor = when (syncSnapshot.syncState) {
                        SyncHealthState.SYNCED -> if (isOnline) YoEmerald else YoWarning
                        SyncHealthState.SYNCING -> YoBlue
                        SyncHealthState.OFFLINE -> YoWarning
                        SyncHealthState.ATTENTION_DLQ, SyncHealthState.ERROR -> YoError
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = pillColor.copy(alpha = 0.14f),
                        modifier = Modifier
                            .padding(end = 2.dp)
                            .clickable {
                                onUserInteraction()
                                showSyncSheet = true
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(pillColor)
                            )
                            Text(
                                text = when {
                                    syncSnapshot.deadLetterCount > 0 -> "DLQ (${syncSnapshot.deadLetterCount})"
                                    !isOnline -> "OFFLINE (${maxOf(pendingOutboxCount, syncSnapshot.pendingCount)})"
                                    maxOf(pendingOutboxCount, syncSnapshot.pendingCount) > 0 -> "SYNC (${maxOf(pendingOutboxCount, syncSnapshot.pendingCount)})"
                                    else -> "SYNCED"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = pillColor
                            )
                        }
                    }

                    val qrAlertTotal = pendingSelfOrders.size + tableAlerts.size
                    IconButton(onClick = {
                        onUserInteraction()
                        showSelfOrdersSheet = true
                    }) {
                        BadgedBox(
                            badge = {
                                if (qrAlertTotal > 0) {
                                    Badge(containerColor = YoWarning, contentColor = Color.Black) {
                                        Text(qrAlertTotal.toString())
                                    }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.QrCodeScanner,
                                contentDescription = "Guest QR Self-Orders",
                                tint = if (qrAlertTotal > 0) YoWarning else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    IconButton(onClick = {
                        onUserInteraction()
                        showQuickPrinterSheet = true
                    }) {
                        Icon(
                            imageVector = Icons.Rounded.Print,
                            contentDescription = "Quick Printer Setup"
                        )
                    }

                    IconButton(onClick = {
                        onUserInteraction()
                        onToggleTheme()
                    }) {
                        Icon(
                            imageVector = if (themeMode == ThemeModeOption.LIGHT) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                            contentDescription = "Toggle Theme"
                        )
                    }

                    if (config.posPinLock) {
                        IconButton(onClick = onLockTerminal) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = "Lock Terminal"
                            )
                        }
                    }
                }
            )
                HorizontalDivider(color = Color(0xFF1E293B), thickness = 1.dp)
            }
        },
        bottomBar = {
            if (!useNavRail) {
                Column {
                    HorizontalDivider(color = Color(0xFF1E293B), thickness = 1.dp)
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp
                    ) {
                        primaryTabs.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(tab) },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                )
                            )
                        }
                        NavigationBarItem(
                            selected = moreModules.any { it.route == currentRoute },
                            onClick = {
                                onUserInteraction()
                                showMoreSheet = true
                            },
                            icon = { Icon(Icons.Rounded.MoreHoriz, contentDescription = "More") },
                            label = { Text("More") },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (useNavRail) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    primaryTabs.forEach { tab ->
                        NavigationRailItem(
                            selected = currentRoute == tab.route,
                            onClick = { navigateTo(tab) },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) }
                        )
                    }
                    NavigationRailItem(
                        selected = moreModules.any { it.route == currentRoute },
                        onClick = {
                            onUserInteraction()
                            showMoreSheet = true
                        },
                        icon = { Icon(Icons.Rounded.MoreHoriz, contentDescription = "More") },
                        label = { Text("More") }
                    )
                }
            }

            val sharedPosViewModel: PosViewModel = hiltViewModel()
            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                NavHost(
                    navController = navController,
                    startDestination = startRoute,
                    enterTransition = {
                        fadeIn(animationSpec = tween(220)) +
                            slideInHorizontally(animationSpec = tween(220)) { it / 18 }
                    },
                    exitTransition = { fadeOut(animationSpec = tween(160)) },
                    popEnterTransition = { fadeIn(animationSpec = tween(220)) },
                    popExitTransition = { fadeOut(animationSpec = tween(160)) }
                ) {
                    composable(AppDestination.DASHBOARD.route) {
                        DashboardScreen(
                            orgId = session.user.orgId,
                            outletId = session.activeOutlet?.outletId.orEmpty(),
                            config = config,
                            onNewOrderClick = { navigateTo(AppDestination.POS) },
                            onKotViewClick = { navigateTo(AppDestination.KDS) },
                            onViewAllClick = { showMoreSheet = true }
                        )
                    }
                    composable(AppDestination.POS.route) {
                        PosScreen(
                            orgId = session.user.orgId,
                            outletId = session.activeOutlet?.outletId.orEmpty(),
                            operator = session.operator,
                            config = config,
                            widthSizeClass = widthSizeClass,
                            viewModel = sharedPosViewModel
                        )
                    }
                    composable(AppDestination.TABLES.route) {
                        TablesScreen(
                            orgId = session.user.orgId,
                            outletId = session.activeOutlet?.outletId.orEmpty(),
                            onOpenTableInPos = { table ->
                                sharedPosViewModel.selectTable(table)
                                navigateTo(AppDestination.POS)
                            },
                            config = config
                        )
                    }
                    composable(AppDestination.KDS.route) {
                        KdsScreen(
                            orgId = session.user.orgId,
                            outletId = session.activeOutlet?.outletId.orEmpty(),
                            config = config
                        )
                    }
                    composable(AppDestination.BILLING.route) {
                        BillingScreen(
                            orgId = session.user.orgId,
                            outletId = session.activeOutlet?.outletId.orEmpty(),
                            operator = session.operator,
                            config = config
                        )
                    }
                    composable(AppDestination.WAITLIST.route) {
                        WaitlistAndReservationsScreen(
                            orgId = session.user.orgId,
                            outletId = session.activeOutlet?.outletId.orEmpty(),
                            initialTab = 0
                        )
                    }
                    composable(AppDestination.RESERVATIONS.route) {
                        WaitlistAndReservationsScreen(
                            orgId = session.user.orgId,
                            outletId = session.activeOutlet?.outletId.orEmpty(),
                            initialTab = 1
                        )
                    }
                    composable(AppDestination.REPORTS.route) {
                        ReportsScreen(
                            orgId = session.user.orgId,
                            outletId = session.activeOutlet?.outletId.orEmpty(),
                            config = config,
                            isSuperAdmin = session.isSuperAdmin
                        )
                    }
                    composable(AppDestination.CUSTOMERS.route) {
                        CustomersScreen(
                            orgId = session.user.orgId,
                            outletId = session.activeOutlet?.outletId.orEmpty(),
                            config = config
                        )
                    }
                    composable(AppDestination.MEMBERSHIPS.route) {
                        MembershipsScreen(
                            orgId = session.user.orgId,
                            outletId = session.activeOutlet?.outletId.orEmpty(),
                            config = config
                        )
                    }
                    composable(AppDestination.ORDER_TRACKING.route) {
                        LiveOrderTrackingScreen(
                            orgId = session.user.orgId,
                            outletId = session.activeOutlet?.outletId.orEmpty(),
                            config = config
                        )
                    }
                    composable(AppDestination.SHIFTS.route) {
                        StaffAndShiftsScreen(
                            orgId = session.user.orgId,
                            outletId = session.activeOutlet?.outletId.orEmpty(),
                            operator = session.operator,
                            config = config,
                            initialTab = 0
                        )
                    }
                    composable(AppDestination.ATTENDANCE.route) {
                        StaffAndShiftsScreen(
                            orgId = session.user.orgId,
                            outletId = session.activeOutlet?.outletId.orEmpty(),
                            operator = session.operator,
                            config = config,
                            initialTab = 1
                        )
                    }
                    composable(AppDestination.SETTINGS.route) {
                        SettingsScreen(
                            orgId = session.user.orgId,
                            outletId = session.activeOutlet?.outletId.orEmpty(),
                            operator = session.operator,
                            config = config,
                            themeMode = themeMode,
                            onSetThemeMode = onSetThemeMode,
                            onOpenDigitalMenuBoard = { navigateTo(AppDestination.DIGITAL_MENU) },
                            onOpenSupport = { navigateTo(AppDestination.SUPPORT) },
                            onSignOut = {
                                KdsAlertService.stop(context)
                                onSignOut()
                            },
                            onOpenCfd = { navigateTo(AppDestination.CFD) }
                        )
                    }
                    composable(AppDestination.SUPPORT.route) {
                        SupportScreen(
                            orgId = session.user.orgId,
                            outletId = session.activeOutlet?.outletId.orEmpty(),
                            operator = session.operator,
                            config = config
                        )
                    }
                    composable(AppDestination.DIGITAL_MENU.route) {
                        DigitalMenuBoardScreen(
                            orgId = session.user.orgId,
                            outletId = session.activeOutlet?.outletId.orEmpty(),
                            config = config
                        )
                    }
                    composable(AppDestination.CFD.route) {
                        CfdScreen(
                            orgId = session.user.orgId,
                            outletId = session.activeOutlet?.outletId.orEmpty(),
                            config = config
                        )
                    }
                    AppDestination.entries
                        .filter { it.isSuperAdminOnly }
                        .forEach { dest ->
                            composable(dest.route) {
                                SuperAdminHostScreen(
                                    destination = dest,
                                    orgId = session.user.orgId,
                                    activeOutletId = session.activeOutlet?.outletId,
                                    config = config
                                )
                            }
                        }
                }
            }
        }
    }

    if (showMoreSheet) {
        ModalBottomSheet(
            onDismissRequest = { showMoreSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "All Modules",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold
                    )
                    TextButton(
                        onClick = {
                            showMoreSheet = false
                            KdsAlertService.stop(context)
                            onSignOut()
                        }
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.Logout,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Sign Out", color = MaterialTheme.colorScheme.error)
                    }
                }

                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 104.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.heightIn(max = 420.dp)
                ) {
                    items(moreModules, key = { it.route }) { dest ->
                        val selected = currentRoute == dest.route
                        Surface(
                            onClick = {
                                showMoreSheet = false
                                navigateTo(dest)
                            },
                            shape = RoundedCornerShape(16.dp),
                            color = if (selected) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            }
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = dest.icon,
                                    contentDescription = dest.label,
                                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = dest.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showQuickPrinterSheet) {
        QuickPrinterSheet(
            orgId = session.user.orgId,
            outletId = session.activeOutlet?.outletId.orEmpty(),
            config = config,
            onDismiss = { showQuickPrinterSheet = false },
            onOpenFullPrinterSettings = { navigateTo(AppDestination.SETTINGS) }
        )
    }

    if (showSelfOrdersSheet) {
        SelfOrdersSheet(
            selfOrders = pendingSelfOrders,
            currency = config.currency,
            onApprove = { so -> selfOrdersViewModel.approve(so, session.operator) },
            onReject = { so -> selfOrdersViewModel.reject(so) },
            onOpenCounterQr = {
                showSelfOrdersSheet = false
                showCounterQrDialog = true
            },
            onDismiss = { showSelfOrdersSheet = false },
            tableAlerts = tableAlerts,
            onResolveAlert = { alert -> selfOrdersViewModel.resolveAlert(alert) }
        )
    }

    if (showCounterQrDialog) {
        TableQrDialog(
            config = config,
            orgId = session.user.orgId,
            outletId = session.activeOutlet?.outletId.orEmpty(),
            tableName = null,
            onDismiss = { showCounterQrDialog = false }
        )
    }

    if (showSyncSheet) {
        OutboxManagerSheet(
            snapshot = syncSnapshot,
            onForceSync = outboxManagerViewModel::forceSyncNow,
            onRetryOp = outboxManagerViewModel::retryDeadLetter,
            onRetryAllDlq = outboxManagerViewModel::retryAllDeadLetters,
            onDiscardOp = outboxManagerViewModel::discardDeadLetter,
            onDismiss = { showSyncSheet = false }
        )
    }

    // Live KDS Incoming Order Popup (shows on Kitchen role logins even from another tab)
    incomingKdsAlert?.takeIf { shouldRunKdsAlerts && config.kdsPopupAlertEnabled }?.let { alert ->
        AlertDialog(
            onDismissRequest = { KdsAlertBus.dismiss() },
            containerColor = Color(0xFF101724),
            icon = {
                Icon(
                    imageVector = Icons.Rounded.NotificationsActive,
                    contentDescription = null,
                    tint = Color(0xFFDC143C),
                    modifier = Modifier.size(34.dp)
                )
            },
            title = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "NEW KITCHEN ORDER!",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFFF8FAFC)
                    )
                    Text(
                        text = "${alert.table} • ${alert.channel} • By ${alert.waitStaff}",
                        style = MaterialTheme.typography.labelMedium,
                        color = YoEmerald,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    alert.itemsSummary.take(8).forEach { line ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFF171F30),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = line,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFF8FAFC),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                    if (alert.itemsSummary.size > 8) {
                        Text(
                            "+${alert.itemsSummary.size - 8} more item(s)…",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFCBD5E1)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        KdsAlertService.acceptKot(context, alert)
                        navigateTo(AppDestination.KDS)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = YoEmerald, contentColor = Color(0xFF042F1E))
                ) {
                    Text("Accept & Start Prep", fontWeight = FontWeight.ExtraBold)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { KdsAlertBus.dismiss() }) {
                    Text("Stop Ring")
                }
            }
        )
    }
}
