package com.ismartcoding.plain.ui.components

import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.use
import kotlinx.coroutines.Dispatchers
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MediaGridFlingTest {
    @Test
    fun reducedMotionDoesNotSkipGridFling() {
        val standard = scrollSteps(1f)
        assertTrue(standard.size > 1, "A fling should advance over several frames")
        assertEquals(standard, scrollSteps(0f), "The gesture should keep the same inertia")
    }

    private fun scrollSteps(scale: Float): List<Float> {
        val steps = mutableListOf<Float>()
        val scope = object : ScrollScope {
            override fun scrollBy(pixels: Float): Float {
                if (abs(pixels) > 0.1f) steps += pixels
                return pixels
            }
        }
        val motion = object : MotionDurationScale {
            override val scaleFactor = scale
        }
        ImageComposeScene(32, 32, coroutineContext = Dispatchers.Unconfined + motion) {
            val behavior = rememberBoostFlingBehavior(4f / 3f)
            LaunchedEffect(behavior) {
                with(behavior) { scope.performFling(2400f) }
            }
        }.use { scene ->
            repeat(22) { frame -> scene.render(frame * 16_000_000L).close() }
        }
        return steps
    }
}
