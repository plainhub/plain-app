package com.ismartcoding.plain.ui.components

import com.ismartcoding.plain.features.files.FavoriteFoldersClient
import com.ismartcoding.plain.features.files.FilesType
import com.ismartcoding.plain.lib.extensions.getFilenameFromPath
import com.ismartcoding.plain.platform.system.appDir
import com.ismartcoding.plain.platform.files.fileExists
import com.ismartcoding.plain.platform.files.getInternalStorageName
import com.ismartcoding.plain.platform.files.GrantedDirectory
import com.ismartcoding.plain.platform.files.displayTitle
import com.ismartcoding.plain.platform.files.grantedStorageDirectories
import com.ismartcoding.plain.platform.files.isInStorageDirectory
import com.ismartcoding.plain.platform.files.StorageRoot
import com.ismartcoding.plain.features.files.DriveType
import com.ismartcoding.plain.platform.files.storageRoots
import com.ismartcoding.plain.platform.files.systemStorageDirectories
import com.ismartcoding.plain.ui.files.FilesViewModel
import com.ismartcoding.plain.features.files.FolderOption
import com.ismartcoding.plain.lib.withIO
import com.ismartcoding.plain.models.FavoriteFolder

suspend fun buildFolderOptions(
    filesVM: FilesViewModel,
    recentsText: String,
    internalStorageText: String,
    sdcardText: String,
    usbStorageText: String,
    fileTransferAssistantText: String,
    localStorageText: String,
): List<FolderOption> = withIO {
    val source = filesVM.source
    if (source is com.ismartcoding.plain.rust.graphql.ContentSource.Remote) {
        val roots = source.files.roots()
        val favorites = source.favorites.refresh()
        val paths = roots.map { it.path } + source.appPath + favorites.map { it.fullPath }
        val selected = paths.filter { filesVM.selectedPath.startsWith(it) }.maxByOrNull { it.length }
        return@withIO buildList {
            add(FolderOption(rootPath = "", fullPath = "", type = FilesType.RECENTS, isChecked = filesVM.type == FilesType.RECENTS, title = recentsText))
            roots.filter { it.path != source.appPath }.forEach { root ->
                add(FolderOption(rootPath = root.path, fullPath = root.path, type = FilesType.INTERNAL_STORAGE, isChecked = selected == root.path, title = root.name))
            }
            add(FolderOption(rootPath = source.appPath, fullPath = source.appPath, type = FilesType.APP, isChecked = selected == source.appPath, title = fileTransferAssistantText))
            favorites.forEach { favorite ->
                add(FolderOption(rootPath = favorite.rootPath, fullPath = favorite.fullPath, type = filesVM.inferFileTypeFromRoot(favorite.rootPath), isChecked = selected == favorite.fullPath, title = favorite.alias ?: favorite.fullPath, isFavoriteFolder = true))
            }
        }
    }
    localFolderOptions(
        roots = storageRoots(),
        grants = grantedStorageDirectories(),
        appPath = appDir(),
        favoriteFolders = FavoriteFoldersClient.refresh().filter { fileExists(it.fullPath) },
        selectedPath = filesVM.selectedPath,
        filesType = filesVM.type,
        usesSystemDirectoryPicker = source.usesSystemDirectoryPicker,
        recentsText = recentsText,
        internalStorageText = internalStorageText,
        sdcardText = sdcardText,
        usbStorageText = usbStorageText,
        appDataText = fileTransferAssistantText,
        localStorageText = localStorageText,
    )
}

internal fun localFolderOptions(
    roots: List<StorageRoot>,
    grants: List<GrantedDirectory>,
    appPath: String,
    favoriteFolders: List<FavoriteFolder>,
    selectedPath: String,
    filesType: FilesType,
    usesSystemDirectoryPicker: Boolean,
    recentsText: String,
    internalStorageText: String,
    sdcardText: String,
    usbStorageText: String,
    appDataText: String,
    localStorageText: String,
): List<FolderOption> {
    val internalStoragePath = roots.firstOrNull { it.type == DriveType.INTERNAL_STORAGE }?.path
    val sdPaths = roots.filter { it.type == DriveType.SDCARD }.map { it.path }
    val usbPaths = roots.filter { it.type == DriveType.USB_STORAGE }.map { it.path }

    val grantedFolders = if (usesSystemDirectoryPicker) {
        systemStorageDirectories(grants, internalStoragePath.orEmpty(), appPath)
    } else {
        emptyList()
    }
    val allPaths = roots.map { it.path } + appPath + grantedFolders.map { it.path } + favoriteFolders.map { it.fullPath }
    val longestMatchPath = allPaths.filter { selectedPath.isInStorageDirectory(it) }.maxByOrNull { it.length }

    val menuItems = mutableListOf(
        FolderOption(rootPath = "", fullPath = "", type = FilesType.RECENTS, isChecked = filesType == FilesType.RECENTS, title = recentsText),
    )
    if (!usesSystemDirectoryPicker && internalStoragePath != null) menuItems.add(
        FolderOption(
            rootPath = internalStoragePath, fullPath = internalStoragePath, type = FilesType.INTERNAL_STORAGE,
            isChecked = longestMatchPath == internalStoragePath, title = internalStorageText,
        ),
    )
    grantedFolders.forEach { folder ->
        menuItems.add(
            FolderOption(
                rootPath = folder.path,
                fullPath = folder.path,
                type = FilesType.INTERNAL_STORAGE,
                isChecked = longestMatchPath == folder.path,
                title = folder.displayTitle { localStorageText },
                isGrantedDirectory = true,
            ),
        )
    }

    for (sdCardPath in sdPaths) {
        menuItems.add(FolderOption(rootPath = sdCardPath, fullPath = sdCardPath, type = FilesType.SDCARD, isChecked = longestMatchPath == sdCardPath, title = sdcardText))
    }
    usbPaths.forEachIndexed { index, path ->
        menuItems.add(FolderOption(rootPath = path, fullPath = path, type = FilesType.USB_STORAGE, isChecked = longestMatchPath == path, title = "$usbStorageText ${index + 1}"))
    }
    menuItems.add(FolderOption(rootPath = appPath, fullPath = appPath, type = FilesType.APP, isChecked = longestMatchPath == appPath, title = appDataText))

    favoriteFolders.forEach { fav ->
        val rootName = when {
            fav.rootPath == internalStoragePath -> getInternalStorageName()
            fav.rootPath == appPath -> appDataText
            fav.rootPath in sdPaths -> sdcardText
            usbPaths.contains(fav.rootPath) -> "$usbStorageText ${usbPaths.indexOf(fav.rootPath) + 1}"
            else -> fav.rootPath
        }
        val relativePath = if (fav.fullPath.startsWith(fav.rootPath)) fav.fullPath.removePrefix(fav.rootPath).removePrefix("/") else fav.fullPath.getFilenameFromPath()
        val displayTitle = if (relativePath.isNotEmpty()) "$rootName/$relativePath" else rootName
        menuItems.add(FolderOption(rootPath = fav.rootPath, fullPath = fav.fullPath, type = FilesType.INTERNAL_STORAGE, isChecked = longestMatchPath == fav.fullPath, title = fav.alias ?: displayTitle, isFavoriteFolder = true))
    }
    return menuItems
}
