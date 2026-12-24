package com.ismartcoding.plain.platform.system

import android.app.PendingIntent
import android.content.ComponentName
import android.content.ServiceConnection
import android.os.IBinder
import android.os.Parcel
import com.ismartcoding.plain.appContext
import rikka.shizuku.Shizuku
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

internal object ShizukuSmsDispatch {
    private val args = Shizuku.UserServiceArgs(ComponentName(appContext, ShizukuSmsSender::class.java))
        .processNameSuffix("sms_sender").daemon(false)
    private val lock = Any()
    @Volatile private var binder: IBinder? = null
    private var bound = false
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, service: IBinder) {
            binder = service
            ready?.countDown()
        }

        override fun onServiceDisconnected(name: ComponentName) {
            binder = null
        }
    }
    @Volatile private var ready: CountDownLatch? = null

    fun shouldSendThroughShizuku(): Boolean = ShizukuHelper.isGranted()

    fun send(number: String, subscriptionId: Int?, parts: List<String>, sentIntents: List<PendingIntent>) {
        val service = connect()
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeString(number)
            data.writeInt(subscriptionId ?: -1)
            data.writeInt(parts.size)
            parts.forEachIndexed { index, part ->
                data.writeString(part)
                sentIntents[index].writeToParcel(data, 0)
            }
            check(service.transact(ShizukuSmsSender.SEND, data, reply, 0)) { "Shizuku rejected the SMS send" }
            reply.readException()
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    private fun connect(): IBinder {
        binder?.takeIf { it.isBinderAlive }?.let { return it }
        val latch = CountDownLatch(1)
        ready = latch
        synchronized(lock) {
            binder?.takeIf { it.isBinderAlive }?.let { return it }
            if (bound) {
                Shizuku.unbindUserService(args, connection, true)
                bound = false
            }
            Shizuku.bindUserService(args, connection)
            bound = true
        }
        val ready = latch
        check(ready.await(8, TimeUnit.SECONDS)) { "Shizuku SMS service did not connect" }
        return checkNotNull(binder) { "Shizuku SMS service disconnected" }
    }
}
