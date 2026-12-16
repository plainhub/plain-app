package com.ismartcoding.plain.ui.tools

import android.content.ContentValues
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.ismartcoding.plain.appContext
import okio.Path

internal actual suspend fun saveCameraMedia(movie: Path, photo: Boolean) {
    val resolver = appContext.contentResolver
    val collection = if (photo) MediaStore.Images.Media.EXTERNAL_CONTENT_URI else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, if (photo) movie.name.removeSuffix(".mp4") + ".jpg" else movie.name)
        put(MediaStore.MediaColumns.MIME_TYPE, if (photo) "image/jpeg" else "video/mp4")
        if (Build.VERSION.SDK_INT >= 29) {
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DCIM + "/PlainApp")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
    }
    val uri = checkNotNull(resolver.insert(collection, values))
    try {
        checkNotNull(resolver.openOutputStream(uri)).use { output ->
            if (photo) {
                val reader = MediaMetadataRetriever()
                try {
                    reader.setDataSource(movie.toString())
                    val frame = checkNotNull(reader.getFrameAtTime(0))
                    try { check(frame.compress(Bitmap.CompressFormat.JPEG, 95, output)) } finally { frame.recycle() }
                } finally {
                    reader.release()
                }
            } else movie.toFile().inputStream().use { it.copyTo(output) }
        }
        if (Build.VERSION.SDK_INT >= 29) {
            check(resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null) == 1)
        }
    } catch (e: Exception) {
        resolver.delete(uri, null, null)
        throw e
    }
}
