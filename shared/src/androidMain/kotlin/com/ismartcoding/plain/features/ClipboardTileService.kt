package com.ismartcoding.plain.features

import android.app.PendingIntent
import android.os.Build
import android.service.quicksettings.TileService

/**
 * Quick-settings tile that triggers an immediate clipboard capture, mirroring
 * KDE Connect's ClipboardTileService: launching the floating activity takes
 * window focus (the only reliable way to read the clipboard on Android 10+
 * without READ_LOGS), the capture broadcasts to connected desktops.
 */
class ClipboardTileService : TileService() {
    override fun onClick() {
        super.onClick()
        val intent = ClipboardFloatingActivity.getIntentWithToast(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
