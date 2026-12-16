package com.ismartcoding.plain.ui.tools

import com.ismartcoding.plain.features.screenmirror.*
import com.ismartcoding.plain.lib.JsonHelper
import com.ismartcoding.plain.platform.system.AppFeatureType
import com.ismartcoding.plain.platform.system.Capability
import com.ismartcoding.plain.platform.system.has
import com.ismartcoding.plain.rust.graphql.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class ScreenMirrorSessionTest {
    private val events = Channel<GraphqlResponse>(Channel.UNLIMITED)
    private val calls = mutableListOf<String>()
    private var controlAllowed = false
    private var subscriptions = 0
    private fun sessionFor(vararg capabilities: Capability) = ScreenMirrorSession(GraphqlClient { request ->
        val field = request.query.substringAfter("{ ").takeWhile { it.isLetter() }
        calls += field
        if (field == "startScreenMirror") assertTrue("audio: ${Capability.MIRROR_AUDIO in capabilities}" in request.query)
        val value = when (field) {
            "screenMirrorQuality" -> """{"mode":"SMOOTH","resolution":720}"""
            "screenMirrorControlEnabled" -> controlAllowed.toString()
            "requestScreenMirrorAudio" -> "false"
            "updateScreenMirrorQuality" -> {
                assertEquals("HD", JsonHelper.jsonDecodeFromElement<String>(request.variables.getValue("mode")))
                "true"
            }
            "startScreenMirror", "stopScreenMirror", "requestScreenMirrorKeyFrame" -> "true"
            else -> fail(field)
        }
        JsonHelper.jsonDecode<GraphqlResponse>("""{"data":{"$field":$value}}""")
    }, capabilities.toList()) {
        subscriptions++
        assertEquals(3, it.size)
        assertTrue(it.all { op -> op.query.startsWith("subscription") })
        events.receiveAsFlow()
    }

    private val session = sessionFor(Capability.MIRROR_AUDIO)

    @Test
    fun videoOnlyDeviceNeverRequestsAudio() = runTest {
        val viewer = sessionFor(Capability.SCREEN_MIRROR)
        val watcher = launch { viewer.watch() }
        running(false)
        running(true)
        viewer.toggleSound()
        assertFalse(viewer.sound)
        assertFalse(viewer.requestingAudio)
        assertEquals(listOf("startScreenMirror", "screenMirrorQuality"), calls)
        watcher.cancelAndJoin()
    }

    private suspend fun running(value: Boolean) {
        events.send(JsonHelper.jsonDecode("""{"data":{"screenMirrorState":{"running":$value}}}"""))
        yield()
    }

    @Test
    fun requiresAdvertisedCapability() {
        assertFalse(AppFeatureType.SCREEN_MIRROR.has(listOf(Capability.HARDWARE_CAMERA)))
        assertTrue(AppFeatureType.SCREEN_MIRROR.has(listOf(Capability.SCREEN_MIRROR)))
    }

    @Test
    fun startsOnceAndReleasesOnlyOwnedProjection() = runTest {
        val watcher = launch { session.watch() }
        running(false)
        assertFalse(session.active)
        running(true)
        assertTrue(session.active)
        assertFalse(session.controlling)
        assertFalse(session.sound)
        assertEquals(ScreenMirrorMode.SMOOTH, session.mode)
        delay(60_000)
        assertEquals(listOf("startScreenMirror", "screenMirrorQuality"), calls)
        assertEquals(1, subscriptions)
        watcher.cancelAndJoin()
        assertFalse(session.active)
        running(true)
        assertEquals(listOf("startScreenMirror", "screenMirrorQuality", "stopScreenMirror"), calls)
    }

    @Test
    fun joinsExistingProjectionAndChecksPermissionBeforeControl() = runTest {
        val watcher = launch { session.watch() }
        running(true)
        assertFalse(session.toggleControl())
        controlAllowed = true
        assertTrue(session.toggleControl())
        assertFalse(session.toggleControl())
        session.setMode(ScreenMirrorMode.HD)
        assertEquals(ScreenMirrorMode.HD, session.mode)
        session.toggleSound()
        assertFalse(session.sound)
        events.send(JsonHelper.jsonDecode("""{"data":{"screenMirrorAudioGranted":true}}"""))
        yield()
        assertTrue(session.sound)
        session.toggleSound()
        assertFalse(session.sound)
        session.toggleSound()
        assertTrue(session.sound)
        watcher.cancelAndJoin()
        assertEquals(listOf("screenMirrorQuality", "screenMirrorControlEnabled", "screenMirrorControlEnabled",
            "updateScreenMirrorQuality", "requestScreenMirrorAudio"), calls)
    }

    @Test
    fun declinedProjectionDoesNotRestart() = runTest {
        val watcher = launch { assertFailsWith<IllegalStateException> { session.watch() } }
        running(false)
        running(false)
        watcher.join()
        assertEquals(listOf("startScreenMirror"), calls)
        assertFalse(session.active)
    }

    @Test
    fun touchMatchesDesktopWireFormat() {
        assertContentEquals(byteArrayOf(0x54, 1, 0, 0, 1, 7, 0, -128, -1, -1, 0, 0), touchFrame(1, 7, .5f, 1.1f))
    }

    private fun pipe(input: okio.Buffer, beforeFrame: () -> Unit = {}) = object : VideoPipe {
        override val writer = 0
        override fun readFully(bytes: ByteArray, count: Int) {
            beforeFrame()
            if (input.exhausted()) throw CancellationException()
            assertEquals(count, input.read(bytes, 0, count))
        }
        override fun write(bytes: ByteArray) = fail("View only")
        override fun shutdown() = Unit
        override fun close() = Unit
    }

    @Test
    fun unavailableAudioOutputKeepsVideoPlaying() = runTest {
        val watcher = launch { session.watch() }
        running(true)
        session.toggleSound()
        events.send(JsonHelper.jsonDecode("""{"data":{"screenMirrorAudioGranted":true}}"""))
        events.send(JsonHelper.jsonDecode("""{"data":{"screenMirrorVideoCodec":{"annexB":"AQI="}}}"""))
        yield()
        assertTrue(session.sound)
        val input = okio.Buffer().writeInt(1).writeByte(0)
            .writeInt(16).writeByte(2).writeByte(0x56).writeByte(4).writeInt(0).writeLong(0).writeByte(42)
            .writeInt(16).writeByte(1).writeByte(0x56).writeByte(1).writeInt(0).writeLong(0).writeByte(7)
        var frames = 0
        assertFailsWith<CancellationException> {
            session.receive(pipe(input) { testScheduler.runCurrent() }, VideoDecoder { _, _ -> true },
                openAudio = { error("Missing audio output") }) { frames++ }
        }
        assertFalse(session.sound)
        assertFalse(session.audioSupported)
        assertEquals(1, frames)
        watcher.cancelAndJoin()
    }

    @Test
    fun lostReferenceRequestsOneKeyFrameAndSkipsDependentPictures() = runTest {
        val watcher = launch { session.watch() }
        running(true)
        events.send(JsonHelper.jsonDecode("""{"data":{"screenMirrorVideoCodec":{"annexB":"AQI="}}}"""))
        yield()
        val input = okio.Buffer().writeInt(1).writeByte(0)
        input.writeInt(16).writeByte(2).writeByte(0x56).writeByte(4).writeInt(0).writeLong(0).writeByte(42)
        for (id in listOf(1, 2, 5, 6, 7)) {
            val flags = if (id == 1 || id == 7) 1 else 0
            input.writeInt(16).writeByte(1).writeByte(0x56).writeByte(flags).writeInt(id).writeLong(0).writeByte(id)
        }
        val frames = mutableListOf<Int>()
        assertFailsWith<CancellationException> {
            session.receive(pipe(input), VideoDecoder { bytes, size -> frames += bytes[size - 1].toInt(); true }) {}
        }
        assertFalse(session.sound)
        session.toggleSound()
        assertTrue(session.sound)
        assertFalse("requestScreenMirrorAudio" in calls)
        watcher.cancelAndJoin()
        assertEquals(listOf(1, 2, 7), frames)
        assertEquals(2, calls.count { it == "requestScreenMirrorKeyFrame" })
    }
}
