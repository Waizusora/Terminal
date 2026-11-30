package com.waizusora.terminal

import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/** Installs isolated userspace packages below files/opt/packages. */
class UserspaceRuntimeManager(private val filesRoot: File) {
    private val packagesRoot = File(filesRoot, "opt/packages")
    private val stagingRoot = File(filesRoot, "opt/.staging")

    data class InstalledPackage(val id: String, val directory: File, val fileCount: Int)

    fun install(
        id: String,
        archive: InputStream,
        dependencies: Set<String> = emptySet(),
        conflicts: Set<String> = emptySet(),
        version: String = "0.1.0",
        dependencyConstraints: Map<String, String> = emptyMap()
    ): InstalledPackage {
        validateId(id)
        SemanticVersionConstraint.validateVersion(version)
        dependencies.forEach(::validateId)
        conflicts.forEach(::validateId)
        require(id !in dependencies && id !in conflicts) {
            "Package cannot depend on or conflict with itself"
        }
        require(dependencyConstraints.keys.all { it in dependencies }) {
            "Version constraints may only be declared for package dependencies"
        }
        dependencyConstraints.values.forEach(SemanticVersionConstraint::validateConstraint)
        check(packagesRoot.exists() || packagesRoot.mkdirs()) { "Cannot create package directory" }
        check(stagingRoot.exists() || stagingRoot.mkdirs()) { "Cannot create staging directory" }

        val staging = File(stagingRoot, id + "-" + System.nanoTime())
        check(staging.mkdir()) { "Cannot create package staging directory" }
        var promoted = false
        try {
            val count = extractSafely(archive, staging)
            require(count > 0) { "Package archive is empty" }
            File(staging, ".terminal-package").writeText(
                buildString {
                    append("id=").append(id).append('\n')
                    append("version=").append(version).append('\n')
                    append("depends=").append(dependencies.sorted().joinToString(",")).append('\n')
                    append("conflicts=").append(conflicts.sorted().joinToString(",")).append('\n')
                    dependencyConstraints.toSortedMap().forEach { (dependencyId, constraint) ->
                        append("requires.").append(dependencyId).append('=').append(constraint).append('\n')
                    }
                    append("files=").append(count).append('\n')
                    append("format=2\n")
                },
                Charsets.UTF_8
            )

            val target = File(packagesRoot, id)
            if (target.exists()) {
                val activationRoot = File(filesRoot, "var/lib/terminal/activation")
                val activeDependents = PackageDependencyResolver(packagesRoot)
                    .dependentsOf(id)
                    .filter { File(activationRoot, "$it.links").isFile }
                require(!File(activationRoot, "$id.links").isFile && activeDependents.isEmpty()) {
                    "Cannot replace active package $id; deactivate it and active dependent package(s) first: " +
                        activeDependents.joinToString().ifEmpty { "package is active" }
                }
            }
            val backup = File(stagingRoot, id + "-backup-" + System.nanoTime())
            if (target.exists()) move(target, backup)
            try {
                move(staging, target)
                promoted = true
                backup.deleteRecursively()
            } catch (failure: Throwable) {
                if (backup.exists() && !target.exists()) move(backup, target)
                throw failure
            }
            return InstalledPackage(id, target, count)
        } finally {
            if (!promoted) staging.deleteRecursively()
        }
    }

