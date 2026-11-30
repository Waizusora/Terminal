package com.waizusora.terminal

import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/** Installs isolated userspace packages below files/opt/packages. */
class UserspaceRuntimeManager(private val filesRoot: File) {
    private val packagesRoot = File(filesRoot, "opt/packages")
    private val stagingRoot = File(filesRoot, "opt/.staging")

    data class InstalledPackage(val id: String, val directory: File, val fileCount: Int)

    fun install(id: String, archive: InputStream): InstalledPackage {
        validateId(id)
        check(packagesRoot.exists() || packagesRoot.mkdirs()) { "Cannot create package directory" }
        check(stagingRoot.exists() || stagingRoot.mkdirs()) { "Cannot create staging directory" }
        val staging = File(stagingRoot, "$id-${System.nanoTime()}")
        check(staging.mkdir()) { "Cannot create package staging directory" }
        var promoted = false
        try {
            val count = extractSafely(archive, staging)
            require(count > 0) { "Package archive is empty" }
            File(staging, ".terminal-package").writeText("id=$id\nfiles=$count\nformat=1\n", Charsets.UTF_8)
            val target = File(packagesRoot, id)
            val backup = File(stagingRoot, "$id-backup-${System.nanoTime()}")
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
            }?.sortedBy { it.id } ?: emptyList()
    }

    fun uninstall(id: String): Boolean {
        validateId(id)
        val target = File(packagesRoot, id)
        if (!target.isDirectory || !File(target, ".terminal-package").isFile) return false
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
                require(rawName.isNotBlank() && !rawName.startsWith("/") && !rawName.startsWith("\\")) { "Invalid archive path" }
                require('\\' !in rawName) { "Backslashes are not allowed in archive paths" }
                val name = if (entry.isDirectory && rawName.endsWith('/')) rawName.dropLast(1) else rawName
                require(name.isNotBlank() && name.split('/').none { it.isEmpty() || it == "." || it == ".." }) {
                    "Archive path traversal detected"
                }
                require(seen.add(name)) { "Duplicate archive entry: $name" }
                val output = File(destination, name).canonicalFile
                val root = destination.canonicalFile
                require(output.toPath().startsWith(root.toPath())) { "Archive path escapes package root" }
                if (entry.isDirectory) {
                    require(output.isDirectory || output.mkdirs()) { "Cannot create package directory" }
                } else {
                    fileCount++
                    require(fileCount <= MAX_FILES) { "Package contains too many files" }
                    check(output.parentFile?.isDirectory == true || output.parentFile?.mkdirs() == true) { "Cannot create package path" }
                    output.outputStream().buffered().use { sink ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var entryBytes = 0L
                        while (true) {
                            val read = zip.read(buffer)
                            if (read < 0) break
                            entryBytes += read
                            totalBytes += read
                            require(entryBytes <= MAX_ENTRY_BYTES && totalBytes <= MAX_PACKAGE_BYTES) {
                                "Package archive exceeds extraction limits"
                            }
                            sink.write(buffer, 0, read)
                        }
                    }
                    if (name.startsWith("bin/") || name.startsWith("usr/bin/")) output.setExecutable(true, false)
                }
                zip.closeEntry()
            }
        }
        return fileCount
    }

    private fun move(source: File, target: File) {
        try {
            java.nio.file.Files.move(source.toPath(), target.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE)
        } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
            java.nio.file.Files.move(source.toPath(), target.toPath())
        }
    }

    private fun validateId(id: String) {
        require(id.matches(Regex("[a-zA-Z0-9][a-zA-Z0-9._+-]{0,63}"))) { "Invalid package id" }
    }

    companion object {
        private const val MAX_FILES = 10_000
        private const val MAX_ENTRY_BYTES = 64L * 1024 * 1024
        private const val MAX_PACKAGE_BYTES = 256L * 1024 * 1024
    }
}
                val rawName = entry.name
                require(rawName.isNotBlank() && !rawName.startsWith("/") && !rawName.startsWith("\\")) { "Invalid archive path" }
                require('\\' !in rawName) { "Backslashes are not allowed in archive paths" }
                val name = if (entry.isDirectory && rawName.endsWith('/')) rawName.dropLast(1) else rawName
                require(name.isNotBlank() && name.split('/').none { it.isEmpty() || it == "." || it == ".." }) {
                    "Archive path traversal detected"
                }
                require(seen.add(name)) { "Duplicate archive entry: $name" }
                val output = File(destination, name).canonicalFile
                val root = destination.canonicalFile
                require(output.toPath().startsWith(root.toPath())) { "Archive path escapes package root" }
                if (entry.isDirectory) {
                    require(output.isDirectory || output.mkdirs()) { "Cannot create package directory" }
                } else {
                    fileCount++
                    require(fileCount <= MAX_FILES) { "Package contains too many files" }
                    check(output.parentFile?.isDirectory == true || output.parentFile?.mkdirs() == true) { "Cannot create package path" }
                    output.outputStream().buffered().use { sink ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var entryBytes = 0L
                        while (true) {
                            val read = zip.read(buffer)
                            if (read < 0) break
                            entryBytes += read
                            totalBytes += read
                            require(entryBytes <= MAX_ENTRY_BYTES && totalBytes <= MAX_PACKAGE_BYTES) {
                                "Package archive exceeds extraction limits"
                            }
                            sink.write(buffer, 0, read)
                        }
                    }
                    if (name.startsWith("bin/") || name.startsWith("usr/bin/")) output.setExecutable(true, false)
                }
                zip.closeEntry()
            }
        }
        return fileCount
    }

    private fun move(source: File, target: File) {
        try {
            java.nio.file.Files.move(source.toPath(), target.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE)
        } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
            java.nio.file.Files.move(source.toPath(), target.toPath())
        }
    }

    private fun validateId(id: String) {
        require(id.matches(Regex("[a-zA-Z0-9][a-zA-Z0-9._+-]{0,63}"))) { "Invalid package id" }
    }

    companion object {
        private const val MAX_FILES = 10_000
        private const val MAX_ENTRY_BYTES = 64L * 1024 * 1024
        private const val MAX_PACKAGE_BYTES = 256L * 1024 * 1024
    }
}
