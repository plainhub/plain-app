@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.ismartcoding.plain.ui.media

import com.ismartcoding.plain.lib.logcat.LogCat
import com.ismartcoding.plain.lib.toByteArray
import com.ismartcoding.plain.platform.files.deleteFileAt
import com.ismartcoding.plain.platform.files.writeBytesToPath
import com.ismartcoding.plain.platform.system.AppFeatureType
import com.ismartcoding.plain.platform.system.LauncherShortcuts
import com.ismartcoding.plain.platform.system.cacheDirPath
import com.ismartcoding.plain.platform.system.openAppSettings
import platform.Foundation.NSFileManager
import platform.Photos.PHAccessLevelReadWrite
import platform.Photos.PHAuthorizationStatusAuthorized
import platform.Photos.PHAuthorizationStatusLimited
import platform.Photos.PHPhotoLibrary

private val photoSettingsPagePath by lazy { "${cacheDirPath()}/photo-settings-page" }

internal actual fun hasLimitedPhotoLibraryAccess(): Boolean =
    PHPhotoLibrary.authorizationStatusForAccessLevel(PHAccessLevelReadWrite) == PHAuthorizationStatusLimited

internal actual fun photoLibrarySettingsAction(feature: AppFeatureType): (() -> Unit)? = {
    // iOS can terminate the app when the user changes Photos access in Settings.
    if (!writeBytesToPath(photoSettingsPagePath, feature.name.encodeToByteArray())) {
        LogCat.w("Unable to save the Photos settings return page")
    }
    openAppSettings()
}

internal fun restorePhotoSettingsPage() {
    val page = takePhotoSettingsPage(photoSettingsPagePath) {
        PHPhotoLibrary.authorizationStatusForAccessLevel(PHAccessLevelReadWrite) == PHAuthorizationStatusAuthorized
    }
    if (page != null) LauncherShortcuts.open(page.name)
}

internal fun clearPhotoSettingsPage() = deleteFileAt(photoSettingsPagePath)

internal fun takePhotoSettingsPage(path: String, authorized: () -> Boolean): AppFeatureType? {
    val files = NSFileManager.defaultManager
    val saved = files.contentsAtPath(path) ?: return null
    if (!files.removeItemAtPath(path, null)) {
        LogCat.w("Unable to consume the Photos settings return page")
        return null
    }
    if (!authorized()) return null
    return when (saved.toByteArray().decodeToString()) {
        AppFeatureType.IMAGES.name -> AppFeatureType.IMAGES
        AppFeatureType.VIDEOS.name -> AppFeatureType.VIDEOS
        else -> null
    }
}
