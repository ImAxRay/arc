package io.github.imaxray.arc.ui.screens.settings

import io.github.imaxray.arc.ui.component.ArcSwitch
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Slider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.res.pluralStringResource
import androidx.core.content.FileProvider
import androidx.datastore.preferences.core.edit
import io.github.imaxray.arc.utils.dataStore
import java.io.File
import kotlin.math.roundToInt
import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.produceState
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import io.github.imaxray.arc.LocalNavController
import io.github.imaxray.arc.LocalPlayerAwareWindowInsets
import io.github.imaxray.arc.R
import io.github.imaxray.arc.arc.AddonLists
import io.github.imaxray.arc.arc.Addons
import io.github.imaxray.arc.arc.ArcAddonHistoryKey
import io.github.imaxray.arc.arc.ArcAddonNotesKey
import io.github.imaxray.arc.arc.ArcAddonsOnKey
import io.github.imaxray.arc.arc.ArcAddonsOnlyKey
import io.github.imaxray.arc.arc.ArcDownloadsAtKey
import io.github.imaxray.arc.arc.TopAppBar
import io.github.imaxray.arc.arc.arcScroll
import io.github.imaxray.arc.ui.component.IconButton
import io.github.imaxray.arc.ui.component.Material3SettingsGroup
import io.github.imaxray.arc.ui.component.Material3SettingsItem
import io.github.imaxray.arc.ui.component.Material3SettingsItemRow
import io.github.imaxray.arc.ui.utils.backToMain
import io.github.imaxray.arc.utils.rememberPreference
import io.github.imaxray.arc.ui.component.DefaultDialog
import io.github.imaxray.arc.playback.AddonHistory
import io.github.imaxray.arc.playback.AddonLimits
import io.github.imaxray.arc.playback.AddonLog
import io.github.imaxray.arc.playback.Refill
import sh.calvin.reorderable.ReorderableColumn
import java.text.DecimalFormat
import kotlinx.coroutines.launch

