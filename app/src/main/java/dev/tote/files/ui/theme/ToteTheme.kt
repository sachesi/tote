package dev.tote.files.ui.theme

import android.app.Activity
import android.os.Build
import android.text.format.DateUtils
import androidx.annotation.DrawableRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme as M3MaterialTheme
import androidx.compose.material3.Typography as M3Typography
import androidx.compose.material3.darkColorScheme as m3DarkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme as m3LightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.tv.material3.MaterialTheme as TvMaterialTheme
import androidx.tv.material3.Typography as TvTypography
import androidx.tv.material3.darkColorScheme as tvDarkColorScheme
import dev.tote.files.R
import dev.tote.files.model.FileCategory
import dev.tote.files.model.FileCategoryFilter
import dev.tote.files.model.QuickRootKind
import dev.tote.files.model.StatusMessage
import dev.tote.files.model.StorageVolumeInfo
import dev.tote.files.model.StorageVolumeKind
import dev.tote.files.model.ThemePreference
import java.text.DateFormat
import java.util.Date

object ToteColors {
    val Background = Color(0xFF0B0F17)
    val Surface = Color(0xFF131A24)
    val SurfaceElevated = Color(0xFF1B2433)
    val SurfaceGlass = Color(0x16FFFFFF)
    val SheetBackground = Color(0xF5111822)
    val OverlayScrim = Color(0xBA06090F)
    val Accent = Color(0xFF7CC4FA)
    val AccentContainer = Color(0xFF173652)
    val FocusedContainer = Color(0xFFF2F7FC)
    val FocusedContent = Color(0xFF0B0F17)
    val HairlineBorder = Color(0x18FFFFFF)
    val SubtleBorder = Color(0xFF253245)
    val SpecularRimBrush = Brush.verticalGradient(
        0.0f to Color.White.copy(alpha = 0.20f),
        0.45f to Color.White.copy(alpha = 0.07f),
        1.0f to Color.White.copy(alpha = 0.02f),
    )
    val TextPrimary = Color(0xFFF2F6FA)
    val TextSecondary = Color(0xFF93A1B5)
    val TextMuted = Color(0xFF68768A)
    val Danger = Color(0xFFFF8A80)
    val DangerContainer = Color(0xFF421C1F)
    val FolderTint = Color(0xFF7CC4FA)
    val ImageTint = Color(0xFF8BE0B5)
    val VideoTint = Color(0xFFB39DDB)
    val AudioTint = Color(0xFFFFB74D)
    val ArchiveTint = Color(0xFFF5C16C)
    val ApkTint = Color(0xFF81C995)
    val CodeTint = Color(0xFF80DEEA)
}

private val ToteM3DarkColors = m3DarkColorScheme(
    primary = ToteColors.Accent,
    onPrimary = ToteColors.FocusedContent,
    primaryContainer = ToteColors.AccentContainer,
    onPrimaryContainer = ToteColors.TextPrimary,
    secondary = Color(0xFF9CB6CE),
    onSecondary = ToteColors.Background,
    secondaryContainer = ToteColors.SurfaceElevated,
    onSecondaryContainer = ToteColors.TextPrimary,
    background = ToteColors.Background,
    onBackground = ToteColors.TextPrimary,
    surface = ToteColors.Surface,
    onSurface = ToteColors.TextPrimary,
    surfaceVariant = ToteColors.SurfaceElevated,
    onSurfaceVariant = ToteColors.TextSecondary,
    outline = ToteColors.SubtleBorder,
    outlineVariant = ToteColors.HairlineBorder,
    error = ToteColors.Danger,
    onError = Color(0xFF2B0B0B),
    errorContainer = ToteColors.DangerContainer,
    onErrorContainer = ToteColors.Danger,
)

private val ToteM3LightColors = m3LightColorScheme(
    primary = Color(0xFF1766A3),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD5EBFF),
    onPrimaryContainer = Color(0xFF0A2B47),
    secondary = Color(0xFF4B6074),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE3ECF5),
    onSecondaryContainer = Color(0xFF162736),
    background = Color(0xFFF6F8FB),
    onBackground = Color(0xFF101824),
    surface = Color.White,
    onSurface = Color(0xFF101824),
    surfaceVariant = Color(0xFFEAEEF4),
    onSurfaceVariant = Color(0xFF4C5B6E),
    outline = Color(0xFFC5CFD9),
    outlineVariant = Color(0xFFDCE3EB),
    error = Color(0xFFB3261E),
    onError = Color.White,
)

