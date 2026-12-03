package com.ismartcoding.plain.ui.videos


import androidx.compose.runtime.getValue

import com.ismartcoding.plain.ui.extensions.getRotatedSize
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ismartcoding.plain.models.Tag
import com.ismartcoding.plain.models.TagRelation
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.lib.extensions.formatBytes
import com.ismartcoding.plain.features.media.fileMimeType
import com.ismartcoding.plain.platform.system.formatDateTime
import com.ismartcoding.plain.ui.base.BottomSpace
import com.ismartcoding.plain.ui.base.PCard
import com.ismartcoding.plain.ui.base.PListItem
import com.ismartcoding.plain.ui.base.PModalBottomSheet
import com.ismartcoding.plain.ui.base.PSectionTitle
import com.ismartcoding.plain.ui.base.VerticalSpace
import com.ismartcoding.plain.ui.base.dragselect.DragSelectState
import com.ismartcoding.plain.ui.components.FileRenameDialog
import com.ismartcoding.plain.ui.components.TagSelector
import com.ismartcoding.plain.ui.media.VideoMetaRows
import com.ismartcoding.plain.ui.tags.TagsViewModel
import com.ismartcoding.plain.ui.videos.VideosViewModel
import com.ismartcoding.plain.ui.theme.PlainTheme
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ViewVideoBottomSheet(
    videosVM: VideosViewModel,
    tagsVM: TagsViewModel,
    tagsMap: Map<String, List<TagRelation>>,
    tagsState: List<Tag>,
    dragSelectState: DragSelectState,
) {
    val m = videosVM.selectedItem.value ?: return
    val onDismiss = {
        videosVM.selectedItem.value = null
    }
    val viewSize by remember {
        mutableStateOf(m.getRotatedSize())
    }

    if (videosVM.showRenameDialog.value) {
        FileRenameDialog(path = m.path, onDismiss = {
            videosVM.showRenameDialog.value = false
        }, onRename = { p, name -> videosVM.source.files.rename(p, name) }, onRenamed = {
            videosVM.reloadAfterMediaChange(tagsVM)
            onDismiss()
        })
    }

    PModalBottomSheet(onDismissRequest = { onDismiss() }) {
        LazyColumn {
            item {
                VerticalSpace(16.dp)
            }
            item {
                VideoActionButtons(m, videosVM, tagsVM, dragSelectState, onDismiss)
            }
            if (!videosVM.trash.value) {
                item {
                    VerticalSpace(dp = 16.dp)
                    PSectionTitle(title = stringResource(Res.string.tags))
                    TagSelector(
                        data = m,
                        tagsVM = tagsVM,
                        tagsMap = tagsMap,
                        tagsState = tagsState,
                        onChangedAsync = { videosVM.reloadAfterMediaChange(tagsVM) }
                    )
                }
            }
            item {
                VerticalSpace(dp = 16.dp)
                VideoPathCard(m)
            }
            item {
                VerticalSpace(dp = 16.dp)
                PCard(modifier = Modifier.padding(horizontal = PlainTheme.PAGE_HORIZONTAL_MARGIN)) {
                    PListItem(title = stringResource(Res.string.file_size), value = m.size.formatBytes())
                    PListItem(title = stringResource(Res.string.type), value = m.fileMimeType())
                    PListItem(title = stringResource(Res.string.dimensions), value = "${viewSize.width}\u00d7${viewSize.height}")
                    PListItem(title = stringResource(Res.string.created_at), value = m.createdAt.formatDateTime())
                    PListItem(title = stringResource(Res.string.updated_at), value = m.updatedAt.formatDateTime())
                    VideoMetaRows(path = m.path, loadMeta = { videosVM.source.media.videoInfo(it) })
                }
            }
            item {
                BottomSpace()
            }
        }
    }
}
