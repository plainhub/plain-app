@file:OptIn(ExperimentalFoundationApi::class)

package com.ismartcoding.plain.ui.shares.browser

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ismartcoding.plain.ui.components.ButtonType
import com.ismartcoding.plain.models.File as ShareFile
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.ui.components.PIconButton
import com.ismartcoding.plain.ui.audio.AudioQueueViewModel
import com.ismartcoding.plain.ui.files.components.FileListItem
import com.ismartcoding.plain.ui.base.POutlinedButton
import com.ismartcoding.plain.ui.media.FileEntryThumb
import org.jetbrains.compose.resources.stringResource
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.download as ui_drawable_download
import com.ismartcoding.plain.i18n.download
import androidx.compose.foundation.ExperimentalFoundationApi

/** Load-failure strip with a retry action. */
@Composable
internal fun ErrorBanner(onRetry: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(Res.string.cannot_load_share),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
            POutlinedButton(
                text = stringResource(Res.string.retry),
                onClick = onRetry,
                type = ButtonType.DANGER,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

/** FilesPage-style file row: rounded card, shared thumbnail, name + size, select checkbox. */
@Composable
internal fun EntryRow(
    entry: ShareFile,
    playbackPath: String?,
    audioQueueVM: AudioQueueViewModel,
    selectMode: Boolean,
    selected: Boolean,
    busy: Boolean,
    previewLoading: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDownload: () -> Unit,
) {
    val thumbnail: suspend () -> Any? = remember(entry) { { SharedThumbCache.thumbModel(entry) } }
    FileListItem(
        file = entry,
        isSelected = selected,
        isSelectMode = selectMode,
        onClick = onClick,
        onLongClick = onLongClick,
        audioQueueVM = audioQueueVM,
        playbackPath = playbackPath,
        showDate = false,
        thumbnail = {
            FileEntryThumb(
                name = entry.name,
                path = "",
                isDir = entry.isDir,
                isMedia = SharedThumbCache.isThumbable(entry),
                remoteThumb = thumbnail,
            )
        },
        trailing = if (!selectMode && !busy && !previewLoading) ({
            PIconButton(
                icon = UiRes.drawable.ui_drawable_download,
                contentDescription = stringResource(Res.string.download),
                tint = MaterialTheme.colorScheme.primary,
                click = onDownload,
            )
        }) else null,
        status = if (previewLoading) ({
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }) else null,
    )
}
