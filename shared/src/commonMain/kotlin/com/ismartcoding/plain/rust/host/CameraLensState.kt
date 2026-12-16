package com.ismartcoding.plain.rust.host

import kotlinx.serialization.Serializable

@Serializable
data class CameraLensState(
    val minZoomPercent: Int,
    val maxZoomPercent: Int,
    val zoomPercent: Int,
    val torchAvailable: Boolean,
    val torch: Boolean,
)
