package com.ismartcoding.plain.features.nearby

import com.ismartcoding.plain.lib.logcat.LogCat
import kotlinx.coroutines.*

internal suspend fun discoverySession(
    start: suspend () -> Unit,
    stop: suspend () -> Unit,
    poll: suspend () -> Boolean,
    lanAllowed: Boolean = true,
) {
    try {
        while (currentCoroutineContext().isActive) {
            try {
                val discovering = poll()
                if (lanAllowed && !discovering) start()
            } catch (canceled: CancellationException) {
                throw canceled
            } catch (error: Exception) {
                LogCat.e("Discovery status poll failed", error)
            }
            delay(2000)
        }
    } finally {
        if (lanAllowed) withContext(NonCancellable) {
            try { stop() }
            catch (error: Exception) { LogCat.e("Discovery stop failed", error) }
        }
    }
}
