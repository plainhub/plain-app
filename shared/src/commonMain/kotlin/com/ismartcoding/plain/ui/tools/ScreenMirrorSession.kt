package com.ismartcoding.plain.ui.tools

import androidx.compose.runtime.*
import com.ismartcoding.plain.features.screenmirror.*
import com.ismartcoding.plain.lib.JsonHelper
import com.ismartcoding.plain.lib.logcat.LogCat
import com.ismartcoding.plain.lib.screenmirror.VideoPacket
import com.ismartcoding.plain.models.ScreenMirrorQuality
import com.ismartcoding.plain.models.ScreenMirrorState
import com.ismartcoding.plain.models.ScreenMirrorVideoCodec
import com.ismartcoding.plain.platform.system.Capability
import com.ismartcoding.plain.lib.screenmirror.H264AnnexB
import kotlinx.coroutines.channels.BufferOverflow
import com.ismartcoding.plain.rust.graphql.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable
import kotlin.io.encoding.Base64
import kotlin.math.roundToInt

internal const val MIRROR_FRAME_LIMIT = 4 * 1024 * 1024

@Serializable
private data class MirrorControl(val input: ScreenMirrorControlInput, val type: String = "screenMirrorControl")

internal interface MirrorAudio : AutoCloseable {
    fun play(bytes: ByteArray)
}

internal expect fun openMirrorAudio(): MirrorAudio

