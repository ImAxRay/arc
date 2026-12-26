package io.github.imaxray.arc.arc

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import io.github.imaxray.arc.ui.component.ArcSwitch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import io.github.imaxray.arc.BuildConfig
import io.github.imaxray.arc.R
import io.github.imaxray.arc.utils.dataStore
import io.github.imaxray.arc.utils.rememberPreference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Settings added in this version: a NEW tag on their rows and a list at the top of Settings saying what each does, with
 * its switch right there. A tag goes once the setting is touched; a line stays in the list until its cross, or the one
 * that hides them all, is pressed. Both go two weeks after this version first ran.
 */
object NewSettings {
    /** [switch] and [default]: a setting that is on or off, switched from the list. [effect]: Saver holds it off. */
    class Entry(
        val id: String,
        val title: Int,
        val desc: Int,
        val switch: Preferences.Key<Boolean>? = null,
        val default: Boolean = true,
        val effect: Boolean = false,
    )

    // Bump the number and replace the list for the next release; what was seen and hidden resets with it.
    private const val VERSION = 911
    val entries = listOf(
        Entry("home_water", R.string.arc_home_water, R.string.arc_new_home_water),
        Entry("corner_style", R.string.arc_corner_style, R.string.arc_new_corner_style),
        Entry("liquid_motion", R.string.arc_liquid_motion, R.string.arc_liquid_motion_desc, ArcLiquidMotionKey, effect = true),
        Entry("press_glow", R.string.arc_press_glow, R.string.arc_press_glow_desc, ArcPressGlowKey, effect = true),
        Entry("cover_reflection", R.string.arc_cover_reflection, R.string.arc_cover_reflection_desc, ArcCoverReflectionKey),
        Entry("player_dock", R.string.arc_player_dock, R.string.arc_player_dock_desc, ArcPlayerDockKey),
        Entry("tinted_dial", R.string.arc_tinted_dial, R.string.arc_tinted_dial_desc, ArcTintedDialKey, default = false),
    )
    private val ids = entries.map { it.id }.toSet()

    private const val KEEP_MS = 14L * 24 * 60 * 60 * 1000
    private val SinceKey = stringPreferencesKey("arcNewSince")
    private val SeenKey = stringSetPreferencesKey("arcNewSeen")
    private val HiddenKey = stringSetPreferencesKey("arcNewHidden")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Ids still new; null until read. */
    val active = MutableStateFlow<Set<String>?>(null)

    /** Ids still in the list. */
    val listed = MutableStateFlow<Set<String>>(emptySet())

    internal fun load(context: Context) {
        if (active.value != null) return
        scope.launch {
            val now = System.currentTimeMillis()
            val prefs = context.dataStore.data.first()
            val since = prefs[SinceKey]?.split('@')?.takeIf { it.firstOrNull() == "$VERSION" }?.getOrNull(1)?.toLongOrNull()
            if (since == null) {
                context.dataStore.edit {
                    it[SinceKey] = "$VERSION@$now"
                    it[SeenKey] = emptySet()
                    it[HiddenKey] = emptySet()
                }
            }
            val current = if (since != null && now - since > KEEP_MS) emptySet() else ids
            listed.value = if (since == null) current else current - prefs[HiddenKey].orEmpty()
            active.value = if (since == null) current else current - prefs[SeenKey].orEmpty()
        }
    }

    fun seen(context: Context, id: String) = seen(context, setOf(id))

    private fun seen(context: Context, touched: Set<String>) {
        val current = active.value ?: return
        if (touched.none { it in current }) return
        active.value = current - touched
        scope.launch { context.dataStore.edit { it[SeenKey] = it[SeenKey].orEmpty() + touched } }
    }

    /** Takes [hidden] out of the list, every line when left out. */
    fun hide(context: Context, hidden: Set<String> = ids) {
        listed.value -= hidden
        seen(context, hidden)
        scope.launch { context.dataStore.edit { it[HiddenKey] = it[HiddenKey].orEmpty() + hidden } }
    }
}

@Composable
fun rememberNewSettings(): Set<String> {
    val context = LocalContext.current
    LaunchedEffect(Unit) { NewSettings.load(context) }
    val active by NewSettings.active.collectAsStateWithLifecycle()
    return active.orEmpty()
}

/** The small NEW tag beside a row's title. */
@Composable
fun NewTag(modifier: Modifier = Modifier) {
    Text(
        stringResource(R.string.arc_new_tag),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp,
        color = MaterialTheme.colorScheme.onTertiary,
        modifier = modifier.clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.tertiary).padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

/** Top of Settings: what this version added. A tap opens the setting, a switch works in place, a cross hides its line. */
@Composable
fun NewSettingsList(navController: NavController) {
    val context = LocalContext.current
    val active = rememberNewSettings()
    val listed by NewSettings.listed.collectAsStateWithLifecycle()
    if (listed.isEmpty()) return
    val still = rememberVisualsStill()
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.arc_new_in, displayVersion(BuildConfig.BASE_VERSION_NAME)).uppercase(),
            style = ArcType.CapsLabel,
            color = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.padding(start = 12.dp).weight(1f),
        )
        TextButton(onClick = { NewSettings.hide(context) }) { Text(stringResource(R.string.arc_new_hide_all)) }
    }
    NewSettings.entries.filter { it.id in listed }.forEach { entry ->
        key(entry.id) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            NewSettings.seen(context, entry.id)
                            SettingsHighlight.pending = context.getString(entry.title)
                            navController.navigate(settingsRoute(entry.title))
                        }
                        .padding(start = 12.dp),
            ) {
                Column(Modifier.weight(1f).padding(vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(entry.title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f, fill = false))
                        if (entry.id in active) {
                            Spacer(Modifier.width(8.dp))
                            NewTag()
                        }
                    }
                    Text(stringResource(entry.desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (entry.switch != null) {
                    val (on, onChange) = rememberPreference(entry.switch, entry.default)
                    val name = stringResource(entry.title)
                    ArcSwitch(
                        checked = on,
                        enabled = !(entry.effect && still),
                        onCheckedChange = {
                            NewSettings.seen(context, entry.id)
                            onChange(it)
                        },
                        modifier = Modifier.padding(start = 12.dp).semantics { contentDescription = name },
                    )
                }
                IconButton(onClick = { NewSettings.hide(context, setOf(entry.id)) }) {
                    Icon(
                        painterResource(R.drawable.close),
                        stringResource(R.string.arc_new_hide_one, stringResource(entry.title)),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
    Spacer(Modifier.padding(bottom = 12.dp))
}
