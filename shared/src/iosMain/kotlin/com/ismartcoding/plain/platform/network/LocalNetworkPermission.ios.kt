package com.ismartcoding.plain.platform.network

import kotlinx.coroutines.flow.MutableStateFlow
import com.ismartcoding.plain.platform.permissions.Permission

actual fun localNetworkPermission(): Permission? = Permission.ACCESS_LOCAL_NETWORK

internal val bonjourPermission = MutableStateFlow<Boolean?>(null)
internal actual fun localNetworkSettingsRequired(): Boolean = bonjourPermission.value == false
