package com.ismartcoding.plain.tests

import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ismartcoding.plain.MainActivity
import com.ismartcoding.plain.models.File
import com.ismartcoding.plain.ui.audio.AudioQueueViewModel
import com.ismartcoding.plain.ui.files.components.FileListItem
import com.ismartcoding.plain.ui.theme.AppTheme
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.time.Instant

@RunWith(AndroidJUnit4::class)
class FileListItemPlaybackTransitionTest {
    @Test
    fun playbackExpandsAndCollapsesTheCardThroughIntermediateHeights() {
        val track = File(
            name = "Transition fixture.wav",
            path = "/transition-fixture.wav",
            createdAt = null,
            updatedAt = Instant.fromEpochSeconds(0),
            size = 0L,
            isDir = false,
            childCount = 0,
        )
        val laidOut = CountDownLatch(1)
        val heights = mutableListOf<Int>()
        lateinit var queue: AudioQueueViewModel

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    AppTheme(useDarkTheme = false) {
                        queue = viewModel { AudioQueueViewModel(sourceChanges = emptyFlow()) }
                        Column {
                            Box(Modifier.onSizeChanged {
                                heights += it.height
                                laidOut.countDown()
                            }) {
                                FileListItem(
                                    file = track, isSelected = false, isSelectMode = false,
                                    onClick = { queue.selectedPath.value = track.path }, onLongClick = {},
                                    audioQueueVM = queue, showDate = false,
                                    thumbnail = { Box(Modifier.size(48.dp)) },
                                )
                            }
                            Text("Next file")
                        }
                    }
                }
            }

            assertTrue("Initial card was not laid out", laidOut.await(5, TimeUnit.SECONDS))
            var collapsed = 0
            scenario.onActivity { activity ->
                collapsed = heights.last()
                val row = checkNotNull(findComposeRoot(activity.window.decorView)).semanticsOwner.rootSemanticsNode
                    .descendants().single { node ->
                        node.config.getOrNull(SemanticsActions.OnClick) != null &&
                            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == track.name } == true
                    }
                assertTrue(row.config[SemanticsActions.OnClick].action?.invoke() == true)
            }

            awaitFrames(scenario)
            var expanded = 0
            scenario.onActivity {
                expanded = heights.last()
                assertTrue("The card must make room for the controls", expanded > collapsed)
                assertTrue("Playback controls jumped straight to full height: $heights",
                    heights.any { it in (collapsed + 1) until expanded })
                heights.clear()
                queue.selectedPath.value = ""
            }

            awaitFrames(scenario)
            scenario.onActivity {
                assertEquals(collapsed, heights.last())
                assertTrue("The card jumped straight to its collapsed height: $heights",
                    heights.any { it in (collapsed + 1) until expanded })
            }
        }
    }

    private fun findComposeRoot(view: View): ViewRootForTest? = when (view) {
        is ViewRootForTest -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { findComposeRoot(view.getChildAt(it)) }
        else -> null
    }

    private fun SemanticsNode.descendants(): Sequence<SemanticsNode> =
        sequenceOf(this) + children.asSequence().flatMap { it.descendants() }

    private fun awaitFrames(scenario: ActivityScenario<MainActivity>) {
        val settled = CountDownLatch(1)
        scenario.onActivity { activity ->
            activity.window.decorView.postOnAnimationDelayed({ settled.countDown() }, 600)
        }
        assertTrue("Playback card did not finish laying out", settled.await(5, TimeUnit.SECONDS))
    }
}
