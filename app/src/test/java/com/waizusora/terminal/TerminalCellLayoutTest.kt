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
    fun decodesSmallTextAndBaselineAttributesIndependently() {
        assertFalse(TerminalCellLayout.isSmall(0))
        assertTrue(TerminalCellLayout.isSmall(1 shl 9))
        assertEquals(0, TerminalCellLayout.baseline(0))
        assertEquals(1, TerminalCellLayout.baseline(1 shl 10))
        assertEquals(2, TerminalCellLayout.baseline(2 shl 10))
        assertEquals(3, TerminalCellLayout.baseline(3 shl 10))
        assertEquals(2, TerminalCellLayout.baseline((1 shl 9) or (2 shl 10)))
    }

    @Test
    fun decodesDoubleWidthLineFlagWithoutConfusingTextAttributes() {
        assertFalse(TerminalCellLayout.isDoubleWidthLine(0))
        assertTrue(TerminalCellLayout.isDoubleWidthLine(1 shl 12))
        assertTrue(TerminalCellLayout.isDoubleWidthLine((1 shl 12) or 1 or (3 shl 6)))
        assertFalse(TerminalCellLayout.isDoubleWidthLine(1 or 2 or 4 or 8 or 16 or 32 or (3 shl 6) or (1 shl 9)))
    }

    @Test
    fun decodesDoubleHeightTopAndBottomModesIndependently() {
        assertEquals(0, TerminalCellLayout.doubleHeightMode(0))
        assertTrue(TerminalCellLayout.isDoubleHeightTop(1 shl 13))
        assertFalse(TerminalCellLayout.isDoubleHeightBottom(1 shl 13))
        assertTrue(TerminalCellLayout.isDoubleHeightBottom(2 shl 13))
        assertFalse(TerminalCellLayout.isDoubleHeightTop(2 shl 13))
        assertEquals(3, TerminalCellLayout.doubleHeightMode(3 shl 13))
        val combined = (1 shl 12) or (2 shl 13) or (1 shl 8) or (1 shl 9)
        assertTrue(TerminalCellLayout.isDoubleWidthLine(combined))
        assertTrue(TerminalCellLayout.isDoubleHeightBottom(combined))
        assertTrue(TerminalCellLayout.isBlinking(combined))
        assertTrue(TerminalCellLayout.isSmall(combined))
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
