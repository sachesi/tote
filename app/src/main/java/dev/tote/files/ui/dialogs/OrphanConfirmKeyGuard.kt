package dev.tote.files.ui.dialogs

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type

/**
 * Consumes trailing KeyUp and repeat KeyDown events from the long-press that opened a TV
 * modal or action sheet so releasing OK/Center never triggers the newly focused action.
 */
class OrphanConfirmKeyGuard {

    private var sawInitialKeyDown = false

    fun shouldConsume(key: Key, type: KeyEventType, repeatCount: Int): Boolean {
        if (key !in CONFIRM_KEYS) return false
        return when (type) {
            KeyEventType.KeyDown -> {
                if (repeatCount == 0) {
                    sawInitialKeyDown = true
                    false
                } else {
                    !sawInitialKeyDown
                }
            }
            KeyEventType.KeyUp -> {
                if (!sawInitialKeyDown) {
                    true
                } else {
                    sawInitialKeyDown = false
                    false
                }
            }
            else -> false
        }
    }

    fun shouldConsume(event: KeyEvent): Boolean {
        return shouldConsume(
            key = event.key,
            type = event.type,
            repeatCount = event.nativeKeyEvent.repeatCount,
        )
    }

    companion object {
        private val CONFIRM_KEYS = setOf(
            Key.DirectionCenter,
            Key.Enter,
            Key.NumPadEnter,
        )
    }
}
