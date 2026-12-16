package com.ismartcoding.plain.ui.tools

import com.ismartcoding.plain.features.web.AccessFeature
import com.ismartcoding.plain.lib.JsonHelper
import com.ismartcoding.plain.ui.permissions.requestAccess
import com.ismartcoding.plain.platform.system.AppFeatureType
import com.ismartcoding.plain.platform.system.Capability
import com.ismartcoding.plain.platform.system.has
import com.ismartcoding.plain.rust.graphql.GraphqlClient
import com.ismartcoding.plain.rust.graphql.GraphqlResponse
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.*

class CameraSessionTest {
    @Test
    fun remotePermissionShowsGuidanceOnlyAfterRequestIsAccepted() = runTest {
        for (feature in listOf(AccessFeature.HARDWARE_CAMERA, AccessFeature.FILES)) {
            var sent = 0
            val api = GraphqlClient { request ->
                assertEquals(0, sent)
                assertEquals(feature.name, request.variables.getValue("feature").jsonPrimitive.content)
                JsonHelper.jsonDecode<GraphqlResponse>("""{"data":{"requestAccess":true}}""")
            }
            requestAccess(api, feature) { sent++ }
            assertEquals(1, sent)
        }
    }

    @Test
    fun stopIsAvailableImmediatelyAndCancelsBeforeFirstFrame() = runTest {
        val capture = CameraCapture { fail("Cancelled recording should not save") }
        assertTrue(capture.shutter(video = true))
        assertTrue(capture.stage.value.showStop)
        assertFalse(capture.shutter(video = true))
        assertFalse(capture.stage.value.showStop)
        capture.frame(this, byteArrayOf(), 0, 0)
        assertEquals(CaptureStage.IDLE, capture.stage.value)
        assertTrue(capture.shutter(video = true))
        assertTrue(CaptureStage.RECORDING.showStop)
    }

    @Test
    fun readsNativeLengthAndRejectsInvalidRotationOrOversizedFrames() {
        assertEquals(511, cameraFrameSize(byteArrayOf(0, 0, 1, -1, 3)))
        assertFailsWith<IllegalArgumentException> { cameraFrameSize(byteArrayOf(0, 0, 0, 1, 4)) }
        assertFailsWith<IllegalArgumentException> { cameraFrameSize(byteArrayOf(0, 16, 0, 1, 0)) }
        assertFailsWith<IllegalArgumentException> { cameraFrameSize(ByteArray(5)) }
    }

    @Test
    fun convertsMixedStartCodesAndSeparatesCodecConfiguration() {
        val bytes = byteArrayOf(0, 0, 0, 1, 103, 42, 0, 0, 1, 104, 7, 0, 0, 1, 101, 0, 0, 3, 1, 12)
        val output = ByteArray(32)
        val sets = mutableMapOf<Int, ByteArray>()
        val size = com.ismartcoding.plain.lib.screenmirror.H264AnnexB.toAvcc(bytes, bytes.size - 1, output) { type, data ->
            sets[type] = data
        }
        assertContentEquals(byteArrayOf(103, 42), sets[7])
        assertContentEquals(byteArrayOf(104, 7), sets[8])
        assertContentEquals(byteArrayOf(0, 0, 0, 5, 101, 0, 0, 3, 1), output.copyOf(size))
    }

    @Test
    fun cameraRequiresRemoteHardwareSupport() {
        assertFalse(AppFeatureType.CAMERA.has(listOf(Capability.HARDWARE_MICROPHONE)))
        assertTrue(AppFeatureType.CAMERA.has(listOf(Capability.HARDWARE_CAMERA)))
    }

    @Test
    fun cameraOperationsSendOnlyTheirOwnArguments() = runTest {
        val session = "mine"
        val camera = CameraApi(GraphqlClient { request ->
            val field = listOf("cameraControls", "requestCameraKeyFrame", "setCameraZoom", "setCameraTorch")
                .single { "$it(" in request.query }
            val expected = mapOf("id" to "mine") + when (field) {
                "cameraControls", "requestCameraKeyFrame" -> emptyMap()
                "setCameraZoom" -> mapOf("zoom" to "50")
                "setCameraTorch" -> mapOf("enabled" to "true")
                else -> error(field)
            }
            assertEquals(expected, request.variables.mapValues { it.value.jsonPrimitive.content })
            assertFalse("facing:" in request.query)
            val reply = if (field == "requestCameraKeyFrame") "true"
                else """{"facing":"BACK","availableFacings":["BACK"],"minZoomPercent":50,"maxZoomPercent":500,"zoomPercent":50,"torchAvailable":true,"torch":true}"""
            JsonHelper.jsonDecode<GraphqlResponse>("""{"data":{"$field":$reply}}""")
        })
        val controls = camera.controls(session)
        assertNull(controls.otherFacing)
        assertEquals(50, controls.minZoomPercent)
        assertEquals(50, camera.setZoom(session, 50).zoomPercent)
        assertTrue(camera.setTorch(session, true).torch)
        assertTrue(camera.requestKeyFrame(session))
    }

