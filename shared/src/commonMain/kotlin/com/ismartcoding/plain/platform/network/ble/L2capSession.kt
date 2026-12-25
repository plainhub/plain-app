package com.ismartcoding.plain.platform.network.ble

import com.ismartcoding.plain.platform.network.ble.server.BleServerProtocol
import com.ismartcoding.plain.platform.system.PlatformLock
import com.ismartcoding.plain.rust.native.RustNativeApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * One reader and serialized writer for an actual L2CAP socket.
 * Rust validates framing, request IDs, and allowed peer scope; Core authenticates requests.
 */
@OptIn(ExperimentalUuidApi::class)
class L2capSession(
    private val link: BleL2capRawLink,
    private val accepted: Boolean,
    val expectedPeer: String? = null,
    private val protocol: BleServerProtocol = BleServerProtocol(),
    private val onClose: () -> Unit = {},
) {
    val connectionId = Uuid.random().toString()
    private val lock = PlatformLock()
    private val writeLock = Mutex()
    private val decoder = BleStream.Decoder()
    private val legacy = Channel<BleStream.Frame.Legacy>(16)
    private val pending = mutableMapOf<Int, CompletableDeferred<ByteArray>>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var closed = false
    private var duplex = false
    private var negotiated = false
    private var nearbyReady = false
    private var verified: String? = null
    val verifiedPeer: String? get() = lock.withLock { verified }
    val isOpen: Boolean get() = lock.withLock { !closed } && link.isOpen
    val isDuplex: Boolean get() = lock.withLock { duplex }

    private val reader = scope.launch(start = CoroutineStart.LAZY) {
        try {
            while (true) {
                val bytes = link.readChunk() ?: break
                for (frame in decoder.pushFrames(bytes)) {
                    when (frame) {
                        is BleStream.Frame.Legacy -> {
                            check(!isDuplex) { "Legacy frame on duplex socket" }
                            if (accepted) {
                                if (frame.channel == BleUuids.NEARBY) lock.withLock { nearbyReady = true }
                                val reply = protocol.handle(link.remoteAddress, BleStream.name(frame.channel), frame.payload)
                                writeLock.withLock { write(BleStream.encode(frame.channel, reply)) }
                            } else legacy.send(frame)
                        }
                        is BleStream.Frame.Duplex -> {
                            lock.withLock {
                                check(duplex || accepted) { "Unexpected duplex response" }
                                duplex = true
                                negotiated = true
                            }
                            if (frame.response) {
                                lock.withLock { pending.remove(frame.id) }?.complete(frame.payload)
                            } else {
                                scope.launch {
                                    try {
                                        val incoming = RustNativeApi.bleIncomingVerified(
                                            link.remoteAddress, "http", frame.payload,
                                        )
                                        incoming.authenticatedPeerId?.let(::bindVerified)
                                        writeLock.withLock { write(decoder.reply(frame.id, incoming.response)) }
                                    } catch (canceled: CancellationException) {
                                        throw canceled
                                    } catch (_: Exception) {
                                        close()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } finally {
            close()
        }
    }

    init {
        expectedPeer?.let(decoder::expectPeer)
        L2capSessions.register(this)
        reader.start()
    }

    suspend fun awaitClosed() = reader.join()

    internal fun bindVerified(peer: String) = lock.withLock {
        check(!closed && duplex && link.isOpen) { "BLE session closed" }
        decoder.bindPeer(peer)
        verified = peer
    }

    private suspend fun write(bytes: ByteArray) {
        check(isOpen && link.writeRaw(bytes)) { "BLE socket write failed" }
    }

    private suspend fun legacyExchange(channel: Int, payload: ByteArray): ByteArray {
        writeLock.withLock { write(BleStream.encode(channel, payload)) }
        return withTimeout(120_000) {
            while (true) {
                val frame = legacy.receive()
                if (frame.channel == channel) return@withTimeout frame.payload
            }
            error("BLE link closed")
        }
    }

    private suspend fun negotiate(request: ByteArray) {
        if (lock.withLock { negotiated }) return
        val payload = legacyExchange(BleUuids.NEARBY, RustBleWire.nearby("DISCOVER:".encodeToByteArray()))
        val reply = Json.parseToJsonElement(RustBleWire.nearbyBody(payload).decodeToString()).jsonObject
        // Discovery establishes framing compatibility only, not authenticated identity.
        val upgraded = reply["id"]?.jsonPrimitive?.content == expectedPeer &&
            reply["bleStreamVersion"]?.jsonPrimitive?.intOrNull == BleStream.STREAM_VERSION &&
            decoder.canRequest(request)
        lock.withLock {
            duplex = upgraded
            negotiated = true
        }
    }

    suspend fun exchange(payload: ByteArray): ByteArray {
        try {
            if (!accepted) negotiate(payload)
            if (!isDuplex) {
                check(!accepted) { "Legacy inbound connection cannot initiate requests" }
                return legacyExchange(BleUuids.HTTP, payload)
            }
            val response = CompletableDeferred<ByteArray>()
            var id: Int? = null
            var written = false
            try {
                writeLock.withLock {
                    val (exchangeId, wire) = decoder.request(payload)
                    id = exchangeId
                    lock.withLock { pending[exchangeId] = response }
                    write(wire)
                    written = true
                }
                return withTimeout(120_000) { response.await() }
            } finally {
                id?.let { exchangeId ->
                    lock.withLock { pending.remove(exchangeId) }
                    decoder.cancel(exchangeId)
                    if (!written) close()
                }
            }
        } catch (error: CancellationException) {
            if (!isDuplex) close()
            throw error
        } catch (error: Exception) {
            close()
            throw error
        }
    }

    fun nearbyNotification(body: ByteArray): Boolean {
        if (!lock.withLock { accepted && nearbyReady && !duplex && !closed }) return false
        scope.launch {
            try {
                writeLock.withLock { write(BleStream.encode(BleUuids.NEARBY, RustBleWire.nearby(body))) }
            } catch (_: Exception) {
                close()
            }
        }
        return true
    }

    fun close() {
        val waiters = lock.withLock {
            if (closed) return@withLock null
            closed = true
            pending.values.toList().also { pending.clear() }
        } ?: return
        L2capSessions.remove(this)
        waiters.forEach { it.completeExceptionally(IllegalStateException("BLE link closed")) }
        legacy.close()
        decoder.close()
        link.close()
        onClose()
        scope.cancel()
    }
}

internal object L2capSessions {
    private val lock = PlatformLock()
    private val sessions = linkedMapOf<String, L2capSession>()

    fun register(session: L2capSession) = lock.withLock {
        sessions[session.connectionId] = session
    }

    fun remove(session: L2capSession) = lock.withLock {
        if (sessions[session.connectionId] === session) sessions.remove(session.connectionId)
        Unit
    }

    fun find(peer: String): L2capSession? {
        val snapshot = lock.withLock { sessions.values.toList() }
        return snapshot.firstOrNull { it.isOpen && it.verifiedPeer == peer }
            ?: snapshot.firstOrNull { it.isOpen && it.expectedPeer == peer && it.verifiedPeer == null }
    }

    fun bound(connectionId: String, peer: String): L2capSession {
        val session = lock.withLock { sessions[connectionId] } ?: error("BLE session replaced")
        check(session.verifiedPeer == peer && session.isOpen && session.isDuplex) { "BLE session peer mismatch" }
        return session
    }

    fun confirm(connectionId: String, peer: String) {
        val session = lock.withLock { sessions[connectionId] } ?: error("BLE session replaced")
        check((session.expectedPeer == peer || session.verifiedPeer == peer) && session.isOpen) { "BLE session peer mismatch" }
        session.bindVerified(peer)
    }

    fun closeAll() {
        val snapshot = lock.withLock { sessions.values.toList() }
        snapshot.forEach { it.close() }
    }
}
