package dev.tote.files.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.tote.files.R
import dev.tote.files.data.ThumbnailCache
import dev.tote.files.model.FileCategory
import dev.tote.files.model.FileItem
import dev.tote.files.ui.theme.resolveCategoryIcon
import dev.tote.files.ui.theme.resolveCategoryTint

@Composable
fun FileThumbnail(
    item: FileItem,
    thumbnailCache: ThumbnailCache,
    size: Dp,
    modifier: Modifier = Modifier,
    iconTintOverride: Color? = null,
    cornerRadius: Dp = 10.dp,
) {
    FileThumbnailBox(
        item = item,
        thumbnailCache = thumbnailCache,
        iconSize = (size * 0.56f).coerceIn(18.dp, 40.dp),
        iconTintOverride = iconTintOverride,
        cornerRadius = cornerRadius,
        modifier = modifier.size(size),
    )
}

@Composable
fun FileThumbnailBox(
    item: FileItem,
    thumbnailCache: ThumbnailCache,
    iconSize: Dp,
    modifier: Modifier = Modifier,
    iconTintOverride: Color? = null,
    cornerRadius: Dp = 10.dp,
    playBadgeSize: Dp = 24.dp,
    centerApkIcon: Boolean = false,
) {
    var bitmap by remember(item.canonicalPath, item.sizeBytes, item.lastModifiedEpochMs) {
        mutableStateOf<ImageBitmap?>(thumbnailCache.peek(item))
    }

    LaunchedEffect(item.canonicalPath, item.sizeBytes, item.lastModifiedEpochMs) {
        if (bitmap == null && item.supportsThumbnail) {
            bitmap = thumbnailCache.load(item)
        }
    }

    val defaultTint = resolveCategoryTint(
        category = item.category,
        fallback = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val resolvedTint = iconTintOverride ?: defaultTint
    val shape = RoundedCornerShape(cornerRadius)
    val isCenteredApk = centerApkIcon && item.isApk
    val containerColor = if (bitmap != null && !isCenteredApk) {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
    } else if (isCenteredApk) {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
    } else {
        resolvedTint.copy(alpha = 0.13f)
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        val loaded = bitmap
        if (loaded != null) {
            Image(
                bitmap = loaded,
                contentDescription = null,
                contentScale = if (isCenteredApk) ContentScale.Fit else ContentScale.Crop,
                modifier = if (isCenteredApk) Modifier.size(iconSize) else Modifier.fillMaxSize(),
            )
            if (item.category == FileCategory.VIDEO) {
                Box(
                    modifier = Modifier
                        .size(playBadgeSize)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.9f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_play_arrow),
                        contentDescription = null,
                        tint = Color(0xFF101824),
                        modifier = Modifier.size(playBadgeSize * 0.62f),
                    )
                }
            }
        } else {
            Icon(
                painter = painterResource(resolveCategoryIcon(item.category)),
                contentDescription = null,
                tint = resolvedTint,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}
