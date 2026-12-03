package com.ismartcoding.plain.ui.search

import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.merge
import com.ismartcoding.plain.rust.graphql.SubscriptionUpdate
import com.ismartcoding.plain.rust.graphql.AppSubscriptions
import com.ismartcoding.plain.rust.graphql.changes
import com.ismartcoding.plain.i18n.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.ismartcoding.plain.Prefs
import com.ismartcoding.plain.platform.system.getDeviceName
import com.ismartcoding.plain.ui.platform.media.MediaPreviewer
import com.ismartcoding.plain.platform.media.checkAudioPlaybackPermission
import com.ismartcoding.plain.ui.base.BottomSpace
import com.ismartcoding.plain.ui.base.PAlert
import com.ismartcoding.plain.ui.base.PFilterChip
import com.ismartcoding.plain.ui.base.PScaffold
import com.ismartcoding.plain.ui.base.PTextButton
import com.ismartcoding.plain.ui.base.PTopAppBar
import com.ismartcoding.plain.ui.base.PTopRightButton
import com.ismartcoding.plain.ui.components.NavigationCloseIcon
import com.ismartcoding.plain.ui.components.ButtonSize
import com.ismartcoding.plain.ui.components.dismissKeyboardOnRelease
import com.ismartcoding.plain.ui.components.rememberDismissKeyboard
import com.ismartcoding.plain.ui.audio.AudioQueueViewModel
import com.ismartcoding.plain.ui.media.MediaPreviewData
import com.ismartcoding.plain.ui.media.viewer.previewer.TransformItemState
import com.ismartcoding.plain.ui.navigation.MainNavScaffold
import com.ismartcoding.plain.ui.navigation.PBackHandler
import com.ismartcoding.plain.ui.app.MainViewModel
import com.ismartcoding.plain.ui.base.AlertType
import com.ismartcoding.plain.lib.withIO
import com.ismartcoding.plain.ui.state.launchSafe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchPage(
    navController: NavHostController,
    audioQueueVM: AudioQueueViewModel,
    viewModel: GlobalSearchViewModel,
    onTabSelected: ((Int) -> Unit)? = null,
) {
    val scope = rememberCoroutineScope()
    val dismissKeyboard = rememberDismissKeyboard()
    val domains = viewModel.domains.value
    val query = viewModel.queryText.value
    val domainScope = viewModel.domain.value
    val mediaSearch = viewModel.searchScope
    val showDomainTabs = mediaSearch == null
    val searchPeers = viewModel.searchPeers.value
    val localDeviceName = Prefs.deviceName.collectAsState().value.ifEmpty { getDeviceName() }

    if (showDomainTabs) {
        LaunchedEffect(viewModel) {
            merge(
                AppSubscriptions.contentChanged,
                AppSubscriptions.messagesCreated,
                AppSubscriptions.messagesUpdated,
                AppSubscriptions.messagesDeleted,
                AppSubscriptions.peersChanged,
                AppSubscriptions.channelsChanged,
            ).filterIsInstance<SubscriptionUpdate.Data<*>>().collect { viewModel.refreshHits(GlobalSearchDomain.CHAT) }
        }

        LaunchedEffect(viewModel, "search-devices") {
            viewModel.refreshSearchDevices()
            AppSubscriptions.peersChanged.changes().collect { viewModel.refreshSearchDevices() }
        }
    }

    LaunchedEffect(viewModel, "search-permissions") {
        AppSubscriptions.accessUpdated.filterIsInstance<SubscriptionUpdate.Data<Boolean>>()
            .collect(viewModel::onAccessUpdated)
    }

    LaunchedEffect(viewModel.queryText.value) {
        if (query.isNotBlank() && !viewModel.submitted.value) {
            delay(300)
            if (!viewModel.submitted.value && viewModel.searchedQuery.value != query.trim()) {
                viewModel.search()
            }
        }
    }

    val searchGrid = remember(viewModel) { { viewModel.gridState } }
    val rowContext = rememberGlobalSearchRowContext(navController, audioQueueVM, searchGrid)
    val rowContexts = rememberGlobalSearchDeviceContexts(
        rowContext,
        (viewModel.domainStates.values.flatMap { state -> state.devices.map { it.device } } + listOfNotNull(mediaSearch?.device)).distinct(),
    )
    val mediaContext = mediaSearch?.let { rowContexts.getValue(it.device) }
    val selection = mediaContext?.dragSelectState
    val scopedItems = mediaSearch?.let { search ->
        viewModel.domainStates[search.route.domain]?.hits?.value.orEmpty().mapNotNull { it.source.mediaRow }
    }.orEmpty()
    val onOpen: (GlobalSearchHit) -> Unit = { hit ->
        when (val action = hit.action) {
            is GlobalSearchAction.Navigate -> MainViewModel.openSearchHit(hit)
            is GlobalSearchAction.PlayAudio -> checkAudioPlaybackPermission {
                scope.launch(Dispatchers.Default) { rowContexts.getValue(hit.device).audioQueueVM.enqueueAndPlayAsync(action.audio) }
            }
        }
    }

    val onPreviewMedia: (GlobalSearchHit, TransformItemState) -> Unit = { hit, itemState ->
        val domain = if (hit.source is GlobalSearchSource.Video) GlobalSearchDomain.VIDEOS else GlobalSearchDomain.IMAGES
        val hits = viewModel.domainStates[domain]?.hits?.value ?: emptyList()
        scope.launchSafe {
            val selected = hit.previewItem() ?: return@launchSafe
            val items = hits.mapNotNull { it.previewItem() }
            val index = items.indexOfFirst { it.id == selected.id }
            if (index < 0) return@launchSafe
            withIO { MediaPreviewData.setDataAsync(itemState, items, selected) }
            rowContext.previewerState.openTransform(index = index, itemState = itemState)
        }
    }

    val topBar = @Composable {
        if (selection?.selectMode == true) {
            PTopAppBar(
                title = stringResource(Res.string.x_selected, selection.selectedIds.size),
                navigationIcon = { NavigationCloseIcon(selection::exitSelectMode) },
                actions = {
                    PTopRightButton(
                        label = stringResource(if (selection.isAllSelected(scopedItems)) Res.string.unselect_all else Res.string.select_all),
                        click = { selection.toggleSelectAll(scopedItems) },
                    )
                },
            )
        } else {
            GlobalSearchTopBar(
                viewModel,
                domainScope,
                onBack = if (showDomainTabs) null else { { navController.navigateUp() } },
            )
        }
    }
    val content = @Composable { paddingValues: PaddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding())
                .dismissKeyboardOnRelease(dismissKeyboard),
        ) {
            if (showDomainTabs) {
                GlobalSearchTabs(
                    selected = domainScope,
                    domains = domains,
                    onSelect = viewModel::setDomain,
                    deviceFilter = if (searchPeers.isEmpty()) null else {
                        {
                            GlobalSearchDeviceFilter(
                                peers = searchPeers,
                                localDeviceName = localDeviceName,
                                selected = viewModel.selectedSearchDevices.value,
                                onConfirm = viewModel::setSearchDevices,
                            )
                        }
                    },
                )
            }

            if (query.isBlank()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                ) {
                    val recentKeywords = viewModel.recentKeywords
                    if (recentKeywords.isNotEmpty()) {
                        RecentSearchKeywords(recentKeywords, viewModel::clearRecentKeywords) { keyword ->
                            dismissKeyboard()
                            viewModel.submit(keyword)
                        }
                    }
                    if (showDomainTabs && domainScope != null) {
                        Box(Modifier.padding(16.dp)) {
                            PAlert(
                                description = stringResource(Res.string.search_scope_hint, stringResource(domainScope.labelRes)),
                                type = AlertType.INFO,
                            )
                        }
                    }
                    BottomSpace(paddingValues)
                }
            } else {
                SearchResults(
                    viewModel = viewModel,
                    domains = domains,
                    localDeviceName = localDeviceName,
                    paddingValues = paddingValues,
                    rowContexts = rowContexts,
                    scopedItems = scopedItems,
                    onOpen = onOpen,
                    onPreviewMedia = onPreviewMedia,
                )
            }
        }
    }

    if (mediaSearch != null && mediaContext != null) {
        val preview = mediaContext.previewerState
        val showingPreview = preview.animateContainerVisibleState.targetState
        PBackHandler(enabled = showingPreview || mediaContext.dragSelectState.selectMode) {
            if (showingPreview) scope.launch { preview.closeTransform() }
            else mediaContext.dragSelectState.exitSelectMode()
        }
        PScaffold(
            topBar = topBar,
            bottomBar = { SearchMediaSelectionActions(mediaSearch, mediaContext, scopedItems) },
            content = content,
        )
        SearchMediaMenus(mediaSearch, viewModel, mediaContext, scopedItems)
    } else {
        MainNavScaffold(selectedIndex = 3, onTabSelected = onTabSelected, topBar = topBar, content = content)
        MediaPreviewer(state = rowContext.previewerState)
    }
}

@Composable
private fun RecentSearchKeywords(
    keywords: List<String>,
    onClear: () -> Unit,
    onSearch: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(Res.string.recent_searches),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            PTextButton(
                text = stringResource(Res.string.clear),
                onClick = onClear,
                buttonSize = ButtonSize.SMALL,
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            keywords.forEach { keyword ->
                PFilterChip(
                    selected = false,
                    onClick = { onSearch(keyword) },
                    label = { Text(keyword, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
        }
    }
}
