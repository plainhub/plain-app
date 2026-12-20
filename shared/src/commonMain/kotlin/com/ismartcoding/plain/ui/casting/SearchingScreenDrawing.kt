package com.ismartcoding.plain.ui.casting

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke

internal fun DrawScope.drawMonitor(monLeft: Float, monTop: Float, monW: Float, monH: Float) {
    drawRoundRect(
        color = Color(0xFFF2F4F7),
        topLeft = Offset(monLeft, monTop),
        size = Size(monW, monH),
        cornerRadius = CornerRadius(10f),
    )
    drawRoundRect(
        color = Color(0xFFCDD2D9),
        topLeft = Offset(monLeft, monTop),
        size = Size(monW, monH),
        cornerRadius = CornerRadius(10f),
        style = Stroke(width = 2f),
    )
    val standCx = monLeft + monW / 2f
    val neckW = monW * 0.05f
    val neckH = monH * 0.10f
    drawRoundRect(
        color = Color(0xFFCDD2D9),
        topLeft = Offset(standCx - neckW / 2f, monTop + monH),
        size = Size(neckW, neckH),
        cornerRadius = CornerRadius(3f),
    )
    val baseW = monW * 0.22f
    val baseH = neckH * 0.35f
    drawRoundRect(
        color = Color(0xFFCDD2D9),
        topLeft = Offset(standCx - baseW / 2f, monTop + monH + neckH - baseH / 2f),
        size = Size(baseW, baseH),
        cornerRadius = CornerRadius(3f),
    )
}

internal fun DrawScope.drawPhone(phoneLeft: Float, phoneTop: Float, phoneW: Float, phoneH: Float) {
    drawRoundRect(
        color = Color(0xFF4F5F9E),
        topLeft = Offset(phoneLeft, phoneTop),
        size = Size(phoneW, phoneH),
        cornerRadius = CornerRadius(14f),
    )
    val topBezel = phoneH * 0.06f
    val sideInset = phoneW * 0.08f
    drawRoundRect(
        color = Color(0x33FFFFFF),
        topLeft = Offset(phoneLeft + sideInset, phoneTop + topBezel),
        size = Size(phoneW - sideInset * 2, phoneH - topBezel - phoneH * 0.04f),
        cornerRadius = CornerRadius(6f),
    )
    val camW = phoneW * 0.18f
    val camH = topBezel * 0.45f
    drawRoundRect(
        color = Color(0x66FFFFFF),
        topLeft = Offset(phoneLeft + (phoneW - camW) / 2f, phoneTop + topBezel * 0.28f),
        size = Size(camW, camH),
        cornerRadius = CornerRadius(camH / 2f),
    )
}

internal fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t.coerceIn(0f, 1f)

@Composable
internal fun CastServiceIllustration(modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Canvas(modifier) {
        val unit = minOf(size.width / 236f, size.height / 128f)
        val left = center.x - 118f * unit
        val y = center.y - 4f * unit
        drawMonitor(left, y - 40f * unit, 128f * unit, 80f * unit)
        drawPhone(left + 202f * unit, y - 36f * unit, 34f * unit, 72f * unit)
        for (row in -1..1) {
            val top = y + (row * 16f - 6f) * unit
            drawRoundRect(
                colors.primary, Offset(left + 40f * unit, top),
                Size(48f * unit, 12f * unit), CornerRadius(3f * unit),
            )
            drawCircle(colors.onPrimary, 2f * unit, Offset(left + 47f * unit, top + 6f * unit))
        }
        val badge = Offset(left + 165f * unit, y)
        for (side in listOf(-1f, 1f)) {
            for (distance in listOf(21f, 29f)) {
                drawCircle(colors.outline, 1.8f * unit, badge + Offset(side * distance * unit, 0f))
            }
        }
        drawCircle(colors.errorContainer, 14f * unit, badge)
        for (i in listOf(-1f, 1f)) {
            val delta = Offset(5f * unit, i * 5f * unit)
            drawLine(colors.onErrorContainer, badge - delta, badge + delta, 2.5f * unit, StrokeCap.Round)
        }
    }
}
