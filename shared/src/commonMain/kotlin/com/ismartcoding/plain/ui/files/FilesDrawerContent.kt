package com.ismartcoding.plain.ui.files

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ismartcoding.plain.ui.resources.trash_2
import androidx.navigation.NavHostController
import com.ismartcoding.plain.features.files.FilesType
import com.ismartcoding.plain.models.Share
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.ui.base.PDropdownMenu
import com.ismartcoding.plain.ui.base.PDropdownMenuItem
import com.ismartcoding.plain.ui.base.PDropdownMenuItemDelete
import com.ismartcoding.plain.ui.components.TextFieldDialog
import com.ismartcoding.plain.ui.base.VerticalSpace
import com.ismartcoding.plain.ui.components.SidebarItem
import com.ismartcoding.plain.ui.components.SidebarSectionHeader
import com.ismartcoding.plain.ui.components.buildFolderOptions
import com.ismartcoding.plain.ui.components.confirmActionAsync
import com.ismartcoding.plain.features.files.FolderOption
import com.ismartcoding.plain.ui.state.launchSafe
import com.ismartcoding.plain.ui.navigation.Routing
import com.ismartcoding.plain.ui.shares.expiryLabel
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.folder as ui_drawable_folder
import com.ismartcoding.plain.ui.resources.history as ui_drawable_history
import com.ismartcoding.plain.ui.resources.link as ui_drawable_link
import com.ismartcoding.plain.ui.resources.pen as ui_drawable_pen
import com.ismartcoding.plain.ui.resources.plus as ui_drawable_plus
import com.ismartcoding.plain.ui.resources.square_pen as ui_drawable_square_pen
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import com.ismartcoding.plain.ui.components.DialogHelper
import kotlinx.coroutines.CancellationException

