package com.ismartcoding.plain.rust.host.terminal

import android.content.ComponentName
import android.content.ServiceConnection
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.util.Base64
import com.ismartcoding.plain.Prefs
import com.ismartcoding.plain.appContext
import com.ismartcoding.plain.models.AccessErrorCode
import com.ismartcoding.plain.rust.native.RustHostReports
import com.ismartcoding.plain.platform.system.ShizukuHelper
import com.ismartcoding.plain.platform.system.getDeviceName
import com.ismartcoding.plain.rust.host.HostResult
import com.ismartcoding.plain.rust.host.hostResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import rikka.shizuku.Shizuku
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

internal actual suspend fun terminalHost(method: String, params: JsonElement?): HostResult {
    val values = requireNotNull(params).jsonObject
    val id = values.getValue("id").jsonPrimitive.content
    return when (method) {
        "terminalStart" -> hostResult(AndroidTerminalHost.start(id, values.getValue("cols").jsonPrimitive.int, values.getValue("rows").jsonPrimitive.int))
        "terminalRead" -> hostResult(AndroidTerminalHost.read(id))
        "terminalInput" -> hostResult(AndroidTerminalHost.input(id, Base64.decode(values.getValue("data").jsonPrimitive.content, Base64.NO_WRAP)))
        "terminalResize" -> hostResult(AndroidTerminalHost.resize(id, values.getValue("cols").jsonPrimitive.int, values.getValue("rows").jsonPrimitive.int))
        "terminalStop" -> hostResult(AndroidTerminalHost.stop(id))
        else -> error("Unknown terminal request")
    }
}

internal actual suspend fun disconnectTerminalHost() {
    AndroidTerminalHost.revoke()?.close()
}

internal actual suspend fun grantTerminalAccess(): Boolean {
    AndroidTerminalHost.setEnabled(true)
    return AndroidTerminalHost.enabled.value
}

internal enum class TerminalAccess {
    ROOT, ADB;

    companion object {
        fun select(rootGranted: Boolean, adbGranted: () -> Boolean): TerminalAccess? = when {
            rootGranted -> ROOT
            adbGranted() -> ADB
            else -> null
        }
    }
}

private fun terminalDeviceName(): String = Prefs.deviceName.value.ifBlank { getDeviceName() }

internal object AndroidTerminalHost {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val status = MutableStateFlow(false)
    val enabled = status.asStateFlow()
    private var binding: TerminalConnection? = null
    private var generation = 0
    val su: String? get() = System.getenv("PATH")?.split(File.pathSeparatorChar)
        ?.firstNotNullOfOrNull { dir -> File(dir, "su").takeIf { it.isAbsolute && it.canExecute() }?.path }
    private val root = MutableStateFlow(false)
    val rootGranted = root.asStateFlow()

    init {
        Shizuku.addBinderDeadListener {
            synchronized(this) { if (binding is TerminalBinding) disable() }
        }
    }

    fun access(rootGranted: Boolean = root.value): TerminalAccess? =
        TerminalAccess.select(rootGranted, ::adbAvailable)

    private fun adbAvailable(): Boolean = ShizukuHelper.isGranted() &&
        runCatching { Shizuku.getUid() == ShizukuTerminalService.SHELL_UID }.getOrDefault(false)

    suspend fun checkRoot(): Boolean = withContext(Dispatchers.IO) {
        val path = su ?: return@withContext false
        val child = ProcessBuilder(path, "-c", "/system/bin/id -u").redirectErrorStream(true).start()
        try {
            val granted = child.waitFor(30, TimeUnit.SECONDS) && child.exitValue() == 0 &&
                child.inputStream.bufferedReader().use { it.readLine() } == "0"
            root.value = granted
            granted
        } finally {
            if (child.isAlive) child.destroyForcibly()
        }
    }

    // The root PTY is started here, from the phone UI. Network requests never launch su.
    suspend fun setEnabled(value: Boolean) {
        if (!value) {
            disable()
            return
        }
        val activation = synchronized(this) {
            if (status.value) return
            ++generation
        }
        val connection = when (access()) {
            TerminalAccess.ROOT -> {
                var opened: RootTerminalBinding? = null
                try {
                    withContext(Dispatchers.IO) {
                        RootTerminalBinding(TerminalSession.openRoot(requireNotNull(su), terminalDeviceName())).also { opened = it }
                    }
                } catch (error: Exception) {
                    opened?.beginClose()
                    if (error !is CancellationException) root.value = false
                    throw error
                }
            }
            TerminalAccess.ADB -> TerminalBinding()
            null -> return
        }
        val accepted = synchronized(this) {
            if (activation != generation) false else {
                binding = connection
                status.value = true
                true
            }
        }
        if (accepted) reportPermissions() else connection.close()
    }

