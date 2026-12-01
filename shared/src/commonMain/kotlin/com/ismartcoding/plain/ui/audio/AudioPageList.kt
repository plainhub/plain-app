package com.ismartcoding.plain.ui.audio

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ismartcoding.plain.models.Audio
import com.ismartcoding.plain.models.Tag
import com.ismartcoding.plain.ui.audio.components.AudioListItem
import com.ismartcoding.plain.ui.base.NoDataColumn
import com.ismartcoding.plain.ui.base.TopSpace
import com.ismartcoding.plain.ui.base.VerticalSpace
import com.ismartcoding.plain.ui.base.dragselect.DragSelectState
import com.ismartcoding.plain.ui.base.dragselect.listDragSelect
import com.ismartcoding.plain.ui.base.fastscroll.LazyColumnScrollbar
import com.ismartcoding.plain.ui.base.pullrefresh.LoadMoreRefreshContent
import com.ismartcoding.plain.ui.base.pullrefresh.PullToRefresh
import com.ismartcoding.plain.ui.base.pullrefresh.RefreshLayoutState
import com.ismartcoding.plain.ui.casting.CastViewModel
import com.ismartcoding.plain.ui.tags.TagsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun ColumnScope.AudioPageList(
    scrollBehavior: TopAppBarScrollBehavior,
    scrollState: LazyListState,
    dragSelectState: DragSelectState,
    tracks: List<Audio>,
    audioVM: AudioViewModel,
    audioQueueVM: AudioQueueViewModel,
    tagsVM: TagsViewModel,
    castVM: CastViewModel,
    audioTagsMap: Map<String, List<Tag>>,
    isAudioPlaying: Boolean,
    topRefreshLayoutState: RefreshLayoutState,
    paddingValues: PaddingValues,
    extraBottomPadding: Dp,
    paginate: Boolean,
    loading: Boolean,
    artistsHeader: (@Composable () -> Unit)? = null,
    tabsHeader: (@Composable () -> Unit)? = null,
    playlistRows: (LazyListScope.() -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val headerCount = if (tabsHeader == null) 1 else 2
    PullToRefresh(refreshLayoutState = topRefreshLayoutState, userEnable = !dragSelectState.selectMode, modifier = Modifier.weight(1f)) {
        if (tabsHeader == null && tracks.isEmpty()) {
            NoDataColumn(loading = loading, search = audioVM.showSearchBar.value)
        } else {
            LazyColumnScrollbar(state = scrollState) {
                LazyColumn(
                    Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection)
                        .listDragSelect(items = tracks, state = dragSelectState, itemIndexOffset = headerCount),
                    state = scrollState,
                ) {
                    if (tabsHeader == null) {
                        item { TopSpace() }
                    } else {
                        item(key = "artists") {
                            Column {
                                artistsHeader?.invoke()
                                VerticalSpace(8.dp)
                            }
                        }
                        stickyHeader(key = "tabs") { tabsHeader() }
                    }
                    if (playlistRows != null) {
                        playlistRows()
                    } else if (tracks.isEmpty()) {
                        item { NoDataColumn(loading = loading, modifier = Modifier.fillParentMaxHeight(0.25f)) }
                    } else {
                        items(tracks, key = { it.id }) { track ->
                            AudioListItem(
                                item = track,
                                audioVM = audioVM,
                                audioQueueVM = audioQueueVM,
                                tagsVM = tagsVM,
                                castVM = castVM,
                                tags = audioTagsMap[track.id].orEmpty(),
                                dragSelectState = dragSelectState,
                                isCurrentlyPlaying = isAudioPlaying && audioQueueVM.selectedMediaId.value == track.id,
                                isInQueue = audioQueueVM.isInQueue(track.id),
                            )
                            VerticalSpace(8.dp)
                        }
                        if (paginate) {
                            item(key = "loadMore") {
                                if (!audioVM.noMore.value) {
                                    LaunchedEffect(Unit) {
                                        scope.launch(Dispatchers.Default) { audioVM.moreAsync(tagsVM) }
                                    }
                                }
                                LoadMoreRefreshContent(audioVM.noMore.value)
                            }
                        }
                    }
                    item(key = "bottomSpace") {
                        VerticalSpace(maxOf(extraBottomPadding, 40.dp + paddingValues.calculateBottomPadding()))
                    }
                }
            }
        }
    }
}
