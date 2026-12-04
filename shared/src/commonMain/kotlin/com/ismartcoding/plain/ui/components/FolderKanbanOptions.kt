package com.ismartcoding.plain.ui.components

import com.ismartcoding.plain.features.files.DriveType
import com.ismartcoding.plain.features.files.FilesType
import com.ismartcoding.plain.features.files.FolderOption
import com.ismartcoding.plain.lib.extensions.formatBytes
import com.ismartcoding.plain.lib.extensions.getFilenameFromPath
import com.ismartcoding.plain.models.FavoriteFolder
import com.ismartcoding.plain.models.Volume
import com.ismartcoding.plain.platform.files.isInStorageDirectory

internal fun buildFolderOptions(
    volumes: List<Volume>,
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
    fun Volume.subtitle() = if (totalBytes == null) usedBytes?.formatBytes() ?: calculatingText else null

    val storageVolumes = volumes.filter { it.driveType != DriveType.APP }
    val allPaths = storageVolumes.map { it.path } + appPath + favoriteFolders.map { it.fullPath }
    val selected = allPaths.filter { selectedPath.isInStorageDirectory(it) }.maxByOrNull { it.length }

    add(FolderOption(rootPath = "", fullPath = "", type = FilesType.RECENTS, isChecked = filesType == FilesType.RECENTS, title = recentsText))
    for (volume in storageVolumes) {
        add(FolderOption(
            rootPath = volume.path,
            fullPath = volume.path,
            type = if (isLocal) volume.filesType else FilesType.INTERNAL_STORAGE,
            isChecked = selected == volume.path,
            title = volume.name,
            subtitle = volume.subtitle(),
            grantedVolumeId = volume.id.takeIf { usesSystemDirectoryPicker },
        ))
    }
    add(FolderOption(
        rootPath = appPath, fullPath = appPath, type = FilesType.APP, isChecked = selected == appPath,
        title = appDataText, subtitle = volumes.firstOrNull { it.driveType == DriveType.APP }?.subtitle(),
    ))

    for (favorite in favoriteFolders) {
        val title = favorite.alias ?: if (isLocal) {
            val rootTitle = if (favorite.rootPath == appPath) appDataText else
                volumes.firstOrNull { it.path == favorite.rootPath }?.name ?: favorite.rootPath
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
