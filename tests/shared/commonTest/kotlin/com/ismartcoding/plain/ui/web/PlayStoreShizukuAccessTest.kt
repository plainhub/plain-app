package com.ismartcoding.plain.ui.web

import com.ismartcoding.plain.features.web.AccessFeature
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.platform.permissions.AccessAction
import com.ismartcoding.plain.platform.permissions.AccessIssue
import com.ismartcoding.plain.platform.permissions.Permission
import com.ismartcoding.plain.platform.permissions.usesShizukuAccess
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlayStoreShizukuAccessTest {
    @Test
    fun sms_and_call_logs_use_shizuku_access_without_a_store_check() {
        assertTrue(setOf(AccessFeature.SMS).usesShizukuAccess())
        assertTrue(setOf(AccessFeature.CALLS).usesShizukuAccess())
        assertTrue(setOf(AccessFeature.SMS, AccessFeature.CALLS).usesShizukuAccess())
        assertFalse(setOf(AccessFeature.CONTACTS).usesShizukuAccess())
        assertFalse(setOf(AccessFeature.SMS, AccessFeature.CONTACTS).usesShizukuAccess())
        assertFalse(managedFileAccessFeatures.usesShizukuAccess())
        assertFalse(emptySet<AccessFeature>().usesShizukuAccess())
    }

    @Test
    fun authorized_shizuku_lets_sms_and_call_logs_turn_on_by_only_writing_prefs() = runTest {
        for (feature in listOf(AccessFeature.SMS, AccessFeature.CALLS)) {
            val features = setOf(feature)
            val writes = mutableListOf<Pair<Set<AccessFeature>, Boolean>>()
            // Stands in for the Play build request: Shizuku granted, no system permission request.
            val state = AccessSettingsState(request = { true }, update = { selected, enabled -> writes.add(selected to enabled) })
            state.setEnabled(features, true)
            state.setEnabled(features, false)
            assertEquals(listOf(features to true, features to false), writes)
            assertTrue(state.deniedFeatures.isEmpty())
        }
    }

    @Test
    fun missing_shizuku_keeps_sms_and_call_logs_off_and_points_to_wireless_debugging() = runTest {
        for (feature in listOf(AccessFeature.SMS, AccessFeature.CALLS)) {
            val features = setOf(feature)
            val writes = mutableListOf<Boolean>()
            val state = AccessSettingsState(request = { false }, update = { _, enabled -> writes.add(enabled) })
            state.setEnabled(features, true)
            assertTrue(writes.isEmpty())
            assertEquals(features, state.deniedFeatures)

            val issue = AccessIssue(Res.string.access_shizuku_required, features, AccessAction.WIRELESS_DEBUGGING, Res.string.wireless_debugging)
            assertEquals(AccessAction.WIRELESS_DEBUGGING, issue.actionFor(
                denied = true,
                granted = { false },
                rationale = { it != Permission.READ_SMS },
            ))
        }
    }

    @Test
    fun turning_off_never_depends_on_shizuku() = runTest {
        val features = setOf(AccessFeature.SMS)
        val writes = mutableListOf<Boolean>()
        val state = AccessSettingsState(request = { error("Must not check access when disabling") }, update = { _, enabled -> writes.add(enabled) })
        state.setEnabled(features, false)
        assertEquals(listOf(false), writes)
    }
}
