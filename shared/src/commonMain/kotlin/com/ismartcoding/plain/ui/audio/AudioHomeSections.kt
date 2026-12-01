package com.ismartcoding.plain.ui.audio

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.models.AudioPlaylist
import com.ismartcoding.plain.ui.audio.components.HomeSectionHeader
import com.ismartcoding.plain.ui.audio.playlists.components.PlaylistTrackCover
import com.ismartcoding.plain.ui.base.NoDataColumn
import com.ismartcoding.plain.ui.base.PFilterChip
import com.ismartcoding.plain.ui.base.PListItem
import com.ismartcoding.plain.ui.base.VerticalSpace
import com.ismartcoding.plain.ui.components.PIconButton
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.play_arrow
import com.ismartcoding.plain.ui.resources.plus
import com.ismartcoding.plain.ui.theme.PlainTheme
import com.ismartcoding.plain.ui.theme.backgroundNormal
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

internal enum class AudioHomeTab(val label: StringResource) {
    RECENT(Res.string.recent),
    ALL(Res.string.all),
    PLAYLISTS(Res.string.playlists),
}

@Composable
internal fun AudioHomeTabs(
    selected: AudioHomeTab,
    enabled: Boolean,
    hasTracks: Boolean,
    onSelect: (AudioHomeTab) -> Unit,
    onAction: () -> Unit,
) {
    val isPlaylists = selected == AudioHomeTab.PLAYLISTS
    Row(
        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.backgroundNormal)
            .padding(horizontal = PlainTheme.PAGE_HORIZONTAL_MARGIN, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AudioHomeTab.entries.forEach { tab ->
                PFilterChip(
                    selected = selected == tab,
                    onClick = { onSelect(tab) },
                    label = { Text(stringResource(tab.label)) },
                    enabled = enabled,
                )
            }
        }
        PIconButton(
            icon = if (isPlaylists) UiRes.drawable.plus else UiRes.drawable.play_arrow,
            contentDescription = stringResource(if (isPlaylists) Res.string.new_playlist else Res.string.play_all),
            enabled = enabled && (isPlaylists || hasTracks),
            click = onAction,
        )
    }
}

internal fun LazyListScope.audioPlaylists(
    playlists: List<Pair<AudioPlaylist, Int>>?,
    onPlaylistClick: (AudioPlaylist) -> Unit,
) {
    if (playlists.isNullOrEmpty()) {
        item { NoDataColumn(loading = playlists == null, modifier = Modifier.fillParentMaxHeight(0.25f)) }
    } else {
        itemsIndexed(playlists, key = { _, (playlist, _) -> playlist.id }) { index, (playlist, count) ->
            PListItem(
                modifier = PlainTheme.getCardModifier().clickable { onPlaylistClick(playlist) },
                title = playlist.name,
                subtitle = pluralStringResource(Res.plurals.items, count, count),
                start = {
                    PlaylistTrackCover(
                        candidatePaths = playlist.coverCandidatePaths,
                        gradientIndex = index + 2,
                        modifier = Modifier.size(40.dp).clip(MaterialTheme.shapes.small),
                    )
                },
            )
            VerticalSpace(8.dp)
        }
    }
}
