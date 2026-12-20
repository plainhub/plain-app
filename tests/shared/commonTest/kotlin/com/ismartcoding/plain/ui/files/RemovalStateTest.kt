package com.ismartcoding.plain.ui.files

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class RemovalStateTest {
    @Test
    fun delaysIndicatorsAndOnlyBlocksOverlappingIds() = runTest {
        val state = RemovalState(this)
        val gate = CompletableDeferred<Unit>()
        val calls = mutableListOf<Set<String>>()
        val done = mutableSetOf<String>()
        fun submit(vararg ids: String) = state.submit(Removal.TRASH, ids.toSet(), execute = {
            calls.add(it)
            if ("a" in it) gate.await()
            it.size
        }, remaining = { error("Full success should not query rows") }) { done.addAll(it) }

        submit("a")
        submit("a")
        submit("a", "b")
        runCurrent()
        assertEquals(listOf(setOf("a"), setOf("b")), calls)
        assertEquals(setOf("b"), done)
        assertTrue(state.busy("a"))
        assertFalse(state.busy("b"))
        advanceTimeBy(300)
        assertFalse(state.showing("a"))
        runCurrent()
        assertTrue(state.showing("a"))
        advanceTimeBy(700)
        assertNull(state.slow)
        runCurrent()
        assertEquals(setOf("a"), state.slow?.ids)
        gate.complete(Unit)
        runCurrent()
        assertNull(state.slow)
        assertFalse(state.busy("a"))
        assertEquals(setOf("a", "b"), done)
    }

    @Test
    fun retriesOnlyConfirmedFailuresAfterPartialCompletion() = runTest {
        val state = RemovalState(this)
        val calls = mutableListOf<Set<String>>()
        val done = mutableListOf<Set<String>>()
        state.submit(Removal.RESTORE, setOf("a", "b"), execute = {
            calls.add(it)
            if (calls.size == 1) error("Partial operation")
            it.size
        }, remaining = { setOf("b", "unrelated") }) { done.add(it) }
        runCurrent()
        val failure = assertNotNull(state.failure)
        assertEquals(setOf("b"), failure.ids)
        assertEquals(listOf(setOf("a")), done)
        state.dismiss(failure)
        failure.retry(failure.ids)
        runCurrent()
        assertEquals(listOf(setOf("a", "b"), setOf("b")), calls)
        assertEquals(listOf(setOf("a"), setOf("b")), done)
        assertNull(state.failure)
    }

    @Test
    fun retriesAfterDisconnectOnlyForRowsThatStillExist() = runTest {
        val state = RemovalState(this)
        var connected = false
        val calls = mutableListOf<Set<String>>()
        val removed = mutableSetOf<String>()
        state.submit(Removal.TRASH, setOf("a", "b"), execute = {
            calls.add(it)
            check(connected)
            it.size
        }, remaining = {
            check(connected)
            setOf("b")
        }) { removed.addAll(it) }
        runCurrent()
        assertTrue(removed.isEmpty())
        val failure = assertNotNull(state.failure)
        state.dismiss(failure)
        connected = true
        failure.retry(failure.ids)
        runCurrent()
        assertEquals(listOf(setOf("a", "b"), setOf("b")), calls)
        assertEquals(setOf("a", "b"), removed)
        assertNull(state.failure)
    }
}
