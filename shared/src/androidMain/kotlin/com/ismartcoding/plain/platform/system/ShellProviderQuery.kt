package com.ismartcoding.plain.platform.system

import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Base64
import androidx.annotation.Keep
import org.json.JSONArray
import org.json.JSONObject
import kotlin.system.exitProcess

// Runs inside `app_process` as the Shizuku shell or root user, which can read the
// SMS, MMS and call log providers that the Google Play build is not allowed to
// declare. The request and the result are JSON carried as base64 arguments and
// standard output, so message text never has to survive shell quoting.
@Keep
object ShellProviderQuery {
    @JvmStatic
    fun main(args: Array<String>) {
        try {
            val request = JSONObject(String(Base64.decode(args[0], Base64.DEFAULT), Charsets.UTF_8))
            val result = when (request.getString("op")) {
                "query" -> query(request)
                "read" -> read(request)
                else -> error("Unknown provider operation")
            }
            print(Base64.encodeToString(result.toString().toByteArray(Charsets.UTF_8), Base64.NO_WRAP))
        } catch (error: Throwable) {
            var current: Throwable? = error
            while (current != null) {
                System.err.println(current.javaClass.name + ": " + (current.message ?: ""))
                current.stackTrace.take(8).forEach { System.err.println("  at " + it) }
                current = current.cause
            }
            exitProcess(1)
        }
        exitProcess(0)
    }

    private fun callingPackage(): String = if (android.os.Process.myUid() == 0) "root" else "com.android.shell"

    private fun activityManager(): Any {
        val serviceManager = Class.forName("android.os.ServiceManager")
        val binder = serviceManager.getMethod("getService", String::class.java).invoke(null, "activity") as android.os.IBinder
        val stub = Class.forName("android.app.IActivityManager" + "$" + "Stub")
        return stub.getMethod("asInterface", android.os.IBinder::class.java).invoke(null, binder)
    }

    private fun provider(uri: Uri): Pair<Any, Any> {
        val token = android.os.Binder()
        val manager = activityManager()
        val holder = manager.javaClass.getMethod(
            "getContentProviderExternal",
            String::class.java,
            Int::class.javaPrimitiveType,
            android.os.IBinder::class.java,
            String::class.java,
        ).invoke(manager, uri.authority, 0, token, "*cmd*")
            ?: error("Could not find provider: ${uri.authority}")
        val provider = holder.javaClass.getField("provider").get(holder)
            ?: error("Could not find provider: ${uri.authority}")
        return provider to token
    }

    private fun release(uri: Uri, token: Any) {
        val manager = activityManager()
        runCatching {
            manager.javaClass.getMethod(
                "removeContentProviderExternalAsUser",
                String::class.java,
                android.os.IBinder::class.java,
                Int::class.javaPrimitiveType,
            ).invoke(manager, uri.authority, token, 0)
        }
    }

    private fun attribution(): Any {
        val ctor = android.content.AttributionSource::class.java.getConstructor(
            Int::class.javaPrimitiveType,
            String::class.java,
            String::class.java,
        )
        return ctor.newInstance(android.os.Process.myUid(), callingPackage(), null)
    }

    internal fun call(uri: Uri, method: String, extras: Bundle): Bundle {
        val (remote, token) = provider(uri)
        try {
            val string = String::class.java
            val bundle = Bundle::class.java
            return when {
                Build.VERSION.SDK_INT >= 31 -> remote.javaClass
                    .getMethod("call", android.content.AttributionSource::class.java, string, string, string, bundle)
                    .invoke(remote, attribution(), uri.authority, method, null, extras)
                Build.VERSION.SDK_INT == 30 -> remote.javaClass
                    .getMethod("call", string, string, string, string, string, bundle)
                    .invoke(remote, callingPackage(), null, uri.authority, method, null, extras)
                Build.VERSION.SDK_INT == 29 -> remote.javaClass
                    .getMethod("call", string, string, string, string, bundle)
                    .invoke(remote, callingPackage(), uri.authority, method, null, extras)
                else -> remote.javaClass.getMethod("call", string, string, string, bundle)
                    .invoke(remote, callingPackage(), method, null, extras)
            } as Bundle
        } finally {
            release(uri, token)
        }
    }

    private fun query(request: JSONObject): JSONObject {
        val uri = Uri.parse(request.getString("uri"))
        val projection = request.optJSONArray("projection")?.let { array ->
            Array(array.length()) { array.getString(it) }
        }
        val selection = if (request.isNull("selection")) null else request.getString("selection")
        val selectionArgs = request.optJSONArray("args")?.let { array ->
            Array(array.length()) { if (array.isNull(it)) null else array.getString(it) }
        }
        val sort = if (request.isNull("sort")) null else request.getString("sort")
        val extras = android.os.Bundle()
        if (selection != null) extras.putString(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
        if (selectionArgs != null) extras.putStringArray(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, selectionArgs)
        if (sort != null) extras.putString(android.content.ContentResolver.QUERY_ARG_SQL_SORT_ORDER, sort)
        val (remote, token) = provider(uri)
        try {
        val cursor = remote.javaClass.getMethod(
                "query",
                android.content.AttributionSource::class.java,
                Uri::class.java,
                Array<String>::class.java,
                android.os.Bundle::class.java,
                Class.forName("android.os.ICancellationSignal"),
            ).invoke(remote, attribution(), uri, projection, extras, null) as Cursor?
            ?: return JSONObject().put("columns", JSONArray()).put("rows", JSONArray())
        cursor.use {
            val columns = JSONArray()
            for (name in it.columnNames) columns.put(name)
            val rows = JSONArray()
            while (it.moveToNext()) {
                val row = JSONArray()
                for (index in 0 until it.columnCount) row.put(cell(it, index))
                rows.put(row)
            }
            return JSONObject().put("columns", columns).put("rows", rows)
        }
        } finally {
            release(uri, token)
        }
    }

    private fun cell(cursor: Cursor, index: Int): Any = when (cursor.getType(index)) {
        Cursor.FIELD_TYPE_NULL -> JSONObject.NULL
        Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(index)
        Cursor.FIELD_TYPE_FLOAT -> cursor.getDouble(index)
        Cursor.FIELD_TYPE_BLOB -> JSONObject()
            .put("blob", Base64.encodeToString(cursor.getBlob(index), Base64.NO_WRAP))
        else -> cursor.getString(index)
    }

    private fun read(request: JSONObject): JSONObject {
        val uri = Uri.parse(request.getString("uri"))
        val (remote, token) = provider(uri)
        val bytes = try {
            val fd = remote.javaClass.getMethod(
                "openFile",
                android.content.AttributionSource::class.java,
                Uri::class.java,
                String::class.java,
                Class.forName("android.os.ICancellationSignal"),
            ).invoke(remote, attribution(), uri, "r", null) as android.os.ParcelFileDescriptor?
            fd?.let { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).use { stream -> stream.readBytes() } } ?: ByteArray(0)
        } finally {
            release(uri, token)
        }
        return JSONObject().put("data", Base64.encodeToString(bytes, Base64.NO_WRAP))
    }
}
