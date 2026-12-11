package dev.tote.files.ui.settings

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.tote.files.R
import dev.tote.files.model.AppPreferences
import dev.tote.files.model.ThemePreference
import dev.tote.files.ui.theme.ToteColors

private val SectionShape = RoundedCornerShape(16.dp)
private val BadgeShape = RoundedCornerShape(16.dp)

@Composable
fun SettingsScreen(
    preferences: AppPreferences,
    isTv: Boolean,
    onSetTheme: (ThemePreference) -> Unit,
    onSetDynamicColor: (Boolean) -> Unit,
    onToggleShowHidden: () -> Unit,
    onSetFoldersFirst: (Boolean) -> Unit,
    onSetDualPane: (Boolean) -> Unit,
    onClearThumbnailCache: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val backRequester = remember { FocusRequester() }
    LaunchedEffect(isTv) {
        if (isTv) runCatching { backRequester.requestFocus() }
    }

    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = if (isTv) 36.dp else 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.focusRequester(backRequester),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = stringResource(R.string.nav_back),
                        )
                    }
                    Text(
                        text = stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }

                if (!isTv) {
                    AppearanceSection(
                        preferences = preferences,
                        onSetTheme = onSetTheme,
                        onSetDynamicColor = onSetDynamicColor,
                    )
                }

                BrowsingSection(
                    preferences = preferences,
                    onToggleShowHidden = onToggleShowHidden,
                    onSetFoldersFirst = onSetFoldersFirst,
                    onSetDualPane = onSetDualPane,
                )

                CacheSection(onClearThumbnailCache = onClearThumbnailCache)

                AboutSection()
            }
        }
    }
}

@Composable
private fun AppearanceSection(
    preferences: AppPreferences,
    onSetTheme: (ThemePreference) -> Unit,
    onSetDynamicColor: (Boolean) -> Unit,
) {
    SettingsCard(title = stringResource(R.string.settings_section_appearance)) {
        Text(
            text = stringResource(R.string.settings_theme_label),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val themes = listOf(
                ThemePreference.DARK to R.string.settings_theme_dark,
                ThemePreference.LIGHT to R.string.settings_theme_light,
                ThemePreference.SYSTEM to R.string.settings_theme_system,
            )
            for ((theme, labelRes) in themes) {
                val selected = preferences.themePreference == theme
                OutlinedButton(
                    onClick = { onSetTheme(theme) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = stringResource(labelRes),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            HorizontalDivider()
            SettingsSwitchRow(
                title = stringResource(R.string.settings_dynamic_color),
                subtitle = stringResource(R.string.settings_dynamic_color_desc),
                checked = preferences.dynamicColor,
                onCheckedChange = onSetDynamicColor,
            )
        }
    }
}

@Composable
private fun BrowsingSection(
    preferences: AppPreferences,
    onToggleShowHidden: () -> Unit,
    onSetFoldersFirst: (Boolean) -> Unit,
    onSetDualPane: (Boolean) -> Unit,
) {
    SettingsCard(title = stringResource(R.string.settings_section_browsing)) {
        SettingsSwitchRow(
            title = stringResource(R.string.settings_dual_pane),
            subtitle = stringResource(R.string.settings_dual_pane_desc),
            checked = preferences.dualPaneEnabled,
            onCheckedChange = onSetDualPane,
        )
        HorizontalDivider()
        SettingsSwitchRow(
            title = stringResource(R.string.settings_show_hidden),
            subtitle = null,
            checked = preferences.showHiddenFiles,
            onCheckedChange = { onToggleShowHidden() },
        )
        HorizontalDivider()
        SettingsSwitchRow(
            title = stringResource(R.string.settings_folders_first),
            subtitle = null,
            checked = preferences.foldersFirst,
            onCheckedChange = onSetFoldersFirst,
        )
    }
}

@Composable
private fun CacheSection(onClearThumbnailCache: () -> Unit) {
    SettingsCard(title = stringResource(R.string.settings_section_storage)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text(
                    text = stringResource(R.string.settings_clear_cache),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = stringResource(R.string.settings_clear_cache_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            OutlinedButton(onClick = onClearThumbnailCache) {
                Text(text = stringResource(R.string.action_confirm))
            }
        }
    }
}

@Composable
private fun AboutSection() {
    val context = LocalContext.current
    val versionName = remember(context) { resolveVersionName(context) }

    SettingsCard(title = stringResource(R.string.settings_section_about)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(60.dp)
                    .clip(BadgeShape)
                    .border(1.dp, ToteColors.SpecularRimBrush, BadgeShape),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_launcher_background),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                )
                Image(
                    painter = painterResource(R.drawable.ic_launcher_foreground),
                    contentDescription = null,
                    modifier = Modifier.size(68.dp),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineSmall,
                )
                Text(
                    text = stringResource(R.string.about_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        HorizontalDivider()
        AboutRow(stringResource(R.string.about_version_label), versionName)
        AboutRow(stringResource(R.string.about_license_label), stringResource(R.string.about_license_value))
        AboutRow(stringResource(R.string.about_source_label), stringResource(R.string.about_source_value))
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface, SectionShape)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, SectionShape)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val rowShape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .onFocusChanged { focused = it.isFocused }
            .border(
                width = if (focused) 2.dp else 0.dp,
                color = if (focused) ToteColors.Accent else MaterialTheme.colorScheme.surface.copy(alpha = 0f),
                shape = rowShape,
            )
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun AboutRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

private fun resolveVersionName(context: Context): String {
    val pkgInfo = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0),
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
    }.getOrNull()
    return pkgInfo?.versionName?.takeIf { it.isNotBlank() } ?: "-"
}
