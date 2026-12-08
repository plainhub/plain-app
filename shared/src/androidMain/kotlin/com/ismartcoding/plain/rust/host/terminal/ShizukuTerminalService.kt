package com.ismartcoding.plain.rust.host.terminal

import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.os.Process
import androidx.annotation.Keep
import kotlin.system.exitProcess

@Keep
class ShizukuTerminalService : Binder() {
    private class Run(val id: String, val session: TerminalSession, var reading: Boolean = false)
    private var owner: IBinder? = null
    private var ownerUid: Int? = null
    private var active: Run? = null
    private val ownerDeath = IBinder.DeathRecipient { close() }

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        if (code == DESTROY) {
            try {
                close()
                reply?.writeNoException()
            } finally {
                exitProcess(0)
            }
        }
        if (code !in START..RESIZE || reply == null) return super.onTransact(code, data, reply, flags)
        check(Process.myUid() == SHELL_UID) { "Terminal requires Android shell" }
        data.enforceInterface(DESCRIPTOR)
        val caller = requireNotNull(data.readStrongBinder())
        val id = requireNotNull(data.readString())
        check(id.length in 1..128) { "Invalid terminal ID" }
        if (code == READ) {
            val event = read(caller, id)
            reply.writeNoException()
            reply.writeString(event?.type)
            reply.writeString(event?.data)
            reply.writeInt(event?.exitCode ?: -1)
        } else {
            val accepted = when (code) {
                START -> start(caller, id, data.readInt(), data.readInt(), requireNotNull(data.readString()))
                INPUT -> run(caller, id).session.input(requireNotNull(data.createByteArray()))
                RESIZE -> run(caller, id).session.resize(data.readInt(), data.readInt())
                STOP -> stop(caller, id)
                else -> error("Unknown terminal operation")
            }
            reply.writeNoException()
            reply.writeInt(if (accepted) 1 else 0)
        }
        return true
    }

    @Synchronized
    private fun start(caller: IBinder, id: String, cols: Int, rows: Int, deviceName: String): Boolean {
        check(active == null) { "Terminal is busy" }
        if (owner == null) {
            caller.linkToDeath(ownerDeath, 0)
            owner = caller
            ownerUid = Binder.getCallingUid()
        }
        assertOwner(caller)
        active = Run(id, TerminalSession.open(cols, rows, deviceName))
        return true
    }

    private fun read(caller: IBinder, id: String): TerminalEvent? {
        val run = synchronized(this) {
            val current = run(caller, id)
            check(!current.reading) { "Terminal output already has a reader" }
            current.reading = true
            current
        }
        try {
            val event = run.session.read()
            if (event?.type == "EXITED") stop(caller, id)
            return event
        } finally {
            synchronized(this) { run.reading = false }
        }
    }

    @Synchronized
    private fun stop(caller: IBinder, id: String): Boolean {
        assertOwner(caller)
        val run = active?.takeIf { it.id == id } ?: return false
        active = null
        run.session.close()
        return true
    }

    @Synchronized
    private fun run(caller: IBinder, id: String): Run {
        assertOwner(caller)
        return active?.takeIf { it.id == id } ?: error("Terminal session unavailable")
    }

    private fun assertOwner(caller: IBinder) {
        check(owner == caller && ownerUid == Binder.getCallingUid()) { "Terminal service owner changed" }
    }

    @Synchronized
    private fun close() {
        try {
            active?.session?.close()
        } finally {
            active = null
            val previous = owner
            owner = null
            ownerUid = null
            if (previous?.isBinderAlive == true) previous.unlinkToDeath(ownerDeath, 0)
        }
    }

    internal companion object {
        const val SHELL_UID = 2000
        const val DESCRIPTOR = "com.ismartcoding.plain.TerminalService"
        const val START = IBinder.FIRST_CALL_TRANSACTION
        const val READ = START + 1
        const val STOP = READ + 1
        const val INPUT = STOP + 1
        const val RESIZE = INPUT + 1
        // Shizuku's UserService shutdown transaction.
        private const val DESTROY = 16_777_115
    }
}
