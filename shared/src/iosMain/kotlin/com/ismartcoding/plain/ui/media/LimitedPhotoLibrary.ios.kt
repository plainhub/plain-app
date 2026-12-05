@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.ismartcoding.plain.ui.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.uikit.LocalUIViewController
import platform.Photos.PHAccessLevelReadWrite
import platform.Photos.PHAuthorizationStatusLimited
import platform.Photos.PHPhotoLibrary
import platform.PhotosUI.presentLimitedLibraryPickerFromViewController

internal actual fun hasLimitedPhotoLibraryAccess(): Boolean =
    PHPhotoLibrary.authorizationStatusForAccessLevel(PHAccessLevelReadWrite) == PHAuthorizationStatusLimited

@Composable
internal actual fun rememberPhotoLibraryPicker(): (() -> Unit)? {
    val controller = LocalUIViewController.current
    return remember(controller) {
        { PHPhotoLibrary.sharedPhotoLibrary().presentLimitedLibraryPickerFromViewController(controller) }
    }
}
