package com.ismartcoding.plain.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InternalIntentOriginTest {
    private val secret = "a".repeat(64)

    @Test
    fun acceptsOnlyExactSecret() {
        assertTrue(InternalIntentOrigin.matches(secret, secret))
        assertFalse(InternalIntentOrigin.matches("b".repeat(64), secret))
        assertFalse(InternalIntentOrigin.matches(secret.dropLast(1), secret))
        assertFalse(InternalIntentOrigin.matches(secret + "a", secret))
    }

    @Test
    fun rejectsMissingMarker() {
        assertFalse(InternalIntentOrigin.matches(null, secret))
        assertFalse(InternalIntentOrigin.matches("", secret))
        assertFalse(InternalIntentOrigin.matches(secret, null))
        assertFalse(InternalIntentOrigin.matches("", ""))
    }
}