    @Test
    fun zoomStopsFollowLensRange() {
        assertEquals(listOf(50, 100, 200, 300, 500), cameraZoomStops(50, 800))
        assertEquals(listOf(100, 150), cameraZoomStops(100, 150))
        assertEquals(listOf(100), cameraZoomStops(100, 100))
    }

    @Test
    fun shutterIgnoresExtraTapsDuringSaveAndStartup() {
        val capture = CameraCapture {}
        assertTrue(capture.shutter(video = true))
        assertFalse(capture.shutter(video = false))
        assertEquals(CaptureStage.STARTING, capture.stage.value)
        capture.stage.value = CaptureStage.RECORDING
        assertFalse(capture.shutter(video = true))
        assertEquals(CaptureStage.STOPPING, capture.stage.value)
        capture.stage.value = CaptureStage.SAVING
        assertFalse(capture.shutter(video = false))
        assertEquals(CaptureStage.SAVING, capture.stage.value)
    }

    @Test
    fun controlsOnlyTheReservedSessionAndStopsAfterDecoderFailure() = runTest {
        var stopped = false
        val camera = CameraApi(GraphqlClient { request ->
            val result = when {
                "startHardwareSession(type: CAMERA)" in request.query -> """{"startHardwareSession":{"id":"mine"}}"""
                "cameraControls" in request.query -> """{"cameraControls":{"facing":"BACK","availableFacings":["BACK","FRONT"],"minZoomPercent":50,"maxZoomPercent":500,"zoomPercent":100,"torchAvailable":true,"torch":false}}"""
                "setCameraFacing" in request.query -> {
                    assertEquals("mine", request.variables.getValue("id").jsonPrimitive.content)
                    assertEquals("FRONT", request.variables.getValue("facing").jsonPrimitive.content)
                    """{"setCameraFacing":{"facing":"FRONT","availableFacings":["BACK","FRONT"],"minZoomPercent":100,"maxZoomPercent":200,"zoomPercent":100,"torchAvailable":false,"torch":false}}"""
                }
                "stopHardwareSession" in request.query -> {
                    assertEquals("mine", request.variables.getValue("id").jsonPrimitive.content)
                    stopped = true
                    """{"stopHardwareSession":true}"""
                }
                else -> error(request.query)
            }
            JsonHelper.jsonDecode<GraphqlResponse>("""{"data":$result}""")
        })
        val failure = assertFailsWith<IllegalStateException> {
            camera.watch { id ->
                val current = camera.controls(id)
                val switched = camera.switch(id, checkNotNull(current.otherFacing))
                assertEquals("FRONT", switched.facing)
                assertEquals("BACK", switched.otherFacing)
                assertFalse(switched.torchAvailable)
                assertEquals(200, switched.maxZoomPercent)
                error("decoder failed")
            }
        }
        assertEquals("decoder failed", failure.message)
        assertTrue(stopped)
    }

    @Test
    fun closingWhileStartingStillReleasesTheReservation() = runTest {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var stopped = false
        val camera = CameraApi(GraphqlClient { request ->
            if ("startHardwareSession" in request.query) {
                started.complete(Unit)
                release.await()
                JsonHelper.jsonDecode<GraphqlResponse>("""{"data":{"startHardwareSession":{"id":"mine"}}}""")
            } else {
                assertTrue("stopHardwareSession" in request.query)
                stopped = true
                JsonHelper.jsonDecode<GraphqlResponse>("""{"data":{"stopHardwareSession":true}}""")
            }
        })
        val watch = launch { camera.watch { fail("Page already closed") } }
        started.await()
        watch.cancel()
        release.complete(Unit)
        watch.cancelAndJoin()
        assertTrue(stopped)
    }

    @Test
    fun deniedStartNeverOpensTheStreamOrStopsAnotherSession() = runTest {
        var calls = 0
        val camera = CameraApi(GraphqlClient { calls++; error("denied") })
        assertFailsWith<IllegalStateException> { camera.watch { fail("denied") } }
        assertEquals(1, calls)
    }
}
