package com.waizusora.terminal

/** Minimal SemVer 2.0.0 parser and dependency-range matcher. */
internal object SemanticVersionConstraint {
    private data class Version(
        val major: Long,
        val minor: Long,
        val patch: Long,
        val prerelease: List<String>
    ) : Comparable<Version> {
        override fun compareTo(other: Version): Int {
            compareValues(major, other.major).takeIf { it != 0 }?.let { return it }
            compareValues(minor, other.minor).takeIf { it != 0 }?.let { return it }
            compareValues(patch, other.patch).takeIf { it != 0 }?.let { return it }
            if (prerelease.isEmpty() && other.prerelease.isEmpty()) return 0
            if (prerelease.isEmpty()) return 1
            if (other.prerelease.isEmpty()) return -1
            for (index in 0 until minOf(prerelease.size, other.prerelease.size)) {
                val left = prerelease[index]
                val right = other.prerelease[index]
                val leftNumber = left.toLongOrNull()
                val rightNumber = right.toLongOrNull()
                val result = when {
                    leftNumber != null && rightNumber != null -> leftNumber.compareTo(rightNumber)
                    leftNumber != null -> -1
                    rightNumber != null -> 1
                    else -> left.compareTo(right)
                }
                if (result != 0) return result
            }
            return prerelease.size.compareTo(other.prerelease.size)
        }
    }

    private data class Bound(val operator: String, val version: Version)

    fun validateVersion(value: String) {
        parseVersion(value)
    }

    fun validateConstraint(value: String) {
        parseConstraint(value)
    }

    fun matches(version: String, constraint: String): Boolean {
        val candidate = parseVersion(version)
        return parseConstraint(constraint).all { bound ->
            when (bound.operator) {
                "=" -> candidate == bound.version
                ">" -> candidate > bound.version
                ">=" -> candidate >= bound.version
                "<" -> candidate < bound.version
                "<=" -> candidate <= bound.version
                else -> error("Unsupported version operator")
            }
        }
    }

    private fun parseConstraint(raw: String): List<Bound> {
        val value = raw.trim()
        require(value.isNotEmpty()) { "Dependency version constraint cannot be empty" }
        if (value.startsWith("^") || value.startsWith("~")) {
            val base = parseVersion(value.substring(1))
            val upper = if (value[0] == '~') {
                Version(base.major, base.minor + 1, 0, emptyList())
            } else when {
                base.major > 0 -> Version(base.major + 1, 0, 0, emptyList())
                base.minor > 0 -> Version(0, base.minor + 1, 0, emptyList())
                else -> Version(0, 0, base.patch + 1, emptyList())
            }
            return listOf(Bound(">=", base), Bound("<", upper))
        }

        val tokens = value.split(Regex("\\s+"))
        require(tokens.isNotEmpty()) { "Invalid dependency version constraint" }
        return tokens.map { token ->
            val operator = listOf(">=", "<=", ">", "<", "=").firstOrNull { token.startsWith(it) } ?: "="
            val versionText = if (operator == "=" && !token.startsWith("=")) token else token.removePrefix(operator)
            require(versionText.isNotBlank()) { "Missing version in dependency constraint: $token" }
            Bound(operator, parseVersion(versionText))
        }
    }

    private fun parseVersion(raw: String): Version {
        val match = Regex(
            "^(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)(?:-([0-9A-Za-z.-]+))?(?:\\+[0-9A-Za-z.-]+)?$"
        ).matchEntire(raw)
            ?: throw IllegalArgumentException("Invalid semantic version: $raw")
        val prerelease = match.groupValues[4].takeIf { it.isNotEmpty() }?.split('.') ?: emptyList()
        require(prerelease.none { it.isEmpty() || (it.length > 1 && it.all(Char::isDigit) && it.startsWith('0')) }) {
            "Invalid semantic version prerelease: $raw"
        }
        return Version(
            match.groupValues[1].toLongOrNull() ?: throw IllegalArgumentException("Version component is too large: $raw"),
            match.groupValues[2].toLongOrNull() ?: throw IllegalArgumentException("Version component is too large: $raw"),
            match.groupValues[3].toLongOrNull() ?: throw IllegalArgumentException("Version component is too large: $raw"),
            prerelease
        )
    }
}
