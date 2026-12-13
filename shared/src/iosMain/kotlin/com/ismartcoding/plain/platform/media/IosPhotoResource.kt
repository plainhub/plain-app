@file:OptIn(ExperimentalForeignApi::class)

package com.ismartcoding.plain.platform.media

import com.ismartcoding.plain.platform.files.fileSize
import com.ismartcoding.plain.platform.files.readResourceChunks
import com.ismartcoding.plain.lib.toByteArray
import com.ismartcoding.plain.lib.withIO
import com.ismartcoding.plain.platform.system.cacheDirPath
import platform.Foundation.NSFileManager
import platform.Foundation.NSUUID
import platform.posix.fopen
import platform.posix.fclose
import platform.posix.fflush
import kotlinx.cinterop.CValue
import kotlinx.cinterop.reinterpret
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFRetain
import platform.CoreGraphics.CGSize
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSMutableData
import platform.ImageIO.CGImageDestinationAddImage
import platform.ImageIO.CGImageDestinationCreateWithData
import platform.ImageIO.CGImageDestinationFinalize
import platform.ImageIO.IMAGEIO_PNG_FILTER_UP
import platform.ImageIO.kCGImagePropertyPNGCompressionFilter
import platform.ImageIO.kCGImagePropertyPNGDictionary
import platform.UIKit.UIImage
import platform.UIKit.UIImageOrientation
import platform.UniformTypeIdentifiers.UTTypePNG
import platform.Foundation.NSError
import platform.Foundation.NSNumber
import platform.UIKit.UIImagePNGRepresentation
import kotlinx.cinterop.CPointer
import platform.Photos.*
import platform.posix.FILE
import platform.posix.fwrite
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSData

internal sealed interface PhotoFile {
    class Image(val resource: PHAssetResource) : PhotoFile
    class Video(val path: String) : PhotoFile
}

internal object IosPhotoResource {
    fun asset(uri: String): PHAsset {
        require(uri.startsWith("ph://") && uri.length > 5) { "Photo resource URI required" }
        val fetched = PHAsset.fetchAssetsWithLocalIdentifiers(listOf(uri.removePrefix("ph://")), null)
        check(fetched.count == 1UL) { "Photo resource unavailable" }
        return fetched.objectAtIndex(0UL) as PHAsset
    }

    private val thumbnails = PHCachingImageManager()

    suspend fun thumbnail(
        asset: PHAsset,
        targetSize: CValue<CGSize>,
        contentMode: PHImageContentMode,
    ): ByteArray? {
        val requestOptions = PHImageRequestOptions().apply {
            networkAccessAllowed = false
            synchronous = false
            deliveryMode = PHImageRequestOptionsDeliveryModeHighQualityFormat
            resizeMode = PHImageRequestOptionsResizeModeExact
        }
        val image = suspendCancellableCoroutine<UIImage?> { continuation ->
            val requestId = thumbnails.requestImageForAsset(
                asset, targetSize, contentMode, requestOptions,
            ) resultHandler@{ image, info ->
                if (!continuation.isActive) return@resultHandler
                val error = info?.get(PHImageErrorKey) as? NSError
                val canceled = (info?.get(PHImageCancelledKey) as? NSNumber)?.boolValue == true
                val degraded = (info?.get(PHImageResultIsDegradedKey) as? NSNumber)?.boolValue == true
                if (error == null && !canceled && degraded) return@resultHandler
                continuation.resumeWith(runCatching {
                    if (canceled) throw CancellationException("Photo thumbnail request canceled")
                    check(error == null) { "${error?.domain} (${error?.code}): ${error?.localizedDescription}" }
                    image
                })
            }
            continuation.invokeOnCancellation { thumbnails.cancelImageRequest(requestId) }
        }
        return image?.let(::encodeThumbnail)
    }

    internal fun encodeThumbnail(image: UIImage): ByteArray? {
        val bitmap = image.CGImage
        if (bitmap == null || image.imageOrientation != UIImageOrientation.UIImageOrientationUp) {
            return UIImagePNGRepresentation(image)?.toByteArray()
        }

        val output = NSMutableData()
        val data = CFBridgingRetain(output)
        val format = CFBridgingRetain(UTTypePNG.identifier)
        val properties = CFBridgingRetain(mapOf(
            CFBridgingRelease(CFRetain(kCGImagePropertyPNGDictionary)) to mapOf(
                CFBridgingRelease(CFRetain(kCGImagePropertyPNGCompressionFilter)) to IMAGEIO_PNG_FILTER_UP.toLong(),
            ),
        ))
        try {
            val destination = CGImageDestinationCreateWithData(data?.reinterpret(), format?.reinterpret(), 1UL, null)
                ?: return null
            try {
                CGImageDestinationAddImage(destination, bitmap, properties?.reinterpret())
                return if (CGImageDestinationFinalize(destination)) output.toByteArray() else null
            } finally {
                CFRelease(destination)
            }
        } finally {
            CFRelease(properties)
            CFRelease(format)
            CFRelease(data)
        }
    }

    fun resource(uri: String): PHAssetResource = resource(asset(uri))

