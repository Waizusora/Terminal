package com.waizusora.terminal

/**
 * Pure terminal keyboard encoder.
 *
 * Keeps modifier state local to one terminal session and translates Android
 * extra-key presses into UTF-8 text or xterm-compatible control sequences.
 */
internal class TerminalInputEncoder {
    var ctrlEnabled: Boolean = false
        private set
    var altEnabled: Boolean = false
        private set

    fun toggleCtrl() {
        ctrlEnabled = !ctrlEnabled
    }

    fun toggleAlt() {
        altEnabled = !altEnabled
    }

    fun clearModifiers() {
        ctrlEnabled = false
        altEnabled = false
    }

    fun encodeText(value: String): String {
        if (value.isEmpty()) return ""
        val transformed = buildString {
            value.forEach { character ->
                if (ctrlEnabled && character.code in 0x40..0x7A) {
                    append((character.uppercaseChar().code and 0x1F).toChar())
                } else {
                    append(character)
                }
            }
        }
        val payload = (if (altEnabled) "\u001b" else "") + transformed
        clearModifiers()
        return payload
    }

    /**
     * Returns null for modifier-toggle keys; callers should not write anything
     * to the PTY in that case.
     */
    fun encodeKey(key: String): String? {
        when (key) {
            "CTRL" -> {
                toggleCtrl()
                return null
            }
            "ALT" -> {
                toggleAlt()
                return null
            }
        }

        val modified = ctrlEnabled || altEnabled
        val modifier = 1 + (if (altEnabled) 2 else 0) +
            (if (ctrlEnabled) 4 else 0)
        val sequence = when (key) {
            "ESC" -> "\u001b"
            "TAB" -> if (modified) "\u001b[1;${modifier}Z" else "\t"
            "↑" -> if (modified) "\u001b[1;${modifier}A" else "\u001b[A"
            "↓" -> if (modified) "\u001b[1;${modifier}B" else "\u001b[B"
            "→" -> if (modified) "\u001b[1;${modifier}C" else "\u001b[C"
            "←" -> if (modified) "\u001b[1;${modifier}D" else "\u001b[D"
            "HOME" -> if (modified) "\u001b[1;${modifier}H" else "\u001b[H"
            "END" -> if (modified) "\u001b[1;${modifier}F" else "\u001b[F"
            "PGUP" -> if (modified) "\u001b[5;${modifier}~" else "\u001b[5~"
            "PGDN" -> if (modified) "\u001b[6;${modifier}~" else "\u001b[6~"
            else -> key
        }
        clearModifiers()
        return sequence
    }
}
