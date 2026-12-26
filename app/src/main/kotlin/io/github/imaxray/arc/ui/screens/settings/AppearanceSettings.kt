/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.ui.screens.settings

import io.github.imaxray.arc.arc.arcScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import io.github.imaxray.arc.arc.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import io.github.imaxray.arc.LocalPlayerAwareWindowInsets
import io.github.imaxray.arc.R
import io.github.imaxray.arc.arc.ArcAudioDetailsKey
import androidx.compose.foundation.rememberScrollState
import io.github.imaxray.arc.arc.HomeWaterBackdrop
import io.github.imaxray.arc.arc.rememberLiquidField
import io.github.imaxray.arc.arc.rememberWaterRipples
import io.github.imaxray.arc.arc.ThemeSwatches
import io.github.imaxray.arc.arc.VisualEffects
import io.github.imaxray.arc.arc.VisualModeControl
import io.github.imaxray.arc.arc.rememberVisualsStill
import io.github.imaxray.arc.arc.resetHints
import androidx.datastore.preferences.core.edit
import io.github.imaxray.arc.constants.ArcWidgetSmallProgressKey
import io.github.imaxray.arc.constants.ArcWidgetStyle
import io.github.imaxray.arc.constants.ArcWidgetStyleKey
import io.github.imaxray.arc.constants.DensityScale
import io.github.imaxray.arc.constants.DensityScaleKey
import io.github.imaxray.arc.constants.DynamicThemeKey
import io.github.imaxray.arc.constants.EnableDynamicIconKey
import io.github.imaxray.arc.constants.SelectedThemeColorKey
import io.github.imaxray.arc.ui.component.DefaultDialog
import io.github.imaxray.arc.ui.component.EnumDialog
import io.github.imaxray.arc.ui.component.IconButton
import io.github.imaxray.arc.ui.component.Material3SettingsGroup
import io.github.imaxray.arc.ui.component.Material3SettingsItem
import io.github.imaxray.arc.ui.theme.DefaultThemeColor
import io.github.imaxray.arc.ui.utils.backToMain
import io.github.imaxray.arc.utils.IconUtils
import io.github.imaxray.arc.utils.dataStore
import io.github.imaxray.arc.utils.rememberEnumPreference
import io.github.imaxray.arc.utils.rememberPreference
import io.github.imaxray.arc.widget.ArcWidgetEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceSettings(
    navController: NavController,
    snackbarHostState: SnackbarHostState,
) {
    val (dynamicTheme, onDynamicThemeChange) =
        rememberPreference(
            DynamicThemeKey,
            defaultValue = true,
        )
    val (enableDynamicIcon, onEnableDynamicIconPrefChange) =
        rememberPreference(
            EnableDynamicIconKey,
            defaultValue = false,
        )
    val iconContext = LocalContext.current
    val onEnableDynamicIconChange: (Boolean) -> Unit = { newValue ->
        onEnableDynamicIconPrefChange(newValue)
        IconUtils.setIcon(iconContext, newValue)
    }
    val (selectedThemeColorInt) =
        rememberPreference(
            SelectedThemeColorKey,
            defaultValue = DefaultThemeColor.toArgb(),
        )

    val (densityScale, onDensityScaleChange) = rememberPreference(DensityScaleKey, defaultValue = 1f)
    var showDensityScaleDialog by rememberSaveable { mutableStateOf(false) }

    val (coverReflection, onCoverReflectionChange) = rememberPreference(io.github.imaxray.arc.arc.ArcCoverReflectionKey, defaultValue = true)
    val (playerDock, onPlayerDockChange) = rememberPreference(io.github.imaxray.arc.arc.ArcPlayerDockKey, defaultValue = true)
    val (audioDetails, onAudioDetailsChange) = rememberPreference(ArcAudioDetailsKey, defaultValue = false)
    val hintScope = rememberCoroutineScope()
    val hintContext = LocalContext.current
    val (widgetStyle, _) = rememberEnumPreference(ArcWidgetStyleKey, defaultValue = ArcWidgetStyle.MATTE)
    val (widgetSmallProgress, _) = rememberPreference(ArcWidgetSmallProgressKey, defaultValue = true)
    var showWidgetStyleDialog by rememberSaveable { mutableStateOf(false) }
    val refreshWidget = {
        EntryPointAccessors.fromApplication(hintContext.applicationContext, ArcWidgetEntryPoint::class.java).arcWidget()
    }
    if (showWidgetStyleDialog) {
        EnumDialog(
            onDismiss = { showWidgetStyleDialog = false },
            onSelect = { style ->
                showWidgetStyleDialog = false
                hintScope.launch {
                    hintContext.dataStore.edit { it[ArcWidgetStyleKey] = style.name }
                    refreshWidget().render()
                }
            },
            title = stringResource(R.string.arc_widget_style),
            current = widgetStyle,
            values = ArcWidgetStyle.entries,
            valueText = {
                when (it) {
                    ArcWidgetStyle.MATTE -> stringResource(R.string.arc_widget_style_matte)
                    ArcWidgetStyle.BLEED -> stringResource(R.string.arc_widget_style_bleed)
                }
            },
        )
    }
    if (showDensityScaleDialog) {
        DefaultDialog(
            onDismiss = { showDensityScaleDialog = false },
            buttons = {
                TextButton(
                    onClick = { showDensityScaleDialog = false },
                ) {
                    Text(text = stringResource(android.R.string.cancel))
                }
            },
        ) {
            Column {
                DensityScale.entries.forEach { scale ->
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onDensityScaleChange(scale.value)
                                    showDensityScaleDialog = false
                                }.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = scale.label,
                            // each choice at the size it would give the app
                            style = MaterialTheme.typography.bodyLarge.let { it.copy(fontSize = it.fontSize * scale.value / densityScale) },
                            color =
                                if (densityScale == scale.value) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                        )
                    }
                }
            }
        }
    }

    val locked = rememberVisualsStill()
    val scrollState = rememberScrollState()
    val waterRipples = rememberWaterRipples()
    val liquidField = rememberLiquidField()
    // Real dark-water layer behind Appearance itself so scrolling tests every setting live.
    HomeWaterBackdrop(
        ripples = waterRipples,
        scrollState = scrollState,
        liquidField = liquidField,
    )
    Column(
        Modifier
            .windowInsetsPadding(LocalPlayerAwareWindowInsets.current)
            .arcScroll(scrollState)
            .padding(horizontal = 16.dp),
    ) {
        VisualModeControl()
        VisualEffects()
        Material3SettingsGroup(
            title = stringResource(R.string.arc_settings_look),
            icon = R.drawable.palette,
            items =
                listOf(
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.palette),
                        title = { Text(stringResource(R.string.theme)) },
                        // The theme screen's Dynamic palette is what turns cover colours on, so the row says which is in use.
                        description = { Text(stringResource(if (dynamicTheme && !locked) R.string.arc_theme_from_cover else R.string.theme_desc)) },
                        trailingContent = { ThemeSwatches() },
                        opensPage = true,
                        onClick = { navController.navigate("settings/appearance/theme") },
                    ),
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.grid_view),
                        title = { Text(stringResource(R.string.display_density)) },
                        description = { Text(DensityScale.fromValue(densityScale).label) },
                        onClick = { showDensityScaleDialog = true },
                    ),
                    switchItem(R.drawable.palette, R.string.enable_dynamic_icon, R.string.enable_dynamic_icon_desc, enableDynamicIcon, onEnableDynamicIconChange),
                ),
        )

        Spacer(modifier = Modifier.height(27.dp))

        Material3SettingsGroup(
            title = stringResource(R.string.player),
            icon = R.drawable.play,
            items =
                listOf(
                    switchItem(R.drawable.gradient, R.string.arc_cover_reflection, R.string.arc_cover_reflection_desc, coverReflection, onCoverReflectionChange).copy(newId = "cover_reflection"),
                    switchItem(R.drawable.album, R.string.arc_player_dock, R.string.arc_player_dock_desc, playerDock, onPlayerDockChange).copy(newId = "player_dock"),
                    switchItem(R.drawable.info, R.string.arc_audio_details, R.string.arc_audio_details_desc, audioDetails, onAudioDetailsChange),
                ),
        )

        Spacer(modifier = Modifier.height(27.dp))

        Material3SettingsGroup(
            title = stringResource(R.string.arc_widget_section),
            icon = R.drawable.album,
            items =
                listOf(
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.palette),
                        title = { Text(stringResource(R.string.arc_widget_style)) },
                        description = {
                            Text(
                                when (widgetStyle) {
                                    ArcWidgetStyle.MATTE -> stringResource(R.string.arc_widget_style_matte)
                                    ArcWidgetStyle.BLEED -> stringResource(R.string.arc_widget_style_bleed)
                                },
                            )
                        },
                        onClick = { showWidgetStyleDialog = true },
                    ),
                    switchItem(
                        R.drawable.album,
                        R.string.arc_widget_small_progress,
                        R.string.arc_widget_small_progress_desc,
                        widgetSmallProgress,
                        { enabled ->
                            hintScope.launch {
                                hintContext.dataStore.edit { it[ArcWidgetSmallProgressKey] = enabled }
                                refreshWidget().render()
                            }
                        },
                    ),
                ),
        )

        Spacer(modifier = Modifier.height(27.dp))

        Material3SettingsGroup(
            items =
                listOf(
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.refresh),
                        title = { Text(stringResource(R.string.arc_reset_hints)) },
                        description = { Text(stringResource(R.string.arc_reset_hints_desc)) },
                        onClick = {
                            hintScope.launch {
                                resetHints(hintContext)
                                android.widget.Toast.makeText(hintContext, R.string.arc_reset_hints_done, android.widget.Toast.LENGTH_SHORT).show()
                            }
                        },
                    ),
                ),
        )

        Spacer(modifier = Modifier.height(16.dp))
    }

    TopAppBar(
        title = { Text(stringResource(R.string.appearance)) },
        navigationIcon = {
            IconButton(
                onClick = navController::navigateUp,
                onLongClick = navController::backToMain,
            ) {
                Icon(
                    painterResource(R.drawable.arrow_back),
                    contentDescription = null,
                )
            }
        },
    )
}

@Composable
private fun switchItem(icon: Int, title: Int, description: Int, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) =
    Material3SettingsItem(
        enabled = enabled,
        icon = painterResource(icon),
        title = { Text(stringResource(title)) },
        description = { Text(stringResource(description)) },
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = onChange,
                enabled = enabled,
                thumbContent = {
                    Icon(
                        painter = painterResource(if (checked) R.drawable.check else R.drawable.close),
                        contentDescription = null,
                        modifier = Modifier.size(SwitchDefaults.IconSize),
                    )
                },
            )
        },
        onClick = { onChange(!checked) },
    )

enum class DarkMode {
    ON,
    OFF,
    AUTO,
}

enum class NavigationTab {
    HOME,
    SEARCH,
    LIBRARY,
}

enum class LyricsPosition {
    LEFT,
    CENTER,
    RIGHT,
}