private val ToteTvDarkColors = tvDarkColorScheme(
    primary = ToteColors.Accent,
    onPrimary = ToteColors.FocusedContent,
    primaryContainer = ToteColors.AccentContainer,
    onPrimaryContainer = ToteColors.TextPrimary,
    secondary = ToteColors.TextSecondary,
    onSecondary = ToteColors.Background,
    secondaryContainer = ToteColors.SurfaceElevated,
    onSecondaryContainer = ToteColors.TextPrimary,
    background = ToteColors.Background,
    onBackground = ToteColors.TextPrimary,
    surface = ToteColors.Surface,
    onSurface = ToteColors.TextPrimary,
    surfaceVariant = ToteColors.SurfaceElevated,
    onSurfaceVariant = ToteColors.TextSecondary,
    error = ToteColors.Danger,
    onError = Color(0xFF2B0B0B),
    border = ToteColors.SubtleBorder,
)

private val ToteTvTypography = TvTypography(
    headlineMedium = TextStyle(
        fontSize = 24.sp,
        lineHeight = 30.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp,
    ),
    titleLarge = TextStyle(
        fontSize = 18.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.Medium,
    ),
    titleMedium = TextStyle(
        fontSize = 15.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Medium,
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal,
    ),
    bodyMedium = TextStyle(
        fontSize = 13.sp,
        lineHeight = 19.sp,
        fontWeight = FontWeight.Normal,
    ),
    labelLarge = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Medium,
    ),
    labelMedium = TextStyle(
        fontSize = 11.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Medium,
    ),
)

private val ToteM3Typography = M3Typography(
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Medium,
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 21.sp,
    ),
    bodyMedium = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium,
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
    ),
)

@Composable
fun TouchToteTheme(
    preference: ThemePreference,
    dynamicColor: Boolean,
    content: @Composable () -> Unit,
) {
    val useDark = when (preference) {
        ThemePreference.DARK -> true
        ThemePreference.LIGHT -> false
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
    }
    val context = LocalContext.current
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !useDark
        controller.isAppearanceLightNavigationBars = !useDark
    }
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        useDark -> ToteM3DarkColors
        else -> ToteM3LightColors
    }
    M3MaterialTheme(
        colorScheme = colorScheme,
        typography = ToteM3Typography,
        content = content,
    )
}

@Composable
fun TvToteTheme(content: @Composable () -> Unit) {
    M3MaterialTheme(
        colorScheme = ToteM3DarkColors,
        typography = ToteM3Typography,
    ) {
        TvMaterialTheme(
            colorScheme = ToteTvDarkColors,
            typography = ToteTvTypography,
            content = content,
        )
    }
}

@Composable
fun resolveVolumeLabel(volume: StorageVolumeInfo): String {
    val custom = volume.label
    if (!custom.isNullOrBlank()) return custom
    return when (volume.kind) {
        StorageVolumeKind.INTERNAL -> stringResource(R.string.root_internal_storage)
        StorageVolumeKind.SD_CARD -> stringResource(R.string.root_sd_card)
        StorageVolumeKind.USB -> stringResource(R.string.root_usb_storage)
    }
}

@Composable
fun resolveQuickRootLabel(kind: QuickRootKind): String = when (kind) {
    QuickRootKind.DOWNLOADS -> stringResource(R.string.root_downloads)
    QuickRootKind.MOVIES -> stringResource(R.string.root_movies)
    QuickRootKind.PICTURES -> stringResource(R.string.root_pictures)
    QuickRootKind.DOCUMENTS -> stringResource(R.string.root_documents)
}

@DrawableRes
fun resolveVolumeIcon(kind: StorageVolumeKind): Int = when (kind) {
    StorageVolumeKind.INTERNAL -> R.drawable.ic_storage
    StorageVolumeKind.SD_CARD -> R.drawable.ic_sd_card
    StorageVolumeKind.USB -> R.drawable.ic_usb
}

@DrawableRes
fun resolveQuickRootIcon(kind: QuickRootKind): Int = when (kind) {
    QuickRootKind.DOWNLOADS -> R.drawable.ic_download
    QuickRootKind.MOVIES -> R.drawable.ic_movie
    QuickRootKind.PICTURES -> R.drawable.ic_image
    QuickRootKind.DOCUMENTS -> R.drawable.ic_description
}

@DrawableRes
fun resolveCategoryIcon(category: FileCategory): Int = when (category) {
    FileCategory.FOLDER -> R.drawable.ic_folder
    FileCategory.IMAGE -> R.drawable.ic_image
    FileCategory.VIDEO -> R.drawable.ic_movie
    FileCategory.AUDIO -> R.drawable.ic_audio
    FileCategory.DOCUMENT -> R.drawable.ic_description
    FileCategory.ARCHIVE -> R.drawable.ic_archive
    FileCategory.APK -> R.drawable.ic_apk
    FileCategory.CODE -> R.drawable.ic_code
    FileCategory.OTHER -> R.drawable.ic_file_generic
}

