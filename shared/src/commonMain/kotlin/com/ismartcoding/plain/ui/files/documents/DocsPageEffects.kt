package com.ismartcoding.plain.ui.files.documents

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.ismartcoding.plain.Prefs
import com.ismartcoding.plain.ui.platform.system.isGestureInteractionMode
import com.ismartcoding.plain.ui.media.MediaPermissionEffects
import com.ismartcoding.plain.ui.media.extensions.reset
import com.ismartcoding.plain.ui.files.MediaFoldersViewModel
import com.ismartcoding.plain.ui.tags.TagsViewModel
import com.ismartcoding.plain.ui.navigation.NavLoadGate
import com.ismartcoding.plain.ui.state.launchSafe
import kotlinx.coroutines.CoroutineScope

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DocsPageEffects(
    docsState: DocsPageState,
    docsVM: DocsViewModel,
    tagsVM: TagsViewModel,
    mediaFoldersVM: MediaFoldersViewModel,
    initialLoadGate: NavLoadGate? = null,
) {
    val reloadAfterGrant: CoroutineScope.() -> Unit = {
        launchSafe(onDone = { docsVM.showLoading.value = false }) {
            docsVM.sortBy.value = Prefs.docSortBy.value
            tagsVM.loadAsync()
            mediaFoldersVM.loadAsync()
            docsVM.loadAsync(tagsVM)
        }
    }

    MediaPermissionEffects(docsVM, initialLoadGate, reloadAfterGrant)

    LaunchedEffect(docsState.dragSelectState.selectMode, !isGestureInteractionMode()) {
        if (docsState.dragSelectState.selectMode || !isGestureInteractionMode()) {
            docsState.scrollBehavior.reset()
        }
    }
}
