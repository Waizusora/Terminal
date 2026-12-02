package com.waizusora.terminal

/**
 * Helpers for interpreting the flattened libvterm screen-cell representation.
 *
 * libvterm marks the trailing cell of a double-width glyph with UINT32_MAX;
 * JNI preserves that sentinel as the signed Kotlin Int value -1.
 */
internal object TerminalCellLayout {
    const val WIDE_CONTINUATION_CODEPOINT: Int = -1

    fun isWideContinuation(codepoint: Int): Boolean =
        codepoint == WIDE_CONTINUATION_CODEPOINT

    /** Underline enum is packed into bits 6-7 of the native cell attributes. */
    fun underlineStyle(attributes: Int): Int = (attributes ushr 6) and 0x3

    /** SGR blink is packed into bit 8 of the native cell attributes. */
    fun isBlinking(attributes: Int): Boolean = (attributes and (1 shl 8)) != 0

    /** Small-text and baseline attributes use bits 9 and 10-11. */
    fun isSmall(attributes: Int): Boolean = (attributes and (1 shl 9)) != 0
    fun baseline(attributes: Int): Int = (attributes ushr 10) and 0x3

    /** DEC double-width line mode is packed into bit 12. */
    fun isDoubleWidthLine(attributes: Int): Boolean = (attributes and (1 shl 12)) != 0
}
