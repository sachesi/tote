package dev.tote.files.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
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
import dev.tote.files.data.ThumbnailCache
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
    var bitmap by remember(item.canonicalPath, item.sizeBytes, item.lastModifiedEpochMs) {
        mutableStateOf<ImageBitmap?>(thumbnailCache.peek(item))
    }

    LaunchedEffect(item.canonicalPath, item.sizeBytes, item.lastModifiedEpochMs) {
        if (bitmap == null && item.supportsThumbnail) {
            bitmap = thumbnailCache.load(item)
        }
    }

    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
        contentAlignment = Alignment.Center,
    ) {
        val loaded = bitmap
        if (loaded != null) {
            Image(
                bitmap = loaded,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            val defaultTint = resolveCategoryTint(
                category = item.category,
                fallback = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Icon(
                painter = painterResource(resolveCategoryIcon(item.category)),
                contentDescription = null,
                tint = iconTintOverride ?: defaultTint,
                modifier = Modifier.size((size * 0.56f).coerceIn(18.dp, 40.dp)),
            )
        }
    }
}