internal class ScreenMirrorSession(
    private val api: GraphqlClient,
    capabilities: Collection<Capability>,
    private val subscribe: (List<GraphqlOperation>) -> Flow<GraphqlResponse>,
) {
    var audioSupported by mutableStateOf(Capability.MIRROR_AUDIO in capabilities)
        private set
    private val audioPackets = Channel<ByteArray?>(4, BufferOverflow.DROP_OLDEST)
    @kotlin.concurrent.Volatile private var audioReady = false
    var active by mutableStateOf(false)
        private set
    var controlling by mutableStateOf(false)
        private set
    var mode by mutableStateOf(ScreenMirrorMode.HD)
        private set
    var sound by mutableStateOf(false)
        private set
    var requestingAudio by mutableStateOf(false)
        private set
    private val controls = Channel<ByteArray>(Channel.BUFFERED)
    private val config = MutableStateFlow<ByteArray?>(null)

    suspend fun watch() {
        val state = GraphqlRequest<ScreenMirrorState>("subscription { screenMirrorState { running } }", field = "screenMirrorState")
        val codec = GraphqlRequest<ScreenMirrorVideoCodec?>("subscription { screenMirrorVideoCodec { annexB } }", field = "screenMirrorVideoCodec")
        val audio = GraphqlRequest<Boolean>("subscription { screenMirrorAudioGranted }", field = "screenMirrorAudioGranted")
        var owned = false
        try {
            subscribe(listOf(state.operation, codec.operation, audio.operation)).collect { response ->
                val data = checkNotNull(response.data)
                when {
                    state.field in data -> {
                        if (state.decode(data).running) {
                            mode = api.execute(GraphqlRequest<ScreenMirrorQuality>(
                                "query { screenMirrorQuality { mode resolution } }", field = "screenMirrorQuality",
                            )).mode
                            active = true
                        } else if (active || owned) {
                            owned = false
                            error("Screen sharing stopped")
                        } else {
                            withContext(NonCancellable) {
                                owned = api.execute(GraphqlRequest("mutation { startScreenMirror(audio: $audioSupported) }", field = "startScreenMirror"))
                                check(owned)
                            }
                        }
                    }
                    codec.field in data -> config.value = codec.decode(data)?.let { Base64.decode(it.annexB) }
                    audio.field in data && requestingAudio -> {
                        audioReady = audio.decode(data)
                        sound = audioReady
                        requestingAudio = false
                    }
                }
            }
            error("Screen subscription closed")
        } finally {
            active = false
            controlling = false
            if (owned) withContext(NonCancellable) {
                check(api.execute(GraphqlRequest<Boolean>("mutation { stopScreenMirror }", field = "stopScreenMirror")))
            }
        }
    }

    suspend fun setMode(value: ScreenMirrorMode) {
        check(api.execute(GraphqlRequest<Boolean>(
            $$"mutation($mode: ScreenMirrorMode!) { updateScreenMirrorQuality(mode: $mode) }",
            mapOf(variable("mode", value)), field = "updateScreenMirrorQuality",
        )))
        mode = value
    }

    suspend fun toggleSound() {
        if (!audioSupported || requestingAudio) return
        if (audioReady) {
            sound = !sound
            if (!sound) audioPackets.trySend(null)
        } else {
            requestingAudio = true
            try {
                if (api.execute(GraphqlRequest<Boolean>("mutation { requestScreenMirrorAudio }", field = "requestScreenMirrorAudio"))) {
                    audioReady = true
                    sound = true
                    requestingAudio = false
                }
            } catch (e: Exception) {
                requestingAudio = false
                throw e
            }
        }
    }

    suspend fun toggleControl(): Boolean {
        controlling = !controlling && active && api.execute(GraphqlRequest<Boolean>(
            "query { screenMirrorControlEnabled }", field = "screenMirrorControlEnabled",
        ))
        return controlling
    }

    suspend fun useAccessibility() {
        check(api.execute(GraphqlRequest<Boolean>("mutation { openAccessibilitySettings }", field = "openAccessibilitySettings")))
    }

    fun navigate(action: ScreenMirrorControlAction) =
        send(JsonHelper.jsonEncode(MirrorControl(ScreenMirrorControlInput(action))).encodeToByteArray())

    fun send(bytes: ByteArray) {
        if (!active || !controlling) return
        if (controls.trySend(bytes).isFailure) controls.close(IllegalStateException("Screen controls congested"))
    }

    suspend fun play(peer: String, decoder: VideoDecoder, rendered: () -> Unit) = receiveVideo(peer, null) { pipe ->
        receive(pipe, decoder, rendered = rendered)
    }

    private suspend fun requestKeyFrame() {
        check(api.execute(GraphqlRequest<Boolean>("mutation { requestScreenMirrorKeyFrame }", field = "requestScreenMirrorKeyFrame")))
    }

    internal suspend fun receive(
        pipe: VideoPipe,
        decoder: VideoDecoder,
        openAudio: () -> MirrorAudio = ::openMirrorAudio,
        rendered: () -> Unit,
    ) = coroutineScope {
        val header = ByteArray(5 + VideoPacket.HEADER_SIZE)
        val packet = ByteArray(MIRROR_FRAME_LIMIT)
        pipe.readFully(header, 5)
        check(videoFrameSize(header, 1) == 1 && header[4].toInt() == 0)
        launch {
            for (bytes in controls) pipe.write(byteArrayOf((bytes.size ushr 8).toByte(), bytes.size.toByte()) + bytes)
        }
        launch {
            var audio: MirrorAudio? = null
            try {
                for (sample in audioPackets) {
                    if (sample == null) {
                        audio?.close()
                        audio = null
                    } else {
                        if (audio == null) audio = openAudio()
                        audio.play(sample)
                    }
                }
            } catch (error: Exception) {
                currentCoroutineContext().ensureActive()
                sound = false
                audioSupported = false
                LogCat.e("Screen audio playback failed", error)
            } finally {
                audio?.close()
            }
        }
        var current: ByteArray? = null
        var expected: Int? = null
        launch(start = CoroutineStart.UNDISPATCHED) {
            config.collect { if (it != null) requestKeyFrame() }
        }
        while (isActive) {
            pipe.readFully(header, header.size)
            val length = videoFrameSize(header, packet.size) - VideoPacket.HEADER_SIZE - 1
            require(length > 0 && header[5] == VideoPacket.MAGIC)
            pipe.readFully(packet, length)
            when (header[4].toInt()) {
                2 -> {
                    audioReady = true
                    if (sound) audioPackets.trySend(packet.copyOf(length))
                }
                1 -> {
                    val next = config.value ?: continue
                    val key = header[6].toInt() and VideoPacket.FLAG_KEY_FRAME.toInt() != 0
                    val id = H264AnnexB.readUInt32BE(header, 7)
                    if (!key && (current !== next || expected == null)) continue
                    if (!key && id != expected) {
                        expected = null
                        launch(start = CoroutineStart.UNDISPATCHED) { requestKeyFrame() }
                        continue
                    }
                    var size = length
                    if (key && (current !== next || expected != id)) {
                        size += next.size
                        require(size <= packet.size)
                        packet.copyInto(packet, next.size, 0, length)
                        next.copyInto(packet)
                        current = next
                    }
                    expected = id + 1
                    if (decoder.submit(packet, size)) rendered()
                }
                else -> error("Unexpected screen packet")
            }
        }
    }
}

internal fun touchFrame(action: Int, pointer: Int, x: Float, y: Float): ByteArray {
    val horizontal = (x.coerceIn(0f, 1f) * 65535).roundToInt()
    val vertical = (y.coerceIn(0f, 1f) * 65535).roundToInt()
    return byteArrayOf(0x54, 1, 0, 0, action.toByte(), pointer.toByte(),
        horizontal.toByte(), (horizontal ushr 8).toByte(), vertical.toByte(), (vertical ushr 8).toByte(), 0, 0)
}
