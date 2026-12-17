package com.ismartcoding.plain.platform.system

import com.ismartcoding.plain.HttpServerManager
import com.ismartcoding.plain.Prefs
import com.ismartcoding.plain.features.settings.ServiceState
import com.ismartcoding.plain.preferences.PrefKeys

suspend fun setRemoteAccessEnabled(enabled: Boolean): Boolean {
    if (enabled) HttpServerManager.awaitInitialStatus()
    if (enabled && HttpServerManager.httpServerState.value != ServiceState.STARTED &&
        !HttpServerManager.configure(true)
    ) return false
    return Prefs.set(PrefKeys.REMOTE_ACCESS, enabled)
}
