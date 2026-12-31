package com.ismartcoding.plain.ui.chat

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ChatInputInsetsTest {
    @Test
    fun navigationBarInsetAppliesWhetherTheToolbarIsVisibleOrHidden() {
        val relative = "shared/src/commonMain/kotlin/com/ismartcoding/plain/ui/chat/components/ChatInput.kt"
        val source = generateSequence(File(requireNotNull(System.getProperty("user.dir")))) { it.parentFile }
            .map { File(it, relative) }.first { it.isFile }.readText()
        val composer = source.substringAfter("fun ChatInput(").substringBefore("private val attachmentPreviewSize")
        assertTrue(
            composer.substringBefore("if (hasFocus || attachments.isNotEmpty() || markdown)").contains(".navigationBarsPadding()"),
            "The outer composer must reserve the navigation bar inset before the conditional toolbar.",
        )
        assertEquals(1, Regex("navigationBarsPadding\\(\\)").findAll(composer).count(), "Apply the inset only once.")
    }
}
