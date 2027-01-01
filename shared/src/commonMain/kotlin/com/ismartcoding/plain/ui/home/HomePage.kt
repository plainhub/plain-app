package com.ismartcoding.plain.ui.home

import com.ismartcoding.plain.platform.network.NetworkEvents

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.ismartcoding.plain.features.chat.peer.PeerStatusClient
import com.ismartcoding.plain.platform.system.AppFeatureType
import com.ismartcoding.plain.platform.system.has
import com.ismartcoding.plain.events.OpenNotificationSettingsEvent
import com.ismartcoding.plain.events.PermissionsResultEvent
import com.ismartcoding.plain.events.RequestPermissionsEvent
import com.ismartcoding.plain.events.WindowFocusChangedEvent
import com.ismartcoding.plain.i18n.Res
import com.ismartcoding.plain.i18n.http_port_conflict_error
import com.ismartcoding.plain.i18n.retry
import com.ismartcoding.plain.i18n.service_notification_prompt
import com.ismartcoding.plain.i18n.grant_permission
import com.ismartcoding.plain.i18n.system_alert_window_warning
import com.ismartcoding.plain.i18n.vpn_web_conflict_warning
import com.ismartcoding.plain.lib.Channel
import com.ismartcoding.plain.lib.sendEvent
import com.ismartcoding.plain.platform.permissions.Permission
import com.ismartcoding.plain.platform.permissions.isGranted
import com.ismartcoding.plain.ui.base.AlertType
import com.ismartcoding.plain.ui.base.BottomSpace
import com.ismartcoding.plain.ui.base.PAlert
import com.ismartcoding.plain.ui.base.PAlertTextButton
import com.ismartcoding.plain.ui.base.PCard
import com.ismartcoding.plain.ui.base.TopSpace
import com.ismartcoding.plain.ui.base.VerticalSpace
import com.ismartcoding.plain.ui.base.pullrefresh.PullToRefresh
import com.ismartcoding.plain.ui.base.pullrefresh.RefreshContentState
import com.ismartcoding.plain.ui.base.pullrefresh.rememberRefreshLayoutState
import com.ismartcoding.plain.ui.base.pullrefresh.setRefreshState
import com.ismartcoding.plain.ui.media.extensions.collectAsStateValue
import com.ismartcoding.plain.ui.theme.PlainTheme
import com.ismartcoding.plain.ui.theme.onWarningContainer
import com.ismartcoding.plain.ui.settings.UpdateViewModel
import com.ismartcoding.plain.ui.navigation.MainNavScaffold
import com.ismartcoding.plain.ui.settings.UpdateDialog
import com.ismartcoding.plain.HttpServerManager
import com.ismartcoding.plain.Prefs
import com.ismartcoding.plain.features.settings.ServiceState
import com.ismartcoding.plain.lib.coIO
import com.ismartcoding.plain.platform.system.supportsBackgroundService
import com.ismartcoding.plain.platform.system.setRemoteAccessEnabled
import com.ismartcoding.plain.ui.app.MainViewModel
import com.ismartcoding.plain.ui.state.launchSafe
import org.jetbrains.compose.resources.stringResource

