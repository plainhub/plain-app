package com.ismartcoding.plain.rust.host

import android.app.ActivityManager
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.ImageReader
import android.media.MediaRecorder
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.os.Handler
import android.os.HandlerThread
import android.view.OrientationEventListener
import com.ismartcoding.plain.appContext
import com.ismartcoding.plain.platform.permissions.Permission
import com.ismartcoding.plain.platform.permissions.isGranted
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import java.io.DataOutputStream
import java.util.concurrent.Executor

@Serializable
internal data class HardwareCaptureRequest(val kind: InputKind, val path: String)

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
                        InputKind.CAMERA -> captureCamera(output, socket)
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

internal data class CameraLens(val id: String, val sensor: Int, val front: Boolean) {
    fun jpegOrientation(rotation: Int) = (sensor + (if (front) -rotation else rotation) + 360) % 360
}

private suspend fun captureCamera(output: DataOutputStream, socket: LocalSocket) {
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
        if (config?.getOutputSizes(ImageFormat.JPEG)?.any { it.width == 640 && it.height == 480 } == true) {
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
    try {
        var facing = socket.inputStream.read()
        while (facing != -1) {
            facing = captureLens(manager, cameras.getValue(facing), facing, rotation, output, socket)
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
    output: DataOutputStream,
    socket: LocalSocket,
): Int {
    val reader = ImageReader.newInstance(640, 480, ImageFormat.JPEG, 2)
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
        reader.setOnImageAvailableListener({ source ->
            try {
                source.acquireLatestImage()?.use { image ->
                    val buffer = image.planes[0].buffer
                    val bytes = ByteArray(buffer.remaining())
                    buffer.get(bytes)
                    output.writeByte(facing)
                    output.writeInt(bytes.size)
                    output.write(bytes)
                }
            } catch (error: Exception) {
                fail(error)
            }
        }, handler)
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
                        listOf(OutputConfiguration(reader.surface)), executor, callback))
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
                    val request = session.device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                        addTarget(reader.surface)
                        set(CaptureRequest.JPEG_QUALITY, 80.toByte())
                    }
                    rotation.collect { degrees ->
                        request.set(CaptureRequest.JPEG_ORIENTATION, lens.jpegOrientation(degrees))
                        session.setRepeatingRequest(request.build(), null, handler)
                    }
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
        handler.post {
            device?.close()
            reader.close()
            thread.quitSafely()
        }
        thread.join()
    }
}
