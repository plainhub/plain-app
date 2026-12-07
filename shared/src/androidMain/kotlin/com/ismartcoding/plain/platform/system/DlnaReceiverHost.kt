package com.ismartcoding.plain.platform.system

import com.ismartcoding.plain.HttpServerManager
import com.ismartcoding.plain.Prefs
import com.ismartcoding.plain.features.dlna.DlnaRendererState
import com.ismartcoding.plain.features.settings.ServiceState
import com.ismartcoding.plain.lib.coIO
import com.ismartcoding.plain.rust.host.network.MdnsMulticastHost
import com.ismartcoding.plain.rust.native.RustNativeBindings
import com.ismartcoding.plain.rust.native.nativeValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.combine
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonPrimitive

internal object DlnaReceiverHost {
    private val lock = Any()

    fun observe() = coIO {
        combine(Prefs.dlna, HttpServerManager.httpStatusUpdates) { _, _ -> Unit }.collect {
            try {
                DlnaRendererState.apply(nativeValue(reconcile()))
            } catch (canceled: CancellationException) {
                throw canceled
            } catch (error: Exception) {
                DlnaRendererState.reportStartError(error)
            }
        }
    }

    fun reconcile(): String = synchronized(lock) {
        val enabled = Prefs.dlna.value && HttpServerManager.httpServerState.value == ServiceState.STARTED
        if (enabled) {
            check(MdnsMulticastHost.setDlnaReceiverActive(true)) { "Multicast permission unavailable" }
        }
        var running = false
        try {
            val reply = RustNativeBindings.reconcileDlnaReceiver(enabled)
            running = nativeValue<JsonObject>(reply).getValue("isRunning").jsonPrimitive.boolean
            reply
        } finally {
            if (!running) MdnsMulticastHost.setDlnaReceiverActive(false)
        }
    }
}
