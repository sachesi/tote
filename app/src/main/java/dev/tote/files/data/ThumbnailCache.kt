package dev.tote.files.data

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.pdf.PdfRenderer
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import dev.tote.files.domain.ThumbnailBounds
import dev.tote.files.model.FileCategory
import dev.tote.files.model.FileItem
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

@Stable
class ThumbnailCache(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private data class CachedThumb(
        val bitmap: Bitmap,
        val imageBitmap: ImageBitmap,
    )

    private val memoryCache: LruCache<String, CachedThumb>
    private val diskDir = File(context.cacheDir, CACHE_DIR_NAME)
    private val cacheScope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val inFlight = ConcurrentHashMap<String, Deferred<ImageBitmap?>>()
    private val trimMutex = Mutex()
    private val writesSinceTrim = AtomicInteger(0)
    private val tempSeq = AtomicInteger(0)

    init {
        val maxHeapKb = (Runtime.getRuntime().maxMemory() / 1024L).toInt()
        val cacheSizeKb = (maxHeapKb / 8).coerceIn(MIN_MEM_CACHE_KB, MAX_MEM_CACHE_KB)
        memoryCache = object : LruCache<String, CachedThumb>(cacheSizeKb) {
            override fun sizeOf(key: String, value: CachedThumb): Int {
                return (value.bitmap.allocationByteCount / 1024).coerceAtLeast(1)
            }
        }
    }

    fun peek(item: FileItem): ImageBitmap? {
        if (!item.supportsThumbnail) return null
        return memoryCache.get(cacheKey(item))?.imageBitmap
    }

    suspend fun load(item: FileItem): ImageBitmap? {
        if (!item.supportsThumbnail) return null
        val key = cacheKey(item)
        memoryCache.get(key)?.let { return it.imageBitmap }

        val deferred = inFlight.computeIfAbsent(key) {
            cacheScope.async {
                try {
                    loadInternal(item, key)
                } finally {
                    inFlight.remove(key)
                }
            }
        }
        return deferred.await()
    }

    suspend fun clearAll() = withContext(ioDispatcher) {
        memoryCache.evictAll()
        trimMutex.withLock {
            diskDir.listFiles()?.forEach { file ->
                if (file.isFile) file.delete()
            }
        }
    }

    fun clearMemory() {
        memoryCache.evictAll()
    }

    private suspend fun loadInternal(item: FileItem, key: String): ImageBitmap? =
        withContext(ioDispatcher) {
            memoryCache.get(key)?.let { return@withContext it.imageBitmap }

            val hash = sha256Hex(key)
            readFromDisk(hash)?.let { diskEntry ->
                memoryCache.put(key, diskEntry)
                return@withContext diskEntry.imageBitmap
            }

            val decoded = decodeSourceThumbnail(item) ?: return@withContext null
            val entry = CachedThumb(decoded, decoded.asImageBitmap())
            memoryCache.put(key, entry)
            cacheScope.launch {
                writeToDisk(hash, decoded)
            }
            entry.imageBitmap
        }

    private fun decodeSourceThumbnail(item: FileItem): Bitmap? {
        if (item.isPdf) return decodePdfThumbnail(item.path)
        return when (item.category) {
            FileCategory.IMAGE -> decodeImageThumbnail(item.path)
            FileCategory.VIDEO -> decodeVideoThumbnail(item.path)
            FileCategory.APK -> decodeApkIcon(item.path)
            else -> null
        }
    }

    private fun decodePdfThumbnail(path: String): Bitmap? = runCatching {
        val file = File(path)
        if (!file.isFile || !file.canRead()) return@runCatching null
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer ->
                if (renderer.pageCount <= 0) return@runCatching null
                renderer.openPage(0).use { page ->
                    val pageW = page.width.coerceAtLeast(1)
                    val pageH = page.height.coerceAtLeast(1)
                    val scale = THUMB_TARGET_PX.toFloat() / maxOf(pageW, pageH).toFloat()
                    val targetW = (pageW * scale).toInt().coerceIn(1, THUMB_TARGET_PX)
                    val targetH = (pageH * scale).toInt().coerceIn(1, THUMB_TARGET_PX)
                    val bitmap = createBitmap(targetW, targetH)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            }
        }
    }.getOrNull()

    private fun decodeImageThumbnail(path: String): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (!ThumbnailBounds.isValidSourceDimensions(bounds.outWidth, bounds.outHeight)) {
            return@runCatching null
        }
        val sampleSize = ThumbnailBounds.calculateSampleSize(
            width = bounds.outWidth,
            height = bounds.outHeight,
            targetPx = THUMB_TARGET_PX,
        )
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        BitmapFactory.decodeFile(path, decodeOpts)
    }.getOrNull()

    private fun decodeVideoThumbnail(path: String): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            runCatching {
                retriever.setDataSource(path)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    retriever.getScaledFrameAtTime(
                        VIDEO_FRAME_TIME_US,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        THUMB_TARGET_PX,
                        THUMB_TARGET_PX,
                    )
                } else {
                    val frame = retriever.getFrameAtTime(
                        VIDEO_FRAME_TIME_US,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    ) ?: return@runCatching null
                    scaleDownIfNeeded(frame, THUMB_TARGET_PX)
                }
            }.getOrNull()
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun decodeApkIcon(path: String): Bitmap? = runCatching {
        val pm = context.packageManager
        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(path, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(path, 0)
        } ?: return@runCatching null

        val appInfo = pkgInfo.applicationInfo ?: return@runCatching null
        appInfo.sourceDir = path
        appInfo.publicSourceDir = path
        val drawable = appInfo.loadIcon(pm) ?: return@runCatching null
        renderDrawable(drawable, APK_ICON_PX)
    }.getOrNull()

    private fun scaleDownIfNeeded(source: Bitmap, maxSide: Int): Bitmap {
        val longest = maxOf(source.width, source.height)
        if (longest <= maxSide || longest <= 0) return source
        val scale = maxSide.toFloat() / longest.toFloat()
        val width = (source.width * scale).toInt().coerceAtLeast(1)
        val height = (source.height * scale).toInt().coerceAtLeast(1)
        val scaled = source.scale(width, height)
        if (scaled !== source) {
            source.recycle()
        }
        return scaled
    }

    private fun renderDrawable(drawable: Drawable, sizePx: Int): Bitmap {
        if (drawable is BitmapDrawable) {
            val existing = drawable.bitmap
            if (existing != null && !existing.isRecycled &&
                existing.width <= sizePx && existing.height <= sizePx
            ) {
                return existing.copy(Bitmap.Config.ARGB_8888, false)
            }
        }
        val bitmap = createBitmap(sizePx, sizePx)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
        return bitmap
    }

    private fun readFromDisk(hash: String): CachedThumb? {
        if (!diskDir.exists()) return null
        val file = File(diskDir, "$hash.webp")
        if (!file.isFile) return null
        val bitmap = runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
        if (bitmap == null) {
            file.delete()
            return null
        }
        file.setLastModified(System.currentTimeMillis())
        return CachedThumb(bitmap, bitmap.asImageBitmap())
    }

    private suspend fun writeToDisk(hash: String, bitmap: Bitmap) {
        if (!diskDir.exists() && !diskDir.mkdirs()) return
        val target = File(diskDir, "$hash.webp")
        val temp = File(diskDir, "$hash.${tempSeq.incrementAndGet()}.tmp")
        val written = try {
            val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
            FileOutputStream(temp).use { stream ->
                bitmap.compress(format, 82, stream)
            }
            if (!temp.renameTo(target)) {
                temp.delete()
                false
            } else {
                true
            }
        } catch (_: IOException) {
            temp.delete()
            false
        }

        if (written && writesSinceTrim.incrementAndGet() >= WRITES_PER_TRIM_CHECK) {
            writesSinceTrim.set(0)
            trimDiskCache()
        }
    }

    private suspend fun trimDiskCache() = trimMutex.withLock {
        val files = diskDir.listFiles()?.filter { it.isFile && it.name.endsWith(".webp") } ?: return
        var totalBytes = files.sumOf { it.length() }
        if (totalBytes <= MAX_DISK_BYTES) return

        val oldestFirst = files.sortedBy { it.lastModified() }
        for (file in oldestFirst) {
            if (totalBytes <= DISK_TRIM_TARGET_BYTES) break
            val size = file.length()
            if (file.delete()) {
                totalBytes -= size
            }
        }
    }

    private fun cacheKey(item: FileItem): String {
        return "${item.canonicalPath}|${item.sizeBytes}|${item.lastModifiedEpochMs}"
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        val out = CharArray(digest.size * 2)
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            out[i * 2] = HEX_DIGITS[v ushr 4]
            out[i * 2 + 1] = HEX_DIGITS[v and 0x0F]
        }
        return String(out)
    }

    companion object {
        private val HEX_DIGITS = "0123456789abcdef".toCharArray()
        private const val CACHE_DIR_NAME = "tote_thumb_cache"
        private const val MIN_MEM_CACHE_KB = 4 * 1024
        private const val MAX_MEM_CACHE_KB = 24 * 1024
        private const val MAX_DISK_BYTES = 32L * 1024L * 1024L
        private const val DISK_TRIM_TARGET_BYTES = 24L * 1024L * 1024L
        private const val WRITES_PER_TRIM_CHECK = 16
        private const val THUMB_TARGET_PX = 256
        private const val APK_ICON_PX = 144
        private const val VIDEO_FRAME_TIME_US = 1_000_000L
    }
}
