package com.ismartcoding.plain.tests

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ismartcoding.plain.MainActivity
import com.ismartcoding.plain.ui.audio.AudioPageList
import com.ismartcoding.plain.ui.audio.AudioQueueViewModel
import com.ismartcoding.plain.ui.audio.AudioViewModel
import com.ismartcoding.plain.ui.base.dragselect.rememberListDragSelectState
import com.ismartcoding.plain.ui.base.pullrefresh.rememberRefreshLayoutState
import com.ismartcoding.plain.ui.casting.CastViewModel
import com.ismartcoding.plain.ui.tags.TagsViewModel
import com.ismartcoding.plain.ui.theme.AppTheme
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class AudioHomeScrollTest {
    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun delayedArtistsRemainVisibleAboveTabsOnFirstOpen() {
        val artistsLoaded = mutableStateOf(false)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        lateinit var list: androidx.compose.foundation.lazy.LazyListState
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    AppTheme(useDarkTheme = false) {
                        val state = rememberLazyListState()
                        list = state
                        Column(Modifier.fillMaxSize()) {
                            AudioPageList(
                                scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior(),
                                scrollState = state,
                                dragSelectState = rememberListDragSelectState({ state }),
                                tracks = emptyList(),
                                audioVM = viewModel { AudioViewModel() },
                                audioQueueVM = viewModel { AudioQueueViewModel(sourceChanges = emptyFlow()) },
                                tagsVM = viewModel { TagsViewModel() },
                                castVM = viewModel { CastViewModel() },
                                audioTagsMap = emptyMap(),
                                isAudioPlaying = false,
                                topRefreshLayoutState = rememberRefreshLayoutState {},
                                paddingValues = PaddingValues(),
                                extraBottomPadding = 0.dp,
                                paginate = false,
                                loading = false,
                                artistsHeader = {
                                    if (artistsLoaded.value) Text("Fixture artists", Modifier.height(120.dp))
                                },
                                tabsHeader = { Text("Fixture tabs", Modifier.height(48.dp)) },
                                playlistRows = {
                                    items(32) { Text("Fixture row", Modifier.height(64.dp)) }
                                },
                            )
                        }
                    }
                }
            }

            fun awaitLayout() {
                val frame = CountDownLatch(1)
                scenario.onActivity { activity ->
                    activity.window.decorView.postOnAnimation {
                        activity.window.decorView.postOnAnimation { frame.countDown() }
                    }
                }
                assertTrue("Audio list frame was not drawn", frame.await(5, TimeUnit.SECONDS))
                instrumentation.waitForIdleSync()
            }

            awaitLayout()
            scenario.onActivity { artistsLoaded.value = true }
            awaitLayout()
            scenario.onActivity {
                val visible = list.layoutInfo.visibleItemsInfo
                val artists = visible.single { it.key == "artists" }
                val tabs = visible.single { it.key == "tabs" }
                assertEquals("The Artists section must stay at the list origin", 0, list.firstVisibleItemIndex)
                assertEquals(list.layoutInfo.viewportStartOffset, artists.offset)
                assertTrue("The Artists section must be above the tabs", tabs.offset >= artists.offset + artists.size)
            }
        }
    }
}
