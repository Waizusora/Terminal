package com.waizusora.terminal

data class LicenseEntry(
    val name: String,
    val copyright: String,
    val license: String
)

object OpenSourceCatalog {
    // Keep this list limited to components actually shipped or distributed by this repository.
    // Update it whenever a runtime dependency or native third-party component is added.
    val entries = listOf(
        LicenseEntry(
            name = "Terminal",
            copyright = "Copyright (c) Waizusora",
            license = "MIT"
        ),
        LicenseEntry(
            name = "Gradle Wrapper",
            copyright = "Copyright (c) Gradle, Inc. and contributors",
            license = "Apache-2.0"
        )
    ).sortedBy { it.name.lowercase() }

    fun render(): String = buildString {
        entries.forEachIndexed { index, entry ->
            if (index > 0) append('\n')
            append(entry.name).append('\n')
            append(entry.copyright).append('\n')
            append(entry.license).append('\n')
        }
    }
}
