package com.ismartcoding.plain.ui.platform.system

import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StayOnlineDialogPropertiesTest {
    @Test
    fun paintsSafeAreaEdgesOpaqueBlack() {
        assertEquals(Color.Black, stayOnlineDialogProperties.scrimColor)
        assertTrue(stayOnlineDialogProperties.usePlatformInsets)
    }
}
