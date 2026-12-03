package com.ismartcoding.plain.ui.search

import org.jetbrains.compose.resources.painterResource

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.platform.system.DataType
import com.ismartcoding.plain.lib.extensions.formatDurationMs
import com.ismartcoding.plain.platform.media.audioIsPlayingFlow
import com.ismartcoding.plain.platform.media.getMediaItemUriString
import com.ismartcoding.plain.ui.base.HorizontalSpace
import com.ismartcoding.plain.ui.base.PIcon
import com.ismartcoding.plain.ui.base.VerticalSpace
import com.ismartcoding.plain.ui.components.DocItem
import com.ismartcoding.plain.ui.notes.components.NoteListItem
import com.ismartcoding.plain.ui.apps.components.PackageListItem
import com.ismartcoding.plain.ui.media.MediaGridThumbnail
import com.ismartcoding.plain.ui.media.SelectionCheckbox
import com.ismartcoding.plain.ui.media.SizeLabel
import com.ismartcoding.plain.ui.media.viewer.previewer.MediaPreviewerState
import com.ismartcoding.plain.ui.navigation.LocalContentSource
import com.ismartcoding.plain.ui.media.viewer.previewer.TransformItemState
import com.ismartcoding.plain.ui.media.viewer.previewer.rememberTransformItemState
import com.ismartcoding.plain.ui.search.GlobalSearchHit
import com.ismartcoding.plain.ui.search.GlobalSearchSource
import com.ismartcoding.plain.ui.audio.components.AudioListItem
import com.ismartcoding.plain.ui.feeds.FeedClusterEntryRow
import com.ismartcoding.plain.ui.feeds.FeedListRow
import com.ismartcoding.plain.ui.files.components.FileListItem
import com.ismartcoding.plain.ui.theme.PlainTheme
import com.ismartcoding.plain.ui.theme.cardBackgroundNormal
import com.ismartcoding.plain.ui.theme.listItemSubtitle
import com.ismartcoding.plain.ui.theme.listItemTitle
import com.ismartcoding.plain.ui.theme.searchHighlight

/** Dispatches a hit to the list item component of its source domain; falls back to the generic row. */
@Composable
fun GlobalSearchRow(
    hit: GlobalSearchHit,
    query: String,
    ctx: GlobalSearchRowContext,
    onOpen: (GlobalSearchHit) -> Unit,
    scoped: Boolean = false,
) {
    CompositionLocalProvider(LocalContentSource provides hit.device) {
    when (val src = hit.source) {
        is GlobalSearchSource.Note -> CardSpace {
            NoteListItem(
                m = src.note,
                tags = emptyList(),
                onClick = { onOpen(hit) },
                onLongClick = { },
                onClickTag = { },
            )
        }

        is GlobalSearchSource.Audio -> CardSpace {
            val isAudioPlaying by audioIsPlayingFlow().collectAsState()
            AudioListItem(
                item = src.audio,
                audioVM = ctx.audioVM,
                audioQueueVM = ctx.audioQueueVM,
                tagsVM = ctx.tagsVM,
                castVM = ctx.castVM,
                tags = emptyList(),
                dragSelectState = ctx.dragSelectState,
                isCurrentlyPlaying = isAudioPlaying && ctx.audioQueueVM.selectedPath.value == src.audio.path,
                isInQueue = ctx.audioQueueVM.isInQueue(src.audio.id),
            )
        }

        is GlobalSearchSource.Image, is GlobalSearchSource.Video -> Unit

        is GlobalSearchSource.Doc -> CardSpace {
            DocItem(
                navController = ctx.navController,
                docsVM = ctx.docsVM,
                dragSelectState = ctx.dragSelectState,
                m = src.doc,
                tags = emptyList(),
                onTagClick = { },
                onOpen = if (scoped) null else { { onOpen(hit) } },
            )
        }

        is GlobalSearchSource.File -> FileListItem(
            file = src.file,
            isSelected = false,
            isSelectMode = false,
            itemState = ctx.itemState,
            previewerState = ctx.previewerState,
            onClick = { onOpen(hit) },
            onLongClick = { },
            audioQueueVM = ctx.audioQueueVM,
        )

        is GlobalSearchSource.Feed -> FeedClusterEntryRow(
            row = FeedListRow.Entry(key = hit.key, entry = src.entry),
            feedEntriesVM = ctx.feedEntriesVM,
            tags = emptyList(),
            indented = false,
            onClick = { onOpen(hit) },
            onLongClick = { },
            onClickTag = { },
        )

        is GlobalSearchSource.App -> CardSpace {
            PackageListItem(
                item = src.info,
                modifier = PlainTheme.getCardModifier(),
                onClick = { onOpen(hit) },
            )
        }

        null -> GlobalSearchHitRow(
            hit = hit,
            query = query,
            onOpen = onOpen,
            thumb = { GlobalSearchThumb(hit) },
        )
    }
}
}

