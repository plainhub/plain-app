package com.ismartcoding.plain.ui.media.viewer

import com.ismartcoding.plain.models.DlnaCastType
import com.ismartcoding.plain.features.files.FilesClient
import com.ismartcoding.plain.features.media.MediaClient

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

import com.ismartcoding.plain.models.Video as MediaVideo
import com.ismartcoding.plain.models.Image as MediaImage
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ismartcoding.plain.features.chat.models.MessageFile
import com.ismartcoding.plain.models.Image
import com.ismartcoding.plain.models.Tag
import com.ismartcoding.plain.models.TagRelation
import com.ismartcoding.plain.models.Video
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.lib.extensions.formatBytes
import com.ismartcoding.plain.lib.extensions.isUrl
import com.ismartcoding.plain.ui.platform.media.ImageMetaRows
import com.ismartcoding.plain.platform.files.fileSize
import com.ismartcoding.plain.platform.system.formatDateTime
import com.ismartcoding.plain.ui.platform.media.formatImageMetaTexts
import com.ismartcoding.plain.ui.platform.media.tryDecodeQrCode
import com.ismartcoding.plain.ui.base.BottomSpace
import com.ismartcoding.plain.ui.base.PCard
import com.ismartcoding.plain.ui.base.PListItem
import com.ismartcoding.plain.ui.base.PModalBottomSheet
import com.ismartcoding.plain.ui.base.PSectionTitle
import com.ismartcoding.plain.ui.base.VerticalSpace
import com.ismartcoding.plain.ui.components.FileRenameDialog
import com.ismartcoding.plain.ui.components.QrScanResultBottomSheet
import com.ismartcoding.plain.ui.components.TagSelector
import com.ismartcoding.plain.ui.media.VideoMetaRows
import com.ismartcoding.plain.ui.tags.TagsViewModel
import com.ismartcoding.plain.ui.casting.CastDialog
import com.ismartcoding.plain.ui.theme.PlainTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.ismartcoding.plain.ui.state.launchSafe
import org.jetbrains.compose.resources.stringResource
import com.ismartcoding.plain.ui.casting.CastViewModel

