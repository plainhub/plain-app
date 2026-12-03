package com.ismartcoding.plain.ui.components

import com.ismartcoding.plain.features.files.DriveType
import com.ismartcoding.plain.features.files.FilesType
import com.ismartcoding.plain.features.files.FolderOption
import com.ismartcoding.plain.lib.extensions.formatBytes
import com.ismartcoding.plain.lib.extensions.getFilenameFromPath
import com.ismartcoding.plain.models.FavoriteFolder
import com.ismartcoding.plain.models.StorageMount
import com.ismartcoding.plain.platform.files.isInStorageDirectory

internal fun buildFolderOptions(
    mounts: List<StorageMount>,
    appPath: String,
    favoriteFolders: List<FavoriteFolder>,
    selectedPath: String,
    filesType: FilesType,
    usesSystemDirectoryPicker: Boolean,
    isLocal: Boolean,
    recentsText: String,
    appDataText: String,
    calculatingText: String,
): List<FolderOption> = buildList {
    fun StorageMount.subtitle() = if (totalBytes == null) usedBytes?.formatBytes() ?: calculatingText else null

    val storageMounts = mounts.filter { it.driveType != DriveType.APP }
    val allPaths = storageMounts.map { it.path } + appPath + favoriteFolders.map { it.fullPath }
    val selected = allPaths.filter { selectedPath.isInStorageDirectory(it) }.maxByOrNull { it.length }

    add(FolderOption(rootPath = "", fullPath = "", type = FilesType.RECENTS, isChecked = filesType == FilesType.RECENTS, title = recentsText))
    for (mount in storageMounts) {
        add(FolderOption(
            rootPath = mount.path,
            fullPath = mount.path,
            type = if (isLocal) mount.filesType else FilesType.INTERNAL_STORAGE,
            isChecked = selected == mount.path,
            title = mount.name,
            subtitle = mount.subtitle(),
            grantedMountId = mount.id.takeIf { usesSystemDirectoryPicker },
        ))
    }
    add(FolderOption(
        rootPath = appPath, fullPath = appPath, type = FilesType.APP, isChecked = selected == appPath,
        title = appDataText, subtitle = mounts.firstOrNull { it.driveType == DriveType.APP }?.subtitle(),
    ))

    for (favorite in favoriteFolders) {
        val title = favorite.alias ?: if (isLocal) {
            val rootTitle = if (favorite.rootPath == appPath) appDataText else
                mounts.firstOrNull { it.path == favorite.rootPath }?.name ?: favorite.rootPath
            val relativePath = if (favorite.fullPath.isInStorageDirectory(favorite.rootPath)) {
                favorite.fullPath.removePrefix(favorite.rootPath).trimStart('/')
            } else {
                favorite.fullPath.getFilenameFromPath()
            }
            if (relativePath.isEmpty()) rootTitle else "$rootTitle/$relativePath"
        } else {
            favorite.fullPath
        }
        add(FolderOption(
            rootPath = favorite.rootPath,
            fullPath = favorite.fullPath,
            type = if (!isLocal && favorite.rootPath == appPath) FilesType.APP else FilesType.INTERNAL_STORAGE,
            isChecked = selected == favorite.fullPath,
            title = title,
            isFavoriteFolder = true,
        ))
    }
}
