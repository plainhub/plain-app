package com.ismartcoding.plain.rust.host

import com.ismartcoding.plain.lib.screenmirror.VideoPacket
import com.ismartcoding.plain.lib.toByteArray
import com.ismartcoding.plain.lib.toNSData
import com.ismartcoding.plain.platform.system.IosPlatformRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import platform.Foundation.NSData

interface IosCameraHost {
    fun available(): Boolean
    fun start(session: String, fd: Int, packets: IosCameraPackets): Boolean
    fun controls(session: String, front: Boolean): CameraLensState?
    fun setZoom(session: String, front: Boolean, percent: Int): CameraLensState?
    fun setTorch(session: String, front: Boolean, enabled: Boolean): CameraLensState?
    fun requestKeyFrame(session: String, front: Boolean): Boolean
}

class IosCameraPackets internal constructor() {
    private val stream = VideoPacket.VideoStream()

    fun packet(pts: Long, key: Boolean, rotation: Int, payload: NSData): NSData =
        stream.packet(pts, key, payload.toByteArray(), rotation).toNSData()
}

internal actual suspend fun updateCameraControls(request: CameraSettingsRequest): CameraLensState =
    withContext(Dispatchers.IO) {
        val host = checkNotNull(IosPlatformRegistry.cameraHost)
        with(request) {
            checkNotNull(when {
                zoomPercent != null -> host.setZoom(id, front, zoomPercent)
                torch != null -> host.setTorch(id, front, torch)
                else -> host.controls(id, front)
            })
        }
    }

internal actual suspend fun requestCameraKeyFrame(id: String, front: Boolean): Boolean =
    withContext(Dispatchers.IO) { checkNotNull(IosPlatformRegistry.cameraHost).requestKeyFrame(id, front) }
