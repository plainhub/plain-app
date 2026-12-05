package com.ismartcoding.plain.ui.casting

import com.ismartcoding.plain.ui.theme.listItemPadding
import com.ismartcoding.plain.i18n.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import com.ismartcoding.plain.IMedia
import com.ismartcoding.plain.ui.base.PCircularProgressIndicator
import com.ismartcoding.plain.ui.base.HorizontalSpace
import com.ismartcoding.plain.ui.components.PIconButton
import com.ismartcoding.plain.ui.base.VerticalSpace
import com.ismartcoding.plain.ui.components.reorderable.ReorderableCollectionItemScope
import com.ismartcoding.plain.ui.components.PulsatingWave
import com.ismartcoding.plain.ui.theme.circleBackground
import com.ismartcoding.plain.ui.theme.listItemSubtitle
import com.ismartcoding.plain.ui.theme.listItemTitle
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.playlist_remove as ui_drawable_playlist_remove

@Composable
internal fun ReorderableCollectionItemScope.AudioCastPlaylistItemContent(
    item: IMedia,
    index: Int,
    isPlaying: Boolean,
    isLoading: Boolean,
    onLoadMetadata: suspend (path: String) -> Pair<String, String>,
    onRemove: () -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var artist by remember { mutableStateOf("") }

    LaunchedEffect(item.path) {
        val (t, a) = onLoadMetadata(item.path)
        title = t
        artist = a
    }

    Row(modifier = Modifier.fillMaxWidth().listItemPadding(12.dp, 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(36.dp).clip(CircleShape)
            .background(if (isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.circleBackground)
            .draggableHandle(), contentAlignment = Alignment.Center) {
            when {
                isLoading -> PCircularProgressIndicator(modifier = Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                isPlaying -> PulsatingWave(isPlaying = true, color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.align(Alignment.Center))
                else -> Text(text = "${index + 1}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        HorizontalSpace(16.dp)
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(text = title, style = MaterialTheme.typography.listItemTitle())
            VerticalSpace(4.dp)
            Text(text = artist, style = MaterialTheme.typography.listItemSubtitle())
        }
        PIconButton(icon = UiRes.drawable.ui_drawable_playlist_remove, tint = MaterialTheme.colorScheme.error,
            contentDescription = stringResource(Res.string.remove_from_cast_queue), click = onRemove)
    }
}
