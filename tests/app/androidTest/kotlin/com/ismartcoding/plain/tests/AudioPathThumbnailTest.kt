package com.ismartcoding.plain.tests

import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ismartcoding.plain.platform.files.decodeThumbnailBytes
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AudioPathThumbnailTest {
    @Test
    fun path_thumbnail_decodes_embedded_art_and_returns_null_without_art() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val tagged = File.createTempFile("audio-art-", ".mp3", context.cacheDir)
        val untagged = File.createTempFile("audio-no-art-", ".mp3", context.cacheDir)
        try {
            val fixture = checkNotNull(javaClass.classLoader?.getResourceAsStream("playlist-cover-red.mp3")).use { it.readBytes() }
            tagged.writeBytes(fixture)
            check(fixture.copyOfRange(0, 3).decodeToString() == "ID3")
            val tagLength = fixture.sliceArray(6..9).fold(0) { size, byte -> (size shl 7) or (byte.toInt() and 127) }
            untagged.writeBytes(fixture.copyOfRange(10 + tagLength, fixture.size))

            val bytes = checkNotNull(decodeThumbnailBytes(tagged.path, 256, 256, false, "", ""))
            val cover = checkNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
            try {
                val center = cover.getPixel(cover.width / 2, cover.height / 2)
                assertTrue("The thumbnail should show the red embedded artwork", android.graphics.Color.red(center) > 200)
                assertTrue("The thumbnail should preserve the red artwork", android.graphics.Color.green(center) < 40)
            } finally {
                cover.recycle()
            }
            assertNull(decodeThumbnailBytes(untagged.path, 256, 256, false, "", ""))
        } finally {
            tagged.delete()
            untagged.delete()
        }
    }
}
