package com.ismartcoding.plain.platform.system

import com.ismartcoding.plain.lib.logcat.LogCat
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationOpenSettingsURLString
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

actual fun launchUrl(url: String) {
    val nsUrl = NSURL.URLWithString(url) ?: return
    dispatch_async(dispatch_get_main_queue()) {
        UIApplication.sharedApplication.openURL(nsUrl, mapOf<Any?, Any?>(), null)
    }
}

actual fun openAppSettings() = launchUrl(UIApplicationOpenSettingsURLString)

actual fun shareText(text: String) {
    val controller = IosPlatformRegistry.shareController()
    if (controller == null) {
        LogCat.w("Launcher.ios: no share controller registered, shareText ignored")
        return
    }
    controller.shareText(text)
}

actual fun shareFile(path: String, email: String, subject: String) = shareFiles(listOf(path))

actual fun shareFileAs(path: String, displayName: String) = shareFiles(listOf(path))

actual fun shareFiles(paths: List<String>) {
    val controller = IosPlatformRegistry.shareController()
    if (controller == null) {
        LogCat.w("Launcher.ios: no share controller registered, shareFiles ignored")
        return
    }
    controller.shareFiles(paths)
}

actual fun openFileExternal(path: String) {
    val controller = IosPlatformRegistry.shareController()
    if (controller == null) {
        LogCat.w("Launcher.ios: no share controller registered, openFileExternal ignored")
        return
    }
    controller.openFileExternal(path)
}

actual fun isFileShareable(path: String): Boolean = platform.Foundation.NSFileManager.defaultManager.isReadableFileAtPath(path)
