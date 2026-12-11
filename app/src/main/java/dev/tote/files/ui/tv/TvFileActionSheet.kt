package dev.tote.files.ui.tv

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.tv.material3.Border
import androidx.tv.material3.Icon
import androidx.tv.material3.ListItem
import androidx.tv.material3.ListItemDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.tote.files.R
import dev.tote.files.domain.ByteSizeFormatter
import dev.tote.files.model.FileItem
import dev.tote.files.ui.dialogs.OrphanConfirmKeyGuard
import dev.tote.files.ui.theme.ToteColors

private val TvSheetShape = RoundedCornerShape(20.dp)
private val TvItemShape = RoundedCornerShape(12.dp)
private val TvSheetScrimBrush = Brush.horizontalGradient(
    0.0f to Color.Black.copy(alpha = 0.35f),
    0.55f to Color.Black.copy(alpha = 0.72f),
    1.0f to Color.Black.copy(alpha = 0.88f),
)

@Composable
fun TvFileActionSheet(
    item: FileItem,
    isBookmarked: Boolean,
    isSelected: Boolean,
    canTransferToOtherPane: Boolean,
    onOpen: () -> Unit,
    onOpenWith: () -> Unit,
    onInstallApk: () -> Unit,
    onExtractHere: () -> Unit,
    onExtractToOtherPane: () -> Unit,
    onToggleSelect: () -> Unit,
    onShare: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onCopyToOtherPane: () -> Unit,
    onMoveToOtherPane: () -> Unit,
    onRename: () -> Unit,
    onToggleBookmark: () -> Unit,
    onCompress: () -> Unit,
    onProperties: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val firstActionRequester = remember { FocusRequester() }
    val confirmKeyGuard = remember(item.path) { OrphanConfirmKeyGuard() }

    BackHandler(onBack = onDismiss)
    LaunchedEffect(item.path) {
        runCatching { firstActionRequester.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(10f)
            .background(TvSheetScrimBrush)
            .onPreviewKeyEvent { confirmKeyGuard.shouldConsume(it) }
            .padding(28.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Column(
            modifier = Modifier
                .width(380.dp)
                .fillMaxHeight()
                .background(ToteColors.SheetBackground, TvSheetShape)
                .border(1.dp, ToteColors.SpecularRimBrush, TvSheetShape)
                .padding(horizontal = 22.dp, vertical = 24.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.headlineMedium,
                color = ToteColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (item.isDirectory) {
                    stringResource(R.string.folder_item_label)
                } else {
                    ByteSizeFormatter.formatBytes(item.sizeBytes)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = ToteColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Box(
                modifier = Modifier
                    .padding(vertical = 6.dp)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(ToteColors.HairlineBorder),
            )

            TvSheetActionRow(
                label = stringResource(R.string.action_open),
                iconRes = R.drawable.ic_open_with,
                onClick = onOpen,
                modifier = Modifier.focusRequester(firstActionRequester),
            )
            if (!item.isDirectory) {
                TvSheetActionRow(
                    label = stringResource(R.string.action_open_with),
                    iconRes = R.drawable.ic_open_with,
                    onClick = onOpenWith,
                )
            }
            if (item.isApk) {
                TvSheetActionRow(
                    label = stringResource(R.string.action_install_apk),
                    iconRes = R.drawable.ic_install,
                    onClick = onInstallApk,
                )
            }
            if (item.isZipArchive) {
                TvSheetActionRow(
                    label = stringResource(R.string.action_extract_here),
                    iconRes = R.drawable.ic_extract,
                    onClick = onExtractHere,
                )
                if (canTransferToOtherPane) {
                    TvSheetActionRow(
                        label = stringResource(R.string.action_extract_to_other_pane),
                        iconRes = R.drawable.ic_extract,
                        onClick = onExtractToOtherPane,
                    )
                }
            }
            if (canTransferToOtherPane) {
                TvSheetActionRow(
                    label = stringResource(R.string.action_copy_to_other_pane),
                    iconRes = R.drawable.ic_copy,
                    onClick = onCopyToOtherPane,
                )
                TvSheetActionRow(
                    label = stringResource(R.string.action_move_to_other_pane),
                    iconRes = R.drawable.ic_move,
                    onClick = onMoveToOtherPane,
                )
            }
            TvSheetActionRow(
                label = stringResource(
                    if (isSelected) R.string.action_clear_selection else R.string.action_select,
                ),
                iconRes = R.drawable.ic_select_all,
                onClick = onToggleSelect,
            )
            if (!item.isDirectory) {
                TvSheetActionRow(
                    label = stringResource(R.string.action_share),
                    iconRes = R.drawable.ic_share,
                    onClick = onShare,
                )
            }
            TvSheetActionRow(
                label = stringResource(R.string.action_copy),
                iconRes = R.drawable.ic_copy,
                onClick = onCopy,
            )
            TvSheetActionRow(
                label = stringResource(R.string.action_move),
                iconRes = R.drawable.ic_move,
                onClick = onMove,
            )
            TvSheetActionRow(
                label = stringResource(R.string.action_rename),
                iconRes = R.drawable.ic_edit,
                onClick = onRename,
            )
            if (item.isDirectory) {
                TvSheetActionRow(
                    label = stringResource(
                        if (isBookmarked) R.string.action_unpin_folder else R.string.action_pin_folder,
                    ),
                    iconRes = if (isBookmarked) R.drawable.ic_bookmark else R.drawable.ic_bookmark_outline,
                    onClick = onToggleBookmark,
                )
            }
            TvSheetActionRow(
                label = stringResource(R.string.action_compress),
                iconRes = R.drawable.ic_compress,
                onClick = onCompress,
            )
            TvSheetActionRow(
                label = stringResource(R.string.action_properties),
                iconRes = R.drawable.ic_info,
                onClick = onProperties,
            )
            TvSheetActionRow(
                label = stringResource(R.string.action_delete),
                iconRes = R.drawable.ic_delete,
                onClick = onDelete,
                isDestructive = true,
            )
        }
    }
}

@Composable
private fun TvSheetActionRow(
    label: String,
    @DrawableRes iconRes: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isDestructive: Boolean = false,
) {
    ListItem(
        selected = false,
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        leadingContent = {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(19.dp),
            )
        },
        headlineContent = {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
            )
        },
        shape = ListItemDefaults.shape(shape = TvItemShape),
        colors = ListItemDefaults.colors(
            containerColor = ToteColors.SurfaceGlass,
            contentColor = if (isDestructive) ToteColors.Danger else ToteColors.TextPrimary,
            focusedContainerColor = if (isDestructive) ToteColors.Danger else ToteColors.FocusedContainer,
            focusedContentColor = ToteColors.FocusedContent,
        ),
        scale = ListItemDefaults.scale(focusedScale = 1.02f, pressedScale = 1.0f),
        border = ListItemDefaults.border(
            border = Border.None,
            focusedBorder = Border.None,
            pressedBorder = Border.None,
        ),
    )
}