    suspend fun playerItem(uri: String): platform.AVFoundation.AVPlayerItem {
        val asset = asset(uri)
        val manager = PHImageManager.defaultManager()
        val options = PHVideoRequestOptions().apply { networkAccessAllowed = false }
        return kotlinx.coroutines.suspendCancellableCoroutine { continuation ->
            val request = manager.requestPlayerItemForVideo(asset, options) callback@{ item, info ->
                if (!continuation.isActive) return@callback
                val error = info?.get(PHImageErrorKey) as? platform.Foundation.NSError
                continuation.resumeWith(runCatching {
                    check(error == null) { "${error?.domain} (${error?.code}): ${error?.localizedDescription}" }
                    checkNotNull(item) { "Photo video unavailable" }
                })
            }
            continuation.invokeOnCancellation { manager.cancelImageRequest(request) }
        }
    }

    fun resource(asset: PHAsset): PHAssetResource {
        val resources = PHAssetResource.assetResourcesForAsset(asset).map { it as PHAssetResource }
        return resources[resourceIndex(asset.mediaType, resources.map { it.type })]
    }

    internal fun resourceIndex(mediaType: PHAssetMediaType, types: List<PHAssetResourceType>): Int {
        val preferred = when (mediaType) {
            PHAssetMediaTypeImage -> listOf(PHAssetResourceTypeFullSizePhoto, PHAssetResourceTypePhoto)
            PHAssetMediaTypeVideo -> listOf(PHAssetResourceTypeFullSizeVideo, PHAssetResourceTypeVideo)
            else -> error("Unsupported photo resource type")
        }
        return preferred.firstNotNullOfOrNull { type -> types.indexOf(type).takeIf { it >= 0 } }
            ?: error("Photo resource unavailable")
    }

    suspend fun open(uri: String): PhotoFile {
        val asset = asset(uri)
        val resource = resource(asset)
        if (asset.mediaType != PHAssetMediaTypeVideo) return PhotoFile.Image(resource)
        val manager = PHImageManager.defaultManager()
        val options = PHVideoRequestOptions().apply {
            networkAccessAllowed = false
            version = if (resource.type == PHAssetResourceTypeVideo) {
                PHVideoRequestOptionsVersionOriginal
            } else PHVideoRequestOptionsVersionCurrent
        }
        return suspendCancellableCoroutine { continuation ->
            val request = manager.requestAVAssetForVideo(asset, options) callback@{ video, _, info ->
                if (!continuation.isActive) return@callback
                val error = info?.get(PHImageErrorKey) as? NSError
                continuation.resumeWith(runCatching {
                    check(error == null) { error?.localizedDescription.orEmpty() }
                    val url = (video as? platform.AVFoundation.AVURLAsset)?.URL
                    val path = checkNotNull(url?.takeIf { it.isFileURL() }?.path) { "Photo video file unavailable" }
                    PhotoFile.Video(path)
                })
            }
            continuation.invokeOnCancellation { manager.cancelImageRequest(request) }
        }
    }

    suspend fun size(uri: String): Long = when (val file = open(uri)) {
        is PhotoFile.Image -> read(file.resource) {}
        is PhotoFile.Video -> fileSize(file.path).also { check(it > 0) { "Photo video size unavailable" } }
    }

    suspend fun write(resource: PHAssetResource, file: CPointer<FILE>): Long = read(resource) { chunk ->
        check(fwrite(chunk.bytes, 1UL, chunk.length, file) == chunk.length) { "Unable to read photo resource" }
    }

    suspend fun stageForExternalUse(uri: String): String = withIO {
        val resource = resource(uri)
        val name = resource.originalFilename
        require(name.isNotEmpty() && name != "." && name != ".." && name.none { it == '/' || it == '\\' || it == '\u0000' }) {
            "Invalid photo filename"
        }
        val directory = "${cacheDirPath()}/photo_exports/${NSUUID().UUIDString}"
        val manager = NSFileManager.defaultManager
        check(manager.createDirectoryAtPath(directory, true, null, null)) { "Unable to create photo export directory" }
        val path = "$directory/$name"
        try {
            val file = checkNotNull(fopen(path, "wb")) { "Unable to create photo export" }
            try {
                check(write(resource, file) > 0L) { "Photo export is empty" }
                check(fflush(file) == 0) { "Unable to complete photo export" }
            } finally { fclose(file) }
            path
        } catch (error: Throwable) {
            manager.removeItemAtPath(directory, null)
            throw error
        }
    }

    private suspend fun read(resource: PHAssetResource, consume: (NSData) -> Unit): Long {
        val manager = PHAssetResourceManager.defaultManager()
        val options = PHAssetResourceRequestOptions().apply { networkAccessAllowed = false }
        return readResourceChunks<NSData?>(
            start = { data, complete ->
                manager.requestDataForAssetResource(resource, options, data) { error ->
                    complete(error?.let { IllegalStateException(it.localizedDescription) })
                }
            },
            cancel = manager::cancelDataRequest,
            size = { data ->
                val chunk = checkNotNull(data) { "Photo resource data unavailable" }
                check(chunk.length <= Long.MAX_VALUE.toULong()) { "Photo resource length overflow" }
                chunk.length.toLong()
            },
            write = { consume(checkNotNull(it) { "Photo resource data unavailable" }) },
        )
    }
}
