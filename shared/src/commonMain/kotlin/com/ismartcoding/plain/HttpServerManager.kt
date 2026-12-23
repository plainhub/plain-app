package com.ismartcoding.plain

import com.ismartcoding.plain.features.settings.ServiceState
import com.ismartcoding.plain.i18n.Res
import com.ismartcoding.plain.i18n.http_server_failed
import com.ismartcoding.plain.lib.coIO
import com.ismartcoding.plain.lib.logcat.LogCat
import com.ismartcoding.plain.preferences.PrefKeys
import com.ismartcoding.plain.rust.RustHttpStatus
import com.ismartcoding.plain.rust.native.RustNativeApi
import com.ismartcoding.plain.ui.i18n.LocaleHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

object HttpServerManager {
    private val serviceChange = Mutex()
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

    suspend fun startOnAppOpen() {
        awaitInitialStatus()
        startConfigured()
    }

    internal suspend fun awaitInitialStatus() {
        httpStatusUpdates.first()
    }

    fun restartHttpServer() {
        coIO { startConfigured(restart = true) }
    }

    internal suspend fun changePort(isHttps: Boolean, port: Int): Boolean =
        startConfigured(restart = true) {
            if (isHttps) RustNativeApi.configureHttpServer(true, https = port)
            else RustNativeApi.configureHttpServer(true, http = port)
        }

    internal suspend fun configure(
        running: Boolean,
        isEnabled: () -> Boolean = { Prefs.httpServerEnabled.value },
        persist: suspend (Boolean) -> Unit = { Prefs.set(PrefKeys.HTTP_SERVER_ENABLED, it) },
        execute: suspend (Boolean) -> Boolean = { RustNativeApi.configureHttpServer(it) },
    ): Boolean = changeServiceState(running) { previous, next ->
        val saveChoice = isEnabled() != running
        if (saveChoice && !running) persist(false)
        if (previous != next && !execute(running)) return@changeServiceState false
        if (saveChoice && running) persist(true)
        true
    }

    internal suspend fun startConfigured(
        restart: Boolean = false,
        isEnabled: () -> Boolean = { Prefs.httpServerEnabled.value },
        execute: suspend (Boolean) -> Boolean = { RustNativeApi.configureHttpServer(it) },
    ): Boolean = changeServiceState(true) { previous, _ ->
        val shouldStart = if (restart) previous != ServiceState.STOPPED else previous == ServiceState.STOPPED
        isEnabled() && shouldStart && execute(true)
    }

    private suspend fun changeServiceState(
        running: Boolean,
        operation: suspend (ServiceState, ServiceState) -> Boolean,
    ): Boolean {
        if (!serviceChange.tryLock()) return false
        return try {
            val previous = httpServerState.value
            if (previous.isProcessing()) return false
            val next = if (running) ServiceState.STARTED else ServiceState.STOPPED
            withContext(NonCancellable) {
                operation(previous, next).also { if (it) httpServerState.compareAndSet(previous, next) }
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
