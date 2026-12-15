package com.ismartcoding.plain.ui.web

import com.ismartcoding.plain.Prefs
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.platform.permissions.AccessAction
import com.ismartcoding.plain.platform.permissions.AccessIssue
import com.ismartcoding.plain.platform.permissions.Permission
import com.ismartcoding.plain.preferences.PrefKeys
import com.ismartcoding.plain.features.web.AccessFeature
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AccessSettingsStateTest {
    private val features = setOf(AccessFeature.CONTACTS)

    @Test
    fun sms_recovery_depends_on_the_denied_permission_only() = runTest {
        val sms = setOf(AccessFeature.SMS)
        val issue = AccessIssue(Res.string.access_feature_help, sms, AccessAction.REQUEST, Res.string.access_allow)
        var read = false
        var retryable = false
        val writes = mutableListOf<Boolean>()
        val state = AccessSettingsState(request = { read }, update = { _, enabled -> writes.add(enabled) })
        fun action() = issue.actionFor(
            AccessFeature.SMS in state.deniedFeatures,
            granted = { it == Permission.SEND_SMS || read },
            rationale = { it == Permission.READ_SMS && retryable },
        )
        assertEquals(AccessAction.REQUEST, action())
        state.setEnabled(sms, true)
        assertTrue(writes.isEmpty())
        assertEquals(AccessAction.SETTINGS, action())
        retryable = true
        assertEquals(AccessAction.REQUEST, action())
        read = true
        state.setEnabled(sms, true)
        assertEquals(listOf(true), writes)
        assertTrue(state.deniedFeatures.isEmpty())
    }

    @Test
    fun hardware_changes_only_its_own_permission_and_uses_reloaded_state() = runTest {
        for (feature in AccessFeature.hardware) verifyHardwareAccess(feature)
    }

    @Test
    fun hardware_requests_select_only_the_requested_feature_outside_the_web_list() = runTest {
        val items = listOf(AccessItem(managedFileAccessFeatures, emptyList()))
        val grants = mutableListOf<Set<AccessFeature>>()
        val state = AccessSettingsState(request = { true }, update = { selected, enabled -> if (enabled) grants.add(selected) })
        for (feature in AccessFeature.hardware) {
            val item = requireNotNull(items.requestedAccess(feature))
            state.setEnabled(item.features, true)
        }
        assertEquals(AccessFeature.hardware.map { setOf(it) }, grants)
        assertEquals(managedFileAccessFeatures, items.requestedAccess(AccessFeature.FILES)?.features)
        assertEquals(null, items.requestedAccess(AccessFeature.ADB))
    }

    private suspend fun verifyHardwareAccess(feature: AccessFeature) {
        val features = setOf(feature)
        val before = Prefs.apiAccessFeatures.value
        try {
            Prefs.apiAccessFeatures.value = setOf(AccessFeature.AUDIO)
            val state = AccessSettingsState(
                request = { it == features },
                update = { selected, enabled ->
                    Prefs.set(
                        PrefKeys.API_PERMISSIONS,
                        selected.associateWith { enabled },
                        persist = { key, value ->
                            assertEquals(PrefKeys.API_PERMISSIONS, key)
                            assertEquals(JsonObject(mapOf(feature.name to JsonPrimitive(enabled))), value)
                            true
                        },
                        reload = {
                            val saved = if (enabled) """["AUDIO","${feature.name}"]""" else """["AUDIO"]"""
                            Prefs.update(PrefKeys.API_PERMISSIONS, kotlinx.serialization.json.Json.parseToJsonElement(saved))
                        },
                    )
                },
            )
            state.setEnabled(features, true)
            assertEquals(features + AccessFeature.AUDIO, Prefs.apiAccessFeatures.value)
            state.setEnabled(features, false)
            assertEquals(setOf(AccessFeature.AUDIO), Prefs.apiAccessFeatures.value)
        } finally {
            Prefs.apiAccessFeatures.value = before
        }
    }

    @Test
    fun permission_is_required_before_remote_access_is_enabled() = runTest {
        val permission = CompletableDeferred<Boolean>()
        val writes = mutableListOf<Pair<Set<AccessFeature>, Boolean>>()
        val state = AccessSettingsState(request = { permission.await() }, update = { features, enabled -> writes.add(features to enabled) })
        val job = launch(start = CoroutineStart.UNDISPATCHED) { state.setEnabled(features, true) }
        assertTrue(state.busy)
        assertTrue(writes.isEmpty())
        permission.complete(true)
        job.join()
        assertEquals(listOf(features to true), writes)
        assertFalse(state.busy)
        assertTrue(state.deniedFeatures.isEmpty())
    }

    @Test
    fun denial_keeps_access_off_and_explains_why_then_retry_can_succeed() = runTest {
        var granted = false
        val writes = mutableListOf<Boolean>()
        val state = AccessSettingsState(request = { granted }, update = { _, enabled -> writes.add(enabled) })
        state.setEnabled(features, true)
        assertTrue(writes.isEmpty())
        assertEquals(features, state.deniedFeatures)
        assertFalse(state.busy)
        granted = true
        state.setEnabled(features, true)
        assertEquals(listOf(true), writes)
        assertTrue(state.deniedFeatures.isEmpty())
    }

    @Test
    fun disabling_never_requests_system_permissions() = runTest {
        val writes = mutableListOf<Pair<Set<AccessFeature>, Boolean>>()
        val state = AccessSettingsState(request = { error("Must not request permission") }, update = { features, enabled -> writes.add(features to enabled) })
        state.setEnabled(managedFileAccessFeatures, false)
        assertEquals(listOf(managedFileAccessFeatures to false), writes)
    }

    @Test
    fun repeated_taps_do_not_launch_concurrent_permission_requests() = runTest {
        val permission = CompletableDeferred<Boolean>()
        var requests = 0
        var writes = 0
        val state = AccessSettingsState(request = { requests++; permission.await() }, update = { _, _ -> writes++ })
        val job = launch(start = CoroutineStart.UNDISPATCHED) { state.setEnabled(features, true) }
        state.setEnabled(setOf(AccessFeature.SMS), true)
        assertEquals(1, requests)
        permission.complete(true)
        job.join()
        assertEquals(1, writes)
    }

    @Test
    fun failure_is_propagated_and_releases_pending_state() = runTest {
        val state = AccessSettingsState(request = { throw IllegalStateException("Permission request failed") }, update = { _, _ -> error("Must not write") })
        assertFailsWith<IllegalStateException> { state.setEnabled(features, true) }
        assertFalse(state.busy)
        assertTrue(state.deniedFeatures.isEmpty())
    }

    @Test
    fun cancellation_does_not_enable_access() = runTest {
        val permission = CompletableDeferred<Boolean>()
        var writes = 0
        val state = AccessSettingsState(request = { permission.await() }, update = { _, _ -> writes++ })
        val job = launch(start = CoroutineStart.UNDISPATCHED) { state.setEnabled(features, true) }
        job.cancelAndJoin()
        assertEquals(0, writes)
        assertFalse(state.busy)
    }
}
