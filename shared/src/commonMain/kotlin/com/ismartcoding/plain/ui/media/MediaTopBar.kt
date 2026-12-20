package com.ismartcoding.plain.ui.media

import com.ismartcoding.plain.ui.files.RemovalFeedback
import com.ismartcoding.plain.rust.graphql.ContentSource
import com.ismartcoding.plain.features.web.AccessFeature
import com.ismartcoding.plain.platform.permissions.requestSystemAccess
import com.ismartcoding.plain.ui.resources.folder_plus as ui_drawable_folder_plus

import com.ismartcoding.plain.ui.components.ActionButtonSearch
import com.ismartcoding.plain.ui.components.DrawerEdgeSwipeStrip
import com.ismartcoding.plain.ui.components.LocalDrawerState
import com.ismartcoding.plain.ui.components.NavigationCloseIcon
import com.ismartcoding.plain.ui.components.PCapsuleMoreClose
import com.ismartcoding.plain.ui.components.PIconButton
import com.ismartcoding.plain.ui.components.SortAndBrowseDialog

import com.ismartcoding.plain.models.MediaBucket
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.ui.base.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.ismartcoding.plain.IData
import com.ismartcoding.plain.platform.system.DataType
import com.ismartcoding.plain.models.MediaSortBy
import com.ismartcoding.plain.models.mediaSortEntries
import com.ismartcoding.plain.ui.base.dragselect.DragSelectState
import com.ismartcoding.plain.ui.casting.CastViewModel
import com.ismartcoding.plain.ui.files.MediaFoldersViewModel
import com.ismartcoding.plain.ui.navigation.Routing
import com.ismartcoding.plain.ui.search.GlobalSearchDomain
import com.ismartcoding.plain.ui.tags.TagsViewModel
import kotlinx.coroutines.launch
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.cast as ui_drawable_cast
import com.ismartcoding.plain.ui.resources.image as ui_drawable_image
import com.ismartcoding.plain.ui.resources.left_panel_open as ui_drawable_left_panel_open
import com.ismartcoding.plain.ui.resources.sort as ui_drawable_sort
import com.ismartcoding.plain.i18n.sort

