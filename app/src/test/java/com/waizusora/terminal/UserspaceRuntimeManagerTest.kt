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

    @Test fun resolvesAndActivatesDependenciesBeforeRequestedPackage() {
        val root = Files.createTempDirectory("terminal-runtime-dependencies").toFile()
        try {
            val manager = UserspaceRuntimeManager(root)
            manager.install("libcore", zip("lib/libcore.so" to "library"))
            manager.install(
                "demo",
                zip("bin/demo" to "executable"),
                dependencies = setOf("libcore"),
                version = "1.2.0"
            )

            val order = PackageDependencyResolver(java.io.File(root, "opt/packages"))
                .resolveInstallOrder("demo")
            assertEquals(listOf("libcore", "demo"), order.map { it.id })
            assertEquals("1.2.0", order.last().version)

            manager.activate("demo")
            assertTrue(Files.isSymbolicLink(java.io.File(root, "lib/libcore.so").toPath()))
            assertTrue(Files.isSymbolicLink(java.io.File(root, "bin/demo").toPath()))

            try {
                manager.uninstall("libcore")
                throw AssertionError("A required dependency must not be uninstallable")
            } catch (_: IllegalArgumentException) {
                assertTrue(java.io.File(root, "opt/packages/libcore").isDirectory)
            }

            assertTrue(manager.uninstall("demo"))
            assertTrue(manager.uninstall("libcore"))
        } finally { root.deleteRecursively() }
    }

    @Test fun rejectsMissingDependenciesAndDependencyCycles() {
        val root = Files.createTempDirectory("terminal-runtime-dependency-errors").toFile()
        try {
            val manager = UserspaceRuntimeManager(root)
            manager.install(
                "needs-missing",
                zip("bin/tool" to "tool"),
                dependencies = setOf("missing")
            )
            try {
                manager.activate("needs-missing")
                throw AssertionError("Missing dependencies must be rejected")
            } catch (_: IllegalArgumentException) {
                assertFalse(java.io.File(root, "bin/tool").exists())
            }

            manager.install("cycle-a", zip("bin/a" to "a"), dependencies = setOf("cycle-b"))
            manager.install("cycle-b", zip("bin/b" to "b"), dependencies = setOf("cycle-a"))
            try {
                manager.activate("cycle-a")
                throw AssertionError("Dependency cycles must be rejected")
            } catch (_: IllegalArgumentException) {
                assertFalse(java.io.File(root, "bin/a").exists())
                assertFalse(java.io.File(root, "bin/b").exists())
            }
        } finally { root.deleteRecursively() }
    }

    @Test fun rejectsConflictingInstalledPackages() {
        val root = Files.createTempDirectory("terminal-runtime-conflicts").toFile()
        try {
            val manager = UserspaceRuntimeManager(root)
            manager.install("provider-a", zip("bin/a" to "a"))
            manager.install(
                "provider-b",
                zip("bin/b" to "b"),
                conflicts = setOf("provider-a")
            )
            try {
                manager.activate("provider-b")
                throw AssertionError("Conflicting installed packages must be rejected")
            } catch (_: IllegalArgumentException) {
                assertFalse(java.io.File(root, "bin/a").exists())
                assertFalse(java.io.File(root, "bin/b").exists())
            }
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