/** 8dp gap between stacked cards: 4dp below each card row. */
@Composable
internal fun GlobalSearchMediaTile(
    hit: GlobalSearchHit,
    previewerState: MediaPreviewerState,
    onPreview: (GlobalSearchHit, TransformItemState) -> Unit,
    scoped: GlobalSearchRowContext?,
) {
    val image = (hit.source as? GlobalSearchSource.Image)?.image
    val video = (hit.source as? GlobalSearchSource.Video)?.video
    val media = image ?: video ?: return
    val type = if (video == null) DataType.IMAGE else DataType.VIDEO
    val itemState = rememberTransformItemState()
    val selection = scoped?.dragSelectState
    CompositionLocalProvider(LocalContentSource provides hit.device) {
        Box(
            Modifier
                .padding(bottom = 4.dp)
                .semantics { contentDescription = hit.title }
                .combinedClickable(
                    onClick = {
                        if (selection?.selectMode == true) selection.select(media.id)
                        else onPreview(hit, itemState)
                    },
                    onLongClick = scoped?.let { context ->
                        {
                            if (!context.dragSelectState.selectMode) {
                                if (video != null) context.videosVM.selectedItem.value = video
                                else context.imagesVM.selectedItem.value = image
                            }
                        }
                    },
                ),
        ) {
            MediaGridThumbnail(
                uri = getMediaItemUriString(type, media.id, media.path),
                path = media.path,
                key = hit.key,
                updatedAt = media.updatedAt,
                thumbHash = image?.thumbHash ?: video?.thumbHash,
                itemState = itemState,
                previewerState = previewerState,
            )
            if (video != null) {
                Box(Modifier.align(Alignment.BottomEnd)) {
                    SizeLabel(video.durationMs.formatDurationMs())
                }
            }
            if (selection?.selectMode == true) {
                SelectionCheckbox(
                    selected = selection.isSelected(media.id),
                    modifier = Modifier.align(Alignment.TopStart).padding(4.dp),
                    onClick = { selection.select(media.id) },
                )
            }
        }
    }
}

@Composable
private fun CardSpace(content: @Composable () -> Unit) {
    Box(Modifier.padding(vertical = 4.dp)) { content() }
}

/** Generic result row (chat): leading icon, highlighted title, optional snippet and subtitle. */
@Composable
fun GlobalSearchHitRow(
    hit: GlobalSearchHit,
    query: String,
    onOpen: (GlobalSearchHit) -> Unit,
    thumb: @Composable () -> Unit,
) {
    val highlight = MaterialTheme.colorScheme.searchHighlight
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onOpen(hit) }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = if (hit.snippet.isEmpty()) Alignment.CenterVertically else Alignment.Top,
    ) {
        thumb()
        HorizontalSpace(12.dp)
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 2.dp),
        ) {
            if (hit.snippet.isEmpty()) {
                Text(
                    text = remember(hit.key, query) { highlightQuery(hit.title, query, highlight) },
                    style = MaterialTheme.typography.listItemTitle(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (hit.subtitle.isNotEmpty()) {
                    VerticalSpace(2.dp)
                    Text(
                        text = hit.subtitle,
                        style = MaterialTheme.typography.listItemSubtitle(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = remember(hit.key, query) { highlightQuery(hit.title, query, highlight) },
                        style = MaterialTheme.typography.listItemTitle(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (hit.subtitle.isNotEmpty()) {
                        HorizontalSpace(8.dp)
                        Text(
                            text = hit.subtitle,
                            style = MaterialTheme.typography.listItemSubtitle(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                VerticalSpace(2.dp)
                Text(
                    text = remember(hit.key + "s", query) { highlightQuery(hit.snippet, query, highlight) },
                    style = MaterialTheme.typography.listItemSubtitle(),
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun GlobalSearchThumb(hit: GlobalSearchHit) {
    val iconRes = hit.iconRes ?: return
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(if (hit.roundThumb) CircleShape else RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.cardBackgroundNormal),
        contentAlignment = Alignment.Center,
    ) {
        PIcon(icon = painterResource(iconRes), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    }
}
