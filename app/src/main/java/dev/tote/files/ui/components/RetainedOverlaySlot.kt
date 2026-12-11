package dev.tote.files.ui.components

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.zIndex

/**
 * Retains mounted destinations during Settings transitions to avoid tearing down
 * file lists on low-RAM devices while skipping draw passes and blocking focus when hidden.
 */
@Composable
fun RetainedOverlaySlot(
    visible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    var mounted by remember { mutableStateOf(visible) }
    if (visible && !mounted) {
        mounted = true
    }
    if (!mounted) return

    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(if (visible) 1f else 0f)
            .drawWithContent {
                if (visible) {
                    drawContent()
                }
            }
            .focusProperties {
                canFocus = visible
                onEnter = {
                    if (!visible) {
                        cancelFocusChange()
                    }
                }
            }
            .focusGroup(),
    ) {
        content()
    }
}
