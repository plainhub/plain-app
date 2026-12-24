package com.ismartcoding.plain.ui.web

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.ismartcoding.plain.Prefs
import com.ismartcoding.plain.lib.Channel
import com.ismartcoding.plain.events.PermissionsResultEvent
import com.ismartcoding.plain.events.WindowFocusChangedEvent
import com.ismartcoding.plain.features.permissions.getWebList

@Composable
internal fun WebSettingsEffects(
    permissionList: MutableState<List<AccessItem>>,
) {
    LaunchedEffect(Unit) {
        Prefs.apiAccessFeatures.collect { permissionList.value = getWebList() }
    }
    // Shizuku authorization can change while this page is open or covered by the
    // wireless debugging page, without a window focus change.
    LifecycleResumeEffect(Unit) {
        permissionList.value = getWebList()
        onPauseOrDispose { }
    }
    val sharedFlow = Channel.sharedFlow

    LaunchedEffect(sharedFlow) {
        sharedFlow.collect { event ->
            when (event) {
                is PermissionsResultEvent -> {
                    permissionList.value = getWebList()
                }
                is WindowFocusChangedEvent -> {
                    permissionList.value = getWebList()
                }
            }
        }
    }
}
