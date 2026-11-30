package com.waizusora.terminal

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PackageDependencyVersionTest {
    @Test fun supportsExactComparatorCaretAndTildeConstraints() {
        assertTrue(SemanticVersionConstraint.matches("1.4.2", "1.4.2"))
        assertTrue(SemanticVersionConstraint.matches("1.8.0", ">=1.4.0 <2.0.0"))
        assertTrue(SemanticVersionConstraint.matches("1.9.9", "^1.2.3"))
        assertFalse(SemanticVersionConstraint.matches("2.0.0", "^1.2.3"))
        assertTrue(SemanticVersionConstraint.matches("1.2.9", "~1.2.3"))
        assertFalse(SemanticVersionConstraint.matches("1.3.0", "~1.2.3"))
        assertTrue(SemanticVersionConstraint.matches("0.2.9", "^0.2.3"))
        assertFalse(SemanticVersionConstraint.matches("0.3.0", "^0.2.3"))
    }

    @Test fun prereleaseHasLowerPrecedenceThanRelease() {
        assertTrue(SemanticVersionConstraint.matches("1.0.0", ">1.0.0-rc.2"))
        assertTrue(SemanticVersionConstraint.matches("1.0.0-rc.10", ">1.0.0-rc.2"))
        assertFalse(SemanticVersionConstraint.matches("1.0.0-alpha", ">=1.0.0"))
    }

    @Test fun activationRejectsInstalledDependencyOutsideDeclaredRange() {
        val root = Files.createTempDirectory("terminal-version-range").toFile()
        try {
            val manager = UserspaceRuntimeManager(root)
            manager.install("libcore", zip("lib/libcore.so" to "library"), version = "1.1.0")
            manager.install(
                "consumer",
                zip("bin/consumer" to "executable"),
                dependencies = setOf("libcore"),
                dependencyConstraints = mapOf("libcore" to "^2.0.0")
            )
            try {
                manager.activate("consumer")
                throw AssertionError("An incompatible dependency version must be rejected")
            } catch (_: IllegalArgumentException) {
                assertFalse(java.io.File(root, "bin/consumer").exists())
                assertFalse(java.io.File(root, "lib/libcore.so").exists())
            }
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun activationAcceptsCompatibleDependencyVersion() {
        val root = Files.createTempDirectory("terminal-version-compatible").toFile()
        try {
            val manager = UserspaceRuntimeManager(root)
            manager.install("libcore", zip("lib/libcore.so" to "library"), version = "2.3.1")
            manager.install(
                "consumer",
                zip("bin/consumer" to "executable"),
                dependencies = setOf("libcore"),
                dependencyConstraints = mapOf("libcore" to ">=2.0.0 <3.0.0")
            )
            manager.activate("consumer")
            assertTrue(java.nio.file.Files.isSymbolicLink(java.io.File(root, "bin/consumer").toPath()))
            assertTrue(java.nio.file.Files.isSymbolicLink(java.io.File(root, "lib/libcore.so").toPath()))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun rejectsConstraintsForUndeclaredDependencies() {
        val root = Files.createTempDirectory("terminal-version-invalid").toFile()
        try {
            try {
                UserspaceRuntimeManager(root).install(
                    "consumer",
                    zip("bin/consumer" to "executable"),
                    dependencyConstraints = mapOf("libcore" to "^1.0.0")
                )
                throw AssertionError("Undeclared dependency constraints must be rejected")
            } catch (_: IllegalArgumentException) {
                assertTrue(true)
            }
        } finally {
            root.deleteRecursively()
        }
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
