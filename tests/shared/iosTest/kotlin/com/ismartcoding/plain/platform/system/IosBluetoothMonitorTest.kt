package com.ismartcoding.plain.platform.system

import com.ismartcoding.plain.platform.network.BleAvailability
import platform.CoreBluetooth.CBManagerAuthorizationAllowedAlways
import platform.CoreBluetooth.CBManagerAuthorizationDenied
import platform.CoreBluetooth.CBManagerAuthorizationNotDetermined
import platform.CoreBluetooth.CBManagerAuthorizationRestricted
import platform.CoreBluetooth.CBManagerStatePoweredOff
import platform.CoreBluetooth.CBManagerStatePoweredOn
import kotlin.test.Test
import kotlin.test.assertEquals

class IosBluetoothMonitorTest {
    @Test
    fun authorizedLaunchObservesRadioBeforeNearbyStartsScanning() {
        var starts = 0
        val monitor = IosBluetoothMonitor(CBManagerAuthorizationAllowedAlways) { starts++ }
        assertEquals(1, starts)
        assertEquals(BleAvailability.UNKNOWN, monitor.availability.value)
        monitor.update(CBManagerStatePoweredOff)
        assertEquals(BleAvailability.BLUETOOTH_OFF, monitor.availability.value)
        monitor.update(CBManagerStatePoweredOn)
        assertEquals(BleAvailability.READY, monitor.availability.value)
        assertEquals(1, starts)
    }

    @Test
    fun launchDoesNotPromptForBluetoothAccess() {
        val initial = IosBluetoothMonitor(CBManagerAuthorizationNotDetermined) { error("Unexpected prompt") }
        assertEquals(BleAvailability.UNKNOWN, initial.availability.value)
        for (authorization in listOf(CBManagerAuthorizationDenied, CBManagerAuthorizationRestricted)) {
            val denied = IosBluetoothMonitor(authorization) { error("Unexpected manager") }
            assertEquals(BleAvailability.PERMISSION_DENIED, denied.availability.value)
        }
    }
}
