package dev.tote.files.ui.touch

import androidx.annotation.DrawableRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tote.files.R
import dev.tote.files.data.ThumbnailCache
import dev.tote.files.domain.ByteSizeFormatter
import dev.tote.files.model.Bookmark
import dev.tote.files.model.BreadcrumbSegment
import dev.tote.files.model.FileCategory
import dev.tote.files.model.FileCategoryFilter
import dev.tote.files.model.FileItem
import dev.tote.files.model.QuickRootInfo
import dev.tote.files.model.StorageVolumeInfo
import dev.tote.files.model.ZipEntryItem
import dev.tote.files.ui.components.FileThumbnail
import dev.tote.files.ui.components.FileThumbnailBox
import dev.tote.files.ui.theme.formatRelativeTimestamp
import dev.tote.files.ui.theme.resolveCategoryFilterLabel
import dev.tote.files.ui.theme.resolveQuickRootIcon
import dev.tote.files.ui.theme.resolveQuickRootLabel
import dev.tote.files.ui.theme.resolveVolumeIcon
import dev.tote.files.ui.theme.resolveVolumeLabel

private val ItemShape = RoundedCornerShape(12.dp)

@Composable
fun TouchNavigationSidebarContent(
    volumes: List<StorageVolumeInfo>,
    quickRoots: List<QuickRootInfo>,
    bookmarks: List<Bookmark>,
    currentPath: String,
    isPickerMode: Boolean,
    onSelectPath: (String) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    onCloseDrawer: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (onCloseDrawer != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 4.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                IconButton(onClick = onCloseDrawer) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = stringResource(R.string.action_close),
                    )
                }
            }
        }
        SidebarSectionTitle(stringResource(R.string.section_storage))
        for (volume in volumes) {
            VolumeDrawerItem(
                volume = volume,
                selected = currentPath == volume.rootPath,
                onClick = { onSelectPath(volume.rootPath) },
            )
        }

        if (quickRoots.isNotEmpty()) {
            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
            SidebarSectionTitle(stringResource(R.string.section_quick_roots))
            for (root in quickRoots) {
                SidebarNavRow(
                    label = resolveQuickRootLabel(root.kind),
                    iconRes = resolveQuickRootIcon(root.kind),
                    selected = currentPath == root.path,
                    onClick = { onSelectPath(root.path) },
                )
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
        SidebarSectionTitle(stringResource(R.string.section_bookmarks))
        if (bookmarks.isEmpty()) {
            Text(
                text = stringResource(R.string.bookmarks_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
            )
        } else {
            for (bookmark in bookmarks) {
                SidebarNavRow(
                    label = bookmark.label,
                    iconRes = R.drawable.ic_bookmark,
                    selected = currentPath == bookmark.path,
                    onClick = { onSelectPath(bookmark.path) },
                )
            }
        }

        if (!isPickerMode) {
            HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
            SidebarNavRow(
                label = stringResource(R.string.action_settings),
                iconRes = R.drawable.ic_settings,
                selected = false,
                onClick = onOpenSettings,
            )
        }
    }
}

@Composable
private fun SidebarNavRow(
    label: String,
    @DrawableRes iconRes: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val bg = if (selected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
    }
    val contentTint = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ItemShape)
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = contentTint,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = contentTint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SidebarSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
    )
}

