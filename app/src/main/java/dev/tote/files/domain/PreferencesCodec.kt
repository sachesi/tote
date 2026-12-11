package dev.tote.files.domain

import dev.tote.files.model.AppPreferences
import dev.tote.files.model.Bookmark
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

object PreferencesCodec {
    private const val MAX_BOOKMARKS = 64

    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    fun encode(preferences: AppPreferences): String {
        return json.encodeToString(AppPreferences.serializer(), normalize(preferences))
    }

    fun decode(raw: String): Result<AppPreferences> {
        return try {
            val parsed = json.decodeFromString(AppPreferences.serializer(), raw)
            Result.success(normalize(parsed))
        } catch (err: SerializationException) {
            Result.failure(err)
        } catch (err: IllegalArgumentException) {
            Result.failure(err)
        }
    }

    fun normalize(preferences: AppPreferences): AppPreferences {
        val uniqueBookmarks = LinkedHashMap<String, Bookmark>()
        for (bookmark in preferences.bookmarks) {
            val normalizedPath = PathSecurity.normalizePath(bookmark.path)
            if (normalizedPath.isEmpty() || !normalizedPath.startsWith('/')) continue
            if (normalizedPath.any { FilenameSanitizer.isForbiddenControlOrBidi(it) }) continue
            val label = bookmark.label.trim().ifEmpty {
                normalizedPath.substringAfterLast('/').ifEmpty { normalizedPath }
            }
            if (uniqueBookmarks.size >= MAX_BOOKMARKS) break
            uniqueBookmarks.putIfAbsent(normalizedPath, Bookmark(path = normalizedPath, label = label))
        }

        val normalizedLastDir = preferences.lastDirectory
            ?.let { PathSecurity.normalizePath(it) }
            ?.takeIf { it.startsWith('/') }

        return preferences.copy(
            schemaVersion = AppPreferences.CURRENT_SCHEMA_VERSION,
            bookmarks = uniqueBookmarks.values.toList(),
            lastDirectory = normalizedLastDir,
        )
    }
}