data class PreviewTrashActions(
    val trashed: Boolean,
    val trash: (PreviewItem) -> Unit,
    val restore: (PreviewItem) -> Unit,
    val delete: (PreviewItem) -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ViewMediaBottomSheet(
    m: PreviewItem,
    tagsVM: TagsViewModel? = null,
    tagsMap: Map<String, List<TagRelation>>? = null,
    tagsState: List<Tag> = emptyList(),
    onDismiss: () -> Unit = {},
    onRenamedAsync: suspend () -> Unit = {},
    trashActions: PreviewTrashActions? = null,
    onTagsChangedAsync: suspend () -> Unit = {},
    castViewModel: CastViewModel? = null,
) {
    var showRenameDialog by remember { mutableStateOf(false) }
    var showQrScanResult by remember { mutableStateOf(false) }
    var qrScanResult by remember { mutableStateOf("") }
    // Local copy of `m.size` so the bottom sheet recomposes when the lazy
    // stat below fills in the missing byte count for `app://` images that
    // arrived via the markdown preview path. `PreviewItem.size` is a plain
    // `var`, so writing back to it from a coroutine wouldn't trigger a
    // recomposition — this local `MutableLongState` does.
    var displaySize by remember(m) { mutableLongStateOf(m.size) }

    // Host the DLNA cast dialog when a CastViewModel is provided. Selecting a
    // device enters cast mode and dismisses this info sheet.
    if (castViewModel != null) {
        CastDialog(castViewModel, onDeviceSelected = {
            castViewModel.enterCastMode()
            castViewModel.cast(m.path, if (m.isVideo()) DlnaCastType.VIDEO else DlnaCastType.IMAGE)
            onDismiss()
        })
    }

    if (showRenameDialog) {
        FileRenameDialog(path = m.path, onDismiss = { showRenameDialog = false }, onRename = { p, name -> m.source.files.rename(p, name) }, onRenamed = {
            m.path = it
            onRenamedAsync()
            onDismiss()
        })
    }

    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        if (m.data is MediaImage) {
            scope.launchSafe {
                qrScanResult = kotlinx.coroutines.withContext(Dispatchers.Default) { tryDecodeQrCode(m.path, m.source).orEmpty() }
            }
        }
        // `PreviewItem` rows built from raw markdown (`<img src="app://…">` or
        // `![alt](app://…)`) have no associated `MessageFile` / `MediaImage`, so the
        // caller never gets a chance to set `size` at construction time. Stat
        // the file lazily here so we don't pay the cost for every image in the
        // document on every recomposition — only the one the user is currently
        // inspecting. Remote URLs are skipped; their "size" would just be the
        // byte count of an HTTP download, which the previewer doesn't surface.
        if (displaySize <= 0L && !m.path.isUrl()) {
            scope.launch(Dispatchers.Default) {
                val stat = if (m.source is com.ismartcoding.plain.rust.graphql.ContentSource.Remote) m.source.files.size(m.path) else fileSize(m.path)
                if (stat > 0L) displaySize = stat
            }
        }
    }

    PModalBottomSheet(onDismissRequest = { onDismiss() }) {
        LazyColumn {
            item { VerticalSpace(16.dp) }
            item {
                ViewMediaActionButtons(
                    m = m, qrScanResult = qrScanResult,
                    onShowQrScanResult = { showQrScanResult = true },
                    onShowRenameDialog = { showRenameDialog = true },
                    trashActions = trashActions, onDismiss = onDismiss,
                    onCast = castViewModel?.let { vm -> { vm.showCastDialog.value = true } })
            }
            if ((m.data is MediaImage || m.data is MediaVideo) && tagsVM != null && tagsMap != null) {
                item {
                    VerticalSpace(dp = 16.dp)
                    PSectionTitle(title = stringResource(Res.string.tags))
                    TagSelector(
                        data = m.data, tagsVM = tagsVM, tagsMap = tagsMap,
                        tagsState = tagsState, onChangedAsync = { onTagsChangedAsync() })
                    VerticalSpace(dp = 16.dp)
                }
            }
            item { ViewMediaPathCard(m = m) }
            item {
                VerticalSpace(dp = 16.dp)
                PCard(modifier = Modifier.padding(horizontal = PlainTheme.PAGE_HORIZONTAL_MARGIN)) {
                    PListItem(title = stringResource(Res.string.file_size), value = displaySize.formatBytes())
                    val mimeType = m.getMimeType()
                    if (mimeType.isNotEmpty()) {
                        PListItem(title = stringResource(Res.string.type), value = mimeType)
                    }
                    val intrinsicSize = m.intrinsicSize
                    if (intrinsicSize.width > 0 && intrinsicSize.height > 0) {
                        PListItem(title = stringResource(Res.string.dimensions), value = "${intrinsicSize.width}\u00d7${intrinsicSize.height}")
                    }
                    if (m.data is MediaImage) {
                        PListItem(title = stringResource(Res.string.created_at), value = m.data.createdAt.formatDateTime())
                        PListItem(title = stringResource(Res.string.updated_at), value = m.data.updatedAt.formatDateTime())
                        ImageMetaRows(path = m.path, loadMeta = { m.source.media.imageInfo(it) }, formatTexts = { mt -> formatImageMetaTexts(mt) })
                    } else if (m.data is MediaVideo) {
                        PListItem(title = stringResource(Res.string.created_at), value = m.data.createdAt.formatDateTime())
                        PListItem(title = stringResource(Res.string.updated_at), value = m.data.updatedAt.formatDateTime())
                        VideoMetaRows(path = m.path, loadMeta = { m.source.media.videoInfo(it) })
                    } else if (m.path.isUrl()) {
                    } else if (mimeType.startsWith("image/")) {
                        ImageMetaRows(path = m.path, loadMeta = { m.source.media.imageInfo(it) }, formatTexts = { mt -> formatImageMetaTexts(mt) })
                    } else if (mimeType.startsWith("video/")) {
                        VideoMetaRows(path = m.path, loadMeta = { m.source.media.videoInfo(it) })
                    }
                }
            }
            item { BottomSpace() }
        }
    }

    if (showQrScanResult) {
        QrScanResultBottomSheet(
            qrScanResult,
            title = stringResource(Res.string.scan_result),
            copyLabel = stringResource(Res.string.scan_result),
        ) { showQrScanResult = false }
    }
}
