package com.ismartcoding.plain.platform.network

import com.ismartcoding.plain.platform.permissions.Permission

expect fun localNetworkPermission(): Permission?

internal expect fun localNetworkSettingsRequired(): Boolean
