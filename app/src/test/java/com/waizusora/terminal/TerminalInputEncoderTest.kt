package com.waizusora.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TerminalInputEncoderTest {
    @Test
    fun unmodifiedKeysUseStandardTerminalSequences() {
        val encoder = TerminalInputEncoder()
        assertEquals("\u001b[A", encoder.encodeKey("↑"))
        assertEquals("\u001b[B", encoder.encodeKey("↓"))
        assertEquals("\u001b[C", encoder.encodeKey("→"))
        assertEquals("\u001b[D", encoder.encodeKey("←"))
        assertEquals("\u001b[H", encoder.encodeKey("HOME"))
        assertEquals("\u001b[F", encoder.encodeKey("END"))
        assertEquals("\u001b[5~", encoder.encodeKey("PGUP"))
        assertEquals("\u001b[6~", encoder.encodeKey("PGDN"))
        assertEquals("\t", encoder.encodeKey("TAB"))
    }

    @Test
    fun ctrlTextMapsAsciiControlCharacters() {
        val encoder = TerminalInputEncoder()
        encoder.toggleCtrl()
        assertEquals("\u0003", encoder.encodeText("c"))
        assertFalse(encoder.ctrlEnabled)
        assertEquals("\u0004", run {
            encoder.toggleCtrl()
            encoder.encodeText("d")
        })
        assertEquals("\u001a", run {
            encoder.toggleCtrl()
            encoder.encodeText("z")
        })
    }

    @Test
    fun altTextPrefixesEscapeAndPreservesUnicode() {
        val encoder = TerminalInputEncoder()
        encoder.toggleAlt()
        assertEquals("\u001b日本語🙂", encoder.encodeText("日本語🙂"))
        assertFalse(encoder.altEnabled)
    }

    @Test
    fun ctrlAndAltCombineForNavigation() {
        val encoder = TerminalInputEncoder()
        encoder.toggleCtrl()
        encoder.toggleAlt()
        assertEquals("\u001b[1;7C", encoder.encodeKey("→"))
        assertFalse(encoder.ctrlEnabled)
        assertFalse(encoder.altEnabled)
    }

    @Test
    fun ctrlAndAltTabUsesBackTabSequence() {
        val encoder = TerminalInputEncoder()
        encoder.toggleCtrl()
        encoder.toggleAlt()
        assertEquals("\u001b[1;7Z", encoder.encodeKey("TAB"))
    }

    @Test
    fun modifierKeysToggleWithoutProducingOutput() {
        val encoder = TerminalInputEncoder()
        assertNull(encoder.encodeKey("CTRL"))
        assertTrue(encoder.ctrlEnabled)
        assertNull(encoder.encodeKey("ALT"))
        assertTrue(encoder.altEnabled)
        assertEquals("\u001b", encoder.encodeKey("ESC"))
        assertFalse(encoder.ctrlEnabled)
        assertFalse(encoder.altEnabled)
    }

    @Test
    fun unknownKeysPassThroughAndConsumeModifiers() {
        val encoder = TerminalInputEncoder()
        encoder.toggleAlt()
        assertEquals("x", encoder.encodeKey("x"))
        assertFalse(encoder.altEnabled)
    }

    @Test
    fun emptyTextDoesNotConsumePendingModifiers() {
        val encoder = TerminalInputEncoder()
        encoder.toggleCtrl()
        assertEquals("", encoder.encodeText(""))
        assertTrue(encoder.ctrlEnabled)
    }

    @Test
    fun physicalNavigationUsesUnmodifiedSequences() {
        val encoder = TerminalInputEncoder()
        assertEquals("\u001b[A", encoder.encodePhysicalKey("UP", false, false))
        assertEquals("\u001b[D", encoder.encodePhysicalKey("LEFT", false, false))
        assertEquals("\u001b[5~", encoder.encodePhysicalKey("PGUP", false, false))
        assertEquals("\u001b[6~", encoder.encodePhysicalKey("PGDN", false, false))
        assertNull(encoder.encodePhysicalKey("F1", false, false))
    }

    @Test
    fun physicalNavigationPreservesCtrlAndAltModifiers() {
        val encoder = TerminalInputEncoder()
        assertEquals("\u001b[1;5A", encoder.encodePhysicalKey("UP", true, false))
        assertEquals("\u001b[1;3D", encoder.encodePhysicalKey("LEFT", false, true))
        assertEquals("\u001b[1;7C", encoder.encodePhysicalKey("RIGHT", true, true))
        assertEquals("\u001b[1;7Z", encoder.encodePhysicalKey("TAB", true, true))
    }

    @Test
    fun physicalCtrlAndAltTextDoesNotChangeStickyModifierState() {
        val encoder = TerminalInputEncoder()
        encoder.toggleCtrl()
        assertEquals("\u0003", encoder.encodePhysicalText("c", true, false))
        assertTrue(encoder.ctrlEnabled)
        assertEquals("\u001bA", encoder.encodePhysicalText("A", false, true))
        assertTrue(encoder.ctrlEnabled)
        encoder.clearModifiers()
        assertFalse(encoder.ctrlEnabled)
    }

    @Test
    fun physicalTextPreservesUnicodeAndControlCharacters() {
        val encoder = TerminalInputEncoder()
        assertEquals("日本語🙂", encoder.encodePhysicalText("日本語🙂", true, false))
        assertEquals("\u0003", encoder.encodePhysicalText("\u0003", true, false))
        assertEquals("\u001b🙂", encoder.encodePhysicalText("🙂", false, true))
    }
}
