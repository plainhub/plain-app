package com.ismartcoding.plain.rust.host

import android.app.ActivityManager
import android.graphics.Rect
import android.hardware.camera2.CameraCaptureSession
import java.util.concurrent.atomic.AtomicReference
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaRecorder
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.os.Handler
import android.os.HandlerThread
import android.view.OrientationEventListener
import com.ismartcoding.plain.appContext
import com.ismartcoding.plain.lib.screenmirror.VideoPacket
import com.ismartcoding.plain.services.screenmirror.MediaCodecVideoEncoder
import com.ismartcoding.plain.platform.permissions.Permission
import com.ismartcoding.plain.platform.permissions.isGranted
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import java.io.DataOutputStream
import java.util.concurrent.Executor

@Serializable
internal data class HardwareCaptureRequest(val kind: InputKind, val path: String, val hevc: Boolean = false)

@Serializable
internal enum class InputKind { MICROPHONE, CAMERA }

internal suspend fun startHardwareCapture(request: HardwareCaptureRequest, scope: CoroutineScope): Boolean = withContext(Dispatchers.IO) {
    val permission = when (request.kind) {
        InputKind.CAMERA -> Permission.CAMERA
        InputKind.MICROPHONE -> Permission.RECORD_AUDIO
    }
    check(permission.isGranted())
    val process = ActivityManager.RunningAppProcessInfo()
    ActivityManager.getMyMemoryState(process)
    check(process.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND)
    val socket = LocalSocket()
    try {
        socket.connect(LocalSocketAddress(request.path, LocalSocketAddress.Namespace.FILESYSTEM))
        scope.launch(Dispatchers.IO) {
            socket.use {
                val output = DataOutputStream(socket.outputStream)
                try {
                    when (request.kind) {
                        InputKind.MICROPHONE -> captureMicrophone(output)
                        InputKind.CAMERA -> captureCamera(output, socket, request.hevc, request.path.substringAfterLast('/'))
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    android.util.Log.w("HardwareCapture", "Capture ended", error)
                }
            }
        }
    } catch (error: Throwable) {
        socket.close()
        throw error
    }
    true
}

private suspend fun captureMicrophone(output: DataOutputStream) {
    val minimum = AudioRecord.getMinBufferSize(48000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
    check(minimum > 0)
    val recorder = AudioRecord(MediaRecorder.AudioSource.MIC, 48000, AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT, maxOf(minimum, 3840))
    try {
        recorder.startRecording()
        check(recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING)
        val bytes = ByteArray(1920)
        while (currentCoroutineContext().isActive) {
            val count = recorder.read(bytes, 0, bytes.size)
            check(count > 0)
            output.writeInt(count)
            output.write(bytes, 0, count)
        }
    } finally {
        recorder.release()
    }
}

private const val CAMERA_WIDTH = 1280
private const val CAMERA_HEIGHT = 720
private const val CAMERA_FPS = 30

internal data class CameraLens(val id: String, val sensor: Int, val front: Boolean) {
    fun rotationDegrees(rotation: Int) = (sensor + (if (front) -rotation else rotation) + 360) % 360
}

private class LiveLens(
    val id: String,
    val front: Boolean,
    val handler: Handler,
    val requestKeyFrame: () -> Unit,
    val apply: (CameraSettingsRequest) -> CameraLensState,
)

private val liveLens = AtomicReference<LiveLens?>()

internal actual suspend fun updateCameraControls(request: CameraSettingsRequest): CameraLensState =
    withLens(request.id, request.front) { it.apply(request) }

internal actual suspend fun requestCameraKeyFrame(id: String, front: Boolean): Boolean = withLens(id, front) {
    it.requestKeyFrame()
    true
}

private suspend fun <T> withLens(id: String, front: Boolean, action: (LiveLens) -> T): T {
    val lens = checkNotNull(liveLens.get())
    check(lens.id == id && lens.front == front)
    val reply = CompletableDeferred<T>()
    check(lens.handler.post {
        if (reply.isActive) {
            try {
                check(liveLens.get() === lens)
                reply.complete(action(lens))
            } catch (failure: Exception) {
                reply.completeExceptionally(failure)
            }
        }
    })
    return try { withTimeout(2000) { reply.await() } } finally { reply.cancel() }
}

private suspend fun captureCamera(output: DataOutputStream, socket: LocalSocket, hevc: Boolean, id: String) {
    val manager = checkNotNull(appContext.getSystemService(CameraManager::class.java))
    val cameras = mutableMapOf<Int, CameraLens>()
    for (id in manager.cameraIdList) {
        val info = manager.getCameraCharacteristics(id)
        val facing = when (info[CameraCharacteristics.LENS_FACING]) {
            CameraCharacteristics.LENS_FACING_FRONT -> 1
            CameraCharacteristics.LENS_FACING_BACK -> 2
            else -> continue
        }
        val config = info[CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP]
        if (config?.getOutputSizes(MediaCodec::class.java)?.any { it.width == CAMERA_WIDTH && it.height == CAMERA_HEIGHT } == true) {
            val sensor = info[CameraCharacteristics.SENSOR_ORIENTATION] ?: continue
            cameras.putIfAbsent(facing, CameraLens(id, sensor, facing == 1))
        }
    }
    output.writeByte(cameras.keys.sum())
    val rotation = MutableStateFlow(0)
    val listener = object : OrientationEventListener(appContext) {
        override fun onOrientationChanged(orientation: Int) {
            if (orientation != ORIENTATION_UNKNOWN) rotation.value = ((orientation + 45) / 90 * 90) % 360
        }
    }
    listener.enable()
    val stream = VideoPacket.VideoStream()
    try {
        var facing = socket.inputStream.read()
        while (facing != -1) {
            facing = captureLens(manager, cameras.getValue(facing), facing, rotation, socket, stream, output, hevc, id)
        }
    } finally {
        listener.disable()
    }
}

private suspend fun captureLens(
    manager: CameraManager,
    lens: CameraLens,
    facing: Int,
    rotation: StateFlow<Int>,
    socket: LocalSocket,
    stream: VideoPacket.VideoStream,
    output: DataOutputStream,
    hevc: Boolean,
    sessionId: String,
): Int {
    val encoder = MediaCodecVideoEncoder(CAMERA_WIDTH, CAMERA_HEIGHT, CAMERA_FPS, bitrateBps = 4_000_000, iFrameIntervalSec = 2)
    val info = manager.getCameraCharacteristics(lens.id)
    val fps = info[CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES]
        ?.filter { it.upper == CAMERA_FPS }?.maxByOrNull { it.lower }
    val thread = HandlerThread("HardwareCamera").apply { start() }
    val handler = Handler(thread.looper)
    val executor = Executor { handler.post(it) }
    val closed = CompletableDeferred<Int>()
    val configured = CompletableDeferred<CameraCaptureSession>()
    var device: CameraDevice? = null
    fun fail(error: Exception) {
        closed.completeExceptionally(error)
    }
    try {
        var config: ByteArray? = null
        encoder.onCodecConfig = { config = it }
        encoder.onEncoded = frame@{ data, key, pts ->
            if (closed.isCompleted) return@frame
            try {
                val packet = stream.packet(pts, key, data, lens.rotationDegrees(rotation.value), checkNotNull(config), hevc = encoder.isHevc)
                output.writeByte(facing)
                output.writeInt(packet.size)
                output.write(packet)
            } catch (error: Exception) {
                fail(error)
            }
        }
        encoder.start(preferHevc = hevc)
        val surface = encoder.getInputSurface()
        manager.openCamera(lens.id, executor, object : CameraDevice.StateCallback() {
            override fun onOpened(camera: CameraDevice) {
                device = camera
                if (closed.isCompleted) return camera.close()
                try {
                    val callback = object : CameraCaptureSession.StateCallback() {
                        override fun onConfigured(session: CameraCaptureSession) {
                            configured.complete(session)
                        }
                        override fun onConfigureFailed(session: CameraCaptureSession) = fail(IllegalStateException("Camera configuration failed"))
                    }
                    camera.createCaptureSession(SessionConfiguration(SessionConfiguration.SESSION_REGULAR,
                        listOf(OutputConfiguration(surface)), executor, callback))
                } catch (error: Exception) {
                    fail(error)
                }
            }
            override fun onDisconnected(camera: CameraDevice) {
                camera.close()
                closed.complete(-1)
            }
            override fun onError(camera: CameraDevice, error: Int) {
                camera.close()
                fail(IllegalStateException("Camera error $error"))
            }
        })
        return coroutineScope {
            val capture = launch {
                try {
                    val session = configured.await()
                    val request = session.device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
                        addTarget(surface)
                        if (fps != null) set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fps)
                    }
                    val sensor = info[CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE]
                    val range = if (android.os.Build.VERSION.SDK_INT >= 30)
                        info[CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE] else null
                    val maxZoom = range?.upper ?: if (sensor == null) 1f else info[CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM] ?: 1f
                    var state = CameraLensState(
                        minZoomPercent = kotlin.math.ceil((range?.lower ?: 1f) * 100).toInt().coerceIn(1, 100),
                        maxZoomPercent = (maxZoom * 100).toInt().coerceAtLeast(100),
                        zoomPercent = 100, torch = false,
                        torchAvailable = info[CameraCharacteristics.FLASH_INFO_AVAILABLE] == true,
                    )
                    session.setRepeatingRequest(request.build(), null, handler)
                    liveLens.set(LiveLens(sessionId, lens.front, handler, encoder::requestKeyFrame) { change ->
                        val zoom = change.zoomPercent ?: state.zoomPercent
                        val torch = change.torch ?: state.torch
                        require(zoom in state.minZoomPercent..state.maxZoomPercent && (!torch || state.torchAvailable))
                        if (zoom != state.zoomPercent || torch != state.torch) {
                            if (android.os.Build.VERSION.SDK_INT >= 30 && range != null) {
                                request.set(CaptureRequest.CONTROL_ZOOM_RATIO, zoom / 100f)
                            } else if (sensor != null) {
                                val dx = (sensor.width() - sensor.width() * 100 / zoom) / 2
                                val dy = (sensor.height() - sensor.height() * 100 / zoom) / 2
                                request.set(CaptureRequest.SCALER_CROP_REGION, Rect(sensor).apply { inset(dx, dy) })
                            }
                            if (state.torchAvailable) request.set(CaptureRequest.FLASH_MODE,
                                if (torch) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF)
                            session.setRepeatingRequest(request.build(), null, handler)
                            state = state.copy(zoomPercent = zoom, torch = torch)
                        }
                        state
                    })
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    fail(error)
                }
            }
            launch(Dispatchers.IO) {
                try {
                    closed.complete(socket.inputStream.read())
                } catch (error: java.io.IOException) {
                    if (!closed.isCompleted) fail(error)
                }
            }
            try {
                closed.await().also { if (it == -1) socket.shutdownInput() }
            } catch (error: Throwable) {
                socket.shutdownInput()
                throw error
            } finally {
                capture.cancel()
            }
        }
    } finally {
        closed.cancel()
        liveLens.get()?.takeIf { it.handler === handler }?.let { liveLens.compareAndSet(it, null) }
        handler.post {
            device?.close()
            thread.quitSafely()
        }
        thread.join()
        withContext(NonCancellable) { encoder.stopAndJoin() }
    }
}
