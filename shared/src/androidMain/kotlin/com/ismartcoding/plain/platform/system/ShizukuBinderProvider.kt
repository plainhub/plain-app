package com.ismartcoding.plain.platform.system

import android.os.Bundle
import android.os.IBinder
import moe.shizuku.api.BinderContainer
import rikka.shizuku.ShizukuProvider

class ShizukuBinderProvider : ShizukuProvider() {
    @Synchronized
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method == METHOD_SEND_BINDER && extras != null) {
            rememberBinder(extras)
        }
        return super.call(method, arg, extras)
    }

    private fun rememberBinder(extras: Bundle) {
        extras.classLoader = BinderContainer::class.java.classLoader
        val container = extras.get(EXTRA_BINDER) as? BinderContainer ?: return
        val binder = container.binder ?: return
        synchronized(binders) {
            if (binders.none { it === binder }) binders.add(binder)
        }
    }

    companion object {
        private const val EXTRA_BINDER = "moe.shizuku.privileged.api.intent.extra.BINDER"
        private val binders = mutableListOf<IBinder>()

        fun receivedBinders(): List<IBinder> = synchronized(binders) {
            binders.filter { it.pingBinder() }
        }
    }
}