/** Music source add-ons (Beta): added by address, tried before YouTube for every song while switched on. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddonsSettings(navController: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val (enabled, onEnabledChange) = rememberPreference(ArcAddonsOnKey, defaultValue = false)
    val (strictOnly, onStrictOnlyChange) = rememberPreference(ArcAddonsOnlyKey, defaultValue = false)
    val (notes, onNotesChange) = rememberPreference(ArcAddonNotesKey, defaultValue = false)
    val (downloadsAt, _) = rememberPreference(ArcDownloadsAtKey, defaultValue = 0)
    val (history, onHistoryChange) = rememberPreference(ArcAddonHistoryKey, defaultValue = true)
    var sharing by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    val pendingImport by Addons.pendingImport.collectAsState()
    val addons by remember { Addons.list(context) }.collectAsState(initial = emptyList())
    var address by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier
            .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .arcScroll()
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Top)))
        Material3SettingsGroup(
            title = stringResource(R.string.arc_beta),
            items =
                buildList {
                    add(
                        Material3SettingsItem(
                            icon = painterResource(R.drawable.graphic_eq),
                            title = { Text(stringResource(R.string.arc_addons_on)) },
                            description = { Text(stringResource(R.string.arc_addons_on_desc)) },
                            trailingContent = { ArcSwitch(checked = enabled, onCheckedChange = onEnabledChange) },
                            onClick = { onEnabledChange(!enabled) },
                        ),
                    )
                    if (enabled) {
                        add(
                            Material3SettingsItem(
                                icon = painterResource(R.drawable.block),
                                title = { Text(stringResource(R.string.arc_addons_only)) },
                                description = { Text(stringResource(R.string.arc_addons_only_desc)) },
                                trailingContent = { ArcSwitch(checked = strictOnly, onCheckedChange = onStrictOnlyChange) },
                                onClick = { onStrictOnlyChange(!strictOnly) },
                            ),
                        )
                        add(
                            Material3SettingsItem(
                                icon = painterResource(R.drawable.info),
                                title = { Text(stringResource(R.string.arc_addon_notes)) },
                                description = { Text(stringResource(R.string.arc_addon_notes_desc)) },
                                trailingContent = { ArcSwitch(checked = notes, onCheckedChange = onNotesChange) },
                                onClick = { onNotesChange(!notes) },
                            ),
                        )
                        add(
                            Material3SettingsItem(
                                icon = painterResource(R.drawable.history),
                                title = { Text(stringResource(R.string.arc_addon_history)) },
                                description = { Text(stringResource(R.string.arc_addon_history_desc)) },
                                trailingContent = { ArcSwitch(checked = history, onCheckedChange = onHistoryChange) },
                                onClick = { onHistoryChange(!history) },
                            ),
                        )
                    }
                },
        )
        Spacer(Modifier.height(16.dp))
        Material3SettingsGroup(
            title = stringResource(R.string.arc_addons_setup),
            items =
                buildList {
                    if (addons.isNotEmpty()) {
                        add(
                            Material3SettingsItem(
                                icon = painterResource(R.drawable.share),
                                title = { Text(stringResource(R.string.arc_addons_share)) },
                                description = { Text(stringResource(R.string.arc_addons_share_desc)) },
                                onClick = { sharing = true },
                            ),
                        )
                    }
                    add(
                        Material3SettingsItem(
                            icon = painterResource(R.drawable.download),
                            title = { Text(stringResource(R.string.arc_addons_import)) },
                            description = { Text(stringResource(R.string.arc_addons_import_desc)) },
                            onClick = { importing = true },
                        ),
                    )
                },
        )
        Spacer(Modifier.height(16.dp))
        if (addons.isNotEmpty()) {
            SourceList(addons, downloadsAt)
            Spacer(Modifier.height(16.dp))
        }
        OutlinedTextField(
            value = address,
            onValueChange = {
                address = it
                error = null
            },
            label = { Text(stringResource(R.string.arc_addon_address)) },
            singleLine = true,
            isError = error != null,
            supportingText = { Text(error ?: stringResource(R.string.arc_addon_hint)) },
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(
                enabled = address.isNotBlank() && !adding,
                onClick = {
                    adding = true
                    scope.launch {
                        Addons.add(context, address)
                            .onSuccess { address = "" }
                            .onFailure { error = it.message }
                        adding = false
                    }
                },
            ) { Text(stringResource(R.string.arc_addon_add)) }
        }
        Text(
            text = stringResource(R.string.arc_addons_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 8.dp),
        )
    }

    if (sharing) ShareSetupDialog(addons, onDismiss = { sharing = false })
    if (importing) ImportSetupDialog(onDismiss = { importing = false })
    pendingImport?.let { shared -> ImportConfirmDialog(shared, onDismiss = { Addons.pendingImport.value = null }) }

    TopAppBar(
        title = { Text(stringResource(R.string.arc_addons)) },
        navigationIcon = {
            IconButton(onClick = navController::navigateUp, onLongClick = navController::backToMain) {
                Icon(painterResource(R.drawable.arrow_back), contentDescription = null)
            }
        },
    )
}

private sealed interface Source {
    val id: String

    data class Addon(val addon: Addons.Addon) : Source {
        override val id get() = addon.base
    }

    data object Downloads : Source {
        override val id = "downloads"
    }
}

/** Add-ons and Downloads in the order songs are looked for, held and dragged to reorder; YouTube is always last. */
@Composable
private fun SourceList(addons: List<Addons.Addon>, downloadsAt: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val credits by remember { Addons.creditsLeft(context) }.collectAsState(initial = emptyMap())
    val logs by AddonLists.byAddon.collectAsState()
    LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { AddonLists.load(context) }
        Addons.syncCredits(context)
        Addons.syncCatalogs(context)
    }
    val saved =
        remember(addons, downloadsAt) {
            addons.map<Addons.Addon, Source> { Source.Addon(it) }.toMutableList().apply { add(downloadsAt.coerceIn(0, size), Source.Downloads) }
        }
    // shown until the saved order catches up, so a dropped row doesn't jump back for a frame
    var dropped by remember { mutableStateOf<List<Source>?>(null) }
    LaunchedEffect(saved) { dropped = null }
    val sources = dropped ?: saved

    Material3SettingsGroup(title = stringResource(R.string.arc_source_order), items = emptyList())
    ReorderableColumn(
        list = sources,
        onSettle = { from, to ->
            val moved = sources.toMutableList().apply { add(to, removeAt(from)) }
            dropped = moved
            scope.launch {
                Addons.reorder(
                    context,
                    moved.filterIsInstance<Source.Addon>().map { it.addon.base },
                    moved.indexOf(Source.Downloads),
                )
            }
        },
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) { index, source, dragging ->
        key(source.id) {
            ReorderableItem {
                SourceCard(
                    top = index == 0,
                    bottom = false,
                    dragging = dragging,
                    modifier = Modifier.longPressDraggableHandle(onDragStarted = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) }),
                    item =
                        when (source) {
                            is Source.Addon -> addonItem(source.addon, credits[source.addon.base], logs[source.addon.base])
                            Source.Downloads ->
                                Material3SettingsItem(
                                    icon = painterResource(R.drawable.offline),
                                    title = { Text(stringResource(R.string.arc_source_downloads)) },
                                )
                        },
                )
            }
        }
    }
    Spacer(Modifier.height(3.dp))
    SourceCard(
        top = false,
        bottom = true,
        dragging = false,
        item =
            Material3SettingsItem(
                icon = painterResource(R.drawable.cloud),
                title = { Text(stringResource(R.string.arc_source_youtube)) },
                description = { Text(stringResource(R.string.arc_source_youtube_desc)) },
            ),
    )
    Text(
        text = stringResource(R.string.arc_source_order_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 8.dp),
    )
}

