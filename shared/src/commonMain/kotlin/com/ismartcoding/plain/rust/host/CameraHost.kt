package com.ismartcoding.plain.rust.host

import kotlinx.serialization.Serializable

@Serializable
internal data class CameraSettingsRequest(
    val id: String,
    val front: Boolean,
    val zoomPercent: Int? = null,
    val torch: Boolean? = null,
)

internal expect suspend fun updateCameraControls(request: CameraSettingsRequest): CameraLensState
internal expect suspend fun requestCameraKeyFrame(id: String, front: Boolean): Boolean
