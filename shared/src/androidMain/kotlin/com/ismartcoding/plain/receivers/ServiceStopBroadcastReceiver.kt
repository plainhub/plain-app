package com.ismartcoding.plain.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.ismartcoding.plain.HttpServerManager
import com.ismartcoding.plain.app.AppIntents
import com.ismartcoding.plain.lib.coIO
import com.ismartcoding.plain.services.HttpServerForegroundService
import com.ismartcoding.plain.services.ScreenMirrorService

class ServiceStopBroadcastReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        when (intent.action) {
            AppIntents.ACTION_STOP_HTTP_SERVER -> {
                val pending = goAsync()
                coIO {
                    try {
                        HttpServerManager.configure(false)
                    } finally {
                        pending.finish()
                    }
                }
            }
            AppIntents.ACTION_STOP_SCREEN_MIRROR -> {
                ScreenMirrorService.instance?.stop()
                ScreenMirrorService.instance = null
            }
            // Android 14+ allows FGS notifications to be swiped. Re-post via onStartCommand.
            AppIntents.ACTION_REPOST_BACKGROUND_NOTIFICATION -> {
                if (HttpServerForegroundService.isRunning()) {
                    HttpServerForegroundService.start(context, refreshNotification = true)
                }
            }
        }
    }
}
