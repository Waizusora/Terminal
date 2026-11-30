package com.waizusora.terminal

import java.io.File
import java.nio.file.Files

/**
 * Exposes package commands and shared libraries through the private userspace root.
 *
 * Only links owned by this activation registry are removed. Existing regular files
 * are never overwritten, and a package with a conflicting command is rejected.
 */
class RuntimeActivation(private val filesRoot: File) {
    private val packagesRoot = File(filesRoot, "opt/packages")
    private val registryRoot = File(filesRoot, "var/lib/terminal/activation")

    data class ActivationResult(val packageId: String, val linkedFiles: Int)

    fun activate(packageId: String): ActivationResult {
        requireValidId(packageId)
        val packageRoot = File(packagesRoot, packageId).canonicalFile
        require(File(packageRoot, ".terminal-package").isFile) { "Package is not installed: $packageId" }
        ensureDirectory(registryRoot)
        val manifest = File(registryRoot, "$packageId.links")
        if (manifest.isFile) return ActivationResult(packageId, manifest.readLines().size)

        val candidates = listOf(
            "bin" to "bin",
            "usr/bin" to "bin",
            "lib" to "lib",
            "lib64" to "lib64",
            "usr/lib" to "lib",
            "usr/lib64" to "lib64"
        )
        val planned = ArrayList<Pair<File, File>>()
        candidates.forEach { (sourceRelative, destinationRelative) ->
            val sourceDirectory = File(packageRoot, sourceRelative)
            if (!sourceDirectory.isDirectory) return@forEach
            sourceDirectory.walkTopDown().filter { it.isFile }.forEach { source ->
                val relative = source.relativeTo(sourceDirectory).path
                val destination = File(File(filesRoot, destinationRelative), relative).absoluteFile
                val canonicalDestination = File(destination.parentFile, destination.name).absoluteFile
                val canonicalSource = source.canonicalFile
                require(canonicalSource.toPath().startsWith(packageRoot.toPath())) {
                    "Package entry escapes package root"
                }
                val previous = planned.firstOrNull { it.first == canonicalDestination }
                require(previous == null) { "Package contains colliding runtime paths: $destination" }
                planned += canonicalDestination to canonicalSource
            }
        }

        val created = ArrayList<Pair<File, File>>()
        try {
            planned.forEach { (link, target) ->
                ensureDirectory(link.parentFile!!)
                if (Files.isSymbolicLink(link.toPath())) {
                    val existing = Files.readSymbolicLink(link.toPath())
                    require(link.parentFile.toPath().resolve(existing).normalize() == target.toPath()) {
                        "Runtime path is already linked to another package: $link"
                    }
                } else {
                    require(!link.exists()) { "Runtime path already exists: $link" }
                    Files.createSymbolicLink(link.toPath(), target.toPath())
                    created += link to target
                }
            }
            val manifestContent = planned.joinToString(separator = "\n") { (link, target) ->
                link.relativeTo(filesRoot.absoluteFile).path + "\t" +
                    target.relativeTo(filesRoot.absoluteFile).path
            }
            val temporary = File(registryRoot, "$packageId.links.tmp")
            temporary.writeText(manifestContent, Charsets.UTF_8)
            try {
                Files.move(temporary.toPath(), manifest.toPath())
            } catch (failure: Throwable) {
                temporary.delete()
                throw failure
            }
            return ActivationResult(packageId, planned.size)
        } catch (failure: Throwable) {
            created.asReversed().forEach { (link, _) -> Files.deleteIfExists(link.toPath()) }
            throw failure
        }
    }

    fun deactivate(packageId: String): Boolean {
        requireValidId(packageId)
        val manifest = File(registryRoot, "$packageId.links")
        if (!manifest.isFile) return false
        manifest.readLines().filter { it.isNotBlank() }.forEach { line ->
            val fields = line.split('\t')
            require(fields.size == 2) { "Invalid activation manifest" }
            val link = File(filesRoot, fields[0]).absoluteFile
            val target = File(filesRoot, fields[1]).absoluteFile
            if (Files.isSymbolicLink(link.toPath())) {
                val actual = link.parentFile.toPath().resolve(Files.readSymbolicLink(link.toPath())).normalize()
                if (actual == target.toPath().normalize()) Files.delete(link.toPath())
            }
        }
        return manifest.delete()
    }

    private fun ensureDirectory(directory: File) {
        require(directory.isDirectory || directory.mkdirs()) { "Cannot create runtime directory: $directory" }
    }

    private fun requireValidId(id: String) {
        require(id.matches(Regex("[a-zA-Z0-9][a-zA-Z0-9._+-]{0,63}"))) { "Invalid package id" }
    }
}
