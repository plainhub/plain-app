package com.ismartcoding.plain.platform.system

import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.util.Base64
import com.ismartcoding.plain.appContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.InputStream

// Google Play builds cannot declare SMS or call log permissions. When Shizuku is
// authorized, those reads run as the shell user through app_process instead.
internal object ShizukuProviderAccess {
    private val authorities = setOf("sms", "mms", "mms-sms", "call_log")

    fun handles(uri: Uri): Boolean {
        if (uri.authority !in authorities) return false
        return ShizukuHelper.isGranted()
    }

    fun query(
        uri: Uri,
        projection: Array<String>?,
        selection: String?,
        selectionArgs: Array<String>?,
        sortOrder: String?,
    ): Cursor {
        val request = JSONObject()
            .put("op", "query")
            .put("uri", uri.toString())
            .put("projection", projection?.let { JSONArray(it.toList()) } ?: JSONObject.NULL)
            .put("selection", selection ?: JSONObject.NULL)
            .put("args", selectionArgs?.let { args ->
                JSONArray().also { array -> args.forEach { array.put(it ?: JSONObject.NULL) } }
            } ?: JSONObject.NULL)
            .put("sort", sortOrder ?: JSONObject.NULL)
        val result = run(request)
        val columns = result.getJSONArray("columns")
        val names = Array(columns.length()) { columns.getString(it) }
        val cursor = MatrixCursor(names)
        val rows = result.getJSONArray("rows")
        for (rowIndex in 0 until rows.length()) {
            val row = rows.getJSONArray(rowIndex)
            val values = Array<Any?>(row.length()) { index -> value(row, index) }
            cursor.addRow(values)
        }
        return cursor
    }

    fun openInputStream(uri: Uri): InputStream {
        val request = JSONObject().put("op", "read").put("uri", uri.toString())
        val data = run(request).getString("data")
        return ByteArrayInputStream(Base64.decode(data, Base64.DEFAULT))
    }

    private fun value(row: JSONArray, index: Int): Any? {
        if (row.isNull(index)) return null
        val cell = row.get(index)
        if (cell is JSONObject && cell.has("blob")) {
            return Base64.decode(cell.getString("blob"), Base64.DEFAULT)
        }
        return cell
    }

    private fun run(request: JSONObject): JSONObject {
        val encoded = Base64.encodeToString(request.toString().toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val classpath = apkClasspath()
        val output = ShizukuHelper.exec(
            "sh",
            "-c",
            "CLASSPATH=\"$classpath\" exec app_process /system/bin com.ismartcoding.plain.platform.system.ShellProviderQuery \"\$1\"",
            "plain-provider",
            encoded,
        )
        val json = String(Base64.decode(output.trim(), Base64.DEFAULT), Charsets.UTF_8)
        return JSONObject(json)
    }

    private fun apkClasspath(): String {
        val info = appContext.applicationInfo
        val paths = mutableListOf(info.sourceDir)
        info.splitSourceDirs?.let { paths.addAll(it) }
        return paths.joinToString(":")
    }
}
