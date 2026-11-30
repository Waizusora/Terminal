package com.waizusora.terminal

import java.io.File

/** Implements the user-facing TA package-manager subcommands for the host command bridge. */
class TaCommandService(
    private val runtime: UserspaceRuntimeManager,
    private val architecture: String,
    private val homeDirectory: File = File(".")
) {
    fun execute(arguments: List<String>): String {
        if (arguments.isEmpty()) return usage()
        return try {
            when (arguments[0]) {
                "install" -> install(arguments.drop(1))
                "remove" -> remove(arguments.drop(1))
                "activate" -> activate(arguments.drop(1))
                "deactivate" -> deactivate(arguments.drop(1))
                "list" -> list(arguments.drop(1))
                "info" -> info(arguments.drop(1))
                else -> usage()
            }
        } catch (failure: Exception) {
            "ta: error: ${failure.message ?: failure.javaClass.simpleName}"
        }
    }

    private fun install(arguments: List<String>): String {
        if (arguments.size != 1) return "Usage: ta install <file.ta>"
        val requested = File(arguments.single())
        val archive = (if (requested.isAbsolute) requested else File(homeDirectory, requested.path)).canonicalFile
        require(archive.isFile && archive.canRead()) { "TA archive is not a readable file: $archive" }
        require(archive.name.endsWith(".ta", ignoreCase = true)) {
            "TA package filename must end with .ta"
        }
        val installed = archive.inputStream().use { runtime.installTa(it, architecture) }
        val version = readMetadata(installed.directory)["version"] ?: "unknown"
        val activation = runCatching { runtime.activate(installed.id) }
        return if (activation.isSuccess) {
            "Installed and activated ${installed.id} ($version); linked ${activation.getOrThrow().linkedFiles} runtime file(s)."
        } else {
            "Installed ${installed.id} ($version), but activation failed: ${activation.exceptionOrNull()?.message ?: "unknown error"}"
        }
    }

    private fun remove(arguments: List<String>): String {
        if (arguments.size != 1) return "Usage: ta remove <package-id>"
        val removed = runtime.uninstall(arguments.single())
        return if (removed) "Removed ${arguments.single()}." else "Package is not installed: ${arguments.single()}"
    }

    private fun activate(arguments: List<String>): String {
        if (arguments.size != 1) return "Usage: ta activate <package-id>"
        val result = runtime.activate(arguments.single())
        return "Activated ${result.packageId}; linked ${result.linkedFiles} runtime file(s)."
    }

    private fun deactivate(arguments: List<String>): String {
        if (arguments.size != 1) return "Usage: ta deactivate <package-id>"
        val removed = runtime.deactivate(arguments.single())
        return if (removed) "Deactivated ${arguments.single()}." else "Package is not active: ${arguments.single()}"
    }

    private fun list(arguments: List<String>): String {
        if (arguments.isNotEmpty()) return "Usage: ta list"
        val packages = runtime.listInstalled()
        if (packages.isEmpty()) return "No packages installed."
        return buildString {
            append("ID\tVERSION\tFILES\n")
            packages.forEach { item ->
                val metadata = readMetadata(item.directory)
                append(item.id).append('\t')
                    .append(metadata["version"] ?: "unknown").append('\t')
                    .append(item.fileCount).append('\n')
            }
        }.trimEnd()
    }

    private fun info(arguments: List<String>): String {
        if (arguments.size != 1) return "Usage: ta info <package-id>"
        val item = runtime.listInstalled().firstOrNull { it.id == arguments.single() }
            ?: return "Package is not installed: ${arguments.single()}"
        val metadata = readMetadata(item.directory)
        return buildString {
            append("Package: ").append(item.id).append('\n')
            append("Version: ").append(metadata["version"] ?: "unknown").append('\n')
            append("Architecture: ").append(metadata["arch"] ?: "unknown").append('\n')
            append("License: ").append(metadata["license"] ?: "unknown").append('\n')
            append("Files: ").append(item.fileCount).append('\n')
            append("Dependencies: ").append(metadata["depends"].orEmpty().ifEmpty { "none" }).append('\n')
            append("Conflicts: ").append(metadata["conflicts"].orEmpty().ifEmpty { "none" })
        }
    }

    private fun readMetadata(directory: File): Map<String, String> =
        File(directory, ".terminal-package").readLines().associate { line ->
            line.substringBefore('=') to line.substringAfter('=', "")
        }

    private fun usage(): String =
        "Usage: ta install <file.ta> | ta activate <package-id> | ta deactivate <package-id> | ta remove <package-id> | ta list | ta info <package-id>"
}
