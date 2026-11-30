package com.waizusora.terminal

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RuntimeActivationTest {
    @Test fun activatesAndDeactivatesPackageCommandsAndLibraries() {
        val root = Files.createTempDirectory("terminal-activation").toFile()
        try {
            UserspaceRuntimeManager(root).install(
                "demo",
                archive("bin/demo" to "executable", "lib/libdemo.so" to "library")
            )
            val activation = RuntimeActivation(root)
            val result = activation.activate("demo")
            assertEquals(2, result.linkedFiles)
            assertTrue(Files.isSymbolicLink(java.io.File(root, "bin/demo").toPath()))
            assertTrue(Files.isSymbolicLink(java.io.File(root, "lib/libdemo.so").toPath()))
            assertTrue(activation.deactivate("demo"))
            assertFalse(java.io.File(root, "bin/demo").exists())
            assertFalse(java.io.File(root, "lib/libdemo.so").exists())
        } finally { root.deleteRecursively() }
    }

    @Test fun refusesToOverwriteExistingRuntimeFiles() {
        val root = Files.createTempDirectory("terminal-activation-conflict").toFile()
        try {
            UserspaceRuntimeManager(root).install("demo", archive("bin/ls" to "package"))
            val bin = java.io.File(root, "bin")
            bin.mkdirs()
            java.io.File(bin, "ls").writeText("user file")
            try {
                RuntimeActivation(root).activate("demo")
                throw AssertionError("Activation should reject an existing command")
            } catch (_: IllegalArgumentException) {
                assertEquals("user file", java.io.File(bin, "ls").readText())
            }
        } finally { root.deleteRecursively() }
    }

    private fun archive(vararg entries: Pair<String, String>): ByteArrayInputStream {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            entries.forEach { (name, value) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(value.toByteArray())
                zip.closeEntry()
            }
        }
        return ByteArrayInputStream(bytes.toByteArray())
    }
}
