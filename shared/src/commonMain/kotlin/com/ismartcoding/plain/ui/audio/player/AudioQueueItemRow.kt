package com.ismartcoding.plain.ui.audio.player

import com.ismartcoding.plain.ui.theme.listItemPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.ismartcoding.plain.models.AudioItem
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.platform.media.audioJustPlayWithPermissionCheck
import com.ismartcoding.plain.ui.base.HorizontalSpace
import com.ismartcoding.plain.ui.components.PIconButton
import com.ismartcoding.plain.ui.base.VerticalSpace
import com.ismartcoding.plain.ui.components.reorderable.ReorderableCollectionItemScope
import com.ismartcoding.plain.ui.components.PulsatingWave
import com.ismartcoding.plain.ui.audio.AudioQueueViewModel
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.playlist_remove as ui_drawable_playlist_remove
import com.ismartcoding.plain.ui.theme.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
fun ReorderableCollectionItemScope.AudioQueueItemRow(
    audio: AudioItem,
    index: Int,
    isPlaying: Boolean,
    canReorder: Boolean,
    canRemove: Boolean,
    audioQueueVM: AudioQueueViewModel,
    scope: CoroutineScope,
) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable { audioJustPlayWithPermissionCheck(audio, audioQueueVM.source) },
        colors = CardDefaults.cardColors(containerColor = if (isPlaying) MaterialTheme.colorScheme.cardBackgroundActive else MaterialTheme.colorScheme.cardBackgroundNormal),
    ) {
        Row(modifier = Modifier.fillMaxWidth().listItemPadding(12.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(36.dp).clip(CircleShape)
                    .background(if (isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.circleBackground)
                    .then(if (canReorder) Modifier.draggableHandle() else Modifier),
                contentAlignment = Alignment.Center
            ) {
                if (isPlaying) {
                    PulsatingWave(isPlaying = true, color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.align(Alignment.Center))
                } else {
                    Text(text = "${index + 1}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            HorizontalSpace(16.dp)
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(text = audio.title, style = MaterialTheme.typography.listItemTitle())
                VerticalSpace(4.dp)
                Text(text = audio.artist, style = MaterialTheme.typography.listItemSubtitle())
            }
            if (canRemove) {
                PIconButton(icon = UiRes.drawable.ui_drawable_playlist_remove, tint = MaterialTheme.colorScheme.error,
                    contentDescription = stringResource(Res.string.remove_from_queue),
                    click = { scope.launch(Dispatchers.Default) { audioQueueVM.removeAsync(requireNotNull(audio.mediaId)) } })
            }
        }
    }
}
