package com.ismartcoding.plain.ui.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import com.ismartcoding.plain.events.PermissionsResultEvent
import com.ismartcoding.plain.features.permissions.allGranted
import com.ismartcoding.plain.features.web.AccessFeature
import com.ismartcoding.plain.lib.Channel
import com.ismartcoding.plain.platform.files.systemStorageDirectories
import com.ismartcoding.plain.platform.permissions.FeaturePermission
import com.ismartcoding.plain.platform.permissions.imageLibraryPermission
import com.ismartcoding.plain.platform.system.AppFeatureType
import com.ismartcoding.plain.platform.system.DataType
import com.ismartcoding.plain.rust.graphql.ContentSource
import com.ismartcoding.plain.ui.components.NeedPermissionColumn
import com.ismartcoding.plain.ui.components.refreshStoragePermission
import com.ismartcoding.plain.ui.components.rememberLifecycleEvent
import com.ismartcoding.plain.ui.files.FilesFolderAccessPrompt
import com.ismartcoding.plain.ui.files.rememberFolderPicker
import com.ismartcoding.plain.ui.navigation.NavLoadGate
import com.ismartcoding.plain.ui.permissions.RemotePermissionEffects
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.file_text
import com.ismartcoding.plain.ui.resources.image
import com.ismartcoding.plain.ui.resources.music
import com.ismartcoding.plain.ui.resources.video

internal val BaseMediaViewModel<*>.mediaPermission: FeaturePermission?
    get() = when {
        source is ContentSource.Local && (dataType == DataType.IMAGE || dataType == DataType.VIDEO) -> imageLibraryPermission()
        source.usesSystemDirectoryPicker -> null
        else -> AppFeatureType.FILES.getPermission()!!
    }

internal fun BaseMediaViewModel<*>.hasLocalMediaAccess(): Boolean =
    mediaPermission?.let { allGranted(it.permissions) } ?: systemStorageDirectories().isNotEmpty()

@Composable
internal fun MediaAccessPrompt(mediaVM: BaseMediaViewModel<*>) {
    val permission = mediaVM.mediaPermission
    if (permission == null) {
        FilesFolderAccessPrompt(rememberFolderPicker(mediaVM.source))
        return
    }
    val icon = when (mediaVM.dataType) {
        DataType.IMAGE -> UiRes.drawable.image
        DataType.VIDEO -> UiRes.drawable.video
        DataType.AUDIO -> UiRes.drawable.music
        DataType.DOC -> UiRes.drawable.file_text
        else -> error("Unsupported media type: ${mediaVM.dataType}")
    }
    val feature = if (mediaVM.dataType == DataType.DOC) AccessFeature.FILES else mediaVM.accessFeature
    NeedPermissionColumn(icon, permission, feature = feature)
}

@Composable
internal fun MediaPermissionEffects(
    mediaVM: BaseMediaViewModel<*>,
    initialLoadGate: NavLoadGate?,
    reload: () -> Unit,
) {
    val source = mediaVM.source
    val hasPermission = mediaVM.hasPermission
    if (source is ContentSource.Remote) {
        RemotePermissionEffects(source, mediaVM.accessFeature, hasPermission) {
            initialLoadGate?.await()
            reload()
        }
        return
    }
    val granted = mediaVM::hasLocalMediaAccess
    LaunchedEffect(mediaVM) {
        hasPermission.value = granted()
        if (hasPermission.value) {
            initialLoadGate?.await()
            reload()
        }
    }
    LaunchedEffect(Channel.sharedFlow, mediaVM) {
        Channel.sharedFlow.collect { event ->
            if (event is PermissionsResultEvent) refreshStoragePermission(hasPermission, granted, reload)
        }
    }
    val lifecycleEvent = rememberLifecycleEvent()
    LaunchedEffect(lifecycleEvent, mediaVM) {
        if (lifecycleEvent == Lifecycle.Event.ON_RESUME) refreshStoragePermission(hasPermission, granted, reload)
    }
}
