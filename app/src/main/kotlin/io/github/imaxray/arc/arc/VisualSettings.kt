package io.github.imaxray.arc.arc

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.width
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.imaxray.arc.constants.EnableHighRefreshRateKey
import androidx.datastore.preferences.core.edit
import io.github.imaxray.arc.R
import io.github.imaxray.arc.ui.component.Material3SettingsGroup
import io.github.imaxray.arc.ui.component.Material3SettingsItem
import io.github.imaxray.arc.utils.dataStore
import io.github.imaxray.arc.utils.rememberEnumPreference
import io.github.imaxray.arc.utils.rememberPreference
import kotlinx.coroutines.launch

internal val VisualMode.label get() = when (this) {
    VisualMode.SAVER -> R.string.arc_visual_saver
    VisualMode.NORMAL -> R.string.arc_visual_normal
    VisualMode.FULL -> R.string.arc_visual_full
}

private val VisualMode.cost get() = when (this) {
    VisualMode.SAVER -> 0.06f
    VisualMode.NORMAL -> 0.8f
    VisualMode.FULL -> 1f
}

internal val VisualMode.desc get() = when (this) {
    VisualMode.SAVER -> R.string.arc_visual_saver_desc
    VisualMode.NORMAL -> R.string.arc_visual_normal_desc
    VisualMode.FULL -> R.string.arc_visual_full_desc
}

