@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

package com.ismartcoding.plain.platform.system

import com.ismartcoding.plain.platform.isQPlus
import com.ismartcoding.plain.ui.apps.PackageIconMapper

import android.graphics.Bitmap
import android.graphics.Paint
import android.media.MediaMetadataRetriever
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.graphics.applyCanvas
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toDrawable
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.annotation.ExperimentalCoilApi
import coil3.asImage
import coil3.decode.ContentMetadata
import coil3.decode.DecodeResult
import coil3.decode.DecodeUtils
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.fetch.SourceFetchResult
import coil3.gif.AnimatedImageDecoder
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.network.okhttp.asNetworkClient
import com.ismartcoding.plain.rust.graphql.peerImageHttpClient
import coil3.request.Options
import coil3.request.bitmapConfig
import coil3.size.Size
import coil3.size.pxOrElse
import coil3.svg.SvgDecoder
import coil3.svg.internal.MIME_TYPE_SVG
import coil3.svg.isSvg
import coil3.toAndroidUri
import coil3.video.VideoFrameDecoder
import com.ismartcoding.plain.activityManager
import com.ismartcoding.plain.network.OkHttpClientFactory
import kotlin.math.roundToInt
import android.util.Size as AndroidSize
import java.io.IOException

/**
 * A Coil3 [Decoder] that extracts a thumbnail frame from a video file using
 * [MediaMetadataRetriever], bypassing the normal MIME-type check.
 *
 * This is needed for videos stored under content-addressable hash paths (fid: URIs)
 * which have no file extension, so Coil cannot detect the MIME type and therefore
 * skips [coil3.video.VideoFrameDecoder] by default.
 *
 * Register [Factory] on a specific [coil3.request.ImageRequest] (not globally) via
 * [coil3.request.ImageRequest.Builder.components] so that only known video requests
 * use this decoder.
 */
