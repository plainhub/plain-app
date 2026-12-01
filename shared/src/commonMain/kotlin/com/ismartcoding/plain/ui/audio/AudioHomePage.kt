package com.ismartcoding.plain.ui.audio

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.ismartcoding.plain.Prefs
import com.ismartcoding.plain.platform.system.AppFeatureType
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.lib.withIO
import com.ismartcoding.plain.ui.navigation.PBackHandler
import com.ismartcoding.plain.platform.media.audioIsPlayingFlow
import com.ismartcoding.plain.preferences.*
import com.ismartcoding.plain.ui.base.AnimatedBottomAction
import com.ismartcoding.plain.ui.components.NeedPermissionColumn
import com.ismartcoding.plain.ui.base.PSheetActionRow
import com.ismartcoding.plain.ui.base.VerticalSpace
import com.ismartcoding.plain.ui.base.pullrefresh.RefreshContentState
import com.ismartcoding.plain.ui.base.pullrefresh.rememberRefreshLayoutState
import com.ismartcoding.plain.ui.base.pullrefresh.setRefreshState
import com.ismartcoding.plain.ui.media.MediaTopBar
import com.ismartcoding.plain.ui.audio.components.ArtistsRow
import com.ismartcoding.plain.ui.audio.components.HomeSectionHeader
import com.ismartcoding.plain.ui.audio.components.PlaylistNameDialog
import com.ismartcoding.plain.ui.casting.CastViewModel
import com.ismartcoding.plain.ui.files.MediaFoldersViewModel
import com.ismartcoding.plain.ui.tags.TagsViewModel
import com.ismartcoding.plain.ui.state.exitSearchMode
import com.ismartcoding.plain.ui.navigation.Routing
import com.ismartcoding.plain.ui.audio.components.AudioFilesSelectModeBottomActions
import com.ismartcoding.plain.ui.audio.components.ViewAudioBottomSheet
import com.ismartcoding.plain.ui.audio.player.components.AudioPlayerBar
import com.ismartcoding.plain.ui.casting.CastDialog
import com.ismartcoding.plain.ui.casting.CastQueueFab
import com.ismartcoding.plain.ui.tags.TagsBottomSheet
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.music as ui_drawable_music
import com.ismartcoding.plain.ui.resources.shuffle as ui_drawable_shuffle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioHomePage(
    navController: NavHostController,
    audioQueueVM: AudioQueueViewModel,
    audioVM: AudioViewModel,
    tagsVM: TagsViewModel,
    mediaFoldersVM: MediaFoldersViewModel,
    castVM: CastViewModel,
    homeVM: AudioHomeViewModel,
    isActive: Boolean,
) {
    val scope = rememberCoroutineScope()
    val audioState = AudioPageState.create(audioVM, tagsVM, mediaFoldersVM)
    val scrollBehavior = audioState.scrollBehavior
    val dragSelectState = audioState.dragSelectState
    val scrollState = audioState.scrollState
    val tagsState = audioState.tagsState
    val tagsMapState = audioState.tagsMapState
    val isAudioPlaying by audioIsPlayingFlow().collectAsState()
    var tab by rememberSaveable { mutableStateOf(AudioHomeTab.ALL) }
    var showCreatePlaylist by remember { mutableStateOf(false) }

    // Floating player bar covers list content; measure it and pad the lists.
    val density = LocalDensity.current
    var playerBarClearance by remember { mutableStateOf(0.dp) }

    val topRefreshLayoutState = rememberRefreshLayoutState {
        scope.launch {
            audioVM.loadAsync(tagsVM)
            audioQueueVM.loadAsync()
            withIO { mediaFoldersVM.loadAsync() }
            homeVM.refresh(tagsVM)
            setRefreshState(RefreshContentState.Finished)
        }
    }

    PBackHandler(enabled = dragSelectState.selectMode || castVM.castMode.value || audioVM.showSearchBar.value) {
        when {
            dragSelectState.selectMode -> dragSelectState.exitSelectMode()
            castVM.castMode.value -> castVM.exitCastMode()
            audioVM.showSearchBar.value && (!audioVM.searchActive.value || audioVM.queryText.value.isEmpty()) -> {
                audioVM.exitSearchMode()
                audioVM.showLoading.value = true
                scope.launch(Dispatchers.Default) { audioVM.loadAsync(tagsVM) }
            }
        }
    }

    AudioPageEffects(audioState, audioVM, audioQueueVM, tagsVM, mediaFoldersVM)

    val audioTagsMap = remember(tagsMapState, tagsState) {
        tagsMapState.mapValues { entry -> entry.value.mapNotNull { relation -> tagsState.find { it.id == relation.tagId } } }
    }

    ViewAudioBottomSheet(audioVM = audioVM, tagsVM = tagsVM, tagsMapState = tagsMapState, tagsState = tagsState, dragSelectState = dragSelectState, castVM = castVM)
    if (audioVM.showTagsDialog.value) {
        TagsBottomSheet(tagsVM) { audioVM.showTagsDialog.value = false }
    }
    CastDialog(castVM)

    val sidebarFilterActive = audioVM.trash.value || audioVM.bucketId.value.isNotEmpty() || audioVM.tag.value != null
    val showHome = !audioVM.showSearchBar.value && !sidebarFilterActive
    val playlists = homeVM.playlists.value
    val tracks = when {
        !showHome || tab == AudioHomeTab.ALL -> audioState.itemsState
        tab == AudioHomeTab.RECENT -> homeVM.recentItems
        else -> emptyList()
    }

    LaunchedEffect(homeVM, tagsVM, isActive, audioVM.hasPermission.value) {
        if (isActive && audioVM.hasPermission.value) homeVM.observe(tagsVM)
    }

    MediaTopBar(
        navController = navController,
        mediaVM = audioVM,
        tagsVM = tagsVM,
        castVM = castVM,
        mediaFoldersVM = mediaFoldersVM,
        dragSelectState = dragSelectState,
        scrollBehavior = scrollBehavior,
        showCastModeMenu = sidebarFilterActive || tab == AudioHomeTab.ALL,
        bucketsMap = audioState.bucketsMap,
        itemsState = tracks,
        scrollToTop = { scope.launch { scrollState.scrollToItem(0) } },
        onSortSelected = { sortBy ->
            scope.launch(Dispatchers.Default) {
                Prefs.set(PrefKeys.AUDIO_SORT_BY, sortBy.name)
                audioVM.sortBy.value = sortBy
                audioVM.loadAsync(tagsVM)
            }
        },
        onSearchAction = { tv ->
            scope.launch(Dispatchers.Default) {
                audioVM.loadAsync(tv)
            }
        },
        moreMenu = { dismiss ->
            PSheetActionRow(
                UiRes.drawable.ui_drawable_shuffle,
                stringResource(Res.string.shuffle_play),
                enabled = audioVM.total.intValue > 0,
            ) {
                dismiss()
                audioQueueVM.playQuery("trash:false", audioVM.sortBy.value, shuffle = true)
            }
        },
        bottomBar = {
            AnimatedBottomAction(visible = dragSelectState.showBottomActions()) {
                AudioFilesSelectModeBottomActions(audioVM, audioQueueVM, tagsVM, tagsState, dragSelectState, tracks)
            }
        },
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding())
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (!audioVM.hasPermission.value) {
                    NeedPermissionColumn(UiRes.drawable.ui_drawable_music, AppFeatureType.FILES.getPermission()!!, feature = com.ismartcoding.plain.features.web.AccessFeature.AUDIO); return@Column
                }

                AudioPageList(
                    scrollBehavior = scrollBehavior,
                    scrollState = scrollState,
                    dragSelectState = dragSelectState,
                    tracks = tracks,
                    audioVM = audioVM,
                    audioQueueVM = audioQueueVM,
                    tagsVM = tagsVM,
                    castVM = castVM,
                    audioTagsMap = audioTagsMap,
                    isAudioPlaying = isAudioPlaying,
                    topRefreshLayoutState = topRefreshLayoutState,
                    paddingValues = paddingValues,
                    extraBottomPadding = playerBarClearance,
                    paginate = !showHome || tab == AudioHomeTab.ALL,
                    loading = if (showHome && tab == AudioHomeTab.RECENT) !homeVM.recentLoaded else audioVM.showLoading.value,
                    artistsHeader = if (showHome) {
                        {
                            val artists = homeVM.artists.value
                            if (artists.isNotEmpty()) {
                                Column {
                                    HomeSectionHeader(stringResource(Res.string.artists)) { navController.navigate(Routing.Artists) }
                                    ArtistsRow(artists.take(10)) { navController.navigate(Routing.ArtistDetail(it.name)) }
                                    VerticalSpace(8.dp)
                                }
                            }
                        }
                    } else null,
                    tabsHeader = if (showHome) {
                        {
                            AudioHomeTabs(
                                selected = tab,
                                enabled = !dragSelectState.selectMode && !castVM.castMode.value,
                                hasTracks = tracks.isNotEmpty(),
                                onSelect = {
                                    if (tab != it) {
                                        tab = it
                                        scope.launch { scrollState.scrollToItem(0) }
                                    }
                                },
                                onAction = {
                                    when (tab) {
                                        AudioHomeTab.RECENT -> audioQueueVM.playSelection(tracks.map { it.id })
                                        AudioHomeTab.ALL -> audioQueueVM.playQuery("trash:false", audioVM.sortBy.value)
                                        AudioHomeTab.PLAYLISTS -> showCreatePlaylist = true
                                    }
                                },
                            )
                        }
                    } else null,
                    playlistRows = if (showHome && tab == AudioHomeTab.PLAYLISTS) {
                        { audioPlaylists(playlists) { navController.navigate(Routing.PlaylistDetail(it.id)) } }
                    } else null,
                )
            }
            AudioPlayerBar(
                audioQueueVM, castVM,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .onSizeChanged { playerBarClearance = with(density) { it.height.toDp() } },
                dragSelectState = dragSelectState,
            )
            CastQueueFab(castVM = castVM, modifier = Modifier.align(Alignment.BottomEnd), dragSelectState = dragSelectState)
        }
    }

    if (showCreatePlaylist) {
        PlaylistNameDialog(
            title = stringResource(Res.string.new_playlist),
            initial = "",
            confirmText = stringResource(Res.string.create),
            onConfirm = { name ->
                showCreatePlaylist = false
                scope.launch {
                    audioVM.source.playlists.createPlaylist(name)
                    homeVM.loadPlaylists()
                }
            },
            onDismiss = { showCreatePlaylist = false },
        )
    }
}
