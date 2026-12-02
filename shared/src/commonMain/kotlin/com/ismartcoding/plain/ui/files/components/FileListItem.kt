package com.ismartcoding.plain.ui.files.components




import com.ismartcoding.plain.ui.theme.listItemPadding
import com.ismartcoding.plain.models.File as FileEntry

import com.ismartcoding.plain.i18n.*

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ismartcoding.plain.lib.extensions.formatBytes
import com.ismartcoding.plain.lib.extensions.isAudioFast
import com.ismartcoding.plain.lib.extensions.isImageFast
import com.ismartcoding.plain.lib.extensions.isVideoFast
import com.ismartcoding.plain.lib.withIO
import com.ismartcoding.plain.features.files.ZipBrowserHelper
import org.jetbrains.compose.resources.pluralStringResource
import com.ismartcoding.plain.ui.base.VerticalSpace
import com.ismartcoding.plain.ui.components.CheckCircle
import com.ismartcoding.plain.ui.media.FileEntryThumb
import com.ismartcoding.plain.ui.media.viewer.previewer.MediaPreviewerState
import com.ismartcoding.plain.ui.media.viewer.previewer.TransformItemState
import com.ismartcoding.plain.platform.system.formatDateTime
import com.ismartcoding.plain.platform.media.audioIsPlayingFlow
import com.ismartcoding.plain.platform.media.audioPlayerProgress
import com.ismartcoding.plain.platform.media.audioSeekTo
import com.ismartcoding.plain.platform.media.audioPause
import com.ismartcoding.plain.platform.media.audioPlay
import com.ismartcoding.plain.ui.audio.AudioQueueViewModel
import com.ismartcoding.plain.ui.audio.player.AudioPlayerPage
import com.ismartcoding.plain.ui.theme.cardBackgroundNormal
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

internal fun FileEntry.inlineAudioPath(playbackPath: String?, selectedPath: String): String? =
    playbackPath?.takeIf { !isDir && it.isNotEmpty() && it == selectedPath && (name.isAudioFast() || path.isAudioFast()) }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileListItem(
    file: FileEntry, isSelected: Boolean, isSelectMode: Boolean,
    itemState: TransformItemState? = null, previewerState: MediaPreviewerState? = null,
    onClick: () -> Unit, onLongClick: () -> Unit, audioQueueVM: AudioQueueViewModel,
    playbackPath: String? = file.path,
    showDate: Boolean = true,
    thumbnail: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    status: (@Composable () -> Unit)? = null,
) {
    val output by com.ismartcoding.plain.features.audio.AudioCommands.output.collectAsState()
    val activePath = file.inlineAudioPath(playbackPath, audioQueueVM.selectedPath.value)
        ?.takeIf { output.source.key == audioQueueVM.source.key }
    val isPlaying by audioIsPlayingFlow().collectAsState()
    var progress by remember(activePath) { mutableFloatStateOf(0f) }
    var durationMs by remember(activePath) { mutableFloatStateOf(0f) }
    var showAudioPlayer by remember { mutableStateOf(false) }

    LaunchedEffect(activePath) {
        if (activePath != null) {
            durationMs = withIO { audioQueueVM.source.media.durationMs(activePath) }.toFloat()
        }
    }

    LaunchedEffect(activePath, isPlaying) {
        if (activePath != null) {
            progress = audioPlayerProgress().toFloat()
            while (isActive && isPlaying) {
                delay(500)
                progress = audioPlayerProgress().toFloat()
            }
        }
    }

    FileListItemCard(isSelected = isSelected) {
        FileListRow(
            file = file, itemState = itemState, previewerState = previewerState,
            isSelected = isSelected, isSelectMode = isSelectMode, isCurrentlyPlaying = activePath != null,
            showDate = showDate, thumbnail = thumbnail, trailing = trailing,
            onClick = onClick, onLongClick = onLongClick,
        )

        status?.invoke()
        if (activePath != null) {
            FileListItemPlayer(isPlaying = isPlaying, progress = progress, durationMs = durationMs,
                onProgressChange = { newProgress -> progress = newProgress * durationMs },
                onShowFullPlayer = { showAudioPlayer = true },
                onSeekTo = { audioSeekTo(it) },
                onTogglePlay = { if (isPlaying) audioPause() else audioPlay() })
        }
    }

    if (showAudioPlayer) {
        AudioPlayerPage(audioQueueVM, onDismissRequest = { showAudioPlayer = false })
    }
}

@Composable
internal fun FileListItemCard(
    isSelected: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(MaterialTheme.shapes.extraSmall)
            .background(if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.cardBackgroundNormal)
            .animateContentSize(animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)),
        content = content,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileListRow(
    file: FileEntry,
    itemState: TransformItemState?,
    previewerState: MediaPreviewerState?,
    isSelected: Boolean,
    isSelectMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    isCurrentlyPlaying: Boolean,
    showDate: Boolean,
    thumbnail: (@Composable () -> Unit)?,
    trailing: (@Composable () -> Unit)?,
) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .listItemPadding(12.dp, 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isSelectMode) {
            CheckCircle(selected = isSelected)
            Spacer(modifier = Modifier.width(8.dp))
        }
        if (thumbnail != null) thumbnail()
        else FileListItemThumbnail(file.name, file.path, file.isDir, itemState, previewerState)
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = file.name,
                style = MaterialTheme.typography.bodyLarge,
                color = if (isCurrentlyPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = if (showDate) Int.MAX_VALUE else 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (showDate || (!file.isDir && file.size > 0)) {
                VerticalSpace(4.dp)
                val detail = if (file.isDir) pluralStringResource(Res.plurals.items, file.childCount, file.childCount) else file.size.formatBytes()
                Text(
                    text = if (showDate) detail + ", " + file.updatedAt.formatDateTime() else detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        trailing?.invoke()
    }
}

@Composable
private fun FileListItemThumbnail(
    name: String, path: String, isDir: Boolean, itemState: TransformItemState?, previewerState: MediaPreviewerState?,
) {
    val source = com.ismartcoding.plain.ui.navigation.LocalContentSource.current
    val isMedia = name.isImageFast() || name.isVideoFast()
    val isZipEntry = ZipBrowserHelper.isZipPath(path)

    // For zip entries that are images/videos, extract to cache asynchronously so
    // we can show a real thumbnail instead of a generic icon.
    var zipCachedPath by remember(path) { mutableStateOf<String?>(null) }
    if (isMedia && isZipEntry) {
        LaunchedEffect(path) {
            zipCachedPath = withIO { source.files.cacheZipEntry(path) }
        }
    }

    val widthPx = with(LocalDensity.current) { 48.dp.toPx() }.toInt()
    // Empty display path while a zip entry is still extracting: the shared
    // thumb falls back to the type icon until the cached path arrives.
    val displayPath = when {
        !isZipEntry -> path
        zipCachedPath != null -> zipCachedPath!!
        else -> ""
    }
    FileEntryThumb(
        name = name,
        path = displayPath,
        isDir = isDir,
        isMedia = isMedia,
        itemState = itemState,
        previewerState = previewerState,
        widthPx = widthPx,
    )
}
