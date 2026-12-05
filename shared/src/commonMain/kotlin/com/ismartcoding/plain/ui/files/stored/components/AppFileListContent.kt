package com.ismartcoding.plain.ui.files.stored.components

import com.ismartcoding.plain.i18n.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.ismartcoding.plain.ui.base.PCircularProgressIndicator
import com.ismartcoding.plain.ui.base.BottomSpace
import com.ismartcoding.plain.ui.base.pullrefresh.LoadMoreRefreshContent
import com.ismartcoding.plain.ui.components.NoDataView
import com.ismartcoding.plain.ui.media.viewer.previewer.MediaPreviewerState
import com.ismartcoding.plain.ui.media.viewer.previewer.rememberTransformItemState
import com.ismartcoding.plain.ui.audio.AudioQueueViewModel
import com.ismartcoding.plain.ui.files.stored.VAppFile
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.package_open as ui_drawable_package_open

@Composable
fun AppFileListContent(
    navController: NavHostController,
    files: List<VAppFile>,
    isLoading: Boolean,
    noMore: Boolean,
    previewerState: MediaPreviewerState,
    audioQueueVM: AudioQueueViewModel,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
) {
    val source = com.ismartcoding.plain.ui.navigation.LocalContentSource.current
    var selectedFile by remember { mutableStateOf<VAppFile?>(null) }

    if (selectedFile != null) {
        AppFileInfoBottomSheet(
            file = selectedFile!!,
            onDismiss = { selectedFile = null }
        )
    }

    if (isLoading) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            PCircularProgressIndicator()
        }
        return
    }

    if (files.isEmpty()) {
        NoDataView(
            icon = UiRes.drawable.ui_drawable_package_open,
            message = stringResource(Res.string.no_app_files),
            showRefreshButton = true,
            onRefresh = onRefresh,
        )
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 8.dp),
    ) {
        items(files, key = { it.appFile.id }) { file ->
            val itemState = rememberTransformItemState()
            AppFileListItem(
                file = file,
                itemState = itemState,
                previewerState = previewerState,
                audioQueueVM = audioQueueVM,
                onClick = {
                    openAppFile(files, file, navController, previewerState, itemState, audioQueueVM, source)
                },
                onLongClick = {
                    selectedFile = file
                },
            )
        }
        item {
            if (files.isNotEmpty() && !noMore) {
                LaunchedEffect(Unit) { onLoadMore() }
            }
            LoadMoreRefreshContent(noMore)
            BottomSpace()
        }
    }
}
