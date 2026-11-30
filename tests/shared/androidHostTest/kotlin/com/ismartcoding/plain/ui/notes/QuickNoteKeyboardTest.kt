package com.ismartcoding.plain.ui.notes

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class QuickNoteKeyboardTest {
    @Test
    fun quickNoteCanDismissTheKeyboardWithoutSavingOrConsumingNewlines() {
        val card = source("notes/components/QuickNoteCard")
        val tools = source("tools/ToolsPage")
        assertTrue("onEditorFocused = " in tools)
        assertTrue("onEditorPositioned = " in tools)
        assertTrue("dismissKeyboardOnRelease(dismissKeyboard, tapsOnly = true)" in tools)
        assertTrue("dismissKeyboard()" in card)
        assertFalse("ImeAction.Done" in card)
        assertFalse("singleLine = true" in card)
    }

    private fun source(name: String): String {
        val relative = "shared/src/commonMain/kotlin/com/ismartcoding/plain/ui/$name.kt"
        return generateSequence(File(requireNotNull(System.getProperty("user.dir")))) { it.parentFile }
            .map { File(it, relative) }.first { it.isFile }.readText()
    }
}
