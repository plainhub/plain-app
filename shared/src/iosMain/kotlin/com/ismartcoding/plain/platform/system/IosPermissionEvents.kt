package com.ismartcoding.plain.platform.system

import com.ismartcoding.plain.platform.permissions.Permission
import com.ismartcoding.plain.events.RequestPermissionsEvent
import com.ismartcoding.plain.events.PermissionsResultEvent
import com.ismartcoding.plain.lib.Channel
import com.ismartcoding.plain.lib.logcat.LogCat
import com.ismartcoding.plain.lib.receiveEventHandler
import com.ismartcoding.plain.platform.permissions.isGranted
import com.ismartcoding.plain.ui.permissions.showPermissionDeniedDialog
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onSubscription

object IosPermissionEvents {
    internal var eventJob: Job? = null
        private set

    fun register() {
        if (eventJob?.isActive == true) return
        eventJob = receiveEventHandler<RequestPermissionsEvent> { event ->
            launch {
                val permission = event.permissions.first()
                LogCat.d("IosPermissionEvents: requesting ${permission.name}")
                if (permission == Permission.ACCESS_LOCAL_NETWORK) {
                    IosPlatformRegistry.requestPermission(permission.name)
                    return@launch
                }
                Channel.sharedFlow
                    .onSubscription { IosPlatformRegistry.requestPermission(permission.name) }
                    .filterIsInstance<PermissionsResultEvent>()
                    .first { it.has(permission) }
                if (!permission.isGranted() && event.showDeniedDialog) {
                    showPermissionDeniedDialog { IosPlatformRegistry.openAppSettings() }
                }
            }
        }
    }
}
