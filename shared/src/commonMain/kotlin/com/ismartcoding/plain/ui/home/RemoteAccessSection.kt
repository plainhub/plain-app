package com.ismartcoding.plain.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import com.ismartcoding.plain.ui.components.PSwitch
import com.ismartcoding.plain.events.OpenNotificationSettingsEvent
import com.ismartcoding.plain.i18n.grant_permission
import com.ismartcoding.plain.i18n.service_notification_prompt
import com.ismartcoding.plain.lib.sendEvent
import com.ismartcoding.plain.platform.permissions.Permission
import com.ismartcoding.plain.platform.permissions.isGranted
import com.ismartcoding.plain.platform.system.supportsBackgroundService
import com.ismartcoding.plain.ui.components.confirmActionAsync
import com.ismartcoding.plain.Prefs
import com.ismartcoding.plain.ui.app.MainViewModel
import com.ismartcoding.plain.features.sessions.onlineClientIds
import com.ismartcoding.plain.i18n.Res
import com.ismartcoding.plain.i18n.access_settings
import com.ismartcoding.plain.i18n.desktop_access_desc
import com.ismartcoding.plain.i18n.desktop_access_instructions
import com.ismartcoding.plain.i18n.home_remote_access
import com.ismartcoding.plain.platform.system.setRemoteAccessEnabled
import com.ismartcoding.plain.ui.base.PListItem
import com.ismartcoding.plain.ui.base.PTextButton
import com.ismartcoding.plain.ui.media.extensions.collectAsStateValue
import com.ismartcoding.plain.ui.navigation.Routing
import com.ismartcoding.plain.ui.settings.DesktopAccessSettingsViewModel
import com.ismartcoding.plain.ui.state.launchSafe
import com.ismartcoding.plain.ui.web.components.WebAddressPager
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.stringResource

@Composable
fun DesktopAccessSection(navController: NavHostController, enabled: Boolean) {
    val remoteAccessEnabled = Prefs.remoteAccess.collectAsStateValue()
    val accessible = enabled && remoteAccessEnabled
    val scope = rememberCoroutineScope()
    val onlineCount by onlineClientIds.map { it.size }.collectAsState(0)
    val showAddressGuide = MainViewModel.homeGuide.value == HomeGuide.WEB_ADDRESS
    LaunchedEffect(onlineCount, showAddressGuide) {
        if (showAddressGuide && onlineCount > 0) MainViewModel.homeGuide.value = null
    }

    Column {
        PListItem(
            modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
            verticalPadding = 0.dp,
            title = stringResource(Res.string.home_remote_access),
            subtitle = stringResource(if (accessible) Res.string.desktop_access_instructions else Res.string.desktop_access_desc),
            titleTrailing = {
                PSwitch(checked = remoteAccessEnabled, enabled = enabled, onCheckedChange = { enable ->
                    scope.launchSafe {
                        if (setRemoteAccessEnabled(enable) && enable && supportsBackgroundService && !Permission.POST_NOTIFICATIONS.isGranted()) {
                            confirmActionAsync(Res.string.grant_permission, Res.string.service_notification_prompt, callback = {
                                sendEvent(OpenNotificationSettingsEvent)
                            })
                        }
                    }
                })
            },
        )
        if (accessible) {
            val webVM: DesktopAccessSettingsViewModel = viewModel { DesktopAccessSettingsViewModel() }
            val lanIpv4Addresses by webVM.lanIpv4Addresses.collectAsState()
            LaunchedEffect(webVM) { webVM.observeNetworkAddresses() }
            lanIpv4Addresses?.let {
                WebAddressPager(
                    lanIpv4Addresses = it,
                    showAddressGuide = showAddressGuide,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                if (accessible && onlineCount > 0) {
                    OnlineSessionsIndicator(
                        count = onlineCount,
                        onClick = { navController.navigate(Routing.Connections) },
                    )
                }
            }
            PTextButton(
                text = stringResource(Res.string.access_settings),
                onClick = { navController.navigate(Routing.DesktopAccessSettings) },
            )
        }
    }
}