/**
 * Shared layout for the media pages (Images / Audio / Videos / Docs). Wraps the
 * page in a [ModalNavigationDrawer] hosting the folder picker, and renders the top
 * bar with a search button plus a WeChat-mini-program style capsule whose "more"
 * button opens a bottom sheet with sort / cast / tags. The separate Folders button
 * is removed — folders now live in the navigation drawer.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun <T : IData> MediaTopBar(
    navController: NavHostController,
    mediaVM: BaseMediaViewModel<T>,
    tagsVM: TagsViewModel,
    castVM: CastViewModel,
    mediaFoldersVM: MediaFoldersViewModel,
    dragSelectState: DragSelectState,
    scrollBehavior: TopAppBarScrollBehavior,
    bucketsMap: Map<String, MediaBucket>,
    itemsState: List<T>,
    scrollToTop: () -> Unit,
    sortBy: MediaSortBy? = null,
    onSortSelected: (sortBy: MediaSortBy) -> Unit = {},
    bottomBar: (@Composable () -> Unit)? = null,
    /** Replaces the default leading icon (folder drawer) — e.g. a back arrow on sub-pages. */
    navigationIcon: (@Composable () -> Unit)? = null,
    /** Replaces the default trailing actions (search + more/close capsule) on sub-pages. */
    topBarActions: (@Composable () -> Unit)? = null,
    /** Cast Mode menu entry needs a media list to cast from; false hides it (e.g. audio home sections). */
    showCastModeMenu: Boolean = true,
    /** Folder/tag sidebar only makes sense on unfiltered library pages; sub-pages (artist, playlist) pass false. */
    showSidebar: Boolean = true,
    showMediaTitle: Boolean = true,
    openPhotoSettings: (() -> Unit)? = null,
    /** Extra items appended to the default more-sheet, below sort/cast. */
    moreMenu: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val isDocs = mediaVM.dataType == DataType.DOC
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val canBrowse = mediaVM.hasPermission.value
    val hasDrawer = showSidebar && mediaVM.canOpenMediaDrawer
    LaunchedEffect(canBrowse) {
        if (!canBrowse) {
            mediaVM.showSortAndBrowseDialog.value = false
            drawerState.close()
        }
    }

    val title = getMediaPageTitle(
        mediaType = mediaVM.dataType,
        isCastMode = castVM.castMode.value,
        castDeviceName = castVM.currentDeviceName,
        bucket = bucketsMap[mediaVM.bucketId.value],
        dragSelectState = dragSelectState,
        showMediaTitle = showMediaTitle,
        tagName = mediaVM.tag.value?.name,
    )
    val containerColor = if (castVM.castMode.value) MaterialTheme.colorScheme.secondaryContainer else null

    val defaultCapsule: @Composable () -> Unit = {
        PCapsuleMoreClose(
            onClose = { navController.navigateUp() },
        ) { dismiss ->
            PSheetActionRow(UiRes.drawable.ui_drawable_sort, stringResource(Res.string.sort)) {
                dismiss()
                mediaVM.showSortAndBrowseDialog.value = true
            }
            if (!isDocs && showCastModeMenu) {
                PSheetActionRow(UiRes.drawable.ui_drawable_cast, stringResource(Res.string.cast_mode)) {
                    dismiss()
                    castVM.showCastDialog.value = true
                }
            }
            if (mediaVM.canAddMediaFolder) {
                PSheetActionRow(UiRes.drawable.ui_drawable_folder_plus, stringResource(Res.string.add_folder)) {
                    dismiss()
                    scope.launch { setOf(AccessFeature.FILES).requestSystemAccess() }
                }
            }
            if (openPhotoSettings != null) {
                PSheetActionRow(UiRes.drawable.ui_drawable_image, stringResource(Res.string.photo_access_settings)) {
                    dismiss()
                    openPhotoSettings()
                }
            }
            moreMenu(dismiss)
        }
    }

    val page: @Composable () -> Unit = {
        Box(Modifier.fillMaxSize()) {
            PScaffold(
                topBar = toolbar@ {
                    if (!canBrowse && !hasDrawer) {
                        PTopAppBar(onNavigateBack = { navController.navigateUp() }, title = title)
                        return@toolbar
                    }
                    PTopAppBar(
                        scrollBehavior = scrollBehavior,
                        title = title,
                        containerColor = containerColor,
                        onDoubleClick = scrollToTop,
                        navigationIcon = navigationIcon ?: @Composable {
                            if (canBrowse && dragSelectState.selectMode) {
                                NavigationCloseIcon {
                                    dragSelectState.exitSelectMode()
                                }
                            } else if (canBrowse && castVM.castMode.value) {
                                NavigationCloseIcon {
                                    castVM.exitCastMode()
                                }
                            } else {
                                PIconButton(
                                    icon = UiRes.drawable.ui_drawable_left_panel_open,
                                    contentDescription = stringResource(Res.string.folders),
                                    click = {
                                        scope.launch {
                                            if (drawerState.isOpen) drawerState.close() else drawerState.open()
                                        }
                                    }
                                )
                            }
                        },
                        actions = actions@ {
                            if (!canBrowse) {
                                NavigationCloseIcon { navController.navigateUp() }
                                return@actions
                            }
                            if (castVM.castMode.value) {
                                return@actions
                            }
                            if (dragSelectState.selectMode) {
                                PTopRightButton(
                                    label = stringResource(if (dragSelectState.isAllSelected(itemsState)) Res.string.unselect_all else Res.string.select_all),
                                    click = {
                                        dragSelectState.toggleSelectAll(itemsState)
                                    },
                                )
                                HorizontalSpace(dp = 8.dp)
                            } else topBarActions?.let {
                                it()
                            } ?: run {
                                ActionButtonSearch {
                                    val domain = when (mediaVM.dataType) {
                                        DataType.IMAGE -> GlobalSearchDomain.IMAGES
                                        DataType.VIDEO -> GlobalSearchDomain.VIDEOS
                                        DataType.AUDIO -> GlobalSearchDomain.AUDIO
                                        DataType.DOC -> GlobalSearchDomain.DOCS
                                        else -> error("Unsupported media type: ${mediaVM.dataType}")
                                    }
                                    navController.navigate(
                                        Routing.Search(
                                            domain = domain,
                                            bucketId = mediaVM.bucketId.value,
                                            tagId = mediaVM.tag.value?.id,
                                            trash = mediaVM.trash.value,
                                            fileExtension = mediaVM.fileExtension,
                                            // Image search already uses the default search order.
                                            sortBy = mediaVM.sortBy.value.name.takeUnless { domain == GlobalSearchDomain.IMAGES },
                                        ),
                                    )
                                }
                                defaultCapsule()
                            }
                        },
                    )
                },
                bottomBar = {
                    if (canBrowse) {
                        if (!dragSelectState.selectMode) RemovalFeedback(mediaVM.removals)
                        bottomBar?.invoke()
                    }
                },
            ) { paddingValues ->
                if (showSidebar && !canBrowse) {
                    Box(Modifier.padding(top = paddingValues.calculateTopPadding())) {
                        MediaAccessPrompt(mediaVM)
                    }
                } else {
                    CompositionLocalProvider(LocalDrawerState provides drawerState) {
                        content(paddingValues)
                    }
                }
            }
            if (hasDrawer) DrawerEdgeSwipeStrip(drawerState)
        }
    }

    if (hasDrawer) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                ModalDrawerSheet {
                    MediaSidebarDrawer(
                        mediaVM = mediaVM,
                        mediaFoldersVM = mediaFoldersVM,
                        tagsVM = tagsVM,
                        drawerState = drawerState,
                        scrollBehavior = scrollBehavior,
                    )
                }
            },
        ) {
            page()
        }
    } else {
        page()
    }

    if (canBrowse && mediaVM.showSortAndBrowseDialog.value) {
        SortAndBrowseDialog(
            sortBy = sortBy ?: mediaVM.sortBy.value,
            sortByEntries = mediaSortEntries(mediaVM.dataType),
            onSortSelected = { selected ->
                if (sortBy == null) mediaVM.sortBy.value = selected
                onSortSelected(selected)
            },
        ) { mediaVM.showSortAndBrowseDialog.value = false }
    }
}

internal val BaseMediaViewModel<*>.canOpenMediaDrawer: Boolean
    get() = source is ContentSource.Local || hasPermission.value

internal val BaseMediaViewModel<*>.canAddMediaFolder: Boolean
    get() = source.usesSystemDirectoryPicker && (dataType == DataType.DOC || dataType == DataType.AUDIO)
