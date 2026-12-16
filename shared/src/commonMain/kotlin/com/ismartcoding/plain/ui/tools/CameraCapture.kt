package com.ismartcoding.plain.ui.tools

import com.ismartcoding.plain.platform.system.cacheDirPath
import kotlinx.coroutines.*
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.MutableStateFlow
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import kotlin.time.Clock
import kotlin.time.TimeSource

internal expect suspend fun saveCameraMedia(movie: Path, photo: Boolean)

internal enum class CaptureStage {
    IDLE, PHOTO, STARTING, RECORDING, STOPPING, SAVING;

    val showStop get() = this == STARTING || this == RECORDING
}

// Only the frame consumer touches the file. The UI requests state changes without blocking it.
internal class CameraCapture(private val notify: (Boolean) -> Unit) {
    val stage = MutableStateFlow(CaptureStage.IDLE)
    private val clock = TimeSource.Monotonic.markNow()
    private var movie: CameraMovie? = null
    private var deadline = 0L

    fun shutter(video: Boolean): Boolean {
        if (video && stage.compareAndSet(CaptureStage.STARTING, CaptureStage.STOPPING)) return false
        if (video && stage.compareAndSet(CaptureStage.RECORDING, CaptureStage.STOPPING)) return false
        return stage.compareAndSet(CaptureStage.IDLE, if (video) CaptureStage.STARTING else CaptureStage.PHOTO)
    }

    fun frame(scope: CoroutineScope, bytes: ByteArray, size: Int, turns: Int) {
        val action = stage.value
        if (action == CaptureStage.IDLE || action == CaptureStage.SAVING) return
        if (action == CaptureStage.STOPPING) {
            finish(scope)
            return
        }
        try {
            val now = clock.elapsedNow().inWholeMilliseconds
            val file = movie ?: CameraMovie(
                cacheDirPath().toPath() / "PlainApp_${Clock.System.now().toEpochMilliseconds()}.mp4", turns,
            ).also {
                movie = it
                deadline = now + 6000
            }
            file.append(bytes, size, now)
            if (!file.started) {
                check(now < deadline)
            } else if (action == CaptureStage.PHOTO) {
                finish(scope)
            } else if (action == CaptureStage.STARTING) {
                stage.compareAndSet(CaptureStage.STARTING, CaptureStage.RECORDING)
            }
        } catch (e: Exception) {
            if (movie != null) finish(scope, failed = true) else {
                stage.value = CaptureStage.IDLE
                scope.launch(Dispatchers.Main) { notify(false) }
            }
        }
    }

    fun finish(scope: CoroutineScope, failed: Boolean = false) {
        // Stop can be tapped before the first decodable frame, even before a file exists.
        if (stage.value == CaptureStage.STOPPING && movie?.started != true) {
            movie?.let {
                runCatching { it.close() }
                runCatching { FileSystem.SYSTEM.delete(it.path) }
            }
            movie = null
            stage.value = CaptureStage.IDLE
            return
        }
        val file = movie ?: return
        movie = null
        val photo = stage.value == CaptureStage.PHOTO
        stage.value = CaptureStage.SAVING
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            withContext(NonCancellable + Dispatchers.IO.limitedParallelism(1)) {
                val result = runCatching {
                    file.use {
                        check(!failed && file.started)
                        it.finish()
                    }
                    saveCameraMedia(file.path, photo)
                }
                runCatching { FileSystem.SYSTEM.delete(file.path) }
                stage.value = CaptureStage.IDLE
                withContext(Dispatchers.Main) { notify(result.isSuccess) }
            }
        }
    }
}
