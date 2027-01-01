package com.ismartcoding.plain.platform.files

import android.content.ContentProvider
import android.content.ContentValues
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.Process
import android.webkit.MimeTypeMap
import com.ismartcoding.plain.rust.host.files.RestrictedFiles
import com.ismartcoding.plain.rust.host.files.RootFiles
import kotlinx.coroutines.runBlocking

class SystemFolderProvider : ContentProvider() {
    override fun onCreate() = true

    private val client = Binder()

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        check(method == "attach" && Binder.getCallingUid() == 0)
        RootFiles.attach(requireNotNull(extras?.getBinder("service")))
        return Bundle().apply { putBinder("client", client) }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        check(Binder.getCallingUid() == Process.myUid() && mode == "r")
        return runBlocking { RestrictedFiles.open(requireNotNull(uri.path)) }
    }

    override fun getType(uri: Uri) = MimeTypeMap.getSingleton()
        .getMimeTypeFromExtension(uri.lastPathSegment?.substringAfterLast('.')?.lowercase())

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?) = null
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
}
