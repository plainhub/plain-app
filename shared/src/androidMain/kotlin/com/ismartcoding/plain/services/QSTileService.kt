package com.ismartcoding.plain.services

import android.graphics.drawable.Icon
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.ismartcoding.plain.appContext
import com.ismartcoding.plain.i18n.Res
import com.ismartcoding.plain.i18n.http_server
import com.ismartcoding.plain.ui.i18n.LocaleHelper
import com.ismartcoding.plain.HttpServerManager
import com.ismartcoding.plain.features.settings.ServiceState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

private val tileIconDrawableId: Int by lazy {
    appContext.resources.getIdentifier("notification", "drawable", appContext.packageName)
}

class QSTileService : TileService() {
    private var stateEventJob: Job? = null
    private var toggleJob: Job? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private fun updateTile(serverState: ServiceState) {
        qsTile?.apply {
            state = if (serverState == ServiceState.STARTED) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = LocaleHelper.getString(Res.string.http_server)
            icon = Icon.createWithResource(applicationContext, tileIconDrawableId)
            updateTile()
        }
    }

    override fun onStartListening() {
        super.onStartListening()
        stateEventJob?.cancel()
        stateEventJob = serviceScope.launch {
            HttpServerManager.httpServerState.collect { updateTile(it) }
        }
    }

    override fun onStopListening() {
        stateEventJob?.cancel()
        stateEventJob = null
        super.onStopListening()
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        if (toggleJob?.isActive == true) return
        unlockAndRun {
            if (toggleJob?.isActive == true) return@unlockAndRun
            toggleJob = serviceScope.launch(Dispatchers.IO) {
                HttpServerManager.configure(HttpServerManager.httpServerState.value != ServiceState.STARTED)
            }
        }
    }
}
