package com.ismartcoding.plain.ui.platform.media

import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.ImageBitmap
import com.ismartcoding.plain.models.ManagedResource
import com.ismartcoding.plain.rust.graphql.ContentSource
import com.ismartcoding.plain.features.chat.peer.ResourceSize

expect fun tryDecodeQrCode(path: String): String?
expect fun getSvgSize(path: String): IntSize

internal expect fun tryDecodeQrCode(image: ImageBitmap): String?

suspend fun tryDecodeQrCode(
    path: String,
    source: ContentSource,
    decode: suspend (ManagedResource) -> ImageBitmap? = ::decodeManagedImageBitmap,
): String? = when (source) {
    ContentSource.Local -> tryDecodeQrCode(path)
    is ContentSource.Remote -> decode(source.client.resource(path, ResourceSize.LG))?.let { tryDecodeQrCode(it) }
}