/**
 * Drawer content for the Files page: storage locations as SidebarItems, a
 * collapsible Favorites section (long-press to rename / remove), and a
 * collapsible Shared links section listing each share with its expiry
 * (tap or long-press edit / delete).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesDrawerContent(
    filesVM: FilesViewModel,
    drawerState: DrawerState,
    navController: NavHostController,
    showingTrash: Boolean,
    onAddFolder: (() -> Unit)?,
    onTrash: () -> Unit,
    onSelect: (FolderOption) -> Unit,
) {
    val recentsText = stringResource(Res.string.recents)
    val internalStorageText = stringResource(Res.string.internal_storage)
    val sdcardText = stringResource(Res.string.sdcard)
    val usbStorageText = stringResource(Res.string.usb_storage)
    val fileTransferAssistantText = stringResource(Res.string.app_data)
    val localStorageText = stringResource(Res.string.files_local_storage)
    val scope = rememberCoroutineScope()
    val favoriteFolders by filesVM.source.favorites.items.collectAsState()
    val options = remember { mutableStateListOf<FolderOption>() }
    var shares by remember { mutableStateOf<List<Share>>(emptyList()) }
    var contextMenuPath by remember { mutableStateOf<String?>(null) }
    var contextMenuShareId by remember { mutableStateOf<String?>(null) }
    var renameFavorite by remember { mutableStateOf<FolderOption?>(null) }
    var renameValue by remember { mutableStateOf("") }
    var favoritesExpanded by remember { mutableStateOf(true) }
    var sharesExpanded by remember { mutableStateOf(true) }

    val removeFavorite: (String) -> Unit = { fullPath ->
        scope.launchSafe {
            filesVM.source.favorites.remove(fullPath)
            filesVM.favoriteFoldersVersion.value++
        }
    }

    val directoryGrantsRefresh = filesVM.source.usesSystemDirectoryPicker && drawerState.isOpen
    LaunchedEffect(favoriteFolders, filesVM.favoriteFoldersVersion.intValue, filesVM.selectedPathVersion.intValue, directoryGrantsRefresh) {
        try {
            val items = buildFolderOptions(filesVM, recentsText, internalStorageText, sdcardText, usbStorageText, fileTransferAssistantText, localStorageText)
            options.clear()
            options.addAll(items)
        } catch (canceled: CancellationException) { throw canceled }
        catch (error: Exception) { DialogHelper.showMessage(error) }
    }

    // Reload shares whenever the drawer opens or the share list changes
    // (created via dialog, edited on the EditShare page, or deleted here).
    LaunchedEffect(filesVM.sharesVersion.intValue, drawerState.targetValue) {
        if (drawerState.targetValue == DrawerValue.Open) {
            shares = filesVM.source.shares.listShares()
        }
    }

    val favorites = options.filter { it.isFavoriteFolder }

    Column(
        modifier = Modifier
            .padding(NavigationDrawerItemDefaults.ItemPadding)
            .verticalScroll(rememberScrollState())
    ) {
        VerticalSpace(dp = 16.dp)
        options.filterNot { it.isFavoriteFolder }.forEach { item ->
            SidebarItem(
                label = item.title,
                icon = if (item.type == FilesType.RECENTS) UiRes.drawable.ui_drawable_history else UiRes.drawable.ui_drawable_folder,
                isSelected = !showingTrash && item.isChecked,
                onClick = { onSelect(item) }
            )
            if (item.type == FilesType.RECENTS) {
                SidebarItem(label = stringResource(Res.string.trash), icon = UiRes.drawable.trash_2, isSelected = showingTrash, onClick = onTrash)
            }
        }
        onAddFolder?.let {
            SidebarItem(
                label = stringResource(Res.string.add_folder),
                icon = UiRes.drawable.ui_drawable_plus,
                onClick = it,
            )
        }

        if (favorites.isNotEmpty()) {
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            SidebarSectionHeader(
                title = stringResource(Res.string.favorites),
                isExpanded = favoritesExpanded,
                onToggle = { favoritesExpanded = !favoritesExpanded },
            )
            if (favoritesExpanded) {
                favorites.forEach { item ->
                    Box {
                        SidebarItem(
                            label = item.title,
                            icon = UiRes.drawable.ui_drawable_folder,
                            isSelected = !showingTrash && item.isChecked,
                            onLongClick = { contextMenuPath = item.fullPath },
                            onClick = { onSelect(item) }
                        )
                        PDropdownMenu(
                            expanded = contextMenuPath == item.fullPath,
                            onDismissRequest = { contextMenuPath = null },
                        ) {
                            PDropdownMenuItem(
                                text = { Text(stringResource(Res.string.rename)) },
                                leadingIcon = { Icon(painterResource(UiRes.drawable.ui_drawable_pen), null, modifier = Modifier.size(20.dp)) },
                                onClick = {
                                    contextMenuPath = null
                                    renameValue = item.title
                                    renameFavorite = item
                                },
                            )
                            PDropdownMenuItemDelete {
                                contextMenuPath = null
                                removeFavorite(item.fullPath)
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
        SidebarSectionHeader(
            title = stringResource(Res.string.share_links),
            isExpanded = sharesExpanded,
            onToggle = { sharesExpanded = !sharesExpanded },
        )
        if (sharesExpanded) {
            shares.forEach { share ->
                Box {
                    SidebarItem(
                        label = share.name.ifBlank { share.id },
                        subtitle = share.expiryLabel(),
                        icon = UiRes.drawable.ui_drawable_link,
                        onClick = { navController.navigate(Routing.EditShare(share.id)) },
                        onLongClick = { contextMenuShareId = share.id },
                    )
                    PDropdownMenu(
                        expanded = contextMenuShareId == share.id,
                        onDismissRequest = { contextMenuShareId = null },
                    ) {
                        PDropdownMenuItem(
                            text = { Text(stringResource(Res.string.edit)) },
                            leadingIcon = { Icon(painterResource(UiRes.drawable.ui_drawable_square_pen), null, modifier = Modifier.size(20.dp)) },
                            onClick = {
                                contextMenuShareId = null
                                navController.navigate(Routing.EditShare(share.id))
                            },
                        )
                        PDropdownMenuItemDelete {
                            contextMenuShareId = null
                            scope.launch {
                                confirmActionAsync(
                                    Res.string.delete,
                                    Res.string.confirm_to_delete,
                                    callback = {
                                        scope.launch {
                                            filesVM.source.shares.deleteShare(share.id)
                                            filesVM.sharesVersion.value++
                                        }
                                    },
                                    danger = true
                                )
                            }
                        }
                    }
                }
            }
        }
        VerticalSpace(dp = 16.dp)
    }

    renameFavorite?.let { favorite ->
        TextFieldDialog(
            title = stringResource(Res.string.rename),
            value = renameValue,
            placeholder = stringResource(Res.string.name),
            onValueChange = { renameValue = it },
            onDismissRequest = { renameFavorite = null },
            onConfirm = { name ->
                scope.launchSafe {
                    filesVM.source.favorites.rename(favorite.fullPath, name)
                    filesVM.favoriteFoldersVersion.value++
                }
                renameFavorite = null
            },
        )
    }
}
