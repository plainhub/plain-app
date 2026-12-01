package com.ismartcoding.plain.platform.media

import com.ismartcoding.plain.platform.system.DataType

actual fun getMediaItemUriString(dataType: DataType, id: String, path: String): String = path

internal actual suspend fun prepareFileForExternalUse(path: String): String =
    if (path.startsWith("ph://")) IosPhotoResource.stageForExternalUse(path) else path

internal actual fun platformDownloadsDirPath(): String = ""
