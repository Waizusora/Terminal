package com.waizusora.terminal

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TerminalCellLayoutTest {
    @Test
    fun recognizesOnlyLibvtermWideContinuationSentinel() {
        assertTrue(TerminalCellLayout.isWideContinuation(-1))
        assertFalse(TerminalCellLayout.isWideContinuation(0))
        assertFalse(TerminalCellLayout.isWideContinuation(0x20))
        assertFalse(TerminalCellLayout.isWideContinuation(0x1F642))
        assertFalse(TerminalCellLayout.isWideContinuation(0x10FFFF))
    }
}
