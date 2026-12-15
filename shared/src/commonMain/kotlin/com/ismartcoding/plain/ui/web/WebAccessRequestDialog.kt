package com.ismartcoding.plain.ui.web

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.ismartcoding.plain.ui.state.launchSafe
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import com.ismartcoding.plain.features.permissions.getWebList
import com.ismartcoding.plain.features.web.AccessFeature
import com.ismartcoding.plain.platform.system.Capability
import com.ismartcoding.plain.platform.system.getDeviceCapabilities
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.lib.logcat.LogCat
import com.ismartcoding.plain.rust.host.terminal.grantTerminalAccess
import com.ismartcoding.plain.ui.app.MainViewModel
import com.ismartcoding.plain.ui.components.ConfirmDialog
import com.ismartcoding.plain.ui.components.DialogHelper
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

internal fun List<AccessItem>.requestedAccess(feature: AccessFeature): AccessItem? =
    if (feature in AccessFeature.hardware) AccessItem(setOf(feature), issues = emptyList())
    else find { feature in it.features }

@Composable
internal fun WebAccessRequestDialog(openTerminalSettings: () -> Unit) {
    val scope = rememberCoroutineScope()
    val access = remember { AccessSettingsState() }
    val request = MainViewModel.pendingWebAccessRequest.value ?: return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val dismissRequest = {
        if (MainViewModel.pendingWebAccessRequest.value === request) MainViewModel.pendingWebAccessRequest.value = null
    }
    val terminal = request.feature == AccessFeature.ADB && Capability.ADB in getDeviceCapabilities()
    val selected = getWebList().requestedAccess(request.feature)
    val label = if (terminal) stringResource(Res.string.terminal_title) else selected?.getText()
    val message = label?.let { stringResource(Res.string.web_access_request_message, it) }
        ?: stringResource(Res.string.not_supported_error)
    LaunchedEffect(request, selected, terminal, message, lifecycle) {
        lifecycle.withResumed { }
        snapshotFlow { DialogHelper.confirmation.value }.first { it == null }
        val permission = selected
        val dialog = ConfirmDialog(
            title = getString(Res.string.web_access_request),
            message = message,
            confirmButton = Pair(getString(if (permission == null && !terminal) Res.string.ok else Res.string.grant_access)) {
                dismissRequest()
                if (terminal) {
                    scope.launchSafe(onError = ::showTerminalAccessError) {
                        if (!grantTerminalAccess()) openTerminalSettings()
                    }
                } else if (permission != null) scope.launchSafe { access.setEnabled(permission.features, true) }
            },
            dismissButton = Pair(getString(Res.string.reject), dismissRequest),
        )
        DialogHelper.confirmation.value = dialog
        try {
            snapshotFlow { DialogHelper.confirmation.value }.first { it !== dialog }
            if (MainViewModel.pendingWebAccessRequest.value === request) MainViewModel.pendingWebAccessRequest.value = null
        } finally {
            if (DialogHelper.confirmation.value === dialog) DialogHelper.confirmation.value = null
        }
    }
}

internal fun showTerminalAccessError(error: Throwable) {
    LogCat.e("Could not update remote terminal access: ${error.message ?: error}")
    DialogHelper.showMessage(Res.string.terminal_access_update_failed)
}
