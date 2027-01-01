package com.ismartcoding.plain.rust.host.files

import android.content.ComponentName
import android.content.ServiceConnection
import android.os.IBinder
import android.os.Parcel
import android.os.ParcelFileDescriptor
import com.ismartcoding.plain.appContext
import com.ismartcoding.plain.lib.JsonHelper
import com.ismartcoding.plain.platform.files.storageRoots
import com.ismartcoding.plain.platform.files.hasSystemFolderAccess
import com.ismartcoding.plain.platform.permissions.Permission
import com.ismartcoding.plain.platform.permissions.isGranted
import com.ismartcoding.plain.platform.system.ShizukuHelper
import com.ismartcoding.plain.rust.host.HostResult
import com.ismartcoding.plain.rust.host.hostResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import rikka.shizuku.Shizuku

@Serializable
private data class FileRequest(val command: FileCommand, val path: String, val destination: String? = null, val count: Boolean = false)

@Serializable
private data class Entry(val name: String, val modified: Long, val size: Long, val directory: Boolean, val children: Int, val visible: Int)

private fun Parcel.entry(): Entry? = readString()?.let { Entry(it, readLong(), readLong(), readInt() != 0, readInt(), readInt()) }

private inline fun <T> IBinder.call(write: Parcel.() -> Unit, read: Parcel.() -> T): T {
    val data = Parcel.obtain()
    val reply = Parcel.obtain()
    try {
        data.write()
        check(transact(IBinder.FIRST_CALL_TRANSACTION, data, reply, 0)) { "Shizuku file service rejected request" }
        reply.readException()
        return reply.read()
    } finally {
        data.recycle()
        reply.recycle()
    }
}

internal object RestrictedFiles {
    private val args = Shizuku.UserServiceArgs(ComponentName(appContext, ShizukuFileService::class.java))
        .processNameSuffix("files").daemon(false)
    private var current: Binding? = null

    private class Binding : ServiceConnection {
        val ready = CompletableDeferred<IBinder>()
        override fun onServiceConnected(name: ComponentName, service: IBinder) {
            ready.complete(service)
        }
        override fun onServiceDisconnected(name: ComponentName) {
            ready.completeExceptionally(IllegalStateException("Shizuku file service disconnected"))
            clear(this)
        }
    }

    @Synchronized
    private fun clear(binding: Binding) {
        if (current === binding) current = null
    }

    @Synchronized
    private fun binding(): Binding = current ?: Binding().also {
        Shizuku.bindUserService(args, it)
        current = it
    }

    private suspend fun shizukuService(): IBinder {
        check(ShizukuHelper.isGranted()) { "Shizuku file access denied" }
        val binding = binding()
        val service = withTimeoutOrNull(10000) { binding.ready.await() } ?: run {
            clear(binding)
            Shizuku.unbindUserService(args, binding, false)
            error("Shizuku file service timed out")
        }
        if (!service.isBinderAlive) {
            clear(binding)
            error("Shizuku file service disconnected")
        }
        return service
    }

    private suspend fun <T> request(input: FileRequest, read: Parcel.() -> T): T {
        check(Permission.WRITE_EXTERNAL_STORAGE.isGranted()) { "File access denied" }
        val root = storageRoots().firstNotNullOfOrNull { volume ->
            val android = volume.path + "/Android/"
            listOf(android + "data", android + "obb").firstOrNull { input.path == it || input.path.startsWith("$it/") }
        } ?: error("Unknown system folder")
        val service = RootFiles.service.value ?: shizukuService()
        return service.call({
            writeInterfaceToken(ShizukuFileService.DESCRIPTOR)
            writeString(input.command.name)
            writeString(root)
            writeString(input.path)
            when (input.command) {
                FileCommand.LIST, FileCommand.STAT -> writeInt(if (input.count) 1 else 0)
                FileCommand.RENAME -> writeString(input.destination)
                else -> Unit
            }
        }, read)
    }

    suspend fun open(path: String, command: FileCommand = FileCommand.READ): ParcelFileDescriptor =
        request(FileRequest(command, path)) { requireNotNull(readFileDescriptor()) }

    suspend fun handle(params: JsonObject): HostResult = withContext(Dispatchers.IO) {
        val input = JsonHelper.jsonDecodeFromElement<FileRequest>(params)
        when (input.command) {
            FileCommand.LIST -> {
                val cursor = request(input) { requireNotNull(readStrongBinder()) }
                val entries = mutableListOf<Entry>()
                do {
                    val more = cursor.call({}) {
                        while (true) entries.add(entry() ?: break)
                        readInt() != 0
                    }
                } while (more)
                hostResult(entries)
            }
            FileCommand.STAT -> hostResult(if (input.count && !hasSystemFolderAccess()) null else request(input) { entry() })
            FileCommand.READ, FileCommand.CREATE, FileCommand.WRITE -> hostResult(open(input.path, input.command).detachFd())
            else -> request(input) { hostResult() }
        }
    }
}
