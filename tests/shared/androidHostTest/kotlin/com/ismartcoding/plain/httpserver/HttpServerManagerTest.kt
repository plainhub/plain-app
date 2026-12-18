package com.ismartcoding.plain.httpserver

import com.ismartcoding.plain.HttpServerManager
import com.ismartcoding.plain.features.settings.ServiceState
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HttpServerManagerTest {
    @Test
    fun stopAndStartDoNotOverlapOrRepeatStop() = runBlocking {
        val manager = HttpServerManager
        val state = manager.httpServerState
        val original = state.value
        try {
            state.value = ServiceState.STARTED
            var calls = 0
            assertTrue(manager.configure(false, persist = {}) { running ->
                calls++
                assertFalse(running)
                assertEquals(ServiceState.STARTED, state.value)
                assertFalse(manager.configure(true, persist = {}) { error("Concurrent start") })
                true
            })
            assertEquals(ServiceState.STOPPED, state.value)
            assertTrue(manager.configure(false, persist = {}) { calls++; true })
            assertEquals(1, calls)
            assertFalse(manager.configure(true, persist = {}) { false })
            assertEquals(ServiceState.STOPPED, state.value)
            assertTrue(manager.configure(true, persist = {}) { running ->
                assertEquals(ServiceState.STOPPED, state.value)
                running
            })
            assertEquals(ServiceState.STARTED, state.value)
        } finally {
            state.value = original
        }
    }

    @Test
    fun appOpenHonorsSavedChoiceWithoutWritingIt() = runBlocking {
        val manager = HttpServerManager
        val state = manager.httpServerState
        val original = state.value
        var enabled = true
        val requests = mutableListOf<Boolean>()
        suspend fun automatic(restart: Boolean = false) = manager.startConfigured(restart, { enabled }) {
            requests.add(it)
            true
        }
        suspend fun manual(running: Boolean, succeeds: Boolean = true) =
            manager.configure(running, { enabled }, { enabled = it }) {
                if (!it) assertFalse(enabled)
                requests.add(it)
                succeeds
            }
        try {
            state.value = ServiceState.STOPPED
            assertTrue(automatic())
            assertTrue(enabled)
            assertFalse(automatic())
            assertTrue(manual(false))
            assertFalse(enabled)

            state.value = ServiceState.STOPPED
            assertFalse(automatic())
            assertFalse(automatic(restart = true))
            assertFalse(manual(true, succeeds = false))
            assertFalse(enabled)
            assertTrue(manual(true))
            assertTrue(enabled)

            state.value = ServiceState.STOPPED
            assertTrue(automatic())
            assertEquals(listOf(true, false, true, true, true), requests)
        } finally {
            state.value = original
        }
    }
}
