package com.ismartcoding.plain.ui.platform.media

import com.ismartcoding.plain.i18n.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ImageMetaTest {
    @Test
    fun flashWithOnePart() {
        assertTrue(flashTextResources(0).isEmpty())
        assertEquals(listOf(Res.string.flash_fired), flashTextResources(1))
        assertEquals(listOf(Res.string.flash_mode_compulsory_suppression), flashTextResources(16))
        assertEquals(listOf(Res.string.flash_mode_auto), flashTextResources(24))
        assertEquals(listOf(Res.string.flash_no_flash_function), flashTextResources(32))
    }

    @Test
    fun flashWithSeveralParts() {
        assertEquals(
            listOf(Res.string.flash_fired, Res.string.flash_mode_compulsory_firing),
            flashTextResources(9),
        )
        assertEquals(
            listOf(Res.string.flash_fired, Res.string.flash_mode_auto),
            flashTextResources(25),
        )
        assertEquals(
            listOf(
                Res.string.flash_fired,
                Res.string.flash_mode_compulsory_firing,
                Res.string.flash_return_light_not_detected,
            ),
            flashTextResources(13),
        )
        assertEquals(
            listOf(
                Res.string.flash_fired,
                Res.string.flash_mode_auto,
                Res.string.flash_return_light_detected,
                Res.string.flash_red_eye_supported,
            ),
            flashTextResources(95),
        )
    }
}
