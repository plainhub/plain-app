package com.ismartcoding.plain.ui.permissions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import com.ismartcoding.plain.platform.permissions.Permission

@Composable
internal actual fun rememberLocalNetworkPermission(permission: Permission): State<Boolean?> =
    rememberNetworkPermission(permission)
