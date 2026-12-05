package com.ismartcoding.plain.ui.base

import androidx.compose.foundation.layout.size
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.use
import kotlinx.coroutines.Dispatchers
import kotlin.test.Test
import kotlin.test.assertFalse

class PCircularProgressIndicatorTest {
    @Test
    fun loadingRingMovesWithReducedMotion() = checkRotation(0f)

    @Test
    fun loadingRingMovesWithStandardMotion() = checkRotation(1f)

    private fun checkRotation(scale: Float) {
        val motion = object : MotionDurationScale {
            override val scaleFactor = scale
        }
        ImageComposeScene(32, 32, coroutineContext = Dispatchers.Unconfined + motion) {
            PCircularProgressIndicator(modifier = Modifier.size(32.dp), strokeWidth = 3.dp)
        }.use { scene ->
            fun frame(millis: Long): ByteArray {
                val image = scene.render(millis * 1_000_000L)
                try {
                    val data = checkNotNull(image.encodeToData())
                    return try { data.bytes } finally { data.close() }
                } finally {
                    image.close()
                }
            }
            frame(0)
            frame(16)
            assertFalse(frame(300).contentEquals(frame(550)), "The loading ring must advance while loading")
        }
    }
}
