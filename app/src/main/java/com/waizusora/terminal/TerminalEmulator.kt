package com.waizusora.terminal

import java.io.Closeable
import java.util.concurrent.atomic.AtomicBoolean

/** Stateful VT screen parser. Feed raw PTY output; read the rendered screen snapshot. */
class TerminalEmulator(
    rows: Int = 24,
    columns: Int = 80
) : Closeable {
    private val closed = AtomicBoolean(false)
    private val handle = NativeBridge.nativeScreenCreate(rows, columns)

    init {
        check(handle != 0L) { "Unable to create libvterm screen" }
    }

    fun feed(bytes: ByteArray, length: Int = bytes.size) {
        check(!closed.get()) { "Terminal emulator is closed" }
        require(length in 0..bytes.size)
        if (length == 0) return
        NativeBridge.nativeScreenFeed(handle, if (length == bytes.size) bytes else bytes.copyOf(length))
    }

    fun cells(): IntArray {
        if (closed.get()) return IntArray(0)
        return NativeBridge.nativeScreenCells(handle)
    }

    /** Returns one complete Unicode glyph string per terminal cell. */
    fun glyphs(): Array<String> {
        if (closed.get()) return emptyArray()
        return NativeBridge.nativeScreenGlyphs(handle)
    }

    fun snapshot(): String {
        if (closed.get()) return ""
        return NativeBridge.nativeScreenSnapshot(handle)
    }

    /** Returns up to [maxLines] completed lines, oldest first. */
    fun scrollback(maxLines: Int = 2000): String {
        if (closed.get() || maxLines <= 0) return ""
        return NativeBridge.nativeScreenScrollback(handle, maxLines.coerceAtMost(2000))
    }

    fun resize(rows: Int, columns: Int) {
        check(!closed.get()) { "Terminal emulator is closed" }
        NativeBridge.nativeScreenResize(handle, rows.coerceIn(1, 500), columns.coerceIn(1, 500))
    }

    override fun close() {
        if (closed.compareAndSet(false, true)) NativeBridge.nativeScreenDestroy(handle)
    }
}
