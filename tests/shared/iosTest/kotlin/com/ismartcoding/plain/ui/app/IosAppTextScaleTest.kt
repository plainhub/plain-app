package com.ismartcoding.plain.ui.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.use
import kotlinx.coroutines.Dispatchers
import kotlin.test.Test
import kotlin.test.assertEquals

class IosAppTextScaleTest {
    @Test
    fun appTextUsesTheLargerDefaultAndPreservesTheSystemSetting() {
        for (systemFontScale in listOf(1f, 1.6f)) {
            var textPx = 0f
            var supportingTextPx = 0f
            var spacingPx = 0f
            ImageComposeScene(32, 32, coroutineContext = Dispatchers.Unconfined) {
                CompositionLocalProvider(LocalDensity provides Density(3f, systemFontScale)) {
                    WithIosTextScale {
                        with(LocalDensity.current) {
                            textPx = 16.sp.toPx()
                            supportingTextPx = 14.sp.toPx()
                            spacingPx = 16.dp.toPx()
                        }
                    }
                }
            }.use { scene -> scene.render(0).close() }

            assertEquals(17f * 3f * systemFontScale, textPx, absoluteTolerance = 0.001f)
            assertEquals(14f * 3f * systemFontScale * (17f / 16f), supportingTextPx, absoluteTolerance = 0.001f)
            assertEquals(48f, spacingPx)
        }
    }
}
