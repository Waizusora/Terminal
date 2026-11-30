package com.waizusora.terminal

/** Strict parser for the UTF-8 key/value manifest embedded in a .ta package. */
internal object TaPackageManifest {
    data class Metadata(
        val id: String,
        val version: String,
        val architecture: String,
        val license: String,
        val description: String?,
        val maintainer: String?,
        val dependencies: Set<String>,
        val conflicts: Set<String>,
        val dependencyConstraints: Map<String, String>
    )

    private val packageIdPattern = Regex("[a-zA-Z0-9][a-zA-Z0-9._+-]{0,63}")
    private val licensePattern = Regex("(?:[A-Za-z0-9.+-]+|LicenseRef-[A-Za-z0-9.-]+)")

    fun parse(source: String): Metadata {
        val values = LinkedHashMap<String, String>()
        source.lineSequence().forEachIndexed { index, raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
            val separator = line.indexOf('=')
            require(separator > 0) { "Invalid TA manifest line ${index + 1}" }
            val key = line.substring(0, separator).trim()
            val value = line.substring(separator + 1).trim()
            require(key.matches(Regex("[A-Za-z][A-Za-z0-9._+-]*"))) {
                "Invalid TA manifest key at line ${index + 1}"
            }
            require(value.isNotEmpty()) { "Empty TA manifest value for '$key'" }
            require(values.put(key, value) == null) { "Duplicate TA manifest key: $key" }
        }

        val known = setOf(
            "format", "id", "version", "arch", "license", "description",
            "maintainer", "depends", "conflicts"
        )
        values.keys.forEach { key ->
            require(key in known || key.startsWith("requires.") || key.startsWith("x-")) {
                "Unknown TA manifest key: $key"
            }
        }
        require(values["format"] == "1") { "Unsupported TA package format" }

        val id = values.required("id")
        require(packageIdPattern.matches(id)) { "Invalid TA package id: $id" }
        val version = values.required("version")
        SemanticVersionConstraint.validateVersion(version)

        val architecture = values.required("arch")
        require(architecture in setOf("all", "aarch64", "x86_64")) {
            "Unsupported TA package architecture: $architecture"
        }
        val license = values.required("license")
        require(licensePattern.matches(license)) { "Invalid TA package license identifier" }

        val dependencies = parseIds(values["depends"].orEmpty(), "dependency")
        val conflicts = parseIds(values["conflicts"].orEmpty(), "conflict")
        require(id !in dependencies && id !in conflicts) {
            "TA package cannot depend on or conflict with itself"
        }

        val constraints = values.filterKeys { it.startsWith("requires.") }
            .mapKeys { it.key.removePrefix("requires.") }
        constraints.forEach { (dependencyId, constraint) ->
            require(packageIdPattern.matches(dependencyId)) {
                "Invalid dependency id in version constraint: $dependencyId"
            }
            require(dependencyId in dependencies) {
                "Version constraint references undeclared dependency '$dependencyId'"
            }
            SemanticVersionConstraint.validateConstraint(constraint)
        }

        return Metadata(
            id = id,
            version = version,
            architecture = architecture,
            license = license,
            description = values["description"],
            maintainer = values["maintainer"],
            dependencies = dependencies,
            conflicts = conflicts,
            dependencyConstraints = constraints
        )
    }

    private fun parseIds(raw: String, kind: String): Set<String> {
        if (raw.isBlank()) return emptySet()
        val entries = raw.split(',').map(String::trim)
        require(entries.all(String::isNotEmpty)) { "Empty $kind entry in TA manifest" }
        entries.forEach { value ->
            require(packageIdPattern.matches(value)) { "Invalid $kind id: $value" }
        }
        require(entries.toSet().size == entries.size) { "Duplicate $kind in TA manifest" }
        return entries.toSet()
    }

    private fun Map<String, String>.required(key: String): String =
        this[key] ?: throw IllegalArgumentException("Missing TA manifest key: $key")
}
