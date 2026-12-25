package com.ismartcoding.plain.platform.network.ble

import com.ismartcoding.plain.lib.JsonHelper
import com.ismartcoding.plain.platform.network.ble.client.BleDeviceApi
import com.ismartcoding.plain.helpers.Base64Lenient
import com.ismartcoding.plain.platform.system.PlatformLock
import com.ismartcoding.plain.platform.network.bleTransport
import com.ismartcoding.plain.platform.network.isBleReady
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

object PeerBleExchange {
    @Serializable
    private data class Reply(val response: String, val connectionId: String? = null)

    private val lock = PlatformLock()
    private val mutexes = mutableMapOf<String, Mutex>()

    suspend fun exchange(params: JsonObject): JsonElement {
        val input = JsonHelper.jsonDecodeFromElement<ExchangeRequest>(params)
        val clientId = input.clientId
        val requested = input.confirmConnection
        if (requested != null) {
            check(input.request.isEmpty() && input.connectionId == null) { "Invalid BLE confirmation" }
            L2capSessions.confirm(requested, clientId)
            return JsonHelper.jsonEncodeToElement(Reply(""))
        }
        check(isBleReady()) { "BLE not ready" }
        val request = Base64Lenient.decode(input.request)
        val mutex = lock.withLock { mutexes.getOrPut(clientId) { Mutex() } }
        return mutex.withLock {
            fun reply(session: L2capSession, response: ByteArray) = JsonHelper.jsonEncodeToElement(
                Reply(Base64Lenient.encode(response), session.connectionId.takeIf { session.isDuplex })
            )
            val existing = input.connectionId?.let { L2capSessions.bound(it, clientId) }
                ?: L2capSessions.find(clientId)
            if (existing != null) {
                return@withLock reply(existing, existing.exchange(request))
            }
            val scanner = bleTransport().createScanner()
            val client = scanner.createClient(clientId)
                ?: withTimeoutOrNull(10_000) {
                    scanner.scan(clientId).first { it.id == clientId }
                    scanner.createClient(clientId)
                }
                ?: error("BLE device not found")
            val api = BleDeviceApi(client)
            scanner.pauseScan()
            try {
                check(api.ensureConnected()) { "BLE connect failed" }
                val transport = client.openTransport()
                if (transport is BleL2capRawLink) {
                    val session = L2capSession(transport, accepted = false, expectedPeer = clientId, onClose = client::disconnect)
                    return@withLock reply(session, session.exchange(request))
                }
                val response = api.exchange(BleUuids.HTTP, request, transport = transport)
                JsonHelper.jsonEncodeToElement(Reply(Base64Lenient.encode(response)))
            } catch (error: Throwable) {
                client.disconnect()
                throw error
            } finally {
                scanner.resumeScan()
            }
        }

    }
}

@Serializable
private data class ExchangeRequest(val clientId: String, val request: String, val confirmConnection: String? = null, val connectionId: String? = null)
