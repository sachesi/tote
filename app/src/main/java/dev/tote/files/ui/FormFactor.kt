package dev.tote.files.ui

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp

enum class WindowWidthClass {
    COMPACT,
    MEDIUM,
    EXPANDED,
}

@Immutable
data class DeviceFormFactor(
    val isTv: Boolean,
    val widthClass: WindowWidthClass,
)

fun isTelevisionDevice(context: Context): Boolean {
    val uiModeType = context.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK
    if (uiModeType == Configuration.UI_MODE_TYPE_TELEVISION) return true
    return context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
}

@Composable
fun rememberDeviceFormFactor(): DeviceFormFactor {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val windowWidthDp = with(LocalDensity.current) {
        LocalWindowInfo.current.containerSize.width.toDp()
    }
    val isTv = remember(context, configuration.uiMode) { isTelevisionDevice(context) }
    val widthClass = when {
        windowWidthDp >= 840.dp -> WindowWidthClass.EXPANDED
        windowWidthDp >= 600.dp -> WindowWidthClass.MEDIUM
        else -> WindowWidthClass.COMPACT
    }
    return DeviceFormFactor(isTv = isTv, widthClass = widthClass)
}
