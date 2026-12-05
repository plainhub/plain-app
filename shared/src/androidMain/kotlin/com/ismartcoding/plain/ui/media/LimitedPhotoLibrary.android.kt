package com.ismartcoding.plain.ui.media

import com.ismartcoding.plain.platform.system.AppFeatureType

internal actual fun hasLimitedPhotoLibraryAccess(): Boolean = false

internal actual fun photoLibrarySettingsAction(feature: AppFeatureType): (() -> Unit)? = null
