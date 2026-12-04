package com.ismartcoding.plain.ui.files

import com.ismartcoding.plain.rust.graphql.ContentSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.ismartcoding.plain.lib.Channel
import com.ismartcoding.plain.ui.navigation.PBackHandler
import com.ismartcoding.plain.features.files.FilesType
import com.ismartcoding.plain.events.PermissionsResultEvent
import com.ismartcoding.plain.Prefs
import com.ismartcoding.plain.ui.components.StoragePermissionResumeEffect
import com.ismartcoding.plain.ui.components.DialogHelper
import com.ismartcoding.plain.ui.components.refreshStoragePermission
import com.ismartcoding.plain.ui.media.viewer.previewer.MediaPreviewerState
import com.ismartcoding.plain.ui.audio.AudioQueueViewModel
import com.ismartcoding.plain.ui.state.exitSearchMode
import com.ismartcoding.plain.ui.state.exitSelectMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.ismartcoding.plain.ui.state.launchSafe
import kotlinx.coroutines.withContext

@Composable
internal fun FilesPageEffects(
    filesVM: FilesViewModel, scope: CoroutineScope,
    folderPath: String, previewerState: MediaPreviewerState,
    audioQueueVM: AudioQueueViewModel,
    showingTrash: Boolean,
) {
    val trashActive by rememberUpdatedState(showingTrash)
    val reloadAfterGrant: () -> Unit = {
        if (!trashActive) scope.launchSafe { filesVM.loadAsync() }
    }
    if (filesVM.source is ContentSource.Local) StoragePermissionResumeEffect(filesVM.hasPermission, reloadAfterGrant)
    else com.ismartcoding.plain.ui.permissions.RemotePermissionEffects(
        filesVM.source as ContentSource.Remote, com.ismartcoding.plain.features.web.AccessFeature.FILES, filesVM.hasPermission,
    )
    val canObserveMounts = filesVM.source is ContentSource.Local || filesVM.hasPermission.value
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(filesVM, lifecycle, canObserveMounts) {
        if (!canObserveMounts) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            try {
                filesVM.observeVolumes()
            } catch (canceled: CancellationException) {
                throw canceled
            } catch (error: Exception) {
                DialogHelper.showMessage(error)
            }
        }
    }

    PBackHandler(enabled = previewerState.visible || filesVM.selectMode.value || filesVM.showSearchBar.value || filesVM.showPasteBar.value || filesVM.canNavigateBack()) {
        when {
            previewerState.visible -> scope.launch { previewerState.closeTransform() }
            filesVM.selectMode.value -> filesVM.exitSelectMode()
            filesVM.showSearchBar.value -> {
                filesVM.exitSearchMode()
                scope.launchSafe { filesVM.loadAsync() }
            }
            filesVM.showPasteBar.value -> { filesVM.cutFiles.clear(); filesVM.copyFiles.clear(); filesVM.showPasteBar.value = false }
            filesVM.canNavigateBack() -> {
                filesVM.navigateBack()
                scope.launchSafe { filesVM.loadAsync() }
            }
        }
    }

    LaunchedEffect(folderPath, if (filesVM.source is ContentSource.Remote) filesVM.hasPermission.value else true) {
        if (filesVM.source is ContentSource.Remote && !filesVM.hasPermission.value) return@LaunchedEffect
        try {
            withContext(Dispatchers.Default) {
                if (folderPath.isNotEmpty()) {
                    val rootPath = filesVM.storageRootForPath(folderPath)
                    if (rootPath != null && filesVM.source.exists(folderPath)) {
                        val type = if (rootPath == filesVM.source.appPath) FilesType.APP else FilesType.INTERNAL_STORAGE
                        filesVM.initSelectedPath(rootPath, type, folderPath, folderPath)
                    } else {
                        filesVM.loadLastPathAsync()
                    }
                } else {
                    filesVM.loadLastPathAsync()
                }
                audioQueueVM.loadAsync()
                Prefs.showHiddenFiles.collect {
                    if (!trashActive && (filesVM.hasPermission.value || filesVM.type == FilesType.APP)) {
                        try { filesVM.loadAsync() }
                        catch (canceled: kotlinx.coroutines.CancellationException) { throw canceled }
                        catch (error: Exception) { com.ismartcoding.plain.ui.components.DialogHelper.showMessage(error) }
                    }
                }
            }
        } catch (canceled: kotlinx.coroutines.CancellationException) {
            throw canceled
        } catch (error: Exception) {
            filesVM.isLoading.value = false
            com.ismartcoding.plain.ui.components.DialogHelper.showMessage(error)
        }
    }
    LaunchedEffect(Channel.sharedFlow) {
        Channel.sharedFlow.collect { event ->
            when (event) {
                is PermissionsResultEvent -> if (filesVM.source is ContentSource.Local) refreshStoragePermission(filesVM.hasPermission, reloadAfterGrant)

            }
        }
    }
}
