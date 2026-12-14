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
            assertTrue(manager.configure(false) { running ->
                calls++
                assertFalse(running)
                assertEquals(ServiceState.STARTED, state.value)
                assertFalse(manager.configure(true) { error("Concurrent start") })
                true
            })
            assertEquals(ServiceState.STOPPED, state.value)
            assertTrue(manager.configure(false) { calls++; true })
            assertEquals(1, calls)
            assertFalse(manager.configure(true) { false })
            assertEquals(ServiceState.STOPPED, state.value)
            assertTrue(manager.configure(true) { running ->
                assertEquals(ServiceState.STOPPED, state.value)
                running
            })
            assertEquals(ServiceState.STARTED, state.value)
        } finally {
            state.value = original
        }
    }
}
