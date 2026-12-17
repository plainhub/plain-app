package com.ismartcoding.plain

import com.ismartcoding.plain.features.settings.ServiceState
import com.ismartcoding.plain.i18n.Res
import com.ismartcoding.plain.i18n.http_server_failed
import com.ismartcoding.plain.lib.coIO
import com.ismartcoding.plain.lib.logcat.LogCat
import com.ismartcoding.plain.rust.RustHttpStatus
import com.ismartcoding.plain.rust.native.RustNativeApi
import com.ismartcoding.plain.ui.i18n.LocaleHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

object HttpServerManager {
    private val serviceChange = Mutex()
    private val appOpen = Mutex()
    private var appOpened = false
    val httpServerState = MutableStateFlow(ServiceState.STARTING)
    // A listener can restart and still report STARTED.
    private val statusUpdates = MutableSharedFlow<ServiceState>(replay = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    internal val httpStatusUpdates = statusUpdates.asSharedFlow()
    val httpServerError = MutableStateFlow("")
    val httpServerResourcesError = MutableStateFlow("")
    val foregroundServiceError = MutableStateFlow("")

    private suspend fun setHttpServerError(detail: String) {
        LogCat.e("HTTP server failed: $detail")
        httpServerError.value = detail.ifEmpty { LocaleHelper.getStringAsync(Res.string.http_server_failed) }
    }

    internal suspend fun applyHttpServerStatus(status: RustHttpStatus) {
        httpServerState.value = status.state
        statusUpdates.tryEmit(status.state)
        if (status.state == ServiceState.ERROR || status.message.isNotEmpty()) setHttpServerError(status.message)
        else httpServerError.value = ""
    }

    /** Starts HTTP the first time the app is opened in this process. A later stop stays in effect. */
    suspend fun startOnAppOpen() = appOpen.withLock {
        if (appOpened) return@withLock
        awaitInitialStatus()
        appOpened = true
        if (httpServerState.value != ServiceState.STARTED) configure(true)
    }

    internal suspend fun awaitInitialStatus() {
        httpStatusUpdates.first()
    }

    fun restartHttpServer() {
        coIO {
            if (httpServerState.value != ServiceState.STOPPED) configure(true)
        }
    }

    internal suspend fun configure(
        running: Boolean,
        execute: suspend (Boolean) -> Boolean = RustNativeApi::configureHttpServer,
    ): Boolean {
        if (!serviceChange.tryLock()) return false
        return try {
            val previous = httpServerState.value
            if (previous.isProcessing()) return false
            if (!running && previous != ServiceState.STARTED) return true
            execute(running).also { succeeded ->
                if (succeeded) httpServerState.compareAndSet(previous, if (running) ServiceState.STARTED else ServiceState.STOPPED)
            }
        } catch (canceled: CancellationException) {
            throw canceled
        } catch (error: Exception) {
            LogCat.e("Change HTTP service state", error)
            httpServerError.value = error.message.orEmpty().ifEmpty { error.toString() }
            false
        } finally {
            serviceChange.unlock()
        }
    }
}
