package com.ismartcoding.plain.ui.search

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import com.ismartcoding.plain.IData
import com.ismartcoding.plain.models.Audio
import com.ismartcoding.plain.models.Doc
import com.ismartcoding.plain.models.Image
import com.ismartcoding.plain.models.Video
import com.ismartcoding.plain.ui.audio.components.AudioFilesSelectModeBottomActions
import com.ismartcoding.plain.ui.audio.components.ViewAudioBottomSheet
import com.ismartcoding.plain.ui.base.AnimatedBottomAction
import com.ismartcoding.plain.ui.components.MediaFilesSelectModeBottomActions
import com.ismartcoding.plain.ui.files.documents.DocFilesSelectModeBottomActions
import com.ismartcoding.plain.ui.files.documents.ViewDocBottomSheet
import com.ismartcoding.plain.ui.images.ViewImageBottomSheet
import com.ismartcoding.plain.ui.media.previewTrashActions
import com.ismartcoding.plain.ui.files.RemovalFeedback
import com.ismartcoding.plain.ui.platform.media.MediaPreviewer
import com.ismartcoding.plain.ui.state.launchSafe
import com.ismartcoding.plain.ui.videos.ViewVideoBottomSheet
import kotlinx.coroutines.launch

private fun GlobalSearchRowContext.mediaViewModel(domain: GlobalSearchDomain) = when (domain) {
    GlobalSearchDomain.AUDIO -> audioVM
    GlobalSearchDomain.DOCS -> docsVM
    GlobalSearchDomain.IMAGES -> imagesVM
    GlobalSearchDomain.VIDEOS -> videosVM
    else -> error("Unsupported media search domain: ${domain.name}")
}

@Composable
internal fun SearchMediaMenus(
    search: SearchScope,
    viewModel: GlobalSearchViewModel,
    context: GlobalSearchRowContext,
    items: List<IData>,
) {
    val domain = search.route.domain
    val media = context.mediaViewModel(domain)
    val tags = context.tagsVM
    val selection = context.dragSelectState
    val ids = items.map { it.id }.toSet()
    val scope = rememberCoroutineScope()
    val tagItems by tags.itemsFlow.collectAsState()
    val tagRelations by tags.tagsMapFlow.collectAsState()

    DisposableEffect(media, search) {
        media.trash.value = search.route.trash
        tags.dataType.value = media.dataType
        val reload: suspend () -> Unit = { viewModel.refreshHits(domain) }
        media.reloadResults = reload
        onDispose {
            if (media.reloadResults === reload) media.reloadResults = null
        }
    }
    LaunchedEffect(tags, ids) {
        selection.updateSelected(selection.selectedIds.filter { it in ids })
        if (ids.isNotEmpty()) launchSafe { tags.loadAsync(ids) }
    }

    when (domain) {
        GlobalSearchDomain.AUDIO -> ViewAudioBottomSheet(context.audioVM, tags, tagRelations, tagItems, selection, context.castVM)
        GlobalSearchDomain.DOCS -> ViewDocBottomSheet(context.docsVM, tags, tagRelations, tagItems, selection)
        GlobalSearchDomain.IMAGES -> ViewImageBottomSheet(context.imagesVM, tags, tagRelations, tagItems, selection)
        GlobalSearchDomain.VIDEOS -> ViewVideoBottomSheet(context.videosVM, tags, tagRelations, tagItems, selection)
        else -> Unit
    }
    MediaPreviewer(
        state = context.previewerState,
        castVM = context.castVM,
        tagsVM = tags,
        tagsMap = tagRelations,
        tagsState = tagItems,
        onRenamed = { viewModel.refreshHits(domain) },
        onTagsChanged = { viewModel.refreshHits(domain) },
        trashActions = media.previewTrashActions(tags) {
            scope.launch { context.previewerState.closeTransform() }
        },
    )
}

@Composable
internal fun SearchMediaSelectionActions(search: SearchScope, context: GlobalSearchRowContext, items: List<IData>) {
    val tags = context.tagsVM
    val selection = context.dragSelectState
    val tagItems by tags.itemsFlow.collectAsState()
    if (!selection.selectMode) RemovalFeedback(context.mediaViewModel(search.route.domain).removals)
    AnimatedBottomAction(visible = selection.showBottomActions()) {
        when (search.route.domain) {
            GlobalSearchDomain.AUDIO -> AudioFilesSelectModeBottomActions(
                context.audioVM, context.audioQueueVM, tags, tagItems, selection, items.filterIsInstance<Audio>(),
            )
            GlobalSearchDomain.DOCS -> DocFilesSelectModeBottomActions(
                context.docsVM, tags, tagItems, selection, items.filterIsInstance<Doc>(),
            )
            GlobalSearchDomain.IMAGES -> MediaFilesSelectModeBottomActions(
                context.imagesVM, tags, tagItems, selection, { items.filterIsInstance<Image>() }, search.route.trash,
            )
            GlobalSearchDomain.VIDEOS -> MediaFilesSelectModeBottomActions(
                context.videosVM, tags, tagItems, selection, { items.filterIsInstance<Video>() }, search.route.trash,
            )
            else -> Unit
        }
    }
}
