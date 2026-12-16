package com.ismartcoding.plain.services.screenmirror

import android.content.ComponentName
import android.content.ServiceConnection
import android.graphics.Point
import android.os.IBinder
import android.os.Parcel
import com.ismartcoding.plain.appContext
import com.ismartcoding.plain.platform.system.ShizukuHelper
import com.ismartcoding.plain.lib.logcat.LogCat
import rikka.shizuku.Shizuku

internal class ShizukuMirrorConnection {
    private val args = Shizuku.UserServiceArgs(ComponentName(appContext, ShizukuMirrorInput::class.java))
        .processNameSuffix("mirror_input").daemon(false)
    private var bound = false
    @Volatile private var binder: IBinder? = null
    private var closed = false

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder) {
            if (closed) return
            binder = service
        }

        override fun onServiceDisconnected(name: ComponentName) {
            binder = null
        }
    }

    val connected: Boolean get() = binder?.isBinderAlive == true

    fun connect() {
        try {
            Shizuku.bindUserService(args, connection)
            bound = true
        } catch (e: RuntimeException) {
            LogCat.e("Could not bind the Shizuku input service", e)
        }
    }

    fun dispatch(controls: String, size: Point) {
        val service = checkNotNull(binder) { "Shizuku input service disconnected" }
        transact(service, IBinder.FIRST_CALL_TRANSACTION) {
            writeString(controls)
            writeInt(size.x)
            writeInt(size.y)
        }
    }

    fun reset() {
        binder?.let { transact(it, IBinder.FIRST_CALL_TRANSACTION + 1) {} }
    }

    fun close() {
        closed = true
        if (!bound) return
        binder = null
        if (ShizukuHelper.isGranted()) {
            try {
                Shizuku.unbindUserService(args, connection, true)
            } finally {
                Shizuku.unbindUserService(args, connection, false)
            }
        }
    }

    private inline fun transact(service: IBinder, code: Int, write: Parcel.() -> Unit) {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.write()
            check(service.transact(code, data, reply, 0)) { "Shizuku rejected input transaction" }
            reply.readException()
        } finally {
            reply.recycle()
            data.recycle()
        }
    }
}