@Composable
private fun addonItem(addon: Addons.Addon, creditsLeft: Double?, log: AddonLog?): Material3SettingsItem {
    val context = LocalContext.current
    val navController = LocalNavController.current
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var limits by remember { mutableStateOf(false) }
    var skip by remember { mutableStateOf(false) }
    if (skip) {
        SkipDialog(addon, onDismiss = { skip = false }) { ms -> scope.launch { Addons.setSkip(context, addon, ms) } }
    }
    if (limits) {
        LimitsDialog(addon, creditsLeft, onDismiss = { limits = false }) { set, left ->
            // the row's scope: the pop-up's own is cancelled as it closes, which could drop the save
            scope.launch {
                Addons.setLimits(context, addon, set)
                if (set != null && left != null) Addons.setCreditsLeft(context, addon, set, left)
            }
        }
    }
    return Material3SettingsItem(
        icon = painterResource(R.drawable.integration),
        title = { Text(addon.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        description =
            buildList {
                if (addon.limits != null && creditsLeft != null) {
                    add(stringResource(R.string.arc_addon_credits_left, credit(creditsLeft), credit(addon.limits.credits)))
                }
                if (log != null && (log.played.isNotEmpty() || log.missed.isNotEmpty())) {
                    add(stringResource(R.string.arc_addon_stats, log.played.size, log.missed.size))
                }
                if (addon.skipMs != 0L) add(skipLabel(addon.skipMs))
            }.takeIf { it.isNotEmpty() }?.let { lines -> { Text(lines.joinToString("\n")) } },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ArcSwitch(checked = addon.enabled, onCheckedChange = { on -> scope.launch { Addons.setEnabled(context, addon, on) } })
                Box {
                    androidx.compose.material3.IconButton(onClick = { menu = true }) {
                        Icon(painterResource(R.drawable.more_vert), contentDescription = null)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.arc_addon_copy_address)) },
                            leadingIcon = { Icon(painterResource(R.drawable.content_copy), contentDescription = null) },
                            onClick = {
                                menu = false
                                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(addon.name, addon.base))
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.arc_addon_lists)) },
                            leadingIcon = { Icon(painterResource(R.drawable.history), contentDescription = null) },
                            onClick = {
                                menu = false
                                navController.navigate("arc/addon_list?base=${android.net.Uri.encode(addon.base)}&missed=${(log?.missed?.size ?: 0) > 0}")
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.arc_addon_skip)) },
                            leadingIcon = { Icon(painterResource(R.drawable.skip_next), contentDescription = null) },
                            onClick = {
                                menu = false
                                skip = true
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.arc_addon_limits)) },
                            leadingIcon = { Icon(painterResource(R.drawable.speed), contentDescription = null) },
                            onClick = {
                                menu = false
                                limits = true
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.delete)) },
                            leadingIcon = { Icon(painterResource(R.drawable.delete), contentDescription = null) },
                            onClick = {
                                menu = false
                                scope.launch { Addons.remove(context, addon) }
                            },
                        )
                    }
                }
            }
        },
    )
}

