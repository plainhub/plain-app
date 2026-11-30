package com.ismartcoding.plain.platform.system

import kotlinx.serialization.Serializable
import com.ismartcoding.plain.rust.native.RustHostReports
import com.ismartcoding.plain.platform.network.bonjourPermission
import com.ismartcoding.plain.lib.JsonHelper
import com.ismartcoding.plain.lib.coMain
import com.ismartcoding.plain.platform.permissions.Permission
import com.ismartcoding.plain.events.PermissionsResultEvent
import com.ismartcoding.plain.lib.logcat.LogCat
import com.ismartcoding.plain.lib.sendEvent

@Serializable
private data class LocalNetworkPermissionResult(val localNetwork: Boolean)

object IosPermissionCallback {

    fun onPermissionResult(permissionName: String, granted: Boolean) {
        LogCat.d("IosPermissionCallback: $permissionName granted=$granted")
        val permission = runCatching { Permission.valueOf(permissionName) }.getOrNull()
        if (permission == Permission.ACCESS_LOCAL_NETWORK) {
            coMain {
                val report = LocalNetworkPermissionResult(granted)
                RustHostReports.permissions(JsonHelper.jsonEncode(report))
                bonjourPermission.value = granted
                sendEvent(PermissionsResultEvent(mapOf(permission.toSysPermission() to granted)))
            }
            return
        }
        val key = permission?.toSysPermission() ?: permissionName
        sendEvent(PermissionsResultEvent(mapOf(key to granted)))
    }
}
