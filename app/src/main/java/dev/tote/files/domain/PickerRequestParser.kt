package dev.tote.files.domain

import dev.tote.files.model.PickerMode
import dev.tote.files.model.PickerRequest

object PickerRequestParser {
    const val ACTION_OPEN_DOCUMENT = "android.intent.action.OPEN_DOCUMENT"
    const val ACTION_CREATE_DOCUMENT = "android.intent.action.CREATE_DOCUMENT"
    const val ACTION_GET_CONTENT = "android.intent.action.GET_CONTENT"
    const val ACTION_OPEN_DOCUMENT_TREE = "android.intent.action.OPEN_DOCUMENT_TREE"

    fun parse(
        action: String?,
        allowMultiple: Boolean,
        mimeType: String?,
        extraMimeTypes: Array<String>?,
        initialTitle: String?,
    ): PickerRequest {
        val mode = when (action) {
            ACTION_CREATE_DOCUMENT -> PickerMode.CREATE_DOCUMENT
            ACTION_GET_CONTENT -> PickerMode.GET_CONTENT
            ACTION_OPEN_DOCUMENT_TREE -> PickerMode.OPEN_DOCUMENT_TREE
            else -> PickerMode.OPEN_DOCUMENT
        }
        val effectiveMultiple = allowMultiple &&
            (mode == PickerMode.OPEN_DOCUMENT || mode == PickerMode.GET_CONTENT)

        val rawFilters = buildList {
            mimeType?.takeIf { it.isNotBlank() }?.let { add(it) }
            extraMimeTypes?.let { addAll(it) }
        }
        val mimeFilters = if (mode == PickerMode.OPEN_DOCUMENT_TREE) {
            emptyList()
        } else {
            MimeClassifier.sanitizeMimeFilters(rawFilters)
        }

        val sanitizedTitle = if (mode == PickerMode.CREATE_DOCUMENT) {
            FilenameSanitizer.sanitizeSuggestedTitle(raw = initialTitle, fallback = "untitled")
        } else {
            ""
        }

        return PickerRequest(
            mode = mode,
            allowMultiple = effectiveMultiple,
            mimeFilters = mimeFilters,
            initialTitle = sanitizedTitle,
        )
    }
}
