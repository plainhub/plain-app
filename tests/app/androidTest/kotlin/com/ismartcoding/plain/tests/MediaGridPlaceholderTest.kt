package com.ismartcoding.plain.tests

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.view.PixelCopy
import android.view.View.MeasureSpec
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import coil3.SingletonImageLoader
import coil3.decode.DataSource
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.size.Scale
import com.ismartcoding.plain.MainActivity
import com.ismartcoding.plain.models.MediaBucketCover
import com.ismartcoding.plain.ui.media.FileEntryThumb
import com.ismartcoding.plain.ui.media.MediaGridThumbnail
import com.ismartcoding.plain.ui.media.MediaThumbnailGrid
import com.ismartcoding.plain.ui.media.ThumbnailPlaceholder
import com.ismartcoding.plain.ui.media.viewer.previewer.rememberPreviewerState
import com.ismartcoding.plain.ui.media.viewer.previewer.rememberTransformItemState
import com.ismartcoding.plain.ui.theme.AppTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.io.path.createTempDirectory
import kotlin.math.roundToInt
import kotlin.time.Instant

@RunWith(AndroidJUnit4::class)
class MediaGridPlaceholderTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun firstDrawShowsTheThumbHash() {
        val image = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    val view = ComposeView(activity)
                    view.setContent {
                        AppTheme(useDarkTheme = false, amoledDarkTheme = false) {
                            ThumbnailPlaceholder("2BoDBwAAAAAAAAAAAAAAAAAAAAAAAAAA", Modifier.fillMaxSize())
                        }
                    }
                    activity.setContentView(view)
                    val size = MeasureSpec.makeMeasureSpec(image.width, MeasureSpec.EXACTLY)
                    view.measure(size, size)
                    view.layout(0, 0, image.width, image.height)
                    view.draw(Canvas(image))
                }
                assertEquals(Color.rgb(199, 57, 35), image.getPixel(32, 32))
            }
        } finally {
            image.recycle()
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 29)
    fun localPhotoDrawsTheCachedThumbnailOnTheFirstFrameOfEachReturn() = runBlocking {
        val context = instrumentation.targetContext
        val resolver = context.contentResolver
        val name = "grid-cache-${UUID.randomUUID()}.svg"
        val side = 96
        val photoColor = Color.rgb(23, 118, 86)
        val uri = checkNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/svg+xml")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }))
        val frame = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        try {
            val svg = """<svg xmlns="http://www.w3.org/2000/svg" width="96" height="96"><rect x="24" y="24" width="48" height="48" fill="#177656"/></svg>"""
            checkNotNull(resolver.openOutputStream(uri)).bufferedWriter().use { output ->
                output.write(svg)
            }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            val request = ImageRequest.Builder(context).data(uri.toString()).size(side)
                .scale(Scale.FIT).precision(Precision.INEXACT).allowHardware(false).build()
            val loader = SingletonImageLoader.get(context)
            check((loader.execute(request) as SuccessResult).memoryCacheKey != null)
            assertEquals(DataSource.MEMORY_CACHE, (loader.execute(request) as SuccessResult).dataSource)

            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                repeat(12) { pass ->
                    scenario.onActivity { activity ->
                        val scroll = LazyGridState()
                        val view = ComposeView(activity)
                        view.setContent {
                            AppTheme(useDarkTheme = false) {
                                LazyVerticalGrid(GridCells.Fixed(1), Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.White), state = scroll) {
                                    items(12, key = { it }) { index ->
                                        if (index == 0) {
                                            MediaGridThumbnail(uri.toString(), name, name, Instant.fromEpochMilliseconds(0), null,
                                                rememberTransformItemState(), rememberPreviewerState())
                                        } else Box(Modifier.fillMaxWidth().aspectRatio(1f))
                                    }
                                }
                            }
                        }
                        activity.setContentView(view)
                        val size = MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY)
                        fun drawAt(index: Int) {
                            scroll.requestScrollToItem(index)
                            view.forceLayout()
                            view.measure(size, size)
                            view.layout(0, 0, side, side)
                            view.draw(Canvas(frame))
                            assertEquals(index, scroll.firstVisibleItemIndex)
                        }
                        drawAt(0)
                        drawAt(10)
                        drawAt(0)
                        assertEquals("Cached photo on return ${pass + 1}", photoColor, frame.getPixel(48, 48))
                        assertEquals("Background on return ${pass + 1}", Color.WHITE, frame.getPixel(12, 12))
                    }
                }
            }
        } finally {
            frame.recycle()
            check(resolver.delete(uri, null, null) == 1)
        }
        Unit
    }

    @Test
    fun gridShowsThemeColorAndThumbHashUntilThumbnailsAreAvailable() {
        val folder = createTempDirectory(instrumentation.targetContext.cacheDir.toPath(), "grid-placeholder-").toFile()
        val missingImage = File(folder, "missing.png")
        val missingVideo = File(folder, "missing.mp4")
        val validImage = File(folder, "preview.png")
        val previewColor = Color.rgb(23, 118, 86)
        val thumbHash = "2BoDBwAAAAAAAAAAAAAAAAAAAAAAAAAA"
        val updatedAt = Instant.fromEpochMilliseconds(0)
        writePreview(validImage, previewColor)
        val dark = mutableStateOf(false)
        val amoled = mutableStateOf(false)
        val sample = AtomicReference<Rect>()

        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var activity: MainActivity
                scenario.onActivity {
                    activity = it
                    it.setContent {
                        AppTheme(useDarkTheme = dark.value, amoledDarkTheme = amoled.value) {
                            Row(
                                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Row(Modifier.captureBounds(sample)) {
                                    for (file in listOf(missingImage, missingVideo, validImage)) {
                                        androidx.compose.foundation.layout.Box(Modifier.width(72.dp)) {
                                            MediaGridThumbnail(
                                                uri = file.path,
                                                path = file.path,
                                                key = file.name,
                                                thumbHash = if (file == missingImage) null else thumbHash,
                                                updatedAt = updatedAt,
                                                itemState = rememberTransformItemState(),
                                                previewerState = rememberPreviewerState(),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                assertGrid(activity, sample, Color.rgb(227, 225, 241), previewColor)
                scenario.onActivity { dark.value = true }
                assertGrid(activity, sample, Color.rgb(51, 52, 64), previewColor)
                scenario.onActivity { amoled.value = true }
                assertGrid(activity, sample, Color.rgb(51, 52, 64), previewColor)
            }
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun fileEntryThumbnailsCropLandscapeAndPortraitToSquares() {
        val folder = createTempDirectory(instrumentation.targetContext.cacheDir.toPath(), "file-entry-thumbnails-").toFile()
        val landscape = File(folder, "landscape.png")
        val portrait = File(folder, "portrait.png")
        val sample = AtomicReference<Rect>()

        try {
            writePreview(landscape, Color.RED, width = 32, height = 16)
            writePreview(portrait, Color.BLUE, width = 16, height = 32)
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var activity: MainActivity
                scenario.onActivity {
                    activity = it
                    it.setContent {
                        AppTheme(useDarkTheme = false) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Row(Modifier.background(androidx.compose.ui.graphics.Color.White).captureBounds(sample)) {
                                    val previewerState = rememberPreviewerState()
                                    val widthPx = with(LocalDensity.current) { 48.dp.toPx() }.toInt()
                                    for (file in listOf(landscape, portrait)) {
                                        FileEntryThumb(
                                            name = file.name,
                                            path = file.absolutePath,
                                            isDir = false,
                                            isMedia = true,
                                            itemState = rememberTransformItemState(),
                                            previewerState = previewerState,
                                            widthPx = widthPx,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                val landscapePixels = List(5) { Color.RED }
                val portraitPixels = List(5) { Color.BLUE }
                assertScreenshot(activity, sample, landscapePixels + portraitPixels) { bitmap ->
                    val side = bitmap.height
                    assertEquals(side * 2, bitmap.width)
                    val center = side / 2
                    val nearEdge = side / 8
                    val farEdge = side - nearEdge - 1
                    listOf(
                        bitmap.getPixel(center, center),
                        bitmap.getPixel(nearEdge, center),
                        bitmap.getPixel(farEdge, center),
                        bitmap.getPixel(center, nearEdge),
                        bitmap.getPixel(center, farEdge),
                        bitmap.getPixel(side + center, center),
                        bitmap.getPixel(side + center, nearEdge),
                        bitmap.getPixel(side + center, farEdge),
                        bitmap.getPixel(side + nearEdge, center),
                        bitmap.getPixel(side + farEdge, center),
                    )
                }
            }
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun folderPreviewFillsTheSameCircleForAnyNumberOfCovers() {
        val folder = createTempDirectory(instrumentation.targetContext.cacheDir.toPath(), "folder-preview-").toFile()
        val colors = listOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW)
        val previewSize = 40.dp
        val sample = AtomicReference<Rect>()

        try {
            val updatedAt = Instant.fromEpochMilliseconds(0)
            val covers = colors.mapIndexed { index, color ->
                val file = File(folder, "preview-$index.png")
                writePreview(file, color)
                MediaBucketCover(file.path, updatedAt, null)
            }
            val missing = MediaBucketCover(File(folder, "missing.png").path, updatedAt, null)
            val previews = listOf(
                listOf(missing),
                listOf(covers[0], missing),
                listOf(covers[0], missing, covers[1]),
                listOf(covers[0], missing, covers[1], covers[2]),
                covers,
            )
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var activity: MainActivity
                scenario.onActivity {
                    activity = it
                    it.setContent {
                        AppTheme(useDarkTheme = false) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                                Row(Modifier.background(androidx.compose.ui.graphics.Color.White).captureBounds(sample)) {
                                    for (items in previews) {
                                        MediaThumbnailGrid(
                                            items = items,
                                            contentDescription = null,
                                            modifier = Modifier.size(previewSize),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                val expected = List(4) { Color.rgb(227, 225, 241) } +
                    List(3) { Color.BLACK } + List(4) { Color.RED } +
                    listOf(Color.RED, Color.GREEN, Color.RED, Color.GREEN) +
                    listOf(Color.RED, Color.RED, Color.GREEN, Color.BLUE) +
                    colors + List(previews.size) { Color.WHITE }
                assertScreenshot(activity, sample, expected) { bitmap ->
                    val side = bitmap.width / previews.size
                    val midHeight = bitmap.height / 2
                    buildList {
                        add(bitmap.getPixel(side / 2, 1))
                        add(bitmap.getPixel(1, midHeight))
                        add(bitmap.getPixel(side - 2, midHeight))
                        add(bitmap.getPixel(side / 2, bitmap.height - 2))
                        add(bitmap.getPixel(side / 4, midHeight))
                        add(bitmap.getPixel(side * 3 / 4, midHeight))
                        add(bitmap.getPixel(side / 2, bitmap.height * 7 / 10))
                        for (tile in 1 until previews.size) {
                            val left = tile * side
                            for (y in listOf(bitmap.height / 8, bitmap.height * 7 / 8)) {
                                add(bitmap.getPixel(left + side / 4, y))
                                add(bitmap.getPixel(left + side * 3 / 4, y))
                            }
                        }
                        for (tile in previews.indices) {
                            add(bitmap.getPixel(tile * side + side / 8, bitmap.height / 8))
                        }
                    }
                }
            }
        } finally {
            folder.deleteRecursively()
        }
    }

    private fun writePreview(file: File, color: Int, width: Int = 16, height: Int = 16) {
        val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            image.eraseColor(color)
            file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            image.recycle()
        }
    }

    private fun Modifier.captureBounds(sample: AtomicReference<Rect>) = onGloballyPositioned { coordinates ->
        val start = coordinates.positionInWindow()
        val left = start.x.roundToInt()
        val top = start.y.roundToInt()
        sample.set(Rect(left, top, left + coordinates.size.width, top + coordinates.size.height))
    }

    private fun assertGrid(
        activity: MainActivity,
        sample: AtomicReference<Rect>,
        placeholder: Int,
        previewColor: Int,
    ) {
        val wanted = listOf(placeholder, Color.rgb(199, 57, 35), previewColor)
        assertScreenshot(activity, sample, wanted) { bitmap ->
            val side = bitmap.width / wanted.size
            List(wanted.size) { tile ->
                val x = tile * side + side / 4
                val y = bitmap.height / 2
                val pixel = bitmap.getPixel(x, y)
                val uniform = (x until x + side / 2).all { col ->
                    (y - bitmap.height / 4 until y + bitmap.height / 4).all { row ->
                        bitmap.getPixel(col, row) == pixel
                    }
                }
                if (uniform) pixel else Color.TRANSPARENT
            }
        }
    }

    private fun assertScreenshot(
        activity: MainActivity,
        sample: AtomicReference<Rect>,
        expected: List<Int>,
        read: (Bitmap) -> List<Int>,
    ) {
        val deadline = SystemClock.elapsedRealtime() + 5_000
        var observed: List<Int>? = null
        while (SystemClock.elapsedRealtime() < deadline) {
            instrumentation.waitForIdleSync()
            val bounds = sample.get()
            if (bounds != null) {
                val bitmap = Bitmap.createBitmap(bounds.width(), bounds.height(), Bitmap.Config.ARGB_8888)
                try {
                    val result = CompletableFuture<Int>()
                    instrumentation.runOnMainSync {
                        PixelCopy.request(activity.window, bounds, bitmap, { result.complete(it) }, Handler(Looper.getMainLooper()))
                    }
                    assertEquals(PixelCopy.SUCCESS, result.get(3, TimeUnit.SECONDS).toInt())
                    observed = read(bitmap)
                    if (observed == expected) return
                } finally {
                    bitmap.recycle()
                }
            }
            SystemClock.sleep(50)
        }
        assertEquals(expected, observed)
    }
}
