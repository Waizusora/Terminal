package com.waizusora.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TaPackageManifestTest {
    @Test fun parsesValidManifestAndDependencyConstraints() {
        val metadata = TaPackageManifest.parse(
            """
            format=1
            id=demo
            version=1.2.3
            arch=aarch64
            license=MIT
            description=Demo package
            maintainer=Terminal Team
            depends=libc,libssl
            conflicts=old-libssl
            requires.libc=^1.0.0
            x-channel=stable
            """.trimIndent()
        )

        assertEquals("demo", metadata.id)
        assertEquals("1.2.3", metadata.version)
        assertEquals("aarch64", metadata.architecture)
        assertEquals("MIT", metadata.license)
        assertEquals(setOf("libc", "libssl"), metadata.dependencies)
        assertEquals(setOf("old-libssl"), metadata.conflicts)
        assertEquals("^1.0.0", metadata.dependencyConstraints["libc"])
        assertNull(metadata.dependencyConstraints["libssl"])
    }

    @Test fun acceptsArchitectureIndependentPackages() {
        val metadata = TaPackageManifest.parse(
            """
            format=1
            id=docs
            version=0.1.0
            arch=all
            license=Apache-2.0
            """.trimIndent()
        )
        assertEquals("all", metadata.architecture)
    }

    @Test fun rejectsDuplicateKeysAndUnknownFields() {
        assertInvalid(
            """
            format=1
            id=demo
            id=other
            version=1.0.0
            arch=all
            license=MIT
            """
        )
        assertInvalid(
            """
            format=1
            id=demo
            version=1.0.0
            arch=all
            license=MIT
            mystery=value
            """
        )
    }

    @Test fun rejectsInvalidDependenciesAndUndeclaredConstraints() {
        assertInvalid(
            """
            format=1
            id=demo
            version=1.0.0
            arch=all
            license=MIT
            depends=libc,libc
            """
        )
        assertInvalid(
            """
            format=1
            id=demo
            version=1.0.0
            arch=all
            license=MIT
            requires.libc=^1.0.0
            """
        )
    }

    @Test fun rejectsUnsupportedFormatArchitectureAndInvalidVersion() {
        assertInvalid(
            """
            format=2
            id=demo
            version=1.0.0
            arch=all
            license=MIT
            """
        )
        assertInvalid(
            """
            format=1
            id=demo
            version=1.0
            arch=all
            license=MIT
            """
        )
        assertInvalid(
            """
            format=1
            id=demo
            version=1.0.0
            arch=armv7
            license=MIT
            """
        )
    }

    private fun assertInvalid(source: String) {
        try {
            TaPackageManifest.parse(source.trimIndent())
            throw AssertionError("Invalid TA manifest should be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected validation failure.
        }
    }
}
