@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.ismartcoding.plain.ui.tools

import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.viewinterop.UIKitView
import com.ismartcoding.plain.lib.screenmirror.H264AnnexB
import kotlinx.cinterop.*
import platform.AVFoundation.*
import platform.CoreFoundation.*
import platform.CoreGraphics.*
import platform.CoreMedia.*
import platform.Foundation.NSCoder
import platform.UIKit.UIView
import platform.posix.*

internal actual fun openVideoPipe(): VideoPipe = object : VideoPipe {
    private val sockets = IntArray(2).also {
        check(socketpair(AF_UNIX, SOCK_STREAM, 0, it.refTo(0)) == 0)
    }
    override val writer get() = sockets[1]

    override fun readFully(bytes: ByteArray, count: Int) = bytes.usePinned { buffer ->
        var offset = 0
        while (offset < count) {
            val n = read(sockets[0], buffer.addressOf(offset), (count - offset).toULong())
            if (n < 0 && errno == EINTR) continue
            check(n > 0) { "Camera stream closed" }
            offset += n.toInt()
        }
    }

    override fun write(bytes: ByteArray) = bytes.usePinned { buffer ->
        var offset = 0
        while (offset < bytes.size) {
            val n = platform.posix.write(sockets[0], buffer.addressOf(offset), (bytes.size - offset).toULong())
            if (n < 0 && errno == EINTR) continue
            check(n > 0)
            offset += n.toInt()
        }
    }

    override fun shutdown() {
        platform.posix.shutdown(sockets[0], SHUT_RDWR)
    }

    override fun close() {
        sockets.forEach { platform.posix.close(it) }
    }
}

@Composable
internal actual fun VideoSurface(width: Dp, height: Dp, turns: Int, onSize: (Int, Int) -> Unit, play: suspend (VideoDecoder) -> Unit) {
    val view = remember { CameraView(CGRectMake(0.0, 0.0, 0.0, 0.0)) }
    UIKitView(
        modifier = if (turns % 2 == 0) Modifier.requiredSize(width, height) else Modifier.requiredSize(height, width),
        factory = { view },
        update = { it.rotate(turns) },
    )
    LaunchedEffect(view) {
        try {
            AppleVideoDecoder(view.video, onSize).use { play(it) }
        } finally {
            view.video.flushAndRemoveImage()
        }
    }
}

private class CameraView : UIView {
    @OverrideInit
    constructor(frame: CValue<CGRect>) : super(frame)
    @OverrideInit
    constructor(coder: NSCoder) : super(coder)

    val video = AVSampleBufferDisplayLayer()
    init { layer.addSublayer(video) }

    fun rotate(turns: Int) {
        video.setAffineTransform(CGAffineTransformMakeRotation(turns * kotlin.math.PI / 2))
        setNeedsLayout()
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        video.setFrame(bounds)
    }
}

private class AppleVideoDecoder(private val video: AVSampleBufferDisplayLayer, private val onSize: (Int, Int) -> Unit) : VideoDecoder, AutoCloseable {
    private val avcc = ByteArray(MIRROR_FRAME_LIMIT * 2)
    private var format: CMFormatDescriptionRef? = null
    private var sps = byteArrayOf()
    private var pps = byteArrayOf()

    override fun submit(bytes: ByteArray, size: Int): Boolean = memScoped {
        check(video.status != AVQueuedSampleBufferRenderingStatusFailed)
        var changed = false
        val length = H264AnnexB.toAvcc(bytes, size, avcc) { type, data ->
            if (type == 7 && !sps.contentEquals(data)) {
                sps = data
                changed = true
            } else if (type == 8 && !pps.contentEquals(data)) {
                pps = data
                changed = true
            }
        }
        if (changed) {
            val next = createFormat(sps, pps)
            format?.let { CFRelease(it) }
            format = next
            CMVideoFormatDescriptionGetDimensions(next).useContents { onSize(width, height) }
        }
        if (length == 0) return@memScoped false
        val description = checkNotNull(format)
        val block = alloc<CMBlockBufferRefVar>()
        val n = length.toULong()
        check(CMBlockBufferCreateWithMemoryBlock(null, null, n, null, null, 0u, n, 0u, block.ptr) == 0)
        val buffer = checkNotNull(block.value)
        try {
            check(CMBlockBufferReplaceDataBytes(avcc.refTo(0), buffer, 0u, n) == 0)
            val sample = alloc<CMSampleBufferRefVar>()
            val sampleSize = alloc<ULongVar>().apply { value = n }
            check(CMSampleBufferCreateReady(null, buffer, description, 1, 0, null, 1, sampleSize.ptr, sample.ptr) == 0)
            val frame = checkNotNull(sample.value)
            try {
                val entries = CMSampleBufferGetSampleAttachmentsArray(frame, true)
                val flags = checkNotNull(CFArrayGetValueAtIndex(entries, 0))
                CFDictionarySetValue(flags.reinterpret(), kCMSampleAttachmentKey_DisplayImmediately, kCFBooleanTrue)
                video.enqueueSampleBuffer(frame)
            } finally {
                CFRelease(frame)
            }
        } finally {
            CFRelease(buffer)
        }
        video.status == AVQueuedSampleBufferRenderingStatusRendering
    }

    override fun close() {
        format?.let { CFRelease(it) }
        format = null
    }

    private fun createFormat(sps: ByteArray, pps: ByteArray): CMFormatDescriptionRef = memScoped {
        require(sps.isNotEmpty() && pps.isNotEmpty())
        val result = alloc<CMFormatDescriptionRefVar>()
        val sizes = allocArray<ULongVar>(2)
        sizes[0] = sps.size.toULong()
        sizes[1] = pps.size.toULong()
        sps.usePinned { sequence ->
            pps.usePinned { picture ->
                val sets = allocArray<CPointerVar<UByteVar>>(2)
                sets[0] = sequence.addressOf(0).reinterpret()
                sets[1] = picture.addressOf(0).reinterpret()
                check(CMVideoFormatDescriptionCreateFromH264ParameterSets(null, 2u, sets, sizes, 4, result.ptr) == 0)
            }
        }
        checkNotNull(result.value)
    }
}
