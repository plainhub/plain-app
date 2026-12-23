package com.ismartcoding.plain.ui.markdown.compose.elements

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import com.ismartcoding.plain.ui.markdown.utils.mediaWidth
import kotlin.math.roundToInt

internal val LocalMediaResize = staticCompositionLocalOf<((Int) -> Unit)?> { null }

@Composable
internal fun MarkdownMediaFrame(source: String, content: @Composable () -> Unit) {
    val resize = LocalMediaResize.current
    val saved = remember(source) { mediaWidth(source) }
    if (resize == null && saved == null) {
        content()
        return
    }
    val commit by rememberUpdatedState(resize)
    var available by remember { mutableStateOf(0) }
    var measured by remember { mutableStateOf(0) }
    var dragging by remember(source) { mutableStateOf<Float?>(null) }
    val fraction = dragging ?: saved?.takeIf { it.endsWith('%') }?.dropLast(1)?.toFloatOrNull()?.div(100f)
    val width = when {
        fraction != null -> Modifier.fillMaxWidth(fraction.coerceIn(0.01f, 1f))
        saved != null -> Modifier.width((saved.toIntOrNull() ?: 1).coerceAtLeast(1).dp)
        else -> Modifier.fillMaxWidth()
    }
    Box(Modifier.fillMaxWidth().onSizeChanged { available = it.width }) {
        Box(width.onSizeChanged { measured = it.width }) {
            content()
            if (resize != null) {
                Box(
                    modifier = Modifier.align(Alignment.CenterEnd).size(40.dp, 48.dp)
                        .semantics {
                            progressBarRangeInfo = ProgressBarRangeInfo(measured.toFloat() / available.coerceAtLeast(1), 0f..1f)
                            setProgress { resize((it * 100).roundToInt()); true }
                        }
                        .pointerInput(source, available) {
                            if (available <= 0) return@pointerInput
                            val minimum = (64.dp.toPx() / available).coerceAtMost(1f)
                            detectHorizontalDragGestures(
                                onDragStart = { dragging = measured.toFloat() / available },
                                onDragCancel = { dragging = null },
                                onDragEnd = {
                                    dragging?.let { commit?.invoke((it * 100).roundToInt()) }
                                    dragging = null
                                },
                            ) { change, delta ->
                                change.consume()
                                dragging = ((dragging ?: 1f) + delta / available).coerceIn(minimum, 1f)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(7.dp, 30.dp).background(Color.White, CircleShape)
                        .border(1.dp, Color.Black.copy(alpha = 0.4f), CircleShape))
                }
            }
        }
    }
}
