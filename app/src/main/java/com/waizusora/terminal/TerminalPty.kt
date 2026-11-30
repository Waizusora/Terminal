package com.waizusora.terminal

import java.io.Closeable
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Owns one Android PTY master and its foreground shell process.
 * Output is read on a worker thread; callers must not read on the UI thread.
 */
class TerminalPty(
    private val root: String,
    private val home: String,
    rows: Int = 24,
    columns: Int = 80
) : Closeable {
    private val closed = AtomicBoolean(false)
    private val masterFd = NativeBridge.nativeStart(root, home, rows, columns)

    init {
        if (masterFd < 0) throw IOException("Unable to start terminal shell")
    }

    fun read(buffer: ByteArray): Int {
        check(!closed.get()) { "Terminal session is closed" }
        return NativeBridge.nativeRead(masterFd, buffer)
    }

    fun write(text: String) = write(text.toByteArray(Charsets.UTF_8))

    fun write(bytes: ByteArray) {
        check(!closed.get()) { "Terminal session is closed" }
        NativeBridge.nativeWrite(masterFd, bytes)
    }

    fun resize(rows: Int, columns: Int) {
        check(!closed.get()) { "Terminal session is closed" }
        NativeBridge.nativeResize(masterFd, rows.coerceAtLeast(1), columns.coerceAtLeast(1))
    }

    override fun close() {
        if (closed.compareAndSet(false, true)) NativeBridge.nativeClose(masterFd)
    }
}
