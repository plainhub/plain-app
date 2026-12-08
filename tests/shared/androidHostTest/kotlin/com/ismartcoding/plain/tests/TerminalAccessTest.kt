package com.ismartcoding.plain.tests

import com.ismartcoding.plain.rust.host.terminal.TerminalAccess
import com.ismartcoding.plain.rust.host.terminal.terminalHostname
import com.ismartcoding.plain.rust.host.terminal.terminalHostnameAssignment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TerminalAccessTest {
    @Test
    fun authorizedRootDoesNotDependOnShizuku() {
        assertEquals(TerminalAccess.ROOT, TerminalAccess.select(true) { error("Shizuku must not be checked") })
    }

    @Test
    fun withoutRootAuthorizedAdbRemainsAvailable() {
        assertEquals(TerminalAccess.ADB, TerminalAccess.select(false) { true })
    }

    @Test
    fun withoutEitherAuthorizationCmdIsUnavailable() {
        assertNull(TerminalAccess.select(false) { false })
    }
    @Test
    fun deviceNameIsShownLiterallyWithoutTerminalControlCharacters() {
        assertEquals("Pixel 9", terminalHostname(" Pixel 9\r\n "))
        assertEquals("Android", terminalHostname("\r\n"))
        assertEquals(
            """HOSTNAME='Sam'\''s $(printf literal)'""",
            terminalHostnameAssignment("Sam's $(printf literal)"),
        )
    }
}
