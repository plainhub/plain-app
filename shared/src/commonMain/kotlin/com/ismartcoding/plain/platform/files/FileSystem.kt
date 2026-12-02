package com.ismartcoding.plain.platform.files

import com.ismartcoding.plain.features.files.DriveType
import com.ismartcoding.plain.platform.system.appDir

internal data class StorageRoot(val path: String, val type: DriveType)

data class GrantedDirectory(val path: String, val name: String, val alias: String? = null)

expect fun getInternalStoragePath(): String
expect fun getInternalStorageName(): String

internal expect fun storageRoots(): List<StorageRoot>
internal expect fun storageStats(path: String): StorageStats?
internal expect fun grantedStorageDirectories(): List<GrantedDirectory>
internal expect fun renameGrantedDirectory(path: String, alias: String)
internal expect fun removeGrantedDirectory(path: String)

internal fun systemStorageDirectories(
    grants: List<GrantedDirectory> = grantedStorageDirectories(),
    documentsPath: String = getInternalStoragePath(),
    appDataPath: String = appDir(),
): List<GrantedDirectory> = grants.filter { directory ->
    !directory.path.isInStorageDirectory(documentsPath) && !directory.path.isInStorageDirectory(appDataPath)
}

internal fun String.isInStorageDirectory(directory: String): Boolean =
    directory.isNotEmpty() && (this == directory || startsWith(directory.trimEnd('/') + "/"))

internal fun systemStorageRoot(path: String, roots: Collection<String> = systemStorageDirectories().map { it.path }): String? =
    roots.filter { path.isInStorageDirectory(it) }.maxByOrNull { it.length }

internal fun grantedDirectoryTitle(name: String, fallback: () -> String): String =
    if (name.isBlank() || name == "File Provider Storage") fallback() else name

internal fun GrantedDirectory.displayTitle(fallback: () -> String): String =
    alias ?: grantedDirectoryTitle(name, fallback)
