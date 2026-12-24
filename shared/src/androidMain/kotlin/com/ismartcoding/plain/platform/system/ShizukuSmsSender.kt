package com.ismartcoding.plain.platform.system

import android.app.PendingIntent
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.telephony.SmsManager
import androidx.annotation.Keep

// Shizuku starts this in the shell or root process. That process holds SEND_SMS,
// which the Google Play build is not allowed to declare.
@Keep
class ShizukuSmsSender : Binder() {
    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        if (code == DESTROY) {
            reply?.writeNoException()
            kotlin.system.exitProcess(0)
        }
        if (code != SEND || reply == null) return super.onTransact(code, data, reply, flags)
        try {
            val number = requireNotNull(data.readString())
            val subscriptionId = data.readInt()
            val count = data.readInt()
            val parts = ArrayList<String>(count)
            val sentIntents = ArrayList<PendingIntent>(count)
            repeat(count) {
                parts.add(requireNotNull(data.readString()))
                sentIntents.add(PendingIntent.CREATOR.createFromParcel(data))
            }
            val manager = manager(subscriptionId)
            if (parts.size > 1) manager.sendMultipartTextMessage(number, null, parts, sentIntents, null)
            else manager.sendTextMessage(number, null, parts.single(), sentIntents.single(), null)
            reply.writeNoException()
        } catch (error: Throwable) {
            reply.writeException(Exception(error.message ?: error.javaClass.name))
        }
        return true
    }

    private fun manager(subscriptionId: Int): SmsManager {
        val base = SmsManager.getDefault()
        if (subscriptionId < 0) return base
        return SmsManager.getSmsManagerForSubscriptionId(subscriptionId)
    }

    companion object {
        const val SEND = IBinder.FIRST_CALL_TRANSACTION
        private const val DESTROY = 16777115
    }
}
