package com.waizusora.terminal

/**
 * Host-side command bridge for commands that require Android framework access.
 * The future PTY shell adapter must forward these built-ins to this router.
 */
class TerminalCommandRouter(
    private val requestPermission: (String) -> Unit
) {
    fun execute(commandLine: String): String? {
        val args = commandLine.trim().split(Regex("\\s+")).filter(String::isNotEmpty)
        if (args.isEmpty()) return null
        return when (args[0]) {
            "open-source" -> OpenSourceCatalog.render()
            "terminal-permit" -> {
                val target = args.getOrNull(1)
                if (target == null || target !in setOf("storage", "microsd")) {
                    "Usage: terminal-permit storage|microsd"
                } else {
                    requestPermission(target)
                    "Permission request sent to Android host."
                }
            }
            else -> null
        }
    }
}
