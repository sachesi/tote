package dev.tote.files.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Serializable
enum class SortField {
    NAME,
    DATE,
    SIZE,
    TYPE,
}

@Serializable
enum class SortDirection {
    ASCENDING,
    DESCENDING,
}

@Immutable
data class SortSpec(
    val field: SortField = SortField.NAME,
    val direction: SortDirection = SortDirection.ASCENDING,
    val foldersFirst: Boolean = true,
)

@Serializable
enum class ViewMode {
    LIST,
    GRID,
}

@Serializable
enum class ThemePreference {
    DARK,
    LIGHT,
    SYSTEM,
}

@Immutable
@Serializable
data class AppPreferences(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val sortField: SortField = SortField.NAME,
    val sortDirection: SortDirection = SortDirection.ASCENDING,
    val foldersFirst: Boolean = true,
    val showHiddenFiles: Boolean = false,
    val viewMode: ViewMode = ViewMode.LIST,
    val dualPaneEnabled: Boolean = false,
    val themePreference: ThemePreference = ThemePreference.DARK,
    val dynamicColor: Boolean = false,
    val bookmarks: List<Bookmark> = emptyList(),
    val lastDirectory: String? = null,
) {
    val sortSpec: SortSpec
        get() = SortSpec(
            field = sortField,
            direction = sortDirection,
            foldersFirst = foldersFirst,
        )

    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}
