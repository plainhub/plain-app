package com.ismartcoding.plain.ui.search

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GlobalSearchControlsTest {
    private fun searchSource(file: String): String {
        val path = "shared/src/commonMain/kotlin/com/ismartcoding/plain/ui/search/$file.kt"
        return generateSequence(File(requireNotNull(System.getProperty("user.dir")))) { it.parentFile }
            .map { File(it, path) }.first { it.isFile }.readText()
    }

    @Test
    fun devicePickerRendersTheArrowWithAPainterAndReusesTheRoundCheckbox() {
        val source = searchSource("GlobalSearchDeviceFilter")
        assertTrue("painterResource(UiRes.drawable.chevron_down)" in source, "PIcon must receive a painter to render the arrow")
        assertTrue("CheckCircle(" in source, "The device rows must render the shared round checkbox")
        assertFalse("TriStateCheckbox(" in source)
    }

    @Test
    fun pressFeedbackIsClippedBeforeTheControlHandlesInput() {
        val picker = searchSource("GlobalSearchDeviceFilter").substringBefore("    if (open)")
        val tabs = searchSource("GlobalSearchTabs")
        assertTrue(
            Regex("""\.clip\(CircleShape\)\.background\(colors\.primaryContainer\)\s*\.clickable""").containsMatchIn(picker),
            "The device button must clip its press feedback to the same shape as its fill",
        )
        assertTrue(
            Regex("""\.clip\(MaterialTheme\.shapes\.small\)\s*\.selectable""").containsMatchIn(tabs),
            "Tabs must clip their press feedback to rounded corners",
        )
    }

    @Test
    fun selectedTabUnderlineFollowsTheTextInsteadOfTheTapArea() {
        val tabs = searchSource("GlobalSearchTabs")
        assertTrue("Modifier.minimumInteractiveComponentSize()" in tabs, "Keep the full tab touch target")
        assertTrue("modifier = Modifier.padding(vertical = 8.dp)" in tabs, "Use the same label padding as the device pill")
        assertTrue(".align(Alignment.BottomCenter).padding(bottom = 2.dp)" in tabs, "Keep the underline within the label padding")
        assertFalse("Modifier.weight(1f).wrapContentHeight()" in tabs, "Do not stretch the label to push the underline to the bottom")
    }

    @Test
    fun searchShowsTheLocalDeviceNameInsteadOfThisDevice() {
        val page = searchSource("GlobalSearchPage")
        val picker = searchSource("GlobalSearchDeviceFilter")
        val results = searchSource("GlobalSearchResults")
        assertFalse("Res.string.this_device" in picker)
        assertFalse("Res.string.this_device" in results)
        assertTrue("Prefs.deviceName.collectAsState()" in page)
        assertTrue("SearchDeviceChoice(localDeviceName," in picker)
        assertTrue("if (local in selected) localDeviceName" in picker)
        assertTrue("else localDeviceName" in results)
    }

    @Test
    fun mediaHitsUseGalleryTilesAndOtherHitsSpanTheWholeGrid() {
        val results = searchSource("GlobalSearchResults")
        val rows = searchSource("GlobalSearchRows")
        assertTrue("LazyVerticalGrid(" in results)
        assertTrue("if (hit.source.isSearchMedia()) 1 else maxLineSpan" in results)
        assertTrue("GlobalSearchMediaTile(" in results)
        assertTrue("MediaGridThumbnail(" in rows)
        assertFalse("TransformImageViewWithUri(" in rows)
    }

    @Test
    fun emptySearchKeepsItsTopControlsWithoutExtraButtonsOrHistory() {
        val results = searchSource("GlobalSearchResults")
        assertFalse("Res.string.search_in_all_types" in results)
        assertFalse("Res.string.clear_search_term" in results)
        assertFalse("GlobalSearchRecentSection(" in results)
        val page = searchSource("GlobalSearchPage")
        assertFalse("GlobalSearchRecentSection(" in page)
        assertTrue("GlobalSearchTabs(" in page)
        assertTrue("Res.string.clear_search_term" in searchSource("GlobalSearchTopBar"))
        assertFalse("SearchHistoryClient" in searchSource("GlobalSearchViewModel"))
    }
}
