package com.ismartcoding.plain.ui.tools

import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaCodecInfo.CodecCapabilities
import com.ismartcoding.plain.platform.isRPlus
import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import androidx.compose.foundation.AndroidEmbeddedExternalSurface
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import java.io.DataInputStream

internal actual fun openVideoPipe(): VideoPipe = object : VideoPipe {
    private val sockets = ParcelFileDescriptor.createSocketPair()
    private val input = DataInputStream(ParcelFileDescriptor.AutoCloseInputStream(sockets[0]))
    override val writer get() = sockets[1].fd
    override fun readFully(bytes: ByteArray, count: Int) = input.readFully(bytes, 0, count)
    override fun write(bytes: ByteArray) {
        var offset = 0
        while (offset < bytes.size) offset += Os.write(sockets[0].fileDescriptor, bytes, offset, bytes.size - offset)
    }
    override fun shutdown() = Os.shutdown(sockets[0].fileDescriptor, OsConstants.SHUT_RDWR)
    override fun close() {
        input.close()
        sockets[1].close()
    }
}

@Composable
internal actual fun VideoSurface(width: Dp, height: Dp, turns: Int, onSize: (Int, Int) -> Unit, play: suspend (VideoDecoder) -> Unit) {
    AndroidEmbeddedExternalSurface(
        modifier = Modifier.requiredSize(width, height).rotate(turns * 90f),
        surfaceSize = IntSize(CAMERA_WIDTH, CAMERA_HEIGHT),
    ) {
        onSurface { surface, _, _ ->
            var owned: MediaCodec? = null
            try {
                val info = MediaCodec.BufferInfo()
                var pts = 0L
                play(VideoDecoder { bytes, size ->
                    val codec = owned ?: MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).also {
                        owned = it
                        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, CAMERA_WIDTH, CAMERA_HEIGHT)
                        format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, MIRROR_FRAME_LIMIT)
                        val capabilities = it.codecInfo.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
                        if (isRPlus() && capabilities.isFeatureSupported(CodecCapabilities.FEATURE_LowLatency)) {
                            format.setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
                        }
                        it.configure(format, surface, null, 0)
                        it.start()
                    }
                    val index = codec.dequeueInputBuffer(500_000)
                    check(index >= 0)
                    checkNotNull(codec.getInputBuffer(index)).put(bytes, 0, size)
                    codec.queueInputBuffer(index, 0, size, pts, 0)
                    pts += 33_333
                    var rendered = false
                    while (true) {
                        val output = codec.dequeueOutputBuffer(info, 0)
                        if (output == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                            val format = codec.outputFormat
                            onSize(format.visibleDimension("left", "right", MediaFormat.KEY_WIDTH),
                                format.visibleDimension("top", "bottom", MediaFormat.KEY_HEIGHT))
                            continue
                        }
                        if (output < 0) break
                        codec.releaseOutputBuffer(output, true)
                        rendered = true
                    }
                    rendered
                })
            } finally {
                owned?.release()
            }
        }
    }
}

private fun MediaFormat.visibleDimension(start: String, end: String, dimension: String): Int =
    if (containsKey("crop-$end")) getInteger("crop-$end") - getInteger("crop-$start") + 1 else getInteger(dimension)
