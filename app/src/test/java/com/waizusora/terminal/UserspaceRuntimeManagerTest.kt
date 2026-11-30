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

class UserspaceRuntimeManagerTest {
    @Test fun installsListsAndUninstallsPackage() {
        val root = Files.createTempDirectory("terminal-runtime-test").toFile()
        try {
            val manager = UserspaceRuntimeManager(root)
            val installed = manager.install("toybox", zip("bin/toybox" to "binary", "share/doc/readme" to "docs"))
            assertTrue(java.io.File(installed.directory, "bin/toybox").isFile)
            assertEquals(listOf("toybox"), manager.listInstalled().map { it.id })

            val activation = manager.activate("toybox")
            assertEquals(1, activation.linkedFiles)
            val runtimeCommand = java.io.File(root, "bin/toybox")
            assertTrue(Files.isSymbolicLink(runtimeCommand.toPath()))

            assertTrue(manager.uninstall("toybox"))
            assertFalse(runtimeCommand.exists())
            assertFalse(Files.isSymbolicLink(runtimeCommand.toPath()))
            assertTrue(manager.listInstalled().isEmpty())
        } finally { root.deleteRecursively() }
    }

    @Test fun rejectsPathTraversalWithoutWritingOutsideRoot() {
        val root = Files.createTempDirectory("terminal-runtime-traversal").toFile()
        try {
            val manager = UserspaceRuntimeManager(root)
            val escaped = java.io.File(root.parentFile, "escaped-" + System.nanoTime())
            try {
                manager.install("badpkg", zip("../" + escaped.name to "bad"))
                throw AssertionError("Path traversal should be rejected")
            } catch (_: IllegalArgumentException) { assertFalse(escaped.exists()) }
        } finally { root.deleteRecursively() }
    }

    @Test fun rejectsInvalidPackageIds() {
        val root = Files.createTempDirectory("terminal-runtime-id").toFile()
        try {
            try {
                UserspaceRuntimeManager(root).install("../bad", ByteArrayInputStream(byteArrayOf()))
                throw AssertionError("Invalid package id should be rejected")
            } catch (_: IllegalArgumentException) { assertTrue(true) }
        } finally { root.deleteRecursively() }
    }

    private fun zip(vararg entries: Pair<String, String>): ByteArrayInputStream {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { output ->
            entries.forEach { (name, content) ->
                output.putNextEntry(ZipEntry(name))
                output.write(content.toByteArray())
                output.closeEntry()
            }
        }
        return ByteArrayInputStream(bytes.toByteArray())
    }
}
