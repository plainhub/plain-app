package com.ismartcoding.plain.ui.media.viewer.previewer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size

class TransformItemState {
    internal var bounds: Rect? = null
    internal var content: @Composable () -> Unit = {}
    internal var intrinsicSize: Size? = null
        private set

    fun updateIntrinsicSize(size: Size) {
        if (size.width > 0f && size.height > 0f) intrinsicSize = size
    }
}

@Composable
fun rememberTransformItemState(): TransformItemState = remember { TransformItemState() }