class ForceVideoDecoder(
    private val source: ImageSource,
    private val options: Options,
) : Decoder {

    override suspend fun decode(): DecodeResult {
        val content = source.metadata as? ContentMetadata
        val path = content?.uri?.toString() ?: source.file().toString()
        val retriever = MediaMetadataRetriever()
        try {
            if (content != null) {
                retriever.setDataSource(options.context, content.uri.toAndroidUri())
            } else {
                retriever.setDataSource(path)
            }
            val bitmap = retriever.getFrameAtTime(-1L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: throw IOException("ForceVideoDecoder: failed to extract video frame from $path")

            // getFrameAtTime returns a full-resolution frame (a 4K frame is ~33MB);
            // scale it to the requested size before it reaches the memory cache.
            val normalizedBitmap = normalizeBitmap(bitmap, options)

            return DecodeResult(
                image = normalizedBitmap.toDrawable(options.context.resources).asImage(),
                isSampled = normalizedBitmap !== bitmap,
            )
        } finally {
            retriever.release()
        }
    }

    /**
     * A [Decoder.Factory] that creates a [ForceVideoDecoder] without any MIME-type check.
     *
     * Only add this to an [coil3.request.ImageRequest] when you are certain the target
     * file is a video (e.g. based on the original filename, not the path).
     */
    class Factory : Decoder.Factory {
        override fun create(
            result: SourceFetchResult,
            options: Options,
            imageLoader: ImageLoader,
        ): Decoder? {
            return ForceVideoDecoder(result.source, options)
        }
    }
}

internal actual fun platformImageLoaderBuilder(context: PlatformContext): ImageLoader.Builder {
    // Always use applicationContext to avoid leaking Activity instances through
    // the lazy diskCache / memoryCache initializer lambdas held by RealImageLoader.
    val appContext = context.applicationContext
    // Keep the memory cache at Coil's recommended share of the heap (default 0.20-0.25);
    // larger values inflate the bitmap-memory footprint measured by Play vitals.
    val memoryPercent = if (activityManager.isLowRamDevice) 0.15 else 0.25

    val imageLoaderClient = OkHttpClientFactory.createImageLoaderClient()

    return ImageLoader.Builder(appContext)
        .components {
            addManagedImages { peerImageHttpClient(it).asNetworkClient() }
            add(PackageIconMapper())
            add(SvgDecoder.Factory(true))
            add(AnimatedImageDecoder.Factory())
            // ThumbnailDecoder must be before VideoFrameDecoder: for content:// video URIs,
            // ThumbnailDecoder uses ContentResolver.loadThumbnail() which reads the pre-generated
            // MediaStore thumbnail cache (fast). VideoFrameDecoder uses MediaMetadataRetriever
            // which opens and decodes the full video file (slow). ThumbnailDecoder only fires for
            // content:// URIs (ContentMetadata check), so file-based paths still reach VideoFrameDecoder.
            add(ThumbnailDecoder.Factory())
            add(VideoFrameDecoder.Factory()) // fallback for file:// video paths without content URI
            add(OkHttpNetworkFetcherFactory(imageLoaderClient))
        }
        .memoryCache {
            MemoryCache.Builder()
                .maxSizePercent(appContext, percent = memoryPercent)
                .build()
        }
}

/** Return [inBitmap] or a copy of [inBitmap] that is valid for [options] and [Options.size]. */
private fun normalizeBitmap(inBitmap: Bitmap, options: Options): Bitmap {
    // Fast path: if the input bitmap is valid, return it.
    if (isConfigValid(inBitmap, options) && isSizeValid(inBitmap, options, options.size)) {
        return inBitmap
    }

    // Slow path: re-render the bitmap with the correct size + config.
    val scale = DecodeUtils.computeSizeMultiplier(
        srcWidth = inBitmap.width,
        srcHeight = inBitmap.height,
        dstWidth = options.size.width.pxOrElse { inBitmap.width },
        dstHeight = options.size.height.pxOrElse { inBitmap.height },
        scale = options.scale,
    ).toFloat()
    val dstWidth = (scale * inBitmap.width).roundToInt()
    val dstHeight = (scale * inBitmap.height).roundToInt()
    val safeConfig = when {
        options.bitmapConfig == Bitmap.Config.HARDWARE -> Bitmap.Config.ARGB_8888
        else -> options.bitmapConfig
    }

    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val outBitmap = createBitmap(dstWidth, dstHeight, safeConfig)
    outBitmap.applyCanvas {
        scale(scale, scale)
        drawBitmap(inBitmap, 0f, 0f, paint)
    }
    inBitmap.recycle()

    return outBitmap
}

private fun isConfigValid(bitmap: Bitmap, options: Options): Boolean {
    return bitmap.config != Bitmap.Config.HARDWARE ||
            options.bitmapConfig == Bitmap.Config.HARDWARE
}

private fun isSizeValid(bitmap: Bitmap, options: Options, size: Size): Boolean {
    // Accept any bitmap that already fits within the requested bounds (multiplier <= 1.0)
    // to avoid an unnecessary slow-path software canvas redraw.
    val multiplier = DecodeUtils.computeSizeMultiplier(
        srcWidth = bitmap.width,
        srcHeight = bitmap.height,
        dstWidth = size.width.pxOrElse { bitmap.width },
        dstHeight = size.height.pxOrElse { bitmap.height },
        scale = options.scale,
    )
    return multiplier <= 1.0
}

class ThumbnailDecoder(
    private val source: ImageSource,
    private val options: Options,
) : Decoder {

    @RequiresApi(Build.VERSION_CODES.Q)
    @OptIn(ExperimentalCoilApi::class)
    override suspend fun decode(): DecodeResult {
        val metadata = source.metadata as ContentMetadata
        val bitmap = options.context.contentResolver.loadThumbnail(
            metadata.uri.toAndroidUri(),
            options.size.toAndroidSize(),
            null
        )
        val normalizedBitmap = normalizeBitmap(bitmap, options)


        return DecodeResult(
            image = normalizedBitmap.toDrawable(options.context.resources).asImage(),
            isSampled = true,
        )
    }


    private fun Size.toAndroidSize(fallbackWidth: Int = 200, fallbackHeight: Int = 200) =
        AndroidSize(
            width.pxOrElse { fallbackWidth },
            height.pxOrElse { fallbackHeight }
        )

    class Factory : Decoder.Factory {

        override fun create(
            result: SourceFetchResult,
            options: Options,
            imageLoader: ImageLoader,
        ): Decoder? {
            if (options.size == Size.ORIGINAL || !isApplicable(result)) return null
            return ThumbnailDecoder(result.source, options)
        }

        private fun isApplicable(result: SourceFetchResult): Boolean {
            return with(result) {
                isQPlus() &&  mimeType != null && mimeType!!.isVideoOrImage &&
                        source.metadata is ContentMetadata && !isSvg(result)
            }
        }

        private val String.isVideoOrImage get() = startsWith("video/") || startsWith("image/")

        private fun isSvg(result: SourceFetchResult) = result.mimeType == MIME_TYPE_SVG || DecodeUtils.isSvg(result.source.source())

    }
}
