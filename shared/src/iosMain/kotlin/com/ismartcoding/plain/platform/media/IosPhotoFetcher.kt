@file:OptIn(ExperimentalForeignApi::class)

package com.ismartcoding.plain.platform.media

import coil3.ImageLoader
import coil3.Uri
import coil3.decode.DataSource
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.request.Options
import coil3.size.Dimension
import coil3.size.Scale
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readValue
import platform.CoreGraphics.CGSizeMake
import platform.Photos.PHImageContentModeAspectFill
import platform.Photos.PHImageContentModeAspectFit
import platform.Photos.PHImageContentModeDefault
import platform.Photos.PHImageManagerMaximumSize

internal class IosPhotoFetcher(
    private val uri: Uri,
    private val options: Options,
) : Fetcher {
    override suspend fun fetch(): ImageFetchResult {
        val reference = uri.toString()
        require(reference.startsWith("ph://") && reference.length > 5) { "Photo resource URI required" }
        val asset = IosPhotoResource.asset(reference)
        val pixelWidth = asset.pixelWidth.toDouble()
        val pixelHeight = asset.pixelHeight.toDouble()
        check(pixelWidth > 0 && pixelHeight > 0) { "Photo resource has no image dimensions" }
        val width = (options.size.width as? Dimension.Pixels)?.px?.toDouble()
        val height = (options.size.height as? Dimension.Pixels)?.px?.toDouble()
        val targetSize = if (width == null && height == null) PHImageManagerMaximumSize.readValue() else CGSizeMake(
            width ?: checkNotNull(height) * pixelWidth / pixelHeight,
            height ?: checkNotNull(width) * pixelHeight / pixelWidth,
        )
        val contentMode = when {
            width == null && height == null -> PHImageContentModeDefault
            options.scale == Scale.FILL -> PHImageContentModeAspectFill
            else -> PHImageContentModeAspectFit
        }
        val bytes = checkNotNull(IosPhotoResource.thumbnail(asset, targetSize, contentMode)) {
            "Photo thumbnail unavailable"
        }
        val image = decodeIosImage(bytes)
        return ImageFetchResult(
            image = image,
            isSampled = image.width.toULong() < asset.pixelWidth || image.height.toULong() < asset.pixelHeight,
            dataSource = DataSource.DISK,
        )
    }

    class Factory : Fetcher.Factory<Uri> {
        override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? =
            if (data.scheme == "ph") IosPhotoFetcher(data, options) else null
    }
}