    private fun reportPermissions() {
        scope.launch { RustHostReports.permissions("true") }
    }

    private fun disable() {
        val old = revoke() ?: return
        reportPermissions()
        scope.launch {
            try { old.close() } catch (canceled: CancellationException) { throw canceled }
            catch (_: Exception) { /* Process shutdown was already requested. */ }
        }
    }

    @Synchronized
    fun revoke(): TerminalConnection? {
        ++generation
        status.value = false
        return binding.also {
            it?.beginClose()
            binding = null
        }
    }

    suspend fun start(id: String, cols: Int, rows: Int): Boolean {
        val connection = activeBinding()
        val started = connection.start(id, cols, rows)
        val isCurrent = synchronized(this) { status.value && binding === connection }
        if (!isCurrent || (connection is TerminalBinding && !adbAvailable())) {
            connection.stop(id)
            error(AccessErrorCode.NO_PERMISSION.wire)
        }
        return started
    }

    suspend fun read(id: String): TerminalEvent? {
        val connection = activeBinding()
        val event = connection.read(id)
        check(activeBinding() === connection) { "Terminal session unavailable" }
        if (connection is RootTerminalBinding && event?.type == "EXITED") disconnected(connection)
        return event
    }

    suspend fun input(id: String, bytes: ByteArray): Boolean = activeBinding().input(id, bytes)

    suspend fun resize(id: String, cols: Int, rows: Int): Boolean = activeBinding().resize(id, cols, rows)

    suspend fun stop(id: String): Boolean {
        val connection = synchronized(this) { binding } ?: return false
        val stopped = connection.stop(id)
        if (stopped && connection is RootTerminalBinding) disconnected(connection)
        return stopped
    }

    private fun activeBinding(): TerminalConnection {
        val connection = synchronized(this) { binding } ?: error(AccessErrorCode.NO_PERMISSION.wire)
        if (connection is TerminalBinding && !adbAvailable()) {
            disconnected(connection)
            error(AccessErrorCode.NO_PERMISSION.wire)
        }
        return connection
    }

    fun disconnected(connection: TerminalConnection) {
        synchronized(this) { if (binding === connection) disable() }
    }
}

internal interface TerminalConnection {
    suspend fun start(id: String, cols: Int, rows: Int): Boolean
    suspend fun read(id: String): TerminalEvent?
    suspend fun input(id: String, bytes: ByteArray): Boolean
    suspend fun resize(id: String, cols: Int, rows: Int): Boolean
    suspend fun stop(id: String): Boolean
    fun beginClose()
    suspend fun close()
}

private class RootTerminalBinding(private val session: TerminalSession) : TerminalConnection {
    private var id: String? = null
    private var closed = false

    override suspend fun start(id: String, cols: Int, rows: Int): Boolean = synchronized(this) {
        check(!closed) { AccessErrorCode.NO_PERMISSION.wire }
        check(this.id == null) { "Terminal is busy" }
        check(session.resize(cols, rows)) { "Root terminal unavailable" }
        this.id = id
        true
    }

    override suspend fun read(id: String): TerminalEvent? =
        withContext(Dispatchers.IO) { if (owns(id)) session.read() else null }

    override suspend fun input(id: String, bytes: ByteArray): Boolean =
        withContext(Dispatchers.IO) { owns(id) && session.input(bytes) }

    override suspend fun resize(id: String, cols: Int, rows: Int): Boolean =
        owns(id) && session.resize(cols, rows)

    override suspend fun stop(id: String): Boolean = synchronized(this) {
        if (!owns(id)) return false
        beginClose()
        true
    }

    @Synchronized
    private fun owns(id: String): Boolean = !closed && this.id == id

    @Synchronized
    override fun beginClose() {
        closed = true
        session.close()
    }

    override suspend fun close() = beginClose()
}