    /** Installs a validated format-1 .ta archive. */
    fun installTa(archive: InputStream, expectedArchitecture: String): InstalledPackage {
        check(packagesRoot.exists() || packagesRoot.mkdirs()) { "Cannot create package directory" }
        check(stagingRoot.exists() || stagingRoot.mkdirs()) { "Cannot create staging directory" }

        val staging = File(stagingRoot, "ta-" + System.nanoTime())
        check(staging.mkdir()) { "Cannot create package staging directory" }
        var promoted = false
        try {
            val result = TaArchiveReader.extract(archive, staging, expectedArchitecture)
            val metadata = result.metadata
            val installed = listInstalled().associateBy { it.id }

            metadata.dependencies.forEach { dependencyId ->
                require(dependencyId in installed) {
                    "Missing package dependency: $dependencyId"
                }
                PackageDependencyResolver(packagesRoot).resolveInstallOrder(dependencyId)
                val dependencyMarker = File(installed.getValue(dependencyId).directory, ".terminal-package")
                val dependencyVersion = dependencyMarker.readLines()
                    .firstOrNull { it.startsWith("version=") }
                    ?.substringAfter('=') ?: "0.1.0"
                val constraint = metadata.dependencyConstraints[dependencyId]
                if (constraint != null) {
                    require(SemanticVersionConstraint.matches(dependencyVersion, constraint)) {
                        "Package ${metadata.id} requires $dependencyId $constraint, but $dependencyVersion is installed"
                    }
                }
            }

            val installedIds = installed.keys
            val conflicts = metadata.conflicts.intersect(installedIds)
            require(conflicts.isEmpty()) {
                "Package ${metadata.id} conflicts with installed package(s): ${conflicts.sorted().joinToString()}"
            }
            val reverseConflicts = installed.values.filter { packageInfo ->
                val marker = File(packageInfo.directory, ".terminal-package")
                marker.readLines().any { line ->
                    line.startsWith("conflicts=") &&
                        metadata.id in line.substringAfter('=').split(',').map(String::trim)
                }
            }.map { it.id }
            require(reverseConflicts.isEmpty()) {
                "Installed package(s) conflict with ${metadata.id}: ${reverseConflicts.sorted().joinToString()}"
            }

            File(staging, ".terminal-package").writeText(
                buildString {
                    append("id=").append(metadata.id).append('\n')
                    append("version=").append(metadata.version).append('\n')
                    append("depends=").append(metadata.dependencies.sorted().joinToString(",")).append('\n')
                    append("conflicts=").append(metadata.conflicts.sorted().joinToString(",")).append('\n')
                    metadata.dependencyConstraints.toSortedMap().forEach { (dependencyId, constraint) ->
                        append("requires.").append(dependencyId).append('=').append(constraint).append('\n')
                    }
                    append("arch=").append(metadata.architecture).append('\n')
                    append("license=").append(metadata.license).append('\n')
                    append("files=").append(result.fileCount).append('\n')
                    append("format=2\n")
                },
                Charsets.UTF_8
            )

            val id = metadata.id
            val target = File(packagesRoot, id)
            if (target.exists()) {
                val activationRoot = File(filesRoot, "var/lib/terminal/activation")
                val activeDependents = PackageDependencyResolver(packagesRoot)
                    .dependentsOf(id)
                    .filter { File(activationRoot, "$it.links").isFile }
                require(!File(activationRoot, "$id.links").isFile && activeDependents.isEmpty()) {
                    "Cannot replace active package $id; deactivate it and active dependent package(s) first: " +
                        activeDependents.joinToString().ifEmpty { "package is active" }
                }
            }

            val backup = File(stagingRoot, id + "-backup-" + System.nanoTime())
            if (target.exists()) move(target, backup)
            try {
                move(staging, target)
                promoted = true
                backup.deleteRecursively()
            } catch (failure: Throwable) {
                if (backup.exists() && !target.exists()) move(backup, target)
                throw failure
            }
            return InstalledPackage(id, target, result.fileCount)
        } finally {
            if (!promoted) staging.deleteRecursively()
        }
    }

    fun listInstalled(): List<InstalledPackage> {
        if (!packagesRoot.isDirectory) return emptyList()
        return packagesRoot.listFiles()
            ?.filter { it.isDirectory && File(it, ".terminal-package").isFile }
            ?.mapNotNull { directory ->
                val metadata = runCatching {
                    File(directory, ".terminal-package").readLines()
                        .associate { it.substringBefore('=') to it.substringAfter('=', "") }
                }.getOrNull() ?: return@mapNotNull null
                val id = metadata["id"] ?: return@mapNotNull null
                InstalledPackage(id, directory, metadata["files"]?.toIntOrNull() ?: 0)
            }
            ?.sortedBy { it.id } ?: emptyList()
    }

