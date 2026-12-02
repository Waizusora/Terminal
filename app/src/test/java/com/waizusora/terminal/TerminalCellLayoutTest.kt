package com.waizusora.terminal

import org.junit.Assert.assertEquals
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

    @Test
    fun decodesBlinkFlagIndependentlyOfUnderlineAndStyleFlags() {
        assertFalse(TerminalCellLayout.isBlinking(0))
        assertTrue(TerminalCellLayout.isBlinking(1 shl 8))
        assertTrue(TerminalCellLayout.isBlinking((1 shl 8) or 1 or (3 shl 6)))
        assertFalse(TerminalCellLayout.isBlinking(1 or 2 or 4 or 8 or 16 or 32 or (3 shl 6)))
    }

    @Test
    fun decodesAllLibvtermUnderlineStylesWithoutChangingOtherFlags() {
        assertEquals(0, TerminalCellLayout.underlineStyle(0))
        assertEquals(1, TerminalCellLayout.underlineStyle(4 or (1 shl 6)))
        assertEquals(2, TerminalCellLayout.underlineStyle(4 or (2 shl 6)))
        assertEquals(3, TerminalCellLayout.underlineStyle(4 or (3 shl 6)))
        assertEquals(2, TerminalCellLayout.underlineStyle(1 or 8 or (2 shl 6)))
    }
}
