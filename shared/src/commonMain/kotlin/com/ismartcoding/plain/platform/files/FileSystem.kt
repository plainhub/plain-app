package com.ismartcoding.plain.platform.files

import com.ismartcoding.plain.features.files.DriveType
import com.ismartcoding.plain.platform.system.appDir

internal data class StorageRoot(val path: String, val type: DriveType)

expect fun getInternalStoragePath(): String
expect fun getInternalStorageName(): String

internal expect fun storageRoots(): List<StorageRoot>
internal expect fun storageStats(path: String): StorageStats?
internal expect fun grantedStorageDirectories(): Map<String, String>

internal fun systemStorageDirectories(
    grants: Map<String, String> = grantedStorageDirectories(),
    documentsPath: String = getInternalStoragePath(),
    appDataPath: String = appDir(),
): Map<String, String> = grants.filterKeys { path ->
    !path.isInStorageDirectory(documentsPath) && !path.isInStorageDirectory(appDataPath)
}

internal fun String.isInStorageDirectory(directory: String): Boolean =
    directory.isNotEmpty() && (this == directory || startsWith(directory.trimEnd('/') + "/"))

internal fun systemStorageRoot(path: String, roots: Set<String> = systemStorageDirectories().keys): String? =
    roots.filter { path.isInStorageDirectory(it) }.maxByOrNull { it.length }

internal fun grantedDirectoryTitle(name: String, fallback: () -> String): String =
    if (name.isBlank() || name == "File Provider Storage") fallback() else name
