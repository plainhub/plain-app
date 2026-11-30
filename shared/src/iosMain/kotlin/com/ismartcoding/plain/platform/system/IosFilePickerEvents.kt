package com.ismartcoding.plain.platform.system

import com.ismartcoding.plain.events.ExportFileEvent
import com.ismartcoding.plain.events.ExportFileResultEvent
import com.ismartcoding.plain.events.PickFileEvent
import com.ismartcoding.plain.lib.logcat.LogCat
import com.ismartcoding.plain.lib.receiveEventHandler
import com.ismartcoding.plain.lib.sendEvent
import com.ismartcoding.plain.lib.withIO
import com.ismartcoding.plain.platform.files.fileExists
import com.ismartcoding.plain.platform.permissions.pickStorageDirectory
import com.ismartcoding.plain.ui.state.launchSafe
import kotlinx.coroutines.Job

object IosFilePickerEvents {
    private var pickJob: Job? = null
    private var exportJob: Job? = null
    private var activeExport: Job? = null

    fun register() {
        if (pickJob?.isActive == true) return
        pickJob = receiveEventHandler<PickFileEvent> { event ->
            val picker = IosPlatformRegistry.filePicker()
            if (picker == null) {
                LogCat.w("IosFilePickerEvents: no file picker registered, dropping PickFileEvent")
                return@receiveEventHandler
            }
            LogCat.d("IosFilePickerEvents: pickFile tag=${event.tag} type=${event.type} multiple=${event.multiple}")
            picker.pickFile(event.tag.name, event.type.name, event.multiple)
        }
        exportJob = receiveEventHandler<ExportFileEvent> { event ->
            if (activeExport?.isActive != true) activeExport = launchSafe {
                pickIosExportDestination(event)?.let { sendEvent(it) }
            }
        }
    }
}

internal suspend fun pickIosExportDestination(event: ExportFileEvent): ExportFileResultEvent? {
    val name = event.fileName
    require(name.isNotBlank() && '/' !in name && name != "." && name != "..")
    val directory = pickStorageDirectory() ?: return null
    val path = directory.trimEnd('/') + "/" + name
    check(!withIO { fileExists(path) }) { "A file named $name already exists in the selected folder" }
    return ExportFileResultEvent(event.type, path)
}
