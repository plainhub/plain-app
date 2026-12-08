package com.ismartcoding.plain.platform.network.ble.server

import com.ismartcoding.plain.platform.network.ble.RustBleAssembler
import com.ismartcoding.plain.platform.network.ble.RustBleEncoder
import com.ismartcoding.plain.platform.network.ble.RustBleWire
import com.ismartcoding.plain.platform.system.PlatformLock

/** One peer's GATT reassembly state. Assemble before acknowledging the ATT write. */
class BleFragmentSession(
    private val protocol: BleServerProtocol,
    private val address: String,
) {
    data class Message(val channel: String, val id: Int, val payload: ByteArray)
    private val lock = PlatformLock()
    private val assemblers = mutableMapOf<String, RustBleAssembler>()
    private var nearbyId: Int? = null
    private var closed = false

    fun assemble(channel: String, frame: ByteArray): Message? = lock.withLock {
        check(!closed) { "BLE fragment session closed" }
        val assembler = assemblers.getOrPut(channel) { RustBleAssembler() }
        val payload = assembler.push(frame) ?: return@withLock null
        val id = assembler.requestId
        if (channel == "nearby") nearbyId = id
        Message(channel, id, payload)
    }

    suspend fun respond(message: Message): Message =
        message.copy(payload = protocol.handle(address, message.channel, message.payload))

    fun nearbyNotification(body: ByteArray): Message? = lock.withLock {
        nearbyId?.let { Message("nearby", it, RustBleWire.nearby(body)) }
    }

    fun close() = lock.withLock {
        closed = true
        nearbyId = null
        assemblers.values.forEach { it.close() }
        assemblers.clear()
    }

    companion object {
        suspend fun send(message: Message, writeLimit: Int, notify: suspend (ByteArray) -> Boolean): Boolean {
            val encoder = RustBleEncoder(message.payload, message.id, writeLimit.coerceIn(8, 512))
            try {
                while (true) {
                    val frame = encoder.next() ?: return true
                    if (!notify(frame)) return false
                }
            } finally {
                encoder.close()
            }
        }
    }
}
