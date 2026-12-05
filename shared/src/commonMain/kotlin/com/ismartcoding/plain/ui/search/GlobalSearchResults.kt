package com.ismartcoding.plain.ui.search

import com.ismartcoding.plain.models.AccessErrorCode

import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.ui.state.launchSafe
import com.ismartcoding.plain.ui.web.accessFeatureOf
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.ismartcoding.plain.IData
import com.ismartcoding.plain.ui.base.PCircularProgressIndicator
import com.ismartcoding.plain.ui.base.dragselect.gridDragSelect
import com.ismartcoding.plain.ui.base.BottomSpace
import com.ismartcoding.plain.ui.base.NoDataColumn
import com.ismartcoding.plain.ui.base.PIcon
import com.ismartcoding.plain.ui.base.POutlinedButton
import com.ismartcoding.plain.ui.media.viewer.previewer.TransformItemState
import com.ismartcoding.plain.ui.theme.cardBackgroundNormal
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.painterResource
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.search as ui_drawable_search
import com.ismartcoding.plain.i18n.search

/** Grouped results in one scrolling grid. Non-media results span the full width. */
@Composable
internal fun SearchResults(
    viewModel: GlobalSearchViewModel,
    domains: List<GlobalSearchDomain>,
    localDeviceName: String,
    paddingValues: PaddingValues,
    rowContexts: Map<com.ismartcoding.plain.rust.graphql.ContentSource, GlobalSearchRowContext>,
    scopedItems: List<IData>,
    onOpen: (GlobalSearchHit) -> Unit,
    onPreviewMedia: (GlobalSearchHit, TransformItemState) -> Unit,
) {
    val query = viewModel.queryText.value.trim()
    val domainScope = viewModel.domain.value
    val showSectionHeadings = viewModel.searchScope == null
    val sectionDomains = domainScope?.let { listOf(it) } ?: domains
    val anyLoading = sectionDomains.any { viewModel.domainStates[it]?.loading?.value == true }
    val totalAll = sectionDomains.sumOf { viewModel.domainStates[it]?.total?.value ?: 0 }

    if (viewModel.searching.value && totalAll == 0) {
        NoDataColumn(loading = true)
        return
    }
    if (!viewModel.searching.value && viewModel.empty.value) {
        EmptyResults(query, canSwitchDomain = domainScope != null && showSectionHeadings)
        return
    }

    // The last visible section pages on scroll; earlier sections use Show more.
    val visibleSections = sectionDomains.filter {
        val s = viewModel.domainStates[it]
        (s?.total?.value ?: 0) > 0 || s?.loading?.value == true || s?.hasErrors?.value == true
    }
    val lastSection = visibleSections.lastOrNull()

    val gridState = viewModel.gridState
    val selection = viewModel.searchScope?.let { rowContexts.getValue(it.device).dragSelectState }
    LaunchedEffect(lastSection, gridState) {
        if (lastSection == null) return@LaunchedEffect
        snapshotFlow {
            val info = gridState.layoutInfo
            (info.visibleItemsInfo.maxOfOrNull { it.index } ?: -1) to info.totalItemsCount
        }.collect { (lastVisible, totalItems) ->
            if (totalItems > 0 && lastVisible >= totalItems - 4) {
                viewModel.loadMore(lastSection, GlobalSearchViewModel.SCROLL_PAGE_SIZE)
            }
        }
    }

    val audioErrors = viewModel.domainStates[GlobalSearchDomain.AUDIO]?.devices.orEmpty().associate { device ->
        device.device to if (device.hits.value.isNotEmpty()) rowContexts.getValue(device.device).audioQueueVM.error.value else null
    }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(104.dp),
        modifier = Modifier.fillMaxSize().then(
            if (selection == null) Modifier else Modifier.gridDragSelect(scopedItems, selection)
        ),
        state = gridState,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        viewModel.deviceErrors.value.forEachIndexed { index, error ->
            fullRow("device_error_$index") {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(error.name, style = MaterialTheme.typography.titleMedium)
                    com.ismartcoding.plain.ui.tools.ManagedError(error.error)
                    POutlinedButton(text = stringResource(Res.string.retry), onClick = viewModel::search)
                }
            }
        }
        sectionDomains.forEach { d ->
            val state = viewModel.domainStates[d] ?: return@forEach
            val total = state.total.value
            if (total == 0 && !state.loading.value && !state.hasErrors.value) return@forEach

            val isLast = d == lastSection
            if (showSectionHeadings) {
                fullRow("header_${d.name}") {
                    SectionHeader(d, total, state.loading.value)
                }
            }
            state.devices.forEach { device ->
                val error = device.error.value ?: if (d == GlobalSearchDomain.AUDIO) audioErrors[device.device] else null
                if (device.hits.value.isNotEmpty() || error != null) {
                    if (showSectionHeadings && (state.devices.size > 1 || device.device is com.ismartcoding.plain.rust.graphql.ContentSource.Remote)) {
                        fullRow("device_${d.name}_${device.device.key}") {
                            Text(
                                text = if (device.device is com.ismartcoding.plain.rust.graphql.ContentSource.Remote) device.device.info.deviceName else localDeviceName,
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                    }
                    if (error == null) {
                        items(
                            items = device.hits.value,
                            key = { if (showSectionHeadings) it.key else it.source.mediaRow?.id ?: it.key },
                            span = { hit -> GridItemSpan(if (hit.source.isSearchMedia()) 1 else maxLineSpan) },
                            contentType = { hit -> if (hit.source.isSearchMedia()) "media" else d },
                        ) { hit ->
                            val context = rowContexts.getValue(device.device)
                            if (hit.source.isSearchMedia()) {
                                GlobalSearchMediaTile(hit, context.previewerState, onPreviewMedia, context.takeUnless { showSectionHeadings })
                            } else {
                                GlobalSearchRow(hit, query, context, onOpen, scoped = !showSectionHeadings)
                            }
                        }
                    }
                    error?.let { error ->
                        fullRow("error_${d.name}_${device.device.key}") { SearchDeviceError(viewModel, d, device, error) }
                    }
                }
            }
            if (isLast) {
                if (state.loading.value) {
                    fullRow("loading_${d.name}") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            PCircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                            )
                        }
                    }
                }
            } else if (state.loaded.value < total) {
                fullRow("more_${d.name}") {
                    SectionFooterButton(
                        stringResource(Res.string.show_more_n, state.loaded.value, total),
                    ) {
                        viewModel.loadMore(d)
                    }
                }
            }
        }
        fullRow("bottomSpace") { BottomSpace(paddingValues) }
    }
}

