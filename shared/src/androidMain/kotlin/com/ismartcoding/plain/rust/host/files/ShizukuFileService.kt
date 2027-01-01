package com.ismartcoding.plain.rust.host.files

import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import androidx.annotation.Keep
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.attribute.BasicFileAttributes
import kotlin.system.exitProcess

internal enum class FileCommand { LIST, STAT, READ, CREATE, WRITE, MKDIR, RENAME, DELETE }

private val allowedRoot = Regex("/storage/(emulated/[0-9]+|[A-Za-z0-9_-]+)/Android/(data|obb)")

internal fun checkedFolderPath(root: String, path: String, mutate: Boolean): Path {
    require(allowedRoot.matches(root))
    val base = Paths.get(root)
    val file = Paths.get(path)
    require(file.startsWith(base) && file.normalize() == file && (!mutate || file != base))
    require(file.toFile().canonicalPath == file.toString()) { "Invalid system folder path" }
    return file
}

private fun Path.attributes() = Files.readAttributes(this, BasicFileAttributes::class.java, NOFOLLOW_LINKS)

private fun Parcel.writeEntry(path: Path, attrs: BasicFileAttributes, count: Boolean = false) {
    writeString(path.fileName.toString())
    writeLong(attrs.lastModifiedTime().toMillis())
    writeLong(attrs.size())
    writeInt(if (attrs.isDirectory) 1 else 0)
    val children = if (count && attrs.isDirectory) path.toFile().list() else null
    writeInt(children?.size ?: 0)
    writeInt(children?.count { !it.startsWith('.') } ?: 0)
}

private class DirectoryPage(private val owner: Int, directory: Path, private val count: Boolean) : Binder() {
    private val files = directory.toFile().listFiles() ?: error("Cannot list directory")
    private var offset = 0

    @Synchronized
    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        check(getCallingUid() == owner)
        require(code == FIRST_CALL_TRANSACTION && reply != null)
        reply.writeNoException()
        while (offset < files.size && reply.dataSize() < 48 * 1024) {
            val child = files[offset++].toPath()
            val attrs = try { child.attributes() } catch (_: NoSuchFileException) { continue }
            if (attrs.isRegularFile || attrs.isDirectory) reply.writeEntry(child, attrs, count)
        }
        reply.writeString(null)
        reply.writeInt(if (offset < files.size) 1 else 0)
        return true
    }
}

@Keep
class ShizukuFileService : Binder() {
    private var owner: Int? = null

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        if (code == 16777115) exitProcess(0)
        if (code != FIRST_CALL_TRANSACTION || reply == null) return super.onTransact(code, data, reply, flags)
        data.enforceInterface(DESCRIPTOR)
        val uid = getCallingUid()
        synchronized(this) {
            if (owner == null) owner = uid
            check(owner == uid)
        }
        val command = FileCommand.valueOf(requireNotNull(data.readString()))
        val root = requireNotNull(data.readString())
        val path = checkedFolderPath(root, requireNotNull(data.readString()), command !in setOf(FileCommand.LIST, FileCommand.STAT, FileCommand.READ))
        try {
            when (command) {
                FileCommand.LIST -> {
                    val page = DirectoryPage(uid, path, data.readInt() != 0)
                    reply.writeNoException()
                    reply.writeStrongBinder(page)
                }
                FileCommand.STAT -> {
                    val attrs = try { path.attributes() } catch (_: NoSuchFileException) { null }
                    require(attrs == null || attrs.isDirectory || attrs.isRegularFile)
                    reply.writeNoException()
                    if (attrs == null) reply.writeString(null) else reply.writeEntry(path, attrs, data.readInt() != 0)
                }
                FileCommand.READ, FileCommand.CREATE, FileCommand.WRITE -> {
                    val mode = when (command) {
                        FileCommand.READ -> OsConstants.O_RDONLY
                        FileCommand.CREATE -> OsConstants.O_WRONLY or OsConstants.O_CREAT or OsConstants.O_EXCL
                        else -> OsConstants.O_WRONLY or OsConstants.O_CREAT or OsConstants.O_TRUNC
                    }
                    val fd = Os.open(path.toString(), mode or OsConstants.O_NOFOLLOW, 0x1b0)
                    try {
                        reply.writeNoException()
                        reply.writeFileDescriptor(fd)
                    } finally {
                        Os.close(fd)
                    }
                }
                FileCommand.MKDIR -> {
                    Files.createDirectories(path)
                    reply.writeNoException()
                }
                FileCommand.RENAME -> {
                    val destination = checkedFolderPath(root, requireNotNull(data.readString()), true)
                    Files.move(path, destination)
                    reply.writeNoException()
                }
                FileCommand.DELETE -> {
                    Files.delete(path)
                    reply.writeNoException()
                }
            }
        } catch (error: ErrnoException) {
            throw IllegalStateException(error.message, error)
        } catch (error: java.io.IOException) {
            throw IllegalStateException(error.message, error)
        }
        return true
    }

    companion object {
        const val DESCRIPTOR = "com.ismartcoding.plain.ShizukuFileService"
    }
}
