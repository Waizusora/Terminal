package com.waizusora.terminal

import java.io.File

/** Resolves package dependencies from the installed userspace package metadata. */
class PackageDependencyResolver(private val packagesRoot: File) {
    data class PackageMetadata(
        val id: String,
        val version: String,
        val dependencies: Set<String>,
        val conflicts: Set<String>,
        val versionConstraints: Map<String, String>
    )

    fun resolveInstallOrder(packageId: String): List<PackageMetadata> {
        validateId(packageId)
        val installed = readInstalledPackages()
        val ordered = LinkedHashMap<String, PackageMetadata>()
        val visiting = LinkedHashSet<String>()

        fun visit(id: String) {
            if (id in ordered) return
            require(id !in visiting) {
                "Package dependency cycle detected: ${(visiting + id).joinToString(" -> ")}"
            }
            val metadata = installed[id]
                ?: throw IllegalArgumentException("Missing package dependency: $id")
            visiting += id
            metadata.dependencies.sorted().forEach(::visit)
            visiting -= id
            ordered[id] = metadata
        }

        visit(packageId)
        ordered.values.forEach { metadata ->
            metadata.versionConstraints.forEach { (dependencyId, constraint) ->
                val dependency = installed[dependencyId]
                    ?: throw IllegalArgumentException("Missing package dependency: $dependencyId")
                require(SemanticVersionConstraint.matches(dependency.version, constraint)) {
                    "Package ${metadata.id} requires ${dependency.id} $constraint, but ${dependency.version} is installed"
                }
            }
        }
        val selectedIds = ordered.keys
        ordered.values.forEach { metadata ->
            val conflicting = metadata.conflicts.intersect(installed.keys)
            require(conflicting.isEmpty()) {
                "Package ${metadata.id} conflicts with installed package(s): ${conflicting.sorted().joinToString()}"
            }
            val reverseConflict = installed.values
                .filter { it.id !in selectedIds && metadata.id in it.conflicts }
                .map { it.id }
            require(reverseConflict.isEmpty()) {
                "Installed package(s) conflict with ${metadata.id}: ${reverseConflict.sorted().joinToString()}"
            }
        }
        return ordered.values.toList()
    }

    /** Returns every direct and transitive reverse dependency, nearest first. */
    fun dependentsOf(packageId: String): List<String> {
        validateId(packageId)
        val installed = readInstalledPackages()
        val discovered = LinkedHashSet<String>()
        val frontier = ArrayDeque<String>()
        frontier.add(packageId)
        while (frontier.isNotEmpty()) {
            val dependency = frontier.removeFirst()
            installed.values
                .asSequence()
                .filter { dependency in it.dependencies && it.id !in discovered }
                .map { it.id }
                .sorted()
                .forEach { dependent ->
                    discovered += dependent
                    frontier.addLast(dependent)
                }
        }
        return discovered.toList()
    }

    private fun readInstalledPackages(): Map<String, PackageMetadata> {
        if (!packagesRoot.isDirectory) return emptyMap()
        val result = LinkedHashMap<String, PackageMetadata>()
        packagesRoot.listFiles()?.filter { it.isDirectory }?.forEach { directory ->
            val marker = File(directory, ".terminal-package")
            if (!marker.isFile) return@forEach
            val values = LinkedHashMap<String, String>()
            marker.readLines().filter { it.isNotBlank() }.forEach { line ->
                val separator = line.indexOf('=')
                require(separator > 0) { "Invalid package metadata in ${directory.name}" }
                val key = line.substring(0, separator).trim()
                require(key.isNotEmpty() && values.put(key, line.substring(separator + 1).trim()) == null) {
                    "Duplicate package metadata key '$key' in ${directory.name}"
                }
            }
            val id = values["id"] ?: throw IllegalArgumentException("Package metadata has no id: ${directory.name}")
            validateId(id)
            require(id == directory.name) { "Package metadata id does not match directory: ${directory.name}" }
            val dependencies = parseIds(values["depends"].orEmpty(), id, "dependency")
            val conflicts = parseIds(values["conflicts"].orEmpty(), id, "conflict")
            require(id !in dependencies && id !in conflicts) { "Package cannot depend on or conflict with itself: $id" }
            val version = values["version"]?.takeIf { it.isNotBlank() } ?: "0.1.0"
            SemanticVersionConstraint.validateVersion(version)
            val constraints = values.filterKeys { it.startsWith("requires.") }
                .mapKeys { it.key.removePrefix("requires.") }
            constraints.forEach { (dependencyId, constraint) ->
                validateId(dependencyId)
                require(dependencyId in dependencies) {
                    "Version constraint references undeclared dependency '$dependencyId' in $id"
                }
                SemanticVersionConstraint.validateConstraint(constraint)
            }
            val metadata = PackageMetadata(
                id = id,
                version = version,
                dependencies = dependencies,
                conflicts = conflicts,
                versionConstraints = constraints
            )
            require(result.put(id, metadata) == null) { "Duplicate installed package id: $id" }
        }
        return result
    }

    private fun parseIds(value: String, owner: String, kind: String): Set<String> =
        value.split(',').map { it.trim() }.filter { it.isNotEmpty() }.onEach {
            try {
                validateId(it)
            } catch (failure: IllegalArgumentException) {
                throw IllegalArgumentException("Invalid $kind '$it' declared by $owner", failure)
            }
        }.toSet().also { parsed ->
            require(parsed.size == value.split(',').count { it.isNotBlank() }) {
                "Duplicate $kind declared by $owner"
            }
        }

    private fun validateId(id: String) {
        require(id.matches(Regex("[a-zA-Z0-9][a-zA-Z0-9._+-]{0,63}"))) {
            "Invalid package id: $id"
        }
    }
}
