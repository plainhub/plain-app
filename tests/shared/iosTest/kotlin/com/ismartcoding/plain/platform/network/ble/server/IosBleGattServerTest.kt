package com.ismartcoding.plain.platform.network.ble.server

import kotlinx.coroutines.CompletableDeferred
import platform.CoreBluetooth.CBMutableService
import platform.CoreBluetooth.CBPeripheralManager
import platform.CoreBluetooth.CBUUID
import platform.Foundation.NSMutableArray
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IosBleGattServerTest {
    private val serviceId = "706c6169-0123-4567-89ab-cdef01234567"

    private class Manager : CBPeripheralManager(null, null, null) {
        lateinit var added: CBMutableService
        var starts = 0

        override fun addService(service: CBMutableService) {
            added = service
        }

        override fun startAdvertising(advertisementData: Map<Any?, *>?) {
            starts++
        }
    }

    @Test
    fun currentManagerCallbackResumesPendingReply() {
        val manager = CBPeripheralManager(null, null)
        val server = IosBleGattServer { manager }
        server.start(serviceId, 1)
        val pending = CompletableDeferred<Unit>()
        server.pendingReady = pending
        server.onReadyToUpdateSubscribers(CBPeripheralManager(null, null))
        assertFalse(pending.isCompleted)
        val callback = NSMutableArray().apply { addObject(manager) }.objectAtIndex(0uL) as CBPeripheralManager
        server.onReadyToUpdateSubscribers(callback)
        assertTrue(pending.isCompleted)
    }

    @Test
    fun advertisesOnlyAfterTheCurrentServiceIsAdded() {
        val manager = Manager()
        val server = IosBleGattServer { manager }
        server.start(serviceId, 1)
        server.onPublished(manager, 128u, null)
        server.onServiceAdded(manager, CBMutableService(CBUUID.UUIDWithString(serviceId), true), null)
        assertEquals(0, manager.starts)
        val callback = NSMutableArray().apply { addObject(manager.added) }.objectAtIndex(0uL) as CBMutableService
        server.onServiceAdded(manager, callback, null)
        assertEquals(1, manager.starts)
    }
}
