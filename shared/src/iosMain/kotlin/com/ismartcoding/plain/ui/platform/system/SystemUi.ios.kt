package com.ismartcoding.plain.ui.platform.system

import com.ismartcoding.plain.platform.system.IosPlatformRegistry
import com.ismartcoding.plain.platform.system.has

import com.ismartcoding.plain.platform.files.restore

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.window.DialogProperties
import com.ismartcoding.plain.ui.media.viewer.video.VideoState
import platform.UIKit.UIApplication

internal actual val stayOnlineDialogProperties = DialogProperties(
    usePlatformDefaultWidth = false,
    dismissOnClickOutside = false,
    scrimColor = Color.Black,
)

actual fun isGestureInteractionMode(): Boolean = true

actual fun keepScreenOn(enabled: Boolean) {
    UIApplication.sharedApplication.setIdleTimerDisabled(enabled)
}

actual fun hideNavigationBar() {
    // iOS has no legacy navigation bar; controlled via Compose safe areas.
}

actual fun showNavigationBar() {
    // iOS has no legacy navigation bar; controlled via Compose safe areas.
}

@Composable
actual fun setImmersiveFullscreen() {
    // Tell Swift to create a PassThroughWindow (above all other windows,
    // including the Compose Dialog window) whose root VC hides the Status Bar
    // and Home Indicator. The window's hitTest returns nil so touches pass
    // through to the Compose Dialog below.
    SideEffect {
        IosPlatformRegistry.setImmersive(enabled = true)
    }
}

actual fun exitImmersiveFullscreen() {
    // Dismiss the PassThroughWindow and restore the previous key window.
    IosPlatformRegistry.setImmersive(enabled = false)
}

actual fun setSystemBarsVisible(visible: Boolean) {
    // Mirror the immersive toggle: visible bars => not immersive.
    IosPlatformRegistry.setImmersive(enabled = !visible)
}


actual fun applySystemBarAppearanceForDarkTheme(useDarkTheme: Boolean) {
    // iOS: status bar appearance is controlled via UIViewController.preferredStatusBarStyle.
    // The ComposeHostingController (Swift) handles immersive toggling; normal
    // light/dark status bar styling is left to Compose Multiplatform defaults.
}

actual fun hasPipMode(): Boolean = false

actual fun enterPipMode(videoState: VideoState): Boolean = false
