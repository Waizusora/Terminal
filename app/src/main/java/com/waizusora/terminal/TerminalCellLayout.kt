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
}
