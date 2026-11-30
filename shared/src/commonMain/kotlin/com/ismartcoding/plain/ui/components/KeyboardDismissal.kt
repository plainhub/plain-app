package com.ismartcoding.plain.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController

@Composable
internal fun rememberDismissKeyboard(): () -> Unit {
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    return remember(focus, keyboard) {
        {
            focus.clearFocus()
            keyboard?.hide()
        }
    }
}


internal fun Modifier.dismissKeyboardOnRelease(
    dismiss: () -> Unit,
    tapsOnly: Boolean = false,
    acceptsStart: (Offset) -> Boolean = { true },
): Modifier = pointerInput(dismiss, tapsOnly) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (!acceptsStart(down.position)) return@awaitEachGesture

        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (tapsOnly) {
                val change = event.changes.singleOrNull() ?: return@awaitEachGesture
                if (change.id != down.id || (change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                    return@awaitEachGesture
                }
            }
            if (event.changes.none { it.pressed }) {
                dismiss()
                return@awaitEachGesture
            }
        }
    }
}
