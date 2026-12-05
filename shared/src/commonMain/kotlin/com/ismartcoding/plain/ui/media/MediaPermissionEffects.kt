package com.ismartcoding.plain.ui.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.eventFlow
import androidx.lifecycle.repeatOnLifecycle
import com.ismartcoding.plain.events.PermissionsResultEvent
import com.ismartcoding.plain.features.permissions.allGranted
import com.ismartcoding.plain.features.web.AccessFeature
import com.ismartcoding.plain.lib.Channel
import com.ismartcoding.plain.models.MediaChange
import com.ismartcoding.plain.models.MediaDataType
import com.ismartcoding.plain.platform.files.systemStorageDirectories
import com.ismartcoding.plain.platform.permissions.FeaturePermission
import com.ismartcoding.plain.platform.permissions.imageLibraryPermission
import com.ismartcoding.plain.platform.system.AppFeatureType
import com.ismartcoding.plain.platform.system.DataType
import com.ismartcoding.plain.rust.graphql.AppSubscriptions
import com.ismartcoding.plain.rust.graphql.ContentSource
import com.ismartcoding.plain.rust.graphql.SubscriptionUpdate
import com.ismartcoding.plain.rust.graphql.changes
import com.ismartcoding.plain.ui.components.NeedPermissionColumn
import com.ismartcoding.plain.ui.components.ToastManager
import com.ismartcoding.plain.ui.files.FilesFolderAccessPrompt
import com.ismartcoding.plain.ui.files.rememberFolderPicker
import com.ismartcoding.plain.ui.navigation.NavLoadGate
import com.ismartcoding.plain.ui.permissions.RemotePermissionEffects
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.file_text
import com.ismartcoding.plain.ui.resources.image
import com.ismartcoding.plain.ui.resources.music
import com.ismartcoding.plain.ui.resources.video
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach

private enum class LocalMediaAccess { NONE, BROWSE, LIMITED_PHOTOS }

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
    reload: CoroutineScope.() -> Unit,
): Boolean {
    val source = mediaVM.source
    val hasPermission = mediaVM.hasPermission
    val currentReload by rememberUpdatedState(reload)
    if (source is ContentSource.Remote) {
        val scope = rememberCoroutineScope()
        RemotePermissionEffects(source, mediaVM.accessFeature, hasPermission) {
            initialLoadGate?.await()
            scope.currentReload()
        }
        return false
    }
    val photoType = when (mediaVM.dataType) {
        DataType.IMAGE -> MediaDataType.IMAGE
        DataType.VIDEO -> MediaDataType.VIDEO
        else -> null
    }
    var access by remember(mediaVM) { mutableStateOf(LocalMediaAccess.NONE) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(mediaVM, lifecycle, initialLoadGate) {
        merge(
            flowOf(Unit),
            Channel.sharedFlow.filterIsInstance<PermissionsResultEvent>().map { Unit },
            lifecycle.eventFlow.filter { it == Lifecycle.Event.ON_RESUME }.map { Unit },
        ).map {
            when {
                !mediaVM.hasLocalMediaAccess() -> LocalMediaAccess.NONE
                photoType != null && hasLimitedPhotoLibraryAccess() -> LocalMediaAccess.LIMITED_PHOTOS
                else -> LocalMediaAccess.BROWSE
            }
        }.distinctUntilChanged().collectLatest { mode ->
            access = mode
            hasPermission.value = mode != LocalMediaAccess.NONE
            suspend fun load() {
                initialLoadGate?.await()
                coroutineScope { currentReload() }
            }
            when (mode) {
                LocalMediaAccess.NONE -> Unit
                LocalMediaAccess.BROWSE -> load()
                LocalMediaAccess.LIMITED_PHOTOS -> {
                    try {
                        observeLimitedPhotoLibrary(
                            lifecycle,
                            checkNotNull(photoType),
                            AppSubscriptions.subscription<MediaChange>("mediaUpdated", "{ types }"),
                            reload = ::load,
                        )
                    } catch (canceled: CancellationException) {
                        throw canceled
                    } catch (error: Exception) {
                        mediaVM.showLoading.value = false
                        ToastManager.showErrorToast(error.message ?: error.toString())
                    }
                }
            }
        }
    }
    return access == LocalMediaAccess.LIMITED_PHOTOS
}

internal suspend fun observeLimitedPhotoLibrary(
    lifecycle: Lifecycle,
    type: MediaDataType,
    updates: Flow<SubscriptionUpdate<MediaChange>>,
    reload: suspend () -> Unit,
) = lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
    updates
        .onEach { if (it is SubscriptionUpdate.Failed) throw it.error }
        .changes { type in it.types }
        .collect { reload() }
}
