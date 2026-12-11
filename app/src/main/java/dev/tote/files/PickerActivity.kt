package dev.tote.files

import android.content.Intent
import dev.tote.files.domain.PickerRequestParser
import dev.tote.files.model.PickerRequest

class PickerActivity : BaseToteActivity() {

    override fun resolvePickerRequest(): PickerRequest {
        return PickerRequestParser.parse(
            action = intent?.action,
            allowMultiple = intent?.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false) == true,
            mimeType = intent?.type,
            extraMimeTypes = intent?.getStringArrayExtra(Intent.EXTRA_MIME_TYPES),
            initialTitle = intent?.getStringExtra(Intent.EXTRA_TITLE),
        )
    }
}
