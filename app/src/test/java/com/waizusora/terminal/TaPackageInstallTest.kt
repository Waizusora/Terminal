package com.waizusora.terminal

import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.GZIPOutputStream

class TaPackageInstallTest {
    @Test fun installsTaPackageAndPersistsValidatedMetadata() {
        val root = Files.createTempDirectory("terminal-ta-install").toFile()
        try {
            val manager = UserspaceRuntimeManager(root)
            manager.installTa(ByteArrayInputStream(packageArchive()), "aarch64")
            val installed = File(root, "opt/packages/demo")
            assertTrue(File(installed, "bin/demo").isFile)
            assertEquals("TA executable", File(installed, "bin/demo").readText())
            val marker = File(installed, ".terminal-package").readText()
            assertTrue(marker.contains("version=1.0.0"))
            assertTrue(marker.contains("license=MIT"))
            assertEquals(1, manager.listInstalled().single().fileCount)
            manager.activate("demo")
            assertTrue(Files.isSymbolicLink(File(root, "bin/demo").toPath()))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun rejectsTaPackageWithMissingDependencyWithoutPromotingFiles() {
        val root = Files.createTempDirectory("terminal-ta-dependency").toFile()
        try {
            val manager = UserspaceRuntimeManager(root)
            try {
                manager.installTa(ByteArrayInputStream(packageArchive(depends = "missing")), "aarch64")
                throw AssertionError("Missing dependency must be rejected")
            } catch (_: IllegalArgumentException) {
                assertTrue(manager.listInstalled().isEmpty())
                assertTrue(File(root, "opt/packages").listFiles().orEmpty().isEmpty())
            }
        } finally {
            root.deleteRecursively()
        }
    }

    private fun packageArchive(depends: String = ""): ByteArray {
        val payload = "TA executable".toByteArray()
        val manifest = buildString {
            append("format=1\n")
            append("id=demo\n")
            append("version=1.0.0\n")
            append("arch=aarch64\n")
            append("license=MIT\n")
            if (depends.isNotEmpty()) append("depends=").append(depends).append('\n')
        }.toByteArray()
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(payload).joinToString("") { "%02x".format(it) }
        val checksums = "$digest  data/bin/demo\n".toByteArray()
        val bytes = ByteArrayOutputStream()
        TarArchiveOutputStream(GZIPOutputStream(bytes)).use { tar ->
            addFile(tar, "+MANIFEST", manifest)
            addFile(tar, "+CHECKSUMS", checksums)
            addDirectory(tar, "data/")
            addDirectory(tar, "data/bin/")
            addFile(tar, "data/bin/demo", payload)
        }
        return bytes.toByteArray()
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
        tar.putArchiveEntry(entry)
        tar.closeArchiveEntry()
    }
}