    /** Activates dependencies first, then the requested package. */
    fun activate(id: String): RuntimeActivation.ActivationResult {
        validateId(id)
        val order = PackageDependencyResolver(packagesRoot).resolveInstallOrder(id)
        val activation = RuntimeActivation(filesRoot)
        val newlyActivated = ArrayList<String>()
        try {
            var requestedResult: RuntimeActivation.ActivationResult? = null
            order.forEach { metadata ->
                val marker = File(filesRoot, "var/lib/terminal/activation/${metadata.id}.links")
                val wasActive = marker.isFile
                val result = activation.activate(metadata.id)
                if (!wasActive) newlyActivated += metadata.id
                if (metadata.id == id) requestedResult = result
            }
            return requireNotNull(requestedResult)
        } catch (failure: Throwable) {
            newlyActivated.asReversed().forEach { packageId ->
                runCatching { activation.deactivate(packageId) }
            }
            throw failure
        }
    }

    /** Removes runtime links only when no installed package depends on this package. */
    fun deactivate(id: String): Boolean {
        validateId(id)
        val activeDependents = PackageDependencyResolver(packagesRoot).dependentsOf(id)
            .filter { File(filesRoot, "var/lib/terminal/activation/$it.links").isFile }
        require(activeDependents.isEmpty()) {
            "Cannot deactivate $id while active package(s) depend on it: ${activeDependents.joinToString()}"
        }
        return RuntimeActivation(filesRoot).deactivate(id)
    }

    fun uninstall(id: String): Boolean {
        validateId(id)
        val target = File(packagesRoot, id)
        if (!target.isDirectory || !File(target, ".terminal-package").isFile) return false
        val dependents = PackageDependencyResolver(packagesRoot).dependentsOf(id)
        require(dependents.isEmpty()) {
            "Cannot uninstall $id; required by package(s): ${dependents.joinToString()}"
        }
        deactivate(id)
        return target.deleteRecursively()
    }

    private fun extractSafely(input: InputStream, destination: File): Int {
        var fileCount = 0
        var totalBytes = 0L
        val seen = HashSet<String>()
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val rawName = entry.name
                require(
                    rawName.isNotBlank() &&
                        !rawName.startsWith("/") &&
                        !rawName.startsWith("\\")
                ) { "Invalid archive path" }
                require('\\' !in rawName) { "Backslashes are not allowed in archive paths" }

                val name = if (entry.isDirectory && rawName.endsWith('/')) {
                    rawName.dropLast(1)
                } else {
                    rawName
                }
                require(
                    name.isNotBlank() &&
                        name.split('/').none { it.isEmpty() || it == "." || it == ".." }
                ) { "Archive path traversal detected" }
                require(seen.add(name)) { "Duplicate archive entry: $name" }

                val output = File(destination, name).canonicalFile
                val root = destination.canonicalFile
                require(output.toPath().startsWith(root.toPath())) {
                    "Archive path escapes package root"
                }

                if (entry.isDirectory) {
                    require(output.isDirectory || output.mkdirs()) {
                        "Cannot create package directory"
                    }
                } else {
                    fileCount++
                    require(fileCount <= MAX_FILES) { "Package contains too many files" }
                    check(
                        output.parentFile?.isDirectory == true ||
                            output.parentFile?.mkdirs() == true
                    ) { "Cannot create package path" }

                    output.outputStream().buffered().use { sink ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var entryBytes = 0L
                        while (true) {
                            val read = zip.read(buffer)
                            if (read < 0) break
                            entryBytes += read
                            totalBytes += read
                            require(
                                entryBytes <= MAX_ENTRY_BYTES &&
                                    totalBytes <= MAX_PACKAGE_BYTES
                            ) { "Package archive exceeds extraction limits" }
                            sink.write(buffer, 0, read)
                        }
                    }
                    if (name.startsWith("bin/") || name.startsWith("usr/bin/")) {
                        output.setExecutable(true, false)
                    }
                }
                zip.closeEntry()
            }
        }
        return fileCount
    }

    private fun move(source: File, target: File) {
        try {
            java.nio.file.Files.move(
                source.toPath(),
                target.toPath(),
                java.nio.file.StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
            java.nio.file.Files.move(source.toPath(), target.toPath())
        }
    }

    private fun validateId(id: String) {
        require(id.matches(Regex("[a-zA-Z0-9][a-zA-Z0-9._+-]{0,63}"))) {
            "Invalid package id"
        }
    }

    companion object {
        private const val MAX_FILES = 10_000
        private const val MAX_ENTRY_BYTES = 64L * 1024 * 1024
        private const val MAX_PACKAGE_BYTES = 256L * 1024 * 1024
    }
}
