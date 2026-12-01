package com.ismartcoding.plain.platform.network.ble.client

import android.bluetooth.le.ScanCallback
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

class AndroidScanResultsTest {
    @Test
    fun failedRegistrationClosesTheScanAndReleasesItsCallback() = runTest {
        var started: ScanCallback? = null
        var stopped: ScanCallback? = null
        val error = assertFailsWith<IllegalStateException> {
            androidScanResults(start = {
                started = it
                it.onScanFailed(ScanCallback.SCAN_FAILED_APPLICATION_REGISTRATION_FAILED)
            }, stop = { stopped = it }).first()
        }
        assertEquals("Bluetooth LE scan failed (Android error 2)", error.message)
        assertSame(started, stopped)
    }
}
