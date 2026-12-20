package com.ismartcoding.plain.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp

@Composable
internal fun TapPhone(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val phase = rememberInfiniteTransition(label = "Tap phone").animateFloat(
        0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "Tap",
    )
    Canvas(modifier.size(216.dp)) {
        val unit = size.width / 144
        val t = phase.value
        fun rect(x: Int, y: Int, w: Int, h: Int, r: Int, color: androidx.compose.ui.graphics.Color) {
            drawRoundRect(color, Offset(x * unit, y * unit), Size(w * unit, h * unit), CornerRadius(r * unit))
        }
        rect(36, 4, 72, 136, 16, colors.primaryContainer)
        rect(40, 8, 64, 128, 12, colors.surface)
        rect(60, 16, 24, 4, 2, colors.outlineVariant)
        rect(52, 44, 40, 4, 2, colors.outlineVariant)
        rect(52, 56, 24, 4, 2, colors.outlineVariant)
        val tap = Offset(72 * unit, 104 * unit)
        val ripple = ((t - .4f) / .35f).coerceIn(0f, 1f)
        drawCircle(colors.primary.copy(alpha = .24f * (1 - ripple)), (12 + 32 * ripple) * unit, tap)
        rect(48, 92, 48, 24, 12, colors.primary)
        if (t > .45f) {
            val joint = tap + Offset(-2f, 4f) * unit
            drawLine(colors.onPrimary, tap - Offset(7f, 1f) * unit, joint, 3 * unit, StrokeCap.Round)
            drawLine(colors.onPrimary, joint, tap + Offset(7f, -5f) * unit, 3 * unit, StrokeCap.Round)
        }
        val approach = FastOutSlowInEasing.transform((t / .4f).coerceAtMost(1f))
        val point = tap + Offset(48f, 40f) * (unit * (1 - approach))
        val alpha = ((.7f - t) * 4).coerceIn(0f, 1f) * approach
        drawCircle(colors.primary.copy(alpha = .48f * alpha), 16 * unit, point)
        drawCircle(colors.onPrimary.copy(alpha = .72f * alpha), 8 * unit, point)
    }
}