fun resolveCategoryTint(category: FileCategory, fallback: Color): Color = when (category) {
    FileCategory.FOLDER -> ToteColors.FolderTint
    FileCategory.IMAGE -> ToteColors.ImageTint
    FileCategory.VIDEO -> ToteColors.VideoTint
    FileCategory.AUDIO -> ToteColors.AudioTint
    FileCategory.ARCHIVE -> ToteColors.ArchiveTint
    FileCategory.APK -> ToteColors.ApkTint
    FileCategory.CODE -> ToteColors.CodeTint
    FileCategory.DOCUMENT, FileCategory.OTHER -> fallback
}

fun formatEpochTimestamp(epochMs: Long): String {
    if (epochMs <= 0L) return "-"
    return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(epochMs))
}

fun formatRelativeTimestamp(epochMs: Long): String {
    if (epochMs <= 0L) return ""
    val now = System.currentTimeMillis()
    val diff = (now - epochMs).coerceAtLeast(0L)
    if (diff < DateUtils.DAY_IN_MILLIS * 7L) {
        return DateUtils.getRelativeTimeSpanString(
            epochMs,
            now,
            DateUtils.MINUTE_IN_MILLIS,
            DateUtils.FORMAT_ABBREV_RELATIVE,
        ).toString()
    }
    return DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(epochMs))
}

@Composable
fun resolveCategoryFilterLabel(filter: FileCategoryFilter): String = when (filter) {
    FileCategoryFilter.ALL -> stringResource(R.string.filter_all)
    FileCategoryFilter.IMAGES -> stringResource(R.string.filter_images)
    FileCategoryFilter.VIDEO -> stringResource(R.string.filter_video)
    FileCategoryFilter.AUDIO -> stringResource(R.string.filter_audio)
    FileCategoryFilter.DOCUMENTS -> stringResource(R.string.filter_documents)
    FileCategoryFilter.ARCHIVES -> stringResource(R.string.filter_archives)
    FileCategoryFilter.APKS -> stringResource(R.string.filter_apks)
}

@Composable
fun resolveStatusMessage(message: StatusMessage): String = when (message) {
    StatusMessage.FOLDER_CREATED -> stringResource(R.string.status_folder_created)
    StatusMessage.FILE_CREATED -> stringResource(R.string.status_file_created)
    StatusMessage.FILE_SAVED -> stringResource(R.string.status_file_saved)
    StatusMessage.RENAMED -> stringResource(R.string.status_renamed)
    StatusMessage.DELETED -> stringResource(R.string.status_deleted)
    StatusMessage.COPIED -> stringResource(R.string.status_copied)
    StatusMessage.MOVED -> stringResource(R.string.status_moved)
    StatusMessage.COMPRESSED -> stringResource(R.string.status_compressed)
    StatusMessage.EXTRACTED -> stringResource(R.string.status_extracted)
    StatusMessage.OPERATION_CANCELED -> stringResource(R.string.status_operation_canceled)
    StatusMessage.CACHE_CLEARED -> stringResource(R.string.status_cache_cleared)
    StatusMessage.BOOKMARK_ADDED -> stringResource(R.string.status_bookmark_added)
    StatusMessage.BOOKMARK_REMOVED -> stringResource(R.string.status_bookmark_removed)
    StatusMessage.CHECKSUM_COPIED -> stringResource(R.string.status_checksum_copied)
    StatusMessage.ERROR_INVALID_NAME -> stringResource(R.string.error_invalid_name)
    StatusMessage.ERROR_ALREADY_EXISTS -> stringResource(R.string.error_already_exists)
    StatusMessage.ERROR_READ_DIRECTORY -> stringResource(R.string.error_read_directory)
    StatusMessage.ERROR_OPERATION_FAILED -> stringResource(R.string.error_operation_failed)
    StatusMessage.ERROR_READ_ONLY -> stringResource(R.string.error_read_only)
    StatusMessage.ERROR_SELF_DESTINATION -> stringResource(R.string.error_self_destination)
    StatusMessage.ERROR_ZIP_UNSAFE -> stringResource(R.string.error_zip_unsafe)
    StatusMessage.ERROR_ZIP_CORRUPT -> stringResource(R.string.error_zip_corrupt)
    StatusMessage.ERROR_NO_APP_TO_OPEN -> stringResource(R.string.error_no_app_to_open)
    StatusMessage.ERROR_APK_INSTALL_PERMISSION -> stringResource(R.string.error_apk_install_permission)
    StatusMessage.ERROR_APK_INSTALL_FAILED -> stringResource(R.string.error_apk_install_failed)
    StatusMessage.ERROR_PICKER_FAILED -> stringResource(R.string.error_picker_failed)
    StatusMessage.ERROR_FILE_TOO_LARGE -> stringResource(R.string.error_file_too_large)
    StatusMessage.ERROR_AUDIO_PLAYBACK -> stringResource(R.string.error_audio_playback)
}
