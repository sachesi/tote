package dev.tote.files.ui.dialogs

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrphanConfirmKeyGuardTest {

    @Test
    fun consumesOrphanReleaseAndRepeatBeforeFreshPress() {
        val guard = OrphanConfirmKeyGuard()
        assertTrue(guard.shouldConsume(Key.DirectionCenter, KeyEventType.KeyDown, repeatCount = 1))
        assertTrue(guard.shouldConsume(Key.DirectionCenter, KeyEventType.KeyUp, repeatCount = 0))

        assertFalse(guard.shouldConsume(Key.DirectionCenter, KeyEventType.KeyDown, repeatCount = 0))
        assertFalse(guard.shouldConsume(Key.DirectionCenter, KeyEventType.KeyUp, repeatCount = 0))
    }

    @Test
    fun ignoresNonConfirmKeys() {
        val guard = OrphanConfirmKeyGuard()
        assertFalse(guard.shouldConsume(Key.DirectionDown, KeyEventType.KeyDown, repeatCount = 1))
        assertFalse(guard.shouldConsume(Key.Back, KeyEventType.KeyUp, repeatCount = 0))
    }
}
