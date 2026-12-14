package com.ismartcoding.plain.platform.network

import com.ismartcoding.plain.platform.network.ble.client.BleScanner
import com.ismartcoding.plain.platform.network.ble.client.IosBleScanner
import com.ismartcoding.plain.platform.network.ble.server.BleGattServer
import com.ismartcoding.plain.platform.network.ble.server.IosBleGattServer
import kotlinx.coroutines.flow.StateFlow

actual fun bleAvailability(): BleAvailability = bleAvailabilityFlow.value

actual val bleAvailabilityFlow: StateFlow<BleAvailability> = IosBleScanner.monitor.availability

actual fun bleTransport(): BleTransport = IosBleTransport

object IosBleTransport : BleTransport {
    override fun createScanner(): BleScanner = IosBleScanner

    override fun createServer(): BleGattServer = IosBleGattServer()
}

actual fun canRequestBluetoothAccess(): Boolean = bleAvailability() == BleAvailability.UNKNOWN
