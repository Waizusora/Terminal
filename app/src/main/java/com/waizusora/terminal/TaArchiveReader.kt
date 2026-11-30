package com.waizusora.terminal

import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

/** Validates and extracts a format-1 gzip/PAX TAR package into an empty staging directory. */
internal object TaArchiveReader {
    data class Result(
        val metadata: TaPackageManifest.Metadata,
        val fileCount: Int
    )

    private const val MAX_FILES = 10_000
    private const val MAX_ENTRY_BYTES = 64L * 1024 * 1024
    private const val MAX_PACKAGE_BYTES = 256L * 1024 * 1024
    private const val MAX_MANIFEST_BYTES = 64 * 1024
    private const val MAX_CHECKSUM_BYTES = 2 * 1024 * 1024

    fun extract(input: InputStream, destination: File, expectedArchitecture: String): Result {
        require(destination.isDirectory && destination.list()?.isEmpty() == true) {
            "TA extraction destination must be an empty directory"
        }
        require(expectedArchitecture == "aarch64" || expectedArchitecture == "x86_64") {
            "Unsupported runtime architecture"
        }

        var manifestText: String? = null
        var checksumsText: String? = null
        val expectedChecksums = LinkedHashMap<String, String>()
        val seenEntries = HashSet<String>()
        val actualChecksums = LinkedHashMap<String, String>()
        var totalBytes = 0L
        var fileCount = 0
        var dataStarted = false

        GZIPInputStream(input.buffered()).use { gzip ->
            TarArchiveInputStream(gzip).use { tar ->
                while (true) {
                    val entry = tar.nextTarEntry ?: break
                    val rawName = entry.name
                    val name = if (entry.isDirectory) rawName.removeSuffix("/") else rawName
                    require(name.isNotBlank() && !name.startsWith("/") && !name.startsWith("\\\\")) {
                        "Invalid TA archive path"
                    }
                    require('\\' !in name && name.split('/').none { it == "." || it == ".." || it.isEmpty() }) {
                        "TA archive path traversal detected"
                    }
                    require(seenEntries.add(name)) { "Duplicate TA archive entry: $name" }

                    when (name) {
                        "+MANIFEST" -> {
                            require(!dataStarted && manifestText == null && entry.isFile) {
                                "TA manifest must be a single regular file before payload data"
                            }
                            manifestText = readSmallEntry(tar, entry.size, MAX_MANIFEST_BYTES, "manifest")
                        }
                        "+CHECKSUMS" -> {
                            require(!dataStarted && manifestText != null && checksumsText == null && entry.isFile) {
                                "TA checksums must follow the manifest and precede payload data"
                            }
                            checksumsText = readSmallEntry(tar, entry.size, MAX_CHECKSUM_BYTES, "checksums")
                            parseChecksums(checksumsText).forEach { (path, digest) ->
                                require(expectedChecksums.put(path, digest) == null) {
                                    "Duplicate checksum path: $path"
                                }
                            }
                        }
                        "data" -> {
                            require(entry.isDirectory && checksumsText != null) {
                                "TA data directory must follow metadata"
                            }
                            dataStarted = true
                        }
                        else -> {
                            require(name.startsWith("data/") && checksumsText != null) {
                                "Unexpected TA archive entry: $name"
                            }
                            dataStarted = true
                            val relative = name.removePrefix("data/")
                            require(relative.isNotBlank()) { "Invalid empty payload path" }
                            val output = File(destination, relative).canonicalFile
                            val root = destination.canonicalFile
                            require(output.toPath().startsWith(root.toPath())) {
                                "TA archive path escapes staging directory"
                            }

                            if (entry.isDirectory) {
                                require(output.isDirectory || output.mkdirs()) {
                                    "Cannot create TA package directory"
                                }
                            } else {
                                require(entry.isFile) { "Links and special files are forbidden in TA format 1" }
                                fileCount++
                                require(fileCount <= MAX_FILES) { "TA package contains too many files" }
                                require(relative in expectedChecksums) {
                                    "Missing checksum for payload file: $name"
                                }
                                check(output.parentFile?.isDirectory == true || output.parentFile?.mkdirs() == true) {
                                    "Cannot create TA package path"
                                }
                                val digest = MessageDigest.getInstance("SHA-256")
                                var entryBytes = 0L
                                output.outputStream().buffered().use { sink ->
                                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                                    while (true) {
                                        val count = tar.read(buffer)
                                        if (count < 0) break
                                        entryBytes += count
                                        totalBytes += count
                                        require(entryBytes <= MAX_ENTRY_BYTES && totalBytes <= MAX_PACKAGE_BYTES) {
                                            "TA package exceeds extraction limits"
                                        }
                                        digest.update(buffer, 0, count)
                                        sink.write(buffer, 0, count)
                                    }
                                }
                                require(entry.size == entryBytes) { "TA payload size mismatch: $name" }
                                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                                require(actual == expectedChecksums.getValue(relative)) {
                                    "SHA-256 mismatch for $name"
                                }
                                actualChecksums[relative] = actual
                                if ((entry.mode and 0b001001001) != 0) output.setExecutable(true, false)
                            }
                        }
                    }
                }
            }
        }

        val manifest = TaPackageManifest.parse(requireNotNull(manifestText) { "TA manifest is missing" })
        require(manifest.architecture == "all" || manifest.architecture == expectedArchitecture) {
            "Package architecture ${manifest.architecture} does not match runtime ${expectedArchitecture}"
        }
        require(checksumsText != null) { "TA checksums are missing" }
        require(fileCount > 0) { "TA package contains no payload files" }
        require(actualChecksums.keys == expectedChecksums.keys) {
            "TA checksum list does not exactly match payload files"
        }
        require(expectedChecksums.keys.toList() == expectedChecksums.keys.sorted()) {
            "TA checksum paths must be sorted lexicographically"
        }
        return Result(manifest, fileCount)
    }

    private fun readSmallEntry(
        input: InputStream,
        declaredSize: Long,
        maximum: Int,
        label: String
    ): String {
        require(declaredSize in 1..maximum.toLong()) { "TA $label exceeds size limit or is empty" }
        val output = java.io.ByteArrayOutputStream(declaredSize.toInt())
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(output.size() + count <= maximum) { "TA $label exceeds size limit" }
            output.write(buffer, 0, count)
        }
        require(output.size().toLong() == declaredSize) { "TA $label size mismatch" }
        return output.toByteArray().toString(Charsets.UTF_8).also {
            require(it.toByteArray(Charsets.UTF_8).contentEquals(output.toByteArray())) {
                "TA $label is not valid UTF-8"
            }
        }
    }

    private fun parseChecksums(source: String): List<Pair<String, String>> {
        val result = ArrayList<Pair<String, String>>()
        source.lineSequence().forEachIndexed { index, line ->
            if (line.isEmpty()) return@forEachIndexed
            val match = Regex("^([0-9a-f]{64})  (data/.+)$").matchEntire(line)
                ?: throw IllegalArgumentException("Invalid TA checksum line ${index + 1}")
            val path = match.groupValues[2]
            require('\\' !in path && path.split('/').none { it.isEmpty() || it == "." || it == ".." }) {
                "Invalid TA checksum path"
            }
            result += path.removePrefix("data/") to match.groupValues[1]
        }
        require(result.isNotEmpty()) { "TA checksum list is empty" }
        require(result.map { it.first }.toSet().size == result.size) { "Duplicate TA checksum path" }
        require(result.map { it.first } == result.map { it.first }.sorted()) {
            "TA checksum paths must be sorted lexicographically"
        }
        return result
    }
}
