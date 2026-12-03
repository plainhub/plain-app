package com.ismartcoding.plain.platform.media

import coil3.BitmapImage
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import coil3.size.Dimension
import com.ismartcoding.plain.platform.files.decodeFileThumbnail
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image

internal fun decodeIosImage(bytes: ByteArray): BitmapImage {
    val image = Image.makeFromEncoded(bytes)
    return try {
        Bitmap.makeFromImage(image).apply { setImmutable() }.asImage()
    } finally {
        image.close()
    }
}

internal object HeifThumbnailDecoderFactory : Decoder.Factory {
    override fun create(result: SourceFetchResult, options: Options, imageLoader: ImageLoader): Decoder? {
        if (result.mimeType != "image/heic" && result.mimeType != "image/heif") return null
        val path = result.source.fileOrNull() ?: return null
        val width = (options.size.width as? Dimension.Pixels)?.px
        val height = (options.size.height as? Dimension.Pixels)?.px
        val edge = width ?: height ?: return null
        return Decoder {
            val bytes = checkNotNull(decodeFileThumbnail(path.toString(), width ?: edge, height ?: edge, centerCrop = false)) {
                "Could not decode HEIF thumbnail"
            }
            DecodeResult(decodeIosImage(bytes), isSampled = true)
        }
    }
}
