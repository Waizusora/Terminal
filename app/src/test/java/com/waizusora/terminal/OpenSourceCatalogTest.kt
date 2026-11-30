package com.waizusora.terminal

import org.junit.Assert.assertTrue
import org.junit.Test

class OpenSourceCatalogTest {
    @Test fun entriesAreSortedAndHaveRequiredFields() {
        assertTrue(OpenSourceCatalog.entries.zipWithNext().all { (a, b) ->
            a.name.lowercase() <= b.name.lowercase()
        })
        assertTrue(OpenSourceCatalog.entries.all {
            it.name.isNotBlank() && it.copyright.isNotBlank() && it.license.isNotBlank()
        })
    }

    @Test fun outputUsesRequestedThreeLineOrder() {
        val output = OpenSourceCatalog.render()
        assertTrue(output.contains("Gradle Wrapper\nCopyright (c) Gradle, Inc. and contributors\nApache-2.0"))
        assertTrue(output.contains("Terminal\nCopyright (c) Waizusora\nMIT"))
    }
}
