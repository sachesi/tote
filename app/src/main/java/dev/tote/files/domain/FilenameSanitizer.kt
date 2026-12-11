package dev.tote.files.domain

enum class FilenameError {
    BLANK,
    RESERVED,
    INVALID_CHARACTER,
    TOO_LONG,
}

sealed interface FilenameValidationResult {
    data class Valid(val name: String) : FilenameValidationResult
    data class Invalid(val reason: FilenameError) : FilenameValidationResult
}

object FilenameSanitizer {
    const val MAX_UTF8_BYTES = 255
    private const val MAX_UNIQUE_ATTEMPTS = 10_000

    fun validateFilename(raw: String): FilenameValidationResult {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return FilenameValidationResult.Invalid(FilenameError.BLANK)
        }
        if (trimmed == "." || trimmed == "..") {
            return FilenameValidationResult.Invalid(FilenameError.RESERVED)
        }
        if (containsUnsafeCharacters(trimmed)) {
            return FilenameValidationResult.Invalid(FilenameError.INVALID_CHARACTER)
        }
        if (trimmed.toByteArray(Charsets.UTF_8).size > MAX_UTF8_BYTES) {
            return FilenameValidationResult.Invalid(FilenameError.TOO_LONG)
        }
        return FilenameValidationResult.Valid(trimmed)
    }

    fun sanitizeSuggestedTitle(raw: String?, fallback: String = "untitled"): String {
        val safeFallback = when (val checked = validateFilename(fallback)) {
            is FilenameValidationResult.Valid -> checked.name
            is FilenameValidationResult.Invalid -> "untitled"
        }
        if (raw.isNullOrBlank()) return safeFallback

        val filtered = buildString(raw.length) {
            for (ch in raw) {
                when {
                    ch == '/' || ch == '\\' -> append('_')
                    isForbiddenControlOrBidi(ch) -> Unit
                    else -> append(ch)
                }
            }
        }.trim()

        if (filtered.isEmpty() || filtered == "." || filtered == "..") {
            return safeFallback
        }
        val clamped = clampUtf8Bytes(filtered, MAX_UTF8_BYTES)
        return when (val checked = validateFilename(clamped)) {
            is FilenameValidationResult.Valid -> checked.name
            is FilenameValidationResult.Invalid -> safeFallback
        }
    }

    fun generateUniqueName(desiredName: String, existingNames: Set<String>): String {
        if (desiredName !in existingNames) return desiredName

        val (stem, ext) = splitStemAndExtension(desiredName)
        for (index in 1..MAX_UNIQUE_ATTEMPTS) {
            val suffix = " ($index)$ext"
            val suffixBytes = suffix.toByteArray(Charsets.UTF_8).size
            val maxStemBytes = (MAX_UTF8_BYTES - suffixBytes).coerceAtLeast(1)
            val truncatedStem = clampUtf8Bytes(stem, maxStemBytes)
            val candidate = "$truncatedStem$suffix"
            if (candidate !in existingNames) return candidate
        }
        error("Unable to generate unique filename for $desiredName after $MAX_UNIQUE_ATTEMPTS attempts")
    }

    fun containsUnsafeCharacters(value: String): Boolean {
        return value.any { ch ->
            ch == '/' || ch == '\\' || isForbiddenControlOrBidi(ch)
        }
    }

    fun isForbiddenControlOrBidi(ch: Char): Boolean {
        val code = ch.code
        return code in 0x0000..0x001F ||
            code in 0x007F..0x009F ||
            code in 0x202A..0x202E ||
            code in 0x2066..0x2069 ||
            code == 0x200E ||
            code == 0x200F ||
            code == 0x061C
    }

    private fun splitStemAndExtension(name: String): Pair<String, String> {
        val dotIndex = name.lastIndexOf('.')
        if (dotIndex <= 0 || dotIndex == name.lastIndex) {
            return name to ""
        }
        return name.substring(0, dotIndex) to name.substring(dotIndex)
    }

    private fun clampUtf8Bytes(input: String, maxBytes: Int): String {
        if (input.toByteArray(Charsets.UTF_8).size <= maxBytes) return input
        val out = StringBuilder(input.length)
        var usedBytes = 0
        var idx = 0
        while (idx < input.length) {
            val cp = input.codePointAt(idx)
            val charCount = Character.charCount(cp)
            val chunk = input.substring(idx, idx + charCount)
            val chunkBytes = chunk.toByteArray(Charsets.UTF_8).size
            if (usedBytes + chunkBytes > maxBytes) break
            out.append(chunk)
            usedBytes += chunkBytes
            idx += charCount
        }
        return out.toString()
    }
}
