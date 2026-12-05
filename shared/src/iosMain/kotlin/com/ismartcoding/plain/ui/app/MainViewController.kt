package com.ismartcoding.plain.ui.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.window.ComposeUIViewController
import platform.UIKit.UIViewController

fun MainViewController(): UIViewController = ComposeUIViewController {
    WithIosTextScale { AppContent() }
}

@Composable
internal fun WithIosTextScale(content: @Composable () -> Unit) {
    val systemDensity = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(systemDensity.density, systemDensity.fontScale * (17f / 16f)),
        content = content,
    )
}
