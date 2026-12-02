package com.ismartcoding.plain.ui.casting


import com.ismartcoding.plain.ui.theme.listItemPadding
import com.ismartcoding.plain.models.DlnaCastType
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.ismartcoding.plain.features.dlna.sender.CastItem
import com.ismartcoding.plain.IMedia
import com.ismartcoding.plain.lib.withIO
import com.ismartcoding.plain.i18n.Res
import com.ismartcoding.plain.ui.resources.file as ui_drawable_file
import com.ismartcoding.plain.ui.resources.playlist_remove as ui_drawable_playlist_remove
import com.ismartcoding.plain.i18n.remove_from_cast_queue
import com.ismartcoding.plain.lib.extensions.getFilenameWithoutExtensionFromPath
import com.ismartcoding.plain.lib.extensions.isAudioFast
import com.ismartcoding.plain.lib.extensions.isImageFast
import com.ismartcoding.plain.lib.extensions.isVideoFast
import com.ismartcoding.plain.ui.components.PIconButton
import com.ismartcoding.plain.ui.theme.cardBackgroundNormal
import com.ismartcoding.plain.ui.theme.listItemSubtitle
import com.ismartcoding.plain.ui.theme.listItemTitle
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import kotlin.text.ifEmpty
import com.ismartcoding.plain.ui.resources.Res as UiRes

@Composable
fun CastSessionPlaylistItem(
    item: IMedia,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    val source = com.ismartcoding.plain.ui.navigation.LocalContentSource.current
    val resource = com.ismartcoding.plain.ui.navigation.rememberContentResource(source, item.path, com.ismartcoding.plain.features.chat.peer.ResourceSize.SM).value?.getOrNull()
    var title by remember { mutableStateOf("") }
    var subtitle by remember { mutableStateOf("") }

    LaunchedEffect(source, item.path) {
        if (item is CastItem && item.type == DlnaCastType.AUDIO) {
            val (t, a) = withIO { source.media.audioInfo(item.path).let { it.title to it.artist } }
            title = t; subtitle = a
        } else {
            title = item.title.ifEmpty { item.path.getFilenameWithoutExtensionFromPath() }
            subtitle = ""
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.cardBackgroundNormal)
            .clickable { onClick() }
            .listItemPadding(12.dp, 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            when {
                item.path.isImageFast() -> AsyncImage(
                    model = resource,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )

                item.path.isVideoFast() -> AsyncImage(
                    model = resource,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )

                item.path.isAudioFast() -> AudioCoverArt(path = item.path, modifier = Modifier.size(40.dp))
                else -> Icon(
                    painter = painterResource(UiRes.drawable.ui_drawable_file),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.listItemTitle(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.listItemSubtitle(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        PIconButton(
            icon = UiRes.drawable.ui_drawable_playlist_remove,
            tint = MaterialTheme.colorScheme.error,
            contentDescription = stringResource(Res.string.remove_from_cast_queue),
            click = onRemove,
        )
    }
}