internal class TerminalBinding : ServiceConnection, TerminalConnection {
    private val args = Shizuku.UserServiceArgs(ComponentName(appContext, ShizukuTerminalService::class.java))
        .tag("terminal-" + UUID.randomUUID()).processNameSuffix("terminal").daemon(false)
    private val owner = Binder()
    private val ready = CompletableDeferred<IBinder>()
    @Volatile private var service: IBinder? = null
    @Volatile private var activeId: String? = null
    @Volatile private var closed = false
    private var registered = false

    override fun onServiceConnected(name: ComponentName, binder: IBinder) {
        if (!closed) {
            service = binder
            ready.complete(binder)
        }
    }

    override fun onServiceDisconnected(name: ComponentName) {
        service = null
        ready.completeExceptionally(IllegalStateException("Android shell disconnected"))
        AndroidTerminalHost.disconnected(this)
    }

    override suspend fun start(id: String, cols: Int, rows: Int): Boolean {
        val remote = withContext(Dispatchers.Main.immediate) {
            check(!closed) { "Android shell disconnected" }
            if (!registered) {
                Shizuku.bindUserService(args, this@TerminalBinding)
                registered = true
            }
            withTimeoutOrNull(5_000) { ready.await() } ?: error("Android shell did not connect")
        }
        return withContext(Dispatchers.IO) {
            check(!closed) { "Android shell disconnected" }
            val started = transfer(remote, ShizukuTerminalService.START, id, {
                writeInt(cols)
                writeInt(rows)
                writeString(terminalDeviceName())
            }) { readInt() == 1 }
            if (started) activeId = id
            // OFF might race with START finishing on the other side of Binder.
            if (closed && started) {
                transfer(remote, ShizukuTerminalService.STOP, id) { readInt() }
                error("Android shell disconnected")
            }
            started
        }
    }

    override suspend fun read(id: String): TerminalEvent? = withContext(Dispatchers.IO) {
        val remote = service ?: error("Android shell disconnected")
        val event = transfer(remote, ShizukuTerminalService.READ, id) {
            val type = readString()
            val data = readString()
            val exitCode = readInt().takeIf { it >= 0 }
            type?.let { TerminalEvent(it, data, exitCode) }
        }
        if (event?.type == "EXITED" && activeId == id) activeId = null
        event
    }

    override suspend fun input(id: String, bytes: ByteArray): Boolean = send(ShizukuTerminalService.INPUT, id) { writeByteArray(bytes) }

    override suspend fun resize(id: String, cols: Int, rows: Int): Boolean = send(ShizukuTerminalService.RESIZE, id) {
        writeInt(cols)
        writeInt(rows)
    }

    override suspend fun stop(id: String): Boolean = send(ShizukuTerminalService.STOP, id).also {
        if (activeId == id) activeId = null
    }

    private suspend fun send(code: Int, id: String, write: Parcel.() -> Unit = {}): Boolean = withContext(Dispatchers.IO) {
        if (closed && code != ShizukuTerminalService.STOP) return@withContext false
        val remote = service ?: return@withContext false
        transfer(remote, code, id, write) { readInt() == 1 }
    }

    override fun beginClose() {
        closed = true
    }

    override suspend fun close() {
        beginClose()
        try {
            activeId?.let { stop(it) }
        } catch (canceled: CancellationException) {
            throw canceled
        } catch (_: Exception) {
            // Removing the service below also closes the PTY.
        } finally {
            withContext(Dispatchers.Main.immediate) {
                ready.completeExceptionally(IllegalStateException("Android shell disconnected"))
                service = null
                if (registered && ShizukuHelper.isGranted()) {
                    try {
                        Shizuku.unbindUserService(args, this@TerminalBinding, true)
                    } finally {
                        Shizuku.unbindUserService(args, this@TerminalBinding, false)
                    }
                }
                registered = false
            }
        }
    }

    private inline fun <T> transfer(
        remote: IBinder,
        code: Int,
        id: String,
        write: Parcel.() -> Unit = {},
        read: Parcel.() -> T,
    ): T {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(ShizukuTerminalService.DESCRIPTOR)
            data.writeStrongBinder(owner)
            data.writeString(id)
            data.write()
            check(remote.transact(code, data, reply, 0)) { "Android shell unavailable" }
            reply.readException()
            return reply.read()
        } catch (_: Exception) {
            throw IllegalStateException("Android shell operation failed")
        } finally {
            reply.recycle()
            data.recycle()
        }
    }
}
