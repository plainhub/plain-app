package com.ismartcoding.plain.platform.system

import coil3.svg.SvgDecoder
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.memory.MemoryCache
import coil3.network.NetworkFetcher
import com.ismartcoding.plain.platform.media.HeifThumbnailDecoderFactory
import com.ismartcoding.plain.platform.media.IosPhotoFetcher
import com.ismartcoding.plain.platform.media.VideoFrameDecoder

internal actual fun platformImageLoaderBuilder(context: PlatformContext): ImageLoader.Builder =
    ImageLoader.Builder(context)
        .components {
            add(ManagedImageCacheKeyer)
            add(ManagedImageFetcher())
            add(VersionedManagedThumbnailKeyer)
            add(VersionedManagedThumbnailFetcher())
            add(IosPhotoFetcher.Factory())
            add(HeifThumbnailDecoderFactory)
            add(VideoFrameDecoder.Factory())
            add(SvgDecoder.Factory(true))
            add(NetworkFetcher.Factory(networkClient = { IosImageNetworkClient() }))
        }
        .memoryCache {
            MemoryCache.Builder()
                .maxSizePercent(context, percent = 0.25)
                .build()
        }
