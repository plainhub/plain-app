package com.ismartcoding.plain.features.web

import kotlinx.serialization.Serializable

@Serializable
internal data class CameraControls(
    val facing: String,
    val availableFacings: List<String>,
    val minZoomPercent: Int,
    val maxZoomPercent: Int,
    val zoomPercent: Int,
    val torchAvailable: Boolean,
    val torch: Boolean,
) {
    val otherFacing get() = availableFacings.firstOrNull { it != facing }
}
