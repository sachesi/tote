package dev.tote.files.ui.dialogs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.tote.files.R
import dev.tote.files.domain.ByteSizeFormatter
import dev.tote.files.model.ConflictChoice
import dev.tote.files.model.ConflictPrompt
import dev.tote.files.model.ConflictResolution
import dev.tote.files.model.FileOpKind
import dev.tote.files.model.FileOpProgress
import dev.tote.files.model.FileProperties
import dev.tote.files.model.SortDirection
import dev.tote.files.model.SortField
import dev.tote.files.model.SortSpec
import dev.tote.files.ui.theme.formatEpochTimestamp

@Composable
fun TextInputDialog(
    title: String,
    hint: String,
    initialValue: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    errorMessage: String? = null,
    onValueChanged: () -> Unit = {},
) {
    var value by remember(initialValue) { mutableStateOf(initialValue) }
    val fieldRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { fieldRequester.requestFocus() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            decorFitsSystemWindows = false,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                )
                .padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                tonalElevation = 6.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    OutlinedTextField(
                        value = value,
                        onValueChange = {
                            value = it
                            onValueChanged()
                        },
                        label = { Text(text = hint) },
                        singleLine = true,
                        isError = errorMessage != null,
                        supportingText = errorMessage?.let { msg ->
                            { Text(text = msg, color = MaterialTheme.colorScheme.error) }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = { if (value.isNotBlank()) onConfirm(value) },
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(fieldRequester),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = onDismiss) {
                            Text(text = stringResource(R.string.action_cancel))
                        }
                        Button(
                            onClick = { onConfirm(value) },
                            enabled = value.isNotBlank(),
                        ) {
                            Text(text = confirmLabel)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DeleteConfirmDialog(
    itemCount: Int,
    totalBytes: Long,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = pluralStringResource(R.plurals.dialog_delete_title, itemCount, itemCount)) },
        text = {
            Text(
                text = stringResource(
                    R.string.dialog_delete_message,
                    ByteSizeFormatter.formatBytes(totalBytes),
                ),
            )
        },
        confirmButton = {
            Button(onClick = onConfirm) {
                Text(text = stringResource(R.string.action_delete))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
fun ConflictResolutionDialog(
    prompt: ConflictPrompt,
    onResolve: (ConflictChoice) -> Unit,
    onCancelOperation: () -> Unit,
) {
    var applyToAll by remember(prompt.destinationPath) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onCancelOperation,
        title = { Text(text = stringResource(R.string.dialog_conflict_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(text = stringResource(R.string.dialog_conflict_message, prompt.existingName))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { applyToAll = !applyToAll },
                ) {
                    Checkbox(checked = applyToAll, onCheckedChange = { applyToAll = it })
                    Text(
                        text = stringResource(R.string.dialog_conflict_apply_all),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onResolve(ConflictChoice(ConflictResolution.KEEP_BOTH, applyToAll)) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(text = stringResource(R.string.dialog_conflict_keep_both))
                    }
                    OutlinedButton(
                        onClick = { onResolve(ConflictChoice(ConflictResolution.OVERWRITE, applyToAll)) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(text = stringResource(R.string.dialog_conflict_overwrite))
                    }
                    OutlinedButton(
                        onClick = { onResolve(ConflictChoice(ConflictResolution.SKIP, applyToAll)) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(text = stringResource(R.string.dialog_conflict_skip))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onCancelOperation) {
                Text(text = stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
fun OperationProgressDialog(
    progress: FileOpProgress,
    onCancel: () -> Unit,
) {
    val titleRes = when (progress.kind) {
        FileOpKind.COPY -> R.string.progress_copying
        FileOpKind.MOVE -> R.string.progress_moving
        FileOpKind.DELETE -> R.string.progress_deleting
        FileOpKind.COMPRESS -> R.string.progress_compressing
        FileOpKind.EXTRACT -> R.string.progress_extracting
    }

    AlertDialog(
        onDismissRequest = {},
        title = { Text(text = stringResource(titleRes)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (progress.currentItemName.isNotEmpty()) {
                    Text(
                        text = progress.currentItemName,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (progress.isIndeterminate) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator(
                        progress = { progress.fraction },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(
                            R.string.progress_items_summary,
                            progress.completedItems,
                            progress.totalItems,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (progress.totalBytes > 0L) {
                        Text(
                            text = "${ByteSizeFormatter.formatBytes(progress.copiedBytes)} / " +
                                ByteSizeFormatter.formatBytes(progress.totalBytes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onCancel) {
                Text(text = stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
fun PropertiesDialog(
    properties: FileProperties,
    onComputeSha256: () -> Unit,
    onCopySha256: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val item = properties.item
    val sizeText = when {
        item.isDirectory && properties.isComputingSize -> stringResource(R.string.properties_calculating)
        item.isDirectory && properties.recursiveSizeBytes != null -> {
            val count = properties.recursiveItemCount ?: 0
            pluralStringResource(
                R.plurals.properties_folder_size_summary,
                count,
                ByteSizeFormatter.formatBytes(properties.recursiveSizeBytes),
                count,
            )
        }
        else -> ByteSizeFormatter.formatBytes(item.sizeBytes)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.properties_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PropertyRow(stringResource(R.string.properties_name), item.name)
                PropertyRow(stringResource(R.string.properties_path), item.path)
                PropertyRow(stringResource(R.string.properties_type), item.mimeType)
                PropertyRow(stringResource(R.string.properties_size), sizeText)
                PropertyRow(
                    stringResource(R.string.properties_modified),
                    formatEpochTimestamp(item.lastModifiedEpochMs),
                )
                PropertyRow(
                    stringResource(R.string.properties_access),
                    stringResource(
                        if (item.isWritable) R.string.properties_access_rw else R.string.properties_access_ro,
                    ),
                )

                if (!item.isDirectory) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    PropertiesSha256Section(
                        properties = properties,
                        onComputeSha256 = onComputeSha256,
                        onCopySha256 = onCopySha256,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_close))
            }
        },
    )
}

@Composable
private fun PropertiesSha256Section(
    properties: FileProperties,
    onComputeSha256: () -> Unit,
    onCopySha256: (String) -> Unit,
) {
    Text(
        text = stringResource(R.string.properties_sha256),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    when {
        properties.isComputingHash -> {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        properties.sha256Hex != null -> {
            Text(
                text = properties.sha256Hex,
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
            )
            OutlinedButton(onClick = { onCopySha256(properties.sha256Hex) }) {
                Icon(
                    painter = painterResource(R.drawable.ic_copy),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.size(8.dp))
                Text(text = stringResource(R.string.properties_copy_sha256))
            }
        }
        else -> {
            OutlinedButton(onClick = onComputeSha256) {
                Icon(
                    painter = painterResource(R.drawable.ic_fingerprint),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.size(8.dp))
                Text(text = stringResource(R.string.properties_compute_sha256))
            }
        }
    }
}

@Composable
private fun PropertyRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
fun SortOptionsDialog(
    sortSpec: SortSpec,
    showHidden: Boolean,
    onSelectSort: (SortField, SortDirection) -> Unit,
    onToggleFoldersFirst: (Boolean) -> Unit,
    onToggleShowHidden: () -> Unit,
    onDismiss: () -> Unit,
) {
    val fields = listOf(
        SortField.NAME to R.string.sort_by_name,
        SortField.DATE to R.string.sort_by_date,
        SortField.SIZE to R.string.sort_by_size,
        SortField.TYPE to R.string.sort_by_type,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.sort_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for ((field, labelRes) in fields) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectSort(field, sortSpec.direction) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = sortSpec.field == field,
                            onClick = { onSelectSort(field, sortSpec.direction) },
                        )
                        Text(text = stringResource(labelRes))
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val ascSelected = sortSpec.direction == SortDirection.ASCENDING
                    OutlinedButton(
                        onClick = { onSelectSort(sortSpec.field, SortDirection.ASCENDING) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = stringResource(R.string.sort_ascending),
                            color = if (ascSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    OutlinedButton(
                        onClick = { onSelectSort(sortSpec.field, SortDirection.DESCENDING) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = stringResource(R.string.sort_descending),
                            color = if (!ascSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                ToggleOptionRow(
                    label = stringResource(R.string.sort_folders_first),
                    checked = sortSpec.foldersFirst,
                    onToggle = onToggleFoldersFirst,
                )
                ToggleOptionRow(
                    label = stringResource(R.string.action_show_hidden),
                    checked = showHidden,
                    onToggle = { onToggleShowHidden() },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_close))
            }
        },
    )
}

@Composable
private fun ToggleOptionRow(
    label: String,
    checked: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle(!checked) }
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = onToggle)
    }
}
