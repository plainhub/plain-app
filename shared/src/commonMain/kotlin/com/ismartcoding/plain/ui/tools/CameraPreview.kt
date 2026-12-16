package com.ismartcoding.plain.ui.tools

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.ismartcoding.plain.features.web.CameraControls
import com.ismartcoding.plain.rust.native.RustNativeBindings
import kotlinx.coroutines.*
import kotlinx.coroutines.IO

internal const val CAMERA_WIDTH = 1280
internal const val CAMERA_HEIGHT = 720
internal const val CAMERA_FRAME_LIMIT = 1024 * 1024

internal interface VideoPipe : AutoCloseable {
    val writer: Int
    fun readFully(bytes: ByteArray, count: Int)
    fun write(bytes: ByteArray)
    fun shutdown()
}

internal expect fun openVideoPipe(): VideoPipe

internal fun interface VideoDecoder {
    fun submit(bytes: ByteArray, size: Int): Boolean
}

@Composable
internal expect fun VideoSurface(width: Dp, height: Dp, turns: Int, onSize: (Int, Int) -> Unit, play: suspend (VideoDecoder) -> Unit)

@Composable
internal fun CameraPreview(peer: String, api: CameraApi, capture: CameraCapture, onReady: (String, CameraControls) -> Unit, onError: (Exception) -> Unit) {
    var turns by remember { mutableIntStateOf(0) }
    val ready by rememberUpdatedState(onReady)
    VideoPreview(turns = turns, onError = onError) { decoder ->
        api.watch { id ->
            coroutineScope {
                val firstFrame = CompletableDeferred<Unit>()
                launch {
                    firstFrame.await()
                    ready(id, api.controls(id))
                }
                playCamera(peer, id, decoder, capture) {
                    turns = it
                    firstFrame.complete(Unit)
                }
            }
        }
    }
}

@Composable
internal fun VideoPreview(
    modifier: Modifier = Modifier,
    turns: Int = 0,
    onError: (Exception) -> Unit,
    input: Modifier? = null,
    play: suspend (VideoDecoder) -> Unit,
) {
    val failed by rememberUpdatedState(onError)
    var ratio by remember { mutableFloatStateOf(CAMERA_WIDTH.toFloat() / CAMERA_HEIGHT) }
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val portrait = turns % 2 != 0
        val width = minOf(if (portrait) maxHeight else maxWidth, (if (portrait) maxWidth else maxHeight) * ratio)
        val height = width / ratio
        VideoSurface(width, height, turns, { w, h -> ratio = w.toFloat() / h }) { decoder ->
            try {
                play(decoder)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                failed(e)
            }
        }
        if (input != null) Box(Modifier.size(width, height).then(input))
    }
}

private suspend fun playCamera(peer: String, id: String, decoder: VideoDecoder, capture: CameraCapture, rendered: (Int) -> Unit) {
    receiveVideo(peer, id) { pipe ->
        val header = ByteArray(5)
        val bytes = ByteArray(CAMERA_FRAME_LIMIT)
        try {
            while (isActive) {
                pipe.readFully(header, header.size)
                val size = cameraFrameSize(header)
                pipe.readFully(bytes, size)
                val turns = header[4].toInt()
                if (decoder.submit(bytes, size)) rendered(turns)
                capture.frame(this, bytes, size, turns)
            }
        } finally {
            capture.finish(this)
        }
    }
}

internal suspend fun receiveVideo(peer: String, session: String?, consume: suspend CoroutineScope.(VideoPipe) -> Unit) {
    openVideoPipe().use { pipe ->
        coroutineScope {
            launch(Dispatchers.IO) {
                RustNativeBindings.receiveVideo(peer, session, pipe.writer)
                error("Video stream ended")
            }
            val frames = async(Dispatchers.IO) { consume(pipe) }
            try {
                frames.await()
            } finally {
                // Wake the native transport and blocking read before joining either child.
                pipe.shutdown()
            }
        }
    }
}

internal fun cameraFrameSize(header: ByteArray): Int {
    require(header.size == 5 && header[4].toInt() in 0..3)
    return videoFrameSize(header, CAMERA_FRAME_LIMIT)
}

internal fun videoFrameSize(header: ByteArray, limit: Int): Int {
    val size = com.ismartcoding.plain.lib.screenmirror.H264AnnexB.readUInt32BE(header, 0)
    require(size in 1..limit)
    return size
}
