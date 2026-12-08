package com.ismartcoding.plain.rust.host.terminal

import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.system.StructPollfd
import android.util.Base64
import androidx.annotation.Keep
import kotlinx.serialization.Serializable

internal fun terminalHostname(deviceName: String): String =
    deviceName.filterNot { it.isISOControl() }.trim().ifEmpty { "Android" }

internal fun terminalHostnameAssignment(hostname: String): String =
    "HOSTNAME='" + hostname.replace("'", "'\\''") + "'"

@Serializable
internal data class TerminalEvent(val type: String, val data: String? = null, val exitCode: Int? = null)

@Keep
internal object TerminalPtyNative {
    init { System.loadLibrary("plain_rust") }

    external fun open(cols: Int, rows: Int): Long
    external fun resize(fd: Int, cols: Int, rows: Int): Boolean
}

internal class TerminalSession private constructor(
    private val master: ParcelFileDescriptor,
    private val shell: Process,
) {
    private val descriptor = master.fileDescriptor
    private val buffer = ByteArray(FRAME_BYTES)
    private var closed = false

    fun read(): TerminalEvent? {
        val ready = waitFor(OsConstants.POLLIN, 750)
        return synchronized(this) {
            if (closed) return@synchronized null
            if (ready) {
                val count = try {
                    Os.read(descriptor, buffer, 0, buffer.size)
                } catch (error: ErrnoException) {
                    // Linux PTY masters report EIO after the last slave closes.
                    if (error.errno == OsConstants.EIO || error.errno == OsConstants.EAGAIN ||
                        error.errno == OsConstants.EINTR
                    ) 0 else throw error
                }
                if (count > 0) {
                    return@synchronized TerminalEvent("OUTPUT", Base64.encodeToString(buffer, 0, count, Base64.NO_WRAP))
                }
            }
            if (!shell.isAlive) TerminalEvent("EXITED", exitCode = shell.exitValue()) else null
        }
    }

    fun input(bytes: ByteArray): Boolean {
        require(bytes.size in 1..FRAME_BYTES) { "Invalid terminal input size" }
        val deadline = SystemClock.elapsedRealtime() + 750
        var offset = 0
        while (offset < bytes.size) {
            val written = synchronized(this) {
                if (closed || !shell.isAlive) return false
                try {
                    Os.write(descriptor, bytes, offset, bytes.size - offset)
                } catch (error: ErrnoException) {
                    if (error.errno == OsConstants.EAGAIN || error.errno == OsConstants.EINTR) 0 else throw error
                }
            }
            offset += written
            if (offset < bytes.size) {
                val remaining = deadline - SystemClock.elapsedRealtime()
                if (remaining <= 0 || !waitFor(OsConstants.POLLOUT, remaining.toInt())) {
                    error("Terminal input is blocked")
                }
            }
        }
        return true
    }

    private fun awaitRoot() {
        val expected = ROOT_READY.encodeToByteArray()
        val deadline = SystemClock.elapsedRealtime() + 5_000
        var offset = 0
        while (offset < expected.size) {
            val remaining = deadline - SystemClock.elapsedRealtime()
            check(remaining > 0 && waitFor(OsConstants.POLLIN, remaining.toInt())) { "Root terminal could not start" }
            val count = Os.read(descriptor, buffer, offset, expected.size - offset)
            check(count > 0 && (offset until offset + count).all { buffer[it] == expected[it] }) {
                "Root terminal could not start"
            }
            offset += count
        }
    }

    @Synchronized
    fun resize(cols: Int, rows: Int): Boolean =
        !closed && shell.isAlive && TerminalPtyNative.resize(master.fd, cols, rows)

    @Synchronized
    fun close() {
        if (closed) return
        closed = true
        try {
            master.close() // PTY hangup reaches the foreground process group.
        } finally {
            if (shell.isAlive) shell.destroyForcibly()
        }
    }

    private fun waitFor(events: Int, millis: Int): Boolean {
        val poll = StructPollfd().apply { fd = descriptor; this.events = events.toShort() }
        return try {
            Os.poll(arrayOf(poll), millis) > 0
        } catch (error: ErrnoException) {
            if (error.errno == OsConstants.EINTR || error.errno == OsConstants.EBADF) false else throw error
        }
    }

    companion object {
        const val FRAME_BYTES = 8_192
        private const val ROOT_READY = "PLAIN_ROOT_READY"

        fun open(cols: Int, rows: Int, deviceName: String): TerminalSession = open(cols, rows, null, deviceName)

        fun openRoot(su: String, deviceName: String): TerminalSession = open(80, 24, su, deviceName)

        private fun open(cols: Int, rows: Int, su: String?, deviceName: String): TerminalSession {
            val hostname = terminalHostname(deviceName)
            val opened = try {
                TerminalPtyNative.open(cols, rows)
            } catch (_: LinkageError) {
                error("Android terminal library is unavailable")
            }
            check(opened >= 0) { "Android could not open a pseudo-terminal" }
            val master = ParcelFileDescriptor.adoptFd((opened ushr 32).toInt())
            val slave = "/dev/pts/" + opened.toUInt()
            try {
                val shellArgs = if (su == null) listOf("/system/bin/sh", "-i") else listOf(
                    su, "-c", """
                        [ "$(/system/bin/id -u)" = 0 ] || exit 1
                        exec 3<>"$slave" || exit 1
                        exec <&3 >&3 2>&3 3>&-
                        printf %s $ROOT_READY
                        export TERM=xterm-256color HISTFILE=/dev/null ${terminalHostnameAssignment(hostname)}
                        exec /system/bin/sh -i
                    """.trimIndent(),
                )
                // For root the su daemon starts its own session, and its shell opens the slave.
                // The temporary app-side descriptor prevents an early PTY hangup during startup.
                val shell = ProcessBuilder(
                    listOfNotNull(
                        "/system/bin/setsid".takeIf { su == null }, "/system/bin/sh", "-c",
                        """exec 3<>"${'$'}1" || exit 1; shift; printf R; exec "${'$'}@" <&3 >&3 2>&3 3>&-""",
                        "plain-terminal", slave,
                    ) + shellArgs,
                ).apply {
                    environment()["HOSTNAME"] = hostname
                    environment()["TERM"] = "xterm-256color"
                    environment()["HISTFILE"] = "/dev/null"
                }.start()
                try {
                    shell.outputStream.close()
                    check(shell.inputStream.use { it.read() } == 'R'.code) { "Android could not attach the shell to its terminal" }
                    return TerminalSession(master, shell).also { if (su != null) it.awaitRoot() }
                } catch (error: Exception) {
                    shell.destroyForcibly()
                    throw error
                }
            } catch (error: Exception) {
                master.close()
                throw error
            }
        }
    }
}
