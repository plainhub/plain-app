package com.ismartcoding.plain.platform.files

import com.ismartcoding.plain.features.files.DriveType
import com.ismartcoding.plain.i18n.Res
import com.ismartcoding.plain.i18n.app_data
import com.ismartcoding.plain.i18n.files_local_storage
import com.ismartcoding.plain.i18n.sdcard
import com.ismartcoding.plain.i18n.usb_storage
import com.ismartcoding.plain.platform.system.appDir
import com.ismartcoding.plain.platform.permissions.supportsDirectorySelection
import com.ismartcoding.plain.rust.host.files.MountFacts
import com.ismartcoding.plain.ui.i18n.LocaleHelper

internal fun storageVolumeFacts(
    roots: () -> List<StorageRoot> = { if (supportsDirectorySelection) emptyList() else storageRoots() },
    statsForPath: (String) -> StorageStats? = ::storageStats,
    grants: List<GrantedDirectory> = if (supportsDirectorySelection) systemStorageDirectories() else grantedStorageDirectories(),
    appPath: String = appDir(),
    name: (DriveType) -> String = { type ->
        when (type) {
            DriveType.INTERNAL_STORAGE -> getInternalStorageName()
            DriveType.SDCARD -> LocaleHelper.getString(Res.string.sdcard)
            DriveType.USB_STORAGE -> LocaleHelper.getString(Res.string.usb_storage)
            DriveType.APP -> LocaleHelper.getString(Res.string.app_data)
        }
    },
    grantedFolderFallback: () -> String = { LocaleHelper.getString(Res.string.files_local_storage) },
): List<MountFacts> = buildList {
    var usbCount = 0
    for ((path, type) in roots()) {
        val stats = statsForPath(path) ?: continue
        val label = if (type == DriveType.USB_STORAGE) "${name(type)} ${++usbCount}" else name(type)
        add(MountFacts(label, path, stats.totalBytes, stats.freeBytes, type))
    }
    for ((path, displayName, bookmarkId) in grants) {
        add(MountFacts(grantedDirectoryTitle(displayName, grantedFolderFallback), path, null, null, DriveType.INTERNAL_STORAGE, bookmarkId))
    }
    if (appPath.isNotEmpty()) add(MountFacts(name(DriveType.APP), appPath, null, null, DriveType.APP))
}