private val occupiedPortError = Regex("Port ([0-9]+) is occupied")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomePage(
    navController: NavHostController,
    updateVM: UpdateViewModel,
    onTabSelected: (Int) -> Unit,
) {
    val network = NetworkEvents.snapshot.collectAsStateValue()
    val isVpnActive = network.vpnActive
    var systemAlertWindow by remember { mutableStateOf(Permission.SYSTEM_ALERT_WINDOW.isGranted()) }
    var notificationsGranted by remember { mutableStateOf(Permission.POST_NOTIFICATIONS.isGranted()) }
    val refreshState = rememberRefreshLayoutState {
        PeerStatusClient.reconnectNow("home_pull_refresh")
        setRefreshState(RefreshContentState.Finished)
    }
    val serviceState = HttpServerManager.httpServerState.collectAsStateValue()
    val running = serviceState == ServiceState.STARTED
    val scope = rememberCoroutineScope()
    val guide by MainViewModel.homeGuide
    var permissionSheet by remember { mutableStateOf<List<Permission>?>(null) }
    var starting by remember { mutableStateOf(false) }

    fun startGuided(permissions: List<Permission>) {
        permissionSheet = null
        starting = true
        scope.launchSafe(onDone = { starting = false }) {
            if (!requestStartPermissions(permissions)) return@launchSafe
            val ready = if (Prefs.remoteAccess.value) {
                HttpServerManager.configure(true)
            } else {
                setRemoteAccessEnabled(true)
            }
            if (ready) MainViewModel.homeGuide.value = HomeGuide.WEB_ADDRESS
        }
    }

    permissionSheet?.let {
        StartPermissionsSheet(it, onContinue = { startGuided(it) }, onDismiss = { permissionSheet = null })
    }

    val httpServerError = HttpServerManager.httpServerError.collectAsStateValue()
    val occupiedPort = occupiedPortError.matchEntire(httpServerError)?.groupValues?.get(1)
    val httpServerResourcesError = HttpServerManager.httpServerResourcesError.collectAsStateValue()
    var showStayOnlineOverlay by remember { mutableStateOf(false) }

    val foregroundServiceError = HttpServerManager.foregroundServiceError.collectAsStateValue()

    LaunchedEffect(Channel.sharedFlow) {
        Channel.sharedFlow.collect { event ->
            when (event) {
                is PermissionsResultEvent -> {
                    notificationsGranted = Permission.POST_NOTIFICATIONS.isGranted()
                    systemAlertWindow = Permission.SYSTEM_ALERT_WINDOW.isGranted()
                }

                is WindowFocusChangedEvent -> {
                    NetworkEvents.changed()
                    notificationsGranted = Permission.POST_NOTIFICATIONS.isGranted()
                    systemAlertWindow = Permission.SYSTEM_ALERT_WINDOW.isGranted()
                }
            }
        }
    }

    UpdateDialog(updateVM)

    LaunchedEffect(running) {
        if (!running) showStayOnlineOverlay = false
    }
    if (showStayOnlineOverlay) {
        StayOnlineModeOverlay { showStayOnlineOverlay = false }
    }

    MainNavScaffold(
        selectedIndex = 0,
        onTabSelected = onTabSelected,
        topBar = { TopBarHome(navController) },
    ) { paddingValues ->
        PullToRefresh(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding()),
            refreshLayoutState = refreshState,
        ) {
            LazyColumn(Modifier.fillMaxSize()) {
                item {
                    TopSpace()
                    val serviceError = httpServerError.ifEmpty { httpServerResourcesError }.ifEmpty { foregroundServiceError }
                    if (serviceError.isNotEmpty()) {
                        PAlert(
                            description = if (occupiedPort != null) stringResource(Res.string.http_port_conflict_error, occupiedPort) else serviceError,
                            type = AlertType.ERROR,
                            modifier = Modifier.padding(horizontal = PlainTheme.PAGE_HORIZONTAL_MARGIN),
                        ) {
                            if (running && occupiedPort == null && (httpServerError.isNotEmpty() || httpServerResourcesError.isNotEmpty())) {
                                PAlertTextButton(
                                    text = stringResource(Res.string.retry),
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                    onClick = HttpServerManager::restartHttpServer,
                                )
                            }
                        }
                        VerticalSpace(16.dp)
                    }
                    val tailscaleEnabled = Prefs.tailscaleEnabled.collectAsStateValue()
                    val showVpnWarning = running && supportsBackgroundService && isVpnActive && !tailscaleEnabled
                    val showOverlayWarning = running && supportsBackgroundService && !systemAlertWindow
                    if (showVpnWarning) {
                        PAlert(
                            description = stringResource(Res.string.vpn_web_conflict_warning),
                            type = AlertType.WARNING,
                            modifier = Modifier.padding(horizontal = PlainTheme.PAGE_HORIZONTAL_MARGIN),
                        )
                    }
                    val showNotificationWarning = running && supportsBackgroundService && !notificationsGranted
                    if (showNotificationWarning) {
                        if (showVpnWarning) VerticalSpace(8.dp)
                        PermissionWarning(stringResource(Res.string.service_notification_prompt), "settings-notification-warning") {
                            sendEvent(OpenNotificationSettingsEvent)
                        }
                    }
                    if (showOverlayWarning) {
                        if (showVpnWarning || showNotificationWarning) VerticalSpace(8.dp)
                        PermissionWarning(stringResource(Res.string.system_alert_window_warning), "settings-overlay-warning") {
                            sendEvent(RequestPermissionsEvent(Permission.SYSTEM_ALERT_WINDOW))
                        }
                    }
                    if (showVpnWarning || showNotificationWarning || showOverlayWarning) VerticalSpace(16.dp)
                    PCard(modifier = Modifier.padding(horizontal = PlainTheme.PAGE_HORIZONTAL_MARGIN).testTag("http-service")) {
                        HttpServiceSection(
                            state = serviceState,
                            guide = guide == HomeGuide.START_SERVICE && !running && permissionSheet == null && !starting,
                            starting = starting,
                            onChange = {
                                if (!running && guide == HomeGuide.START_SERVICE) {
                                    val missing = missingStartPermissions()
                                    if (missing.isEmpty()) startGuided(missing) else permissionSheet = missing
                                } else {
                                    if (running) MainViewModel.homeGuide.value = null
                                    coIO { HttpServerManager.configure(!running) }
                                }
                            },
                        )
                    }
                    VerticalSpace(16.dp)
                    if (AppFeatureType.CHECK_UPDATES.has()) {
                        UpdateBanner(updateVM)
                    }
                }
                item {
                    PCard(modifier = Modifier.padding(horizontal = PlainTheme.PAGE_HORIZONTAL_MARGIN).testTag("settings-remote-access")) {
                        DesktopAccessSection(navController, enabled = running)
                    }
                    VerticalSpace(16.dp)
                }
                if (running) item {
                    PCard(modifier = Modifier.padding(horizontal = PlainTheme.PAGE_HORIZONTAL_MARGIN)) {
                        PlainAppServiceSection(
                            supportsBackgroundService = supportsBackgroundService,
                            onStayOnline = { showStayOnlineOverlay = true },
                        )
                    }
                    VerticalSpace(16.dp)
                    PCard(modifier = Modifier.padding(horizontal = PlainTheme.PAGE_HORIZONTAL_MARGIN)) {
                        DlnaReceiverSection(navController)
                    }
                    VerticalSpace(16.dp)
                }
                item {
                    BottomSpace(paddingValues)
                }
            }
        }
    }
}

@Composable
private fun PermissionWarning(description: String, tag: String, onGrant: () -> Unit) {
    PAlert(
        description = description,
        type = AlertType.WARNING,
        modifier = Modifier.padding(horizontal = PlainTheme.PAGE_HORIZONTAL_MARGIN).testTag(tag),
    ) {
        PAlertTextButton(
            text = stringResource(Res.string.grant_permission),
            contentColor = MaterialTheme.colorScheme.onWarningContainer,
            onClick = onGrant,
        )
    }
}
