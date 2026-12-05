package com.ismartcoding.plain.ui.base

import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.isActive

private const val RotationMillis = 1500L

@Composable
fun PCircularProgressIndicator(
    modifier: Modifier = Modifier,
    color: Color = ProgressIndicatorDefaults.circularColor,
    strokeWidth: Dp = ProgressIndicatorDefaults.CircularStrokeWidth,
    trackColor: Color = ProgressIndicatorDefaults.circularIndeterminateTrackColor,
) {
    // Compose freezes the indeterminate arc when Reduce Motion sets the duration scale to zero.
    val scale = rememberCoroutineScope().coroutineContext[MotionDurationScale]
    val indicatorModifier = if (scale?.scaleFactor == 0f) {
        val rotation = remember { mutableFloatStateOf(0f) }
        LaunchedEffect(Unit) {
            val start = withFrameMillis { it }
            while (isActive) {
                withFrameMillis { now ->
                    rotation.floatValue = (now - start) % RotationMillis * 360f / RotationMillis
                }
            }
        }
        modifier.graphicsLayer { rotationZ = rotation.floatValue }
    } else {
        modifier
    }
    CircularProgressIndicator(
        modifier = indicatorModifier,
        color = color,
        strokeWidth = strokeWidth,
        trackColor = trackColor,
    )
}
