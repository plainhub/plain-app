package com.ismartcoding.plain.platform.system

import com.ismartcoding.plain.platform.network.BleAvailability
import kotlinx.coroutines.flow.MutableStateFlow
import platform.CoreBluetooth.CBManagerAuthorization
import platform.CoreBluetooth.CBManagerAuthorizationAllowedAlways
import platform.CoreBluetooth.CBManagerAuthorizationDenied
import platform.CoreBluetooth.CBManagerAuthorizationRestricted
import platform.CoreBluetooth.CBManagerState
import platform.CoreBluetooth.CBManagerStatePoweredOff
import platform.CoreBluetooth.CBManagerStatePoweredOn
import platform.CoreBluetooth.CBManagerStateUnauthorized
import platform.CoreBluetooth.CBManagerStateUnsupported

internal class IosBluetoothMonitor(authorization: CBManagerAuthorization, start: () -> Unit) {
    val availability = MutableStateFlow(BleAvailability.UNKNOWN)

    init {
        when (authorization) {
            CBManagerAuthorizationAllowedAlways -> start()
            CBManagerAuthorizationDenied, CBManagerAuthorizationRestricted -> availability.value = BleAvailability.PERMISSION_DENIED
        }
    }

    fun update(state: CBManagerState) {
        availability.value = when (state) {
            CBManagerStatePoweredOn -> BleAvailability.READY
            CBManagerStatePoweredOff -> BleAvailability.BLUETOOTH_OFF
            CBManagerStateUnauthorized -> BleAvailability.PERMISSION_DENIED
            CBManagerStateUnsupported -> BleAvailability.UNSUPPORTED
            else -> BleAvailability.UNKNOWN
        }
    }
}
