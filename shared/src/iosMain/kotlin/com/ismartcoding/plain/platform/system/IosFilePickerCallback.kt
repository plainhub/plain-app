package com.ismartcoding.plain.platform.system

import com.ismartcoding.plain.features.files.PickFileTag
import com.ismartcoding.plain.features.files.PickFileType
import com.ismartcoding.plain.events.PickFileResultEvent
import com.ismartcoding.plain.events.StorageDirectoryPickedEvent
import com.ismartcoding.plain.lib.logcat.LogCat
import com.ismartcoding.plain.lib.sendEvent
import platform.Foundation.NSURL

object IosFilePickerCallback {

    fun onPickResult(tag: String, type: String, uris: List<String>) {
        LogCat.d("IosFilePickerCallback: pickResult tag=$tag type=$type count=${uris.size}")
        if (tag == PickFileTag.DIRECTORY_ACCESS.name) {
            val path = uris.firstOrNull()?.let { NSURL.URLWithString(it)?.path }
            sendEvent(com.ismartcoding.plain.events.PermissionsResultEvent(mapOf(
                com.ismartcoding.plain.platform.permissions.Permission.WRITE_EXTERNAL_STORAGE.toSysPermission() to (path != null),
            )))
            sendEvent(StorageDirectoryPickedEvent(path))
            return
        }
        if (uris.isEmpty()) return
        val pickTag = runCatching { PickFileTag.valueOf(tag) }.getOrNull() ?: run {
            LogCat.w("IosFilePickerCallback: unknown PickFileTag $tag")
            return
        }
        val pickType = runCatching { PickFileType.valueOf(type) }.getOrNull() ?: run {
            LogCat.w("IosFilePickerCallback: unknown PickFileType $type")
            return
        }
        sendEvent(PickFileResultEvent(pickTag, pickType, uris.toSet()))
    }

    fun onPickError(message: String) {
        LogCat.e("Directory access failed: $message")
        com.ismartcoding.plain.lib.coMain {
            com.ismartcoding.plain.ui.components.DialogHelper.showMessage(message)
        }
    }

}