/** Saver / Normal / Full and a line on what the step does. */
@Composable
fun VisualModeControl() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mode by Visuals.mode.collectAsStateWithLifecycle()
    val phoneSaver by Visuals.phoneSaver.collectAsStateWithLifecycle()
    Material3SettingsGroup(
        title = stringResource(R.string.arc_visual_mode),
        icon = R.drawable.contrast,
        items = listOf(
            Material3SettingsItem(
                title = {
                    Column(Modifier.padding(vertical = 4.dp)) {
                        VisualModeSteps(mode) { picked -> scope.launch { context.dataStore.edit { it.applyVisualMode(picked) } } }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            stringResource(if (phoneSaver) R.string.arc_visual_phone_saver else mode.desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (phoneSaver) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
            ),
        ),
    )
    Spacer(Modifier.height(27.dp))
}

@Composable
private fun VisualModeSteps(mode: VisualMode, onPick: (VisualMode) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(colors.surfaceContainerHighest).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        VisualMode.entries.forEach { step ->
            val selected = step == mode
            val fill by animateColorAsState(if (selected) colors.primary else colors.surfaceContainerHighest, label = "step")
            Box(
                Modifier
                    .weight(1f)
                    .tapBounce(tick = false)
                    .clip(RoundedCornerShape(16.dp))
                    .background(fill)
                    .clickable { onPick(step) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                val ink = if (selected) colors.onPrimary else colors.onSurfaceVariant
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        painterResource(
                            when (step) {
                                VisualMode.SAVER -> R.drawable.speed
                                VisualMode.NORMAL -> R.drawable.palette
                                VisualMode.FULL -> R.drawable.gradient
                            },
                        ),
                        null,
                        tint = ink,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(stringResource(step.label), style = MaterialTheme.typography.labelLarge, color = ink)
                    Spacer(Modifier.height(6.dp))
                    // how much it costs, from Home at rest on the emulator: Saver ~1%, Normal ~24%, Full that plus tilt
                    Box(Modifier.width(32.dp).height(3.dp).clip(RoundedCornerShape(2.dp)).background(ink.copy(alpha = 0.25f))) {
                        Box(Modifier.fillMaxWidth(step.cost).height(3.dp).background(ink))
                    }
                }
            }
        }
    }
}

@Composable
private fun costLine(heavy: Boolean, text: String) = buildAnnotatedString {
    withStyle(SpanStyle(color = if (heavy) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)) {
        append(stringResource(if (heavy) R.string.arc_cost_heavy else R.string.arc_cost_light))
    }
    append("  ")
    append(text)
}

private fun Material3SettingsItem.cost(heavy: Boolean, text: Int) = copy(description = { Text(costLine(heavy, stringResource(text))) })

/** Every visual effect with its own switch and what it costs; locked while Saver holds them off. */
@Composable
fun VisualEffects(picking: Boolean = false, onPicking: (Boolean) -> Unit = {}) {
    val (waterStyle, onWaterStyle) = rememberEnumPreference(ArcHomeWaterStyleKey, HomeWaterStyle.SWELLS)
    val (cornerStyle, onCornerStyle) = rememberEnumPreference(ArcCornerStyleKey, ArcCornerStyle.PEBBLE)
    val (liquidMotion, onLiquidMotion) = rememberPreference(ArcLiquidMotionKey, true)
    val (pressGlow, onPressGlow) = rememberPreference(ArcPressGlowKey, true)
    val (motionCovers, onMotionCovers) = rememberPreference(ArcMotionCoversKey, true)
    val (motionCoversMobile, onMotionCoversMobile) = rememberPreference(ArcMotionCoversMobileKey, false)
    val (highRefresh, onHighRefresh) = rememberPreference(EnableHighRefreshRateKey, true)
    val locked = rememberVisualsStill()
    var showWaterPicker by remember { mutableStateOf(false) }
    var showCornerPicker by remember { mutableStateOf(false) }

    val waterLabel: @Composable (HomeWaterStyle) -> String = {
        stringResource(
            when (it) {
                HomeWaterStyle.SWELLS -> R.string.arc_home_water_swells
                HomeWaterStyle.RIPPLES -> R.string.arc_home_water_ripples
                HomeWaterStyle.GLYPHS -> R.string.arc_home_water_glyphs
                HomeWaterStyle.CONTOURS -> R.string.arc_home_water_contours
                HomeWaterStyle.OFF -> R.string.arc_home_background_off
            },
        )
    }
    val cornerLabel: @Composable (ArcCornerStyle) -> String = {
        stringResource(
            when (it) {
                ArcCornerStyle.PEBBLE -> R.string.arc_corner_pebble
                ArcCornerStyle.SHARP -> R.string.arc_corner_sharp
                ArcCornerStyle.HARDWARE -> R.string.arc_corner_hardware
                ArcCornerStyle.ROUNDED -> R.string.arc_corner_rounded
            },
        )
    }

    if (showWaterPicker) {
        AlertDialog(
            onDismissRequest = { showWaterPicker = false },
            title = { Text(stringResource(R.string.arc_home_water)) },
            text = {
                Column {
                    HomeWaterStyle.entries.forEach { option ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onWaterStyle(option)
                                        showWaterPicker = false
                                    }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                        ) {
                            RadioButton(selected = option == waterStyle, onClick = null)
                            Spacer(Modifier.width(12.dp))
                            Text(waterLabel(option), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showWaterPicker = false }) { Text(stringResource(R.string.close)) } },
        )
    }

    if (showCornerPicker) {
        AlertDialog(
            onDismissRequest = { showCornerPicker = false },
            title = { Text(stringResource(R.string.arc_corner_style)) },
            text = {
                Column {
                    ArcCornerStyle.entries.forEach { option ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onCornerStyle(option)
                                        showCornerPicker = false
                                    }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                        ) {
                            RadioButton(selected = option == cornerStyle, onClick = null)
                            Spacer(Modifier.width(12.dp))
                            Text(cornerLabel(option), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showCornerPicker = false }) { Text(stringResource(R.string.close)) } },
        )
    }

    Material3SettingsGroup(
        title = stringResource(R.string.arc_visual_effects),
        icon = R.drawable.gradient,
        items = listOfNotNull(
            Material3SettingsItem(
                icon = painterResource(R.drawable.gradient),
                title = { Text(stringResource(R.string.arc_home_water)) },
                description = { Text(waterLabel(waterStyle)) },
                enabled = !locked,
                onClick = { showWaterPicker = true },
                newId = "home_water",
            ),
            Material3SettingsItem(
                icon = painterResource(R.drawable.grid_view),
                title = { Text(stringResource(R.string.arc_corner_style)) },
                description = { Text(cornerLabel(cornerStyle)) },
                onClick = { showCornerPicker = true },
                newId = "corner_style",
            ),
            switchItem(R.drawable.gradient, R.string.arc_liquid_motion, R.string.arc_liquid_motion_desc, liquidMotion, onLiquidMotion, enabled = !locked).cost(false, R.string.arc_liquid_motion_desc).copy(newId = "liquid_motion"),
            switchItem(R.drawable.gradient, R.string.arc_press_glow, R.string.arc_press_glow_desc, pressGlow, onPressGlow, enabled = !locked).cost(false, R.string.arc_press_glow_desc).copy(newId = "press_glow"),
            switchItem(R.drawable.slow_motion_video, R.string.arc_motion_covers, R.string.arc_motion_covers_desc, motionCovers, onMotionCovers, enabled = !locked).cost(true, R.string.arc_motion_covers_desc),
            if (motionCovers) {
                switchItem(R.drawable.signal_cellular, R.string.arc_motion_covers_mobile, R.string.arc_motion_covers_mobile_desc, motionCoversMobile, onMotionCoversMobile, enabled = !locked)
            } else null,
            switchItem(R.drawable.speed, R.string.enable_high_refresh_rate, R.string.enable_high_refresh_rate_desc, highRefresh, onHighRefresh, enabled = !locked).cost(true, R.string.enable_high_refresh_rate_desc),
        ),
    )
    Spacer(Modifier.height(27.dp))
}
