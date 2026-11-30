package com.waizusora.terminal

/**
 * Host-side command bridge for commands that require Android framework access.
 * The future PTY shell adapter must forward these built-ins to this router.
 */
class TerminalCommandRouter(
    private val requestPermission: (String) -> Unit,
    private val taCommands: TaCommandService? = null
) {
    fun execute(commandLine: String): String? {
        val args = tokenize(commandLine)
        if (args.isEmpty()) return null
        return when (args[0]) {
            "open-source" -> OpenSourceCatalog.render()
            "terminal-permit" -> {
                val target = args.getOrNull(1)
                if (args.size != 2 || target !in setOf("storage", "microsd")) {
                    "Usage: terminal-permit storage|microsd"
                } else {
                    requestPermission(requireNotNull(target))
                    "Permission request sent to Android host."
                }
            }
            "ta" -> taCommands?.execute(args.drop(1)) ?: "TA package manager is unavailable."
            else -> null
        }
    }

    private fun tokenize(commandLine: String): List<String> {
        val result = ArrayList<String>()
        val token = StringBuilder()
        var quote: Char? = null
        var escaped = false
        var tokenStarted = false

        commandLine.forEach { character ->
            when {
                escaped -> {
                    token.append(character)
                    escaped = false
                    tokenStarted = true
                }
                character == '\\' && quote != '\'' -> {
                    escaped = true
                    tokenStarted = true
                }
                quote != null && character == quote -> quote = null
                quote == null && (character == '\'' || character == '"') -> {
                    quote = character
                    tokenStarted = true
                }
                quote == null && character.isWhitespace() -> {
                    if (tokenStarted) {
                        result += token.toString()
                        token.setLength(0)
                        tokenStarted = false
                    }
                }
                else -> {
                    token.append(character)
                    tokenStarted = true
                }
            }
        }
        require(!escaped) { "Command ends with an incomplete escape" }
        require(quote == null) { "Unterminated quote in command" }
        if (tokenStarted) result += token.toString()
        return result
    }
}