private fun GlobalSearchSource?.isSearchMedia(): Boolean =
    this is GlobalSearchSource.Image || this is GlobalSearchSource.Video

private fun LazyGridScope.fullRow(key: String, content: @Composable LazyGridItemScope.() -> Unit) =
    item(key = key, span = { GridItemSpan(maxLineSpan) }, content = content)

@Composable
private fun SearchDeviceError(viewModel: GlobalSearchViewModel, domain: GlobalSearchDomain, state: GlobalSearchDeviceState, error: Throwable) {
    val permission = when (domain) {
        GlobalSearchDomain.NOTES, GlobalSearchDomain.FEEDS, GlobalSearchDomain.CHAT -> null
        GlobalSearchDomain.APPS -> com.ismartcoding.plain.platform.permissions.Permission.QUERY_ALL_PACKAGES
        else -> com.ismartcoding.plain.platform.permissions.Permission.WRITE_EXTERNAL_STORAGE
    }
    val feature = when (domain) {
        GlobalSearchDomain.IMAGES -> com.ismartcoding.plain.features.web.AccessFeature.IMAGES
        GlobalSearchDomain.VIDEOS -> com.ismartcoding.plain.features.web.AccessFeature.VIDEOS
        GlobalSearchDomain.AUDIO -> com.ismartcoding.plain.features.web.AccessFeature.AUDIO
        GlobalSearchDomain.DOCS -> com.ismartcoding.plain.features.web.AccessFeature.DOCS
        GlobalSearchDomain.APPS -> com.ismartcoding.plain.features.web.AccessFeature.APPS
        else -> com.ismartcoding.plain.features.web.AccessFeature.FILES
    }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val requested = androidx.compose.runtime.remember(state) { androidx.compose.runtime.mutableStateOf(false) }
    val granted = androidx.compose.runtime.remember(state) { androidx.compose.runtime.mutableStateOf(false) }
    if (requested.value && permission != null && state.device is com.ismartcoding.plain.rust.graphql.ContentSource.Remote) {
        com.ismartcoding.plain.ui.permissions.RemotePermissionEffects(state.device, feature, granted) { viewModel.search() }
    }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (error is com.ismartcoding.plain.models.BusinessException && error.code == AccessErrorCode.NO_PERMISSION.wire && permission != null) {
            Text(stringResource(Res.string.remote_permission_required), style = MaterialTheme.typography.bodyMedium)
            POutlinedButton(text = stringResource(Res.string.request_permission), onClick = {
                requested.value = true
                if (state.device is com.ismartcoding.plain.rust.graphql.ContentSource.Remote) {
                    scope.launchSafe { com.ismartcoding.plain.ui.permissions.requestAccess(state.device.api, feature) }
                } else com.ismartcoding.plain.lib.sendEvent(com.ismartcoding.plain.events.RequestPermissionsEvent(permission))
            })
        } else {
            com.ismartcoding.plain.ui.tools.ManagedError(error)
            POutlinedButton(text = stringResource(Res.string.retry), onClick = viewModel::search)
        }
    }
}

@Composable
private fun SectionHeader(domain: GlobalSearchDomain, total: Int, loading: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PIcon(icon = painterResource(domain.iconRes), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(
            text = stringResource(domain.labelRes),
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = if (loading && total == 0) "…" else total.toString(),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SectionFooterButton(text: String, onClick: () -> Unit) {
    Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp)) {
        POutlinedButton(
            text = text,
            onClick = onClick,
        )
    }
}

@Composable
private fun EmptyResults(
    query: String,
    canSwitchDomain: Boolean,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 48.dp)
                .size(88.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.cardBackgroundNormal),
            contentAlignment = Alignment.Center,
        ) {
            PIcon(
                icon = painterResource(UiRes.drawable.ui_drawable_search),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = stringResource(Res.string.no_results_for, query),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 16.dp),
        )
        Text(
            text = stringResource(if (canSwitchDomain) Res.string.no_results_hint_scope else Res.string.no_results_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}