@Composable
private fun VolumeDrawerItem(
    volume: StorageVolumeInfo,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val bg = if (selected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ItemShape)
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                painter = painterResource(resolveVolumeIcon(volume.kind)),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = resolveVolumeLabel(volume),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (volume.isReadOnly) {
                Text(
                    text = stringResource(R.string.storage_read_only),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (volume.totalBytes > 0L) {
            LinearProgressIndicator(
                progress = { volume.usedFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp)),
            )
            Text(
                text = stringResource(
                    R.string.storage_capacity_summary,
                    ByteSizeFormatter.formatBytes(volume.freeBytes),
                    ByteSizeFormatter.formatBytes(volume.totalBytes),
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun TouchBreadcrumbBar(
    segments: List<BreadcrumbSegment>,
    onSegmentClick: (BreadcrumbSegment) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (segments.isEmpty()) return
    val listState = rememberLazyListState()
    LaunchedEffect(segments) {
        listState.animateScrollToItem(segments.lastIndex)
    }

    val chipShape = RoundedCornerShape(10.dp)
    LazyRow(
        state = listState,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth(),
    ) {
        itemsIndexed(segments, key = { idx, seg -> "${seg.isVirtualZip}:${seg.path}:$idx" }) { index, segment ->
            val isLast = index == segments.lastIndex
            Box(
                modifier = Modifier
                    .clip(chipShape)
                    .background(
                        if (isLast) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        },
                    )
                    .clickable { onSegmentClick(segment) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text(
                    text = segment.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isLast) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                )
            }
            if (!isLast) {
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_right),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
fun TouchCategoryFilterBar(
    selectedFilter: FileCategoryFilter,
    onSelectFilter: (FileCategoryFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val chipShape = RoundedCornerShape(10.dp)
    LazyRow(
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth(),
    ) {
        itemsIndexed(FileCategoryFilter.entries, key = { _, f -> f.name }) { _, filter ->
            val selected = filter == selectedFilter
            Box(
                modifier = Modifier
                    .clip(chipShape)
                    .background(
                        if (selected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.8f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                        },
                    )
                    .clickable { onSelectFilter(filter) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = resolveCategoryFilterLabel(filter),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TouchFileListRow(
    item: FileItem,
    selected: Boolean,
    showOverflow: Boolean,
    thumbnailCache: ThumbnailCache,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = if (selected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    } else {
        Color.Transparent
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clip(ItemShape)
            .background(bg)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            FileThumbnail(
                item = item,
                thumbnailCache = thumbnailCache,
                size = 52.dp,
                cornerRadius = 12.dp,
            )
            if (selected) {
                SelectionCheckBadge(modifier = Modifier.align(Alignment.BottomEnd))
            }
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val relativeDate = formatRelativeTimestamp(item.lastModifiedEpochMs)
            val subtitle = buildString {
                if (!item.isDirectory) {
                    append(ByteSizeFormatter.formatBytes(item.sizeBytes))
                }
                if (item.isSymlink) {
                    if (isNotEmpty()) append(" · ")
                    append(stringResource(R.string.symlink_label))
                }
                if (relativeDate.isNotEmpty()) {
                    if (isNotEmpty()) append(" · ")
                    append(relativeDate)
                } else if (item.isDirectory && isEmpty()) {
                    append(stringResource(R.string.folder_item_label))
                }
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (showOverflow) {
            IconButton(onClick = onMoreClick) {
                Icon(
                    painter = painterResource(R.drawable.ic_more_vert),
                    contentDescription = stringResource(R.string.action_more),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TouchFileGridCard(
    item: FileItem,
    selected: Boolean,
    thumbnailCache: ThumbnailCache,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tileShape = RoundedCornerShape(14.dp)
    val isPureMedia = item.category == FileCategory.IMAGE || item.category == FileCategory.VIDEO
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(tileShape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
            .border(if (selected) 2.dp else 1.dp, borderColor, tileShape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        FileThumbnailBox(
            item = item,
            thumbnailCache = thumbnailCache,
            iconSize = 38.dp,
            cornerRadius = 14.dp,
            playBadgeSize = 34.dp,
            centerApkIcon = true,
            modifier = Modifier.fillMaxSize(),
        )
        if (!item.isDirectory) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Black.copy(alpha = 0.52f),
                            1.0f to Color.Transparent,
                        ),
                    ),
            )
            Text(
                text = ByteSizeFormatter.formatBytes(item.sizeBytes),
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }
        if (!isPureMedia) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            1.0f to Color.Black.copy(alpha = 0.62f),
                        ),
                    )
                    .padding(horizontal = 8.dp, vertical = 7.dp),
            ) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (selected) {
            SelectionCheckBadge(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp),
            )
        }
    }
}

@Composable
fun TouchZipEntryRow(
    entry: ZipEntryItem,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 3.dp)
            .clip(ItemShape)
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f)
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            painter = painterResource(if (entry.isDirectory) R.drawable.ic_folder else R.drawable.ic_archive),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(28.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (entry.isDirectory) {
                    stringResource(R.string.folder_item_label)
                } else {
                    ByteSizeFormatter.formatBytes(entry.uncompressedSize)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (selected) {
            SelectionCheckBadge()
        }
    }
}

@Composable
private fun SelectionCheckBadge(modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.size(20.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TouchFileActionSheet(
    item: FileItem,
    isBookmarked: Boolean,
    canTransferToOtherPane: Boolean,
    onOpen: () -> Unit,
    onOpenWith: () -> Unit,
    onInstallApk: () -> Unit,
    onExtractHere: () -> Unit,
    onExtractToOtherPane: () -> Unit,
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
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            HorizontalDivider(modifier = Modifier.padding(bottom = 6.dp))

            SheetRow(R.drawable.ic_open_with, stringResource(R.string.action_open), onOpen)
            if (!item.isDirectory) {
                SheetRow(R.drawable.ic_open_with, stringResource(R.string.action_open_with), onOpenWith)
            }
            if (item.isApk) {
                SheetRow(R.drawable.ic_install, stringResource(R.string.action_install_apk), onInstallApk)
            }
            if (item.isZipArchive) {
                SheetRow(R.drawable.ic_extract, stringResource(R.string.action_extract_here), onExtractHere)
                if (canTransferToOtherPane) {
                    SheetRow(
                        R.drawable.ic_extract,
                        stringResource(R.string.action_extract_to_other_pane),
                        onExtractToOtherPane,
                    )
                }
            }
            if (canTransferToOtherPane) {
                SheetRow(R.drawable.ic_copy, stringResource(R.string.action_copy_to_other_pane), onCopyToOtherPane)
                SheetRow(R.drawable.ic_move, stringResource(R.string.action_move_to_other_pane), onMoveToOtherPane)
            }
            if (!item.isDirectory) {
                SheetRow(R.drawable.ic_share, stringResource(R.string.action_share), onShare)
            }
            SheetRow(R.drawable.ic_copy, stringResource(R.string.action_copy), onCopy)
            SheetRow(R.drawable.ic_move, stringResource(R.string.action_move), onMove)
            SheetRow(R.drawable.ic_edit, stringResource(R.string.action_rename), onRename)
            if (item.isDirectory) {
                SheetRow(
                    iconRes = if (isBookmarked) R.drawable.ic_bookmark else R.drawable.ic_bookmark_outline,
                    label = stringResource(
                        if (isBookmarked) R.string.action_unpin_folder else R.string.action_pin_folder,
                    ),
                    onClick = onToggleBookmark,
                )
            }
            SheetRow(R.drawable.ic_compress, stringResource(R.string.action_compress), onCompress)
            SheetRow(R.drawable.ic_info, stringResource(R.string.action_properties), onProperties)
            SheetRow(
                iconRes = R.drawable.ic_delete,
                label = stringResource(R.string.action_delete),
                onClick = onDelete,
                destructive = true,
            )
        }
    }
}

@Composable
private fun SheetRow(
    @DrawableRes iconRes: Int,
    label: String,
    onClick: () -> Unit,
    destructive: Boolean = false,
) {
    val tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = tint,
        )
    }
}
