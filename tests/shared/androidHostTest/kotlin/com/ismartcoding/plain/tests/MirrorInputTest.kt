package com.ismartcoding.plain.tests

import com.ismartcoding.plain.platform.media.MirrorInput
import com.ismartcoding.plain.platform.media.mirrorInput
import kotlin.test.*

class MirrorInputTest {
    @Test fun enabledServiceRequiresConsentForEachMirror() {
        assertNull(mirrorInput(true, false, false, false))
        assertEquals(MirrorInput.ACCESSIBILITY, mirrorInput(true, false, false, true))
        assertNull(mirrorInput(false, false, false, true))
    }

    @Test fun accessibilityRequiresConsentWhenShizukuCannotBind() {
        assertNull(mirrorInput(true, true, false, false))
        assertEquals(MirrorInput.ACCESSIBILITY, mirrorInput(true, true, false, true))
        assertEquals(MirrorInput.SHIZUKU, mirrorInput(true, true, true, false))
    }

    @Test fun grantAloneCannotAdvertiseControl() {
        assertNull(mirrorInput(false, true, false, false))
        assertNull(mirrorInput(false, false, true, false))
        assertEquals(MirrorInput.SHIZUKU, mirrorInput(false, true, true, false))
    }
}
