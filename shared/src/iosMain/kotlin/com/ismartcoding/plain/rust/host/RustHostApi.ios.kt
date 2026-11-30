package com.ismartcoding.plain.rust.host

import com.ismartcoding.plain.platform.network.bonjourPermission
import com.ismartcoding.plain.platform.permissions.Permission
import com.ismartcoding.plain.platform.system.IosPlatformRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.JsonObject

internal actual suspend fun executePlatformHostRequest(method: String, params: JsonObject, scope: CoroutineScope): HostResult =
    when (method) {
        "bonjourAccess" -> {
            val granted = bonjourPermission.value == true
            if (!granted) IosPlatformRegistry.requestPermission(Permission.ACCESS_LOCAL_NETWORK.name)
            hostResult(granted)
        }
        "photoCatalogSnapshot" -> hostResult(com.ismartcoding.plain.platform.media.IosPhotoLibrary.mediaSnapshot())
        "photoCatalogVerify" -> {
            val request = com.ismartcoding.plain.lib.JsonHelper.jsonDecodeFromElement<com.ismartcoding.plain.platform.media.ImageCatalogRevisionRequest>(params)
            com.ismartcoding.plain.platform.media.IosPhotoLibrary.verifyMedia(request.revision)
            hostResult(true)
        }
        "photoCatalogPage" -> {
            val request = com.ismartcoding.plain.lib.JsonHelper.jsonDecodeFromElement<PhotoCatalogPageRequest>(params)
            hostResult(com.ismartcoding.plain.platform.media.IosPhotoLibrary.mediaPage(request.revision, request.offset, request.limit))
        }
        "deletePhotoAssets" -> {
            val request = com.ismartcoding.plain.lib.JsonHelper.jsonDecodeFromElement<DeletePhotoAssetsRequest>(params)
            hostResult(com.ismartcoding.plain.platform.media.IosPhotoLibrary.deleteAssets(request.ids))
        }
        else -> error("Unknown Rust host operation: $method")
    }

@kotlinx.serialization.Serializable
private data class PhotoCatalogPageRequest(val revision: String, val offset: Int, val limit: Int)

@kotlinx.serialization.Serializable
private data class DeletePhotoAssetsRequest(val ids: List<String>)
