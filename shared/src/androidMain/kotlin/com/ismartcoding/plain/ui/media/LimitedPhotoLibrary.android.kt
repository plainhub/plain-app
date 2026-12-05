package com.ismartcoding.plain.ui.media

import androidx.compose.runtime.Composable

internal actual fun hasLimitedPhotoLibraryAccess(): Boolean = false

@Composable
internal actual fun rememberPhotoLibraryPicker(): (() -> Unit)? = null
