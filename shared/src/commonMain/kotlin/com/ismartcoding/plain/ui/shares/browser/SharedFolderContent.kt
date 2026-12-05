package com.ismartcoding.plain.ui.shares.browser

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.ismartcoding.plain.features.downloads.DownloadStatus
import com.ismartcoding.plain.models.File as ShareFile
import com.ismartcoding.plain.platform.system.formatDateTime
import com.ismartcoding.plain.models.Download
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.ui.audio.AudioQueueViewModel
import com.ismartcoding.plain.ui.base.PCircularProgressIndicator
import com.ismartcoding.plain.ui.base.PFilledButton
import com.ismartcoding.plain.ui.downloads.components.DownloadMiniBar
import com.ismartcoding.plain.features.files.BreadcrumbItem
import com.ismartcoding.plain.ui.files.components.BreadcrumbView
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

/**
 * Page body: breadcrumbs, the state-switched entry list and the floating
 * download mini bar (which reserves list clearance below itself).
 */
@Composable
internal fun SharedFolderContent(
    state: SharedFolderState,
    audioQueueVM: AudioQueueViewModel,
    contentPadding: PaddingValues,
    tasks: List<Download>,
    onOpenDownloads: () -> Unit,
) {

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding),
    ) {
        state.shareMsg?.let { share ->
            val expiry = share.expiresAt?.let { stringResource(Res.string.share_expires_on, it.formatDateTime()) }
                ?: stringResource(Res.string.share_expiry_never)
            Text(
                text = stringResource(Res.string.share_read_only) + " · " + expiry,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (state.pathError) {
            ErrorBanner(onRetry = { state.retry() })
        }
        // Breadcrumb only once the share's root info has loaded; a bare "/" placeholder while loading looks broken.
        if (state.rootInfo != null) {
            val breadcrumbs = buildList {
                add(BreadcrumbItem(state.shareMsg?.name ?: "/", ""))
                state.crumbs.forEach { add(BreadcrumbItem(it.name, it.path)) }
            }
            BreadcrumbView(
                breadcrumbs = breadcrumbs,
                selectedIndex = breadcrumbs.lastIndex,
                onItemClick = { item -> state.onCrumbClick(item.path) },
            )
        }
        // All batches done: the bar flips to its green check state, lingers a
        // few seconds so the completion is seen, then gets out of the way.
        // Anything unfinished (partial/failed/queued) keeps the bar parked.
        val allCompleted = tasks.isNotEmpty() && tasks.all { it.status == DownloadStatus.COMPLETED }
        var completionDismissed by remember { mutableStateOf(false) }
        LaunchedEffect(allCompleted) {
            if (allCompleted) {
                completionDismissed = false
                delay(COMPLETION_LINGER_MS)
                completionDismissed = true
            } else {
                completionDismissed = false
            }
        }
        val showMini = tasks.isNotEmpty() && !state.selectMode && !(allCompleted && completionDismissed)
        var miniClearance by remember { mutableIntStateOf(0) }
        Box(modifier = Modifier.weight(1f)) {
            when {
                state.shareMsg == null -> CenteredHint(stringResource(Res.string.cannot_load_share))
                state.currentInfo == null && state.pathLoading -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) { PCircularProgressIndicator() }
                state.currentInfo == null && state.pathError -> CenteredHint(stringResource(Res.string.cannot_load_share))
                state.entries.isEmpty() && state.currentInfo != null -> CenteredHint(stringResource(Res.string.shared_folder_empty))
                state.entries.isNotEmpty() -> EntryList(
                    state = state,
                    audioQueueVM = audioQueueVM,
                    bottomPadding = if (showMini) miniClearance + 16 else 0,
                )
            }
            if (showMini) {
                DownloadMiniBar(
                    tasks = tasks,
                    onClick = onOpenDownloads,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 12.dp)
                        .onGloballyPositioned { miniClearance = it.size.height },
                )
            }
        }
    }
}

@Composable
private fun EntryList(
    state: SharedFolderState,
    audioQueueVM: AudioQueueViewModel,
    bottomPadding: Int,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = bottomPadding.dp),
    ) {
        items(state.entries, key = { it.path }) { entry ->
            EntryRow(
                entry = entry,
                playbackPath = state.audioPreviewPath(entry),
                audioQueueVM = audioQueueVM,
                selectMode = state.selectMode,
                selected = state.selected.contains(entry),
                busy = state.isEntryBusy(entry),
                previewLoading = state.isPreviewLoading(entry),
                onClick = { state.onEntryClick(entry) },
                onLongClick = { state.onEntryLongClick(entry) },
                onDownload = { state.downloadTarget = entry },
            )
        }
    }
}

@Composable
private fun CenteredHint(text: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private const val COMPLETION_LINGER_MS = 4_000L
