package com.ismartcoding.plain.ui.tools

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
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

internal interface CameraPipe : AutoCloseable {
    val writer: Int
    fun readFully(bytes: ByteArray, count: Int)
    fun shutdown()
}

internal expect fun openCameraPipe(): CameraPipe

internal fun interface CameraDecoder {
    fun submit(bytes: ByteArray, size: Int): Boolean
}

@Composable
internal expect fun CameraSurface(width: Dp, height: Dp, turns: Int, play: suspend (CameraDecoder) -> Unit)

@Composable
internal fun CameraPreview(peer: String, api: CameraApi, capture: CameraCapture, onReady: (String, CameraControls) -> Unit, onError: (Exception) -> Unit) {
    var turns by remember { mutableIntStateOf(0) }
    val ready by rememberUpdatedState(onReady)
    val failed by rememberUpdatedState(onError)
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val portrait = turns % 2 != 0
        val width = minOf(if (portrait) maxHeight else maxWidth, (if (portrait) maxWidth else maxHeight) * CAMERA_WIDTH / CAMERA_HEIGHT)
        CameraSurface(width, width * CAMERA_HEIGHT / CAMERA_WIDTH, turns) { decoder ->
            try {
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
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                failed(e)
            }
        }
    }
}

private suspend fun playCamera(peer: String, id: String, decoder: CameraDecoder, capture: CameraCapture, rendered: (Int) -> Unit) {
    openCameraPipe().use { pipe ->
        coroutineScope {
            launch(Dispatchers.IO) {
                RustNativeBindings.receiveVideo(peer, id, pipe.writer)
                error("Camera stream ended")
            }
            val frames = async(Dispatchers.IO) {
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
    var size = 0
    for (i in 0..3) size = (size shl 8) or (header[i].toInt() and 255)
    require(size in 1..CAMERA_FRAME_LIMIT)
    return size
}