private fun credit(value: Double): String = DecimalFormat("0.##").format(value.coerceAtLeast(0.0))

/** Off by default; when on, the add-on is skipped once its credits for the period are spent. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LimitsDialog(addon: Addons.Addon, creditsLeft: Double?, onDismiss: () -> Unit, onSave: (AddonLimits?, left: Double?) -> Unit) {
    val start = addon.limits ?: AddonLimits()
    val startLeft = credit(creditsLeft ?: start.credits)
    var on by remember { mutableStateOf(addon.limits != null) }
    var credits by remember { mutableStateOf(credit(start.credits)) }
    var left by remember { mutableStateOf(startLeft) }
    var perSong by remember { mutableStateOf(credit(start.perSong)) }
    var perSearch by remember { mutableStateOf(credit(start.perSearch)) }
    var refill by remember { mutableStateOf(start.refill) }
    val usesSearch by produceState(false, addon) { value = Addons.usesSearch(addon) }
    fun number(text: String) = text.replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0.0 }
    val valid =
        !on || (
            (number(credits) ?: 0.0) > 0.0 && number(perSong) != null && (!usesSearch || number(perSearch) != null) &&
                (number(left) ?: Double.MAX_VALUE) <= number(credits)!!
        )

    DefaultDialog(
        title = { Text(stringResource(R.string.arc_addon_limits)) },
        onDismiss = onDismiss,
        horizontalAlignment = Alignment.Start,
        buttons = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
            TextButton(
                enabled = valid,
                onClick = {
                    val limits =
                        if (on) {
                            AddonLimits(number(credits)!!, number(perSong)!!, if (usesSearch) number(perSearch)!! else start.perSearch, refill)
                        } else {
                            null
                        }
                    onSave(limits, number(left).takeIf { left != startLeft })
                    onDismiss()
                },
            ) { Text(stringResource(android.R.string.ok)) }
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.arc_addon_limits_on), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            ArcSwitch(checked = on, onCheckedChange = { on = it })
        }
        Text(
            stringResource(R.string.arc_addon_limits_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (on) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(R.string.arc_addon_credits, credits, { credits = it }, Modifier.weight(1f))
                NumberField(R.string.arc_addon_credits_left_now, left, { left = it }, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(R.string.arc_addon_per_song, perSong, { perSong = it }, Modifier.weight(1f))
                if (usesSearch) NumberField(R.string.arc_addon_per_search, perSearch, { perSearch = it }, Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.arc_addon_refill), style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Refill.entries.forEach {
                    FilterChip(
                        selected = it == refill,
                        onClick = { refill = it },
                        label = {
                            Text(
                                stringResource(
                                    when (it) {
                                        Refill.DAY -> R.string.arc_refill_day
                                        Refill.WEEK -> R.string.arc_refill_week
                                        Refill.MONTH -> R.string.arc_refill_month
                                        Refill.NEVER -> R.string.arc_refill_never
                                    },
                                ),
                            )
                        },
                    )
                }
            }
            if (addon.limits != null) {
                Text(
                    stringResource(R.string.arc_addon_credits_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun NumberField(label: Int, value: String, onChange: (String) -> Unit, modifier: Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(label), maxLines = 1) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier,
    )
}

@Composable
private fun SourceCard(top: Boolean, bottom: Boolean, dragging: Boolean, item: Material3SettingsItem, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape =
            RoundedCornerShape(
                topStart = if (top) 24.dp else 6.dp,
                topEnd = if (top) 24.dp else 6.dp,
                bottomStart = if (bottom) 24.dp else 6.dp,
                bottomEnd = if (bottom) 24.dp else 6.dp,
            ),
        colors =
            CardDefaults.cardColors(
                containerColor =
                    if (dragging) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
            ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (dragging) 6.dp else 0.dp),
    ) {
        Material3SettingsItemRow(item)
    }
}

@Composable
private fun skipLabel(ms: Long): String =
    when {
        ms == 0L -> stringResource(R.string.arc_skip_never)
        ms == AddonHistory.FOREVER -> stringResource(R.string.arc_skip_forever)
        else -> stringResource(R.string.arc_skip_for, skipTime(ms))
    }

@Composable
private fun skipTime(ms: Long): String {
    val hours = (ms / 3_600_000L).toInt()
    return when {
        hours < 24 -> pluralStringResource(R.plurals.arc_hours, hours, hours)
        hours % (24 * 30) == 0 -> (hours / (24 * 30)).let { pluralStringResource(R.plurals.arc_months, it, it) }
        hours % (24 * 7) == 0 -> (hours / (24 * 7)).let { pluralStringResource(R.plurals.arc_weeks, it, it) }
        else -> (hours / 24).let { pluralStringResource(R.plurals.arc_days, it, it) }
    }
}

/** One slider: far left never skips, the steps grow with the time, far right skips forever. */
@Composable
private fun SkipDialog(addon: Addons.Addon, onDismiss: () -> Unit, onSave: (Long) -> Unit) {
    var stop by remember { mutableFloatStateOf(AddonHistory.stopOf(addon.skipMs).toFloat()) }
    val ms = AddonHistory.SKIP_STOPS[stop.roundToInt()]
    DefaultDialog(
        title = { Text(stringResource(R.string.arc_addon_skip)) },
        onDismiss = onDismiss,
        horizontalAlignment = Alignment.Start,
        buttons = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
            TextButton(onClick = {
                onSave(ms)
                onDismiss()
            }) { Text(stringResource(android.R.string.ok)) }
        },
    ) {
        Text(skipLabel(ms), style = MaterialTheme.typography.titleLarge)
        Slider(
            value = stop,
            onValueChange = { stop = it },
            valueRange = 0f..AddonHistory.SKIP_STOPS.lastIndex.toFloat(),
            steps = AddonHistory.SKIP_STOPS.size - 2,
        )
        Text(
            stringResource(R.string.arc_addon_skip_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AddonChecks(addons: List<Addons.Addon>, picked: MutableMap<String, Boolean>) {
    addons.forEach { addon ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clickable { picked[addon.base] = picked[addon.base] != true },
        ) {
            Checkbox(checked = picked[addon.base] == true, onCheckedChange = { picked[addon.base] = it })
            Column(Modifier.weight(1f)) {
                Text(addon.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    android.net.Uri.parse(addon.base).host.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Shares the ticked add-ons as a link or a file; the warning says addresses can hold a private key. */
@Composable
private fun ShareSetupDialog(addons: List<Addons.Addon>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val picked = remember { mutableStateMapOf<String, Boolean>().apply { addons.forEach { put(it.base, true) } } }
    val chosen = addons.filter { picked[it.base] == true }
    DefaultDialog(
        title = { Text(stringResource(R.string.arc_addons_share)) },
        onDismiss = onDismiss,
        horizontalAlignment = Alignment.Start,
        buttons = {
            TextButton(enabled = chosen.isNotEmpty(), onClick = {
                shareSetupFile(context, Addons.shareFile(chosen))
                onDismiss()
            }) { Text(stringResource(R.string.arc_addons_share_file)) }
            TextButton(enabled = chosen.isNotEmpty(), onClick = {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, Addons.shareLink(chosen))
                context.startActivity(Intent.createChooser(send, null))
                onDismiss()
            }) { Text(stringResource(R.string.arc_addons_share_link)) }
        },
    ) {
        AddonChecks(addons, picked)
        Text(
            stringResource(R.string.arc_addons_share_warning),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

private fun shareSetupFile(context: Context, text: String) {
    val dir = File(context.cacheDir, "addon_share").apply { listFiles()?.forEach(File::delete); mkdirs() }
    val file = File(dir, "arc-addons.json").apply { writeText(text) }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.FileProvider", file)
    val send =
        Intent(Intent.ACTION_SEND)
            .setType("application/json")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, null))
}

/** A link or code (filled from the clipboard when it holds one), or a setup file. */
@Composable
private fun ImportSetupDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var text by remember {
        val clip = context.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
        mutableStateOf(clip.takeIf { Addons.readSetup(it) != null }.orEmpty())
    }
    var notFound by remember { mutableStateOf(false) }
    fun offer(setup: String?) {
        val shared = setup?.let(Addons::readSetup)
        if (shared == null) {
            notFound = true
        } else {
            Addons.pendingImport.value = shared
            onDismiss()
        }
    }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) offer(runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } }.getOrNull())
        }
    DefaultDialog(
        title = { Text(stringResource(R.string.arc_addons_import)) },
        onDismiss = onDismiss,
        horizontalAlignment = Alignment.Start,
        buttons = {
            TextButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text(stringResource(R.string.arc_addons_import_file)) }
            TextButton(enabled = text.isNotBlank(), onClick = { offer(text) }) { Text(stringResource(R.string.arc_addons_import_next)) }
        },
    ) {
        OutlinedTextField(
            value = text,
            onValueChange = {
                text = it
                notFound = false
            },
            label = { Text(stringResource(R.string.arc_addons_import_paste)) },
            isError = notFound,
            supportingText = if (notFound) ({ Text(stringResource(R.string.arc_addons_import_none)) }) else null,
            maxLines = 3,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Shows what a shared setup holds; the ticked add-ons are added (each must answer) and Add-ons switch on. */
@Composable
private fun ImportConfirmDialog(shared: List<Addons.Addon>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picked = remember(shared) { mutableStateMapOf<String, Boolean>().apply { shared.forEach { put(it.base, true) } } }
    var busy by remember { mutableStateOf(false) }
    var failed by remember(shared) { mutableStateOf<List<String>>(emptyList()) }
    DefaultDialog(
        title = { Text(stringResource(R.string.arc_addons_import_title)) },
        onDismiss = { if (!busy) onDismiss() },
        horizontalAlignment = Alignment.Start,
        buttons = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
            TextButton(enabled = !busy && picked.values.any { it }, onClick = {
                busy = true
                scope.launch {
                    context.dataStore.edit { it[ArcAddonsOnKey] = true }
                    val results = Addons.import(context, shared.filter { picked[it.base] == true })
                    failed = results.mapNotNull { (addon, result) -> result.exceptionOrNull()?.let { "${addon.name}: ${it.message}" } }
                    busy = false
                    val added = results.count { it.second.isSuccess }
                    if (added > 0) Toast.makeText(context, context.resources.getQuantityString(R.plurals.arc_addons_import_done, added, added), Toast.LENGTH_SHORT).show()
                    if (failed.isEmpty()) onDismiss()
                }
            }) { Text(stringResource(R.string.arc_addon_add)) }
        },
    ) {
        AddonChecks(shared, picked)
        failed.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
    }
}
