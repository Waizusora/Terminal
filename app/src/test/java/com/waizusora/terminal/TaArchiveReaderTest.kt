package com.waizusora.terminal

import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.GZIPOutputStream

class TaArchiveReaderTest {
    @Test fun extractsValidPackageAndChecksPayloadDigest() {
        val payload = "hello terminal".toByteArray()
        val archive = createArchive(payload)
        val destination = createTempDir(prefix = "ta-reader-")
        try {
            val result = TaArchiveReader.extract(ByteArrayInputStream(archive), destination, "aarch64")
            assertEquals("demo", result.metadata.id)
            assertEquals("1.0.0", result.metadata.version)
            assertEquals(1, result.fileCount)
            assertEquals("hello terminal", File(destination, "bin/hello").readText())
        } finally {
            destination.deleteRecursively()
        }
    }

    @Test fun rejectsPayloadChecksumMismatch() {
        val destination = createTempDir(prefix = "ta-reader-")
        try {
            expectInvalid {
                TaArchiveReader.extract(
                    ByteArrayInputStream(createArchive("modified".toByteArray(), checksumPayload = "original".toByteArray())),
                    destination,
                    "aarch64"
                )
            }
        } finally {
            destination.deleteRecursively()
        }
    }

    @Test fun rejectsArchitectureMismatch() {
        val destination = createTempDir(prefix = "ta-reader-")
        try {
            expectInvalid {
                TaArchiveReader.extract(ByteArrayInputStream(createArchive("data".toByteArray())), destination, "x86_64")
            }
        } finally {
            destination.deleteRecursively()
        }
    }

    private fun createArchive(payload: ByteArray, checksumPayload: ByteArray = payload): ByteArray {
        val manifest = """
            format=1
            id=demo
            version=1.0.0
            arch=aarch64
            license=MIT
        """.trimIndent().toByteArray()
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(checksumPayload).joinToString("") { "%02x".format(it) }
        val checksums = "$digest  data/bin/hello\n".toByteArray()
        val output = ByteArrayOutputStream()
        TarArchiveOutputStream(GZIPOutputStream(output)).use { tar ->
            tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
            addFile(tar, "+MANIFEST", manifest)
            addFile(tar, "+CHECKSUMS", checksums)
            addDirectory(tar, "data/")
            addDirectory(tar, "data/bin/")
            addFile(tar, "data/bin/hello", payload)
        }
        return output.toByteArray()
    }

    private fun addFile(tar: TarArchiveOutputStream, name: String, bytes: ByteArray) {
        val entry = TarArchiveEntry(name)
        entry.size = bytes.size.toLong()
        entry.mode = 0b110100100
        tar.putArchiveEntry(entry)
        tar.write(bytes)
        tar.closeArchiveEntry()
    }

    private fun addDirectory(tar: TarArchiveOutputStream, name: String) {
        val entry = TarArchiveEntry(name)
        entry.mode = 0b111101101
        tar.putArchiveEntry(entry)
        tar.closeArchiveEntry()
    }

    private fun expectInvalid(block: () -> Unit) {
        try {
            block()
            throw AssertionError("Invalid TA archive should be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected validation failure.
        }
    }
}
