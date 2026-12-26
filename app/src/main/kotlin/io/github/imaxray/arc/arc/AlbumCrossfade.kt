package io.github.imaxray.arc.arc

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.imaxray.arc.R
import io.github.imaxray.arc.constants.CrossfadeDurationKey
import io.github.imaxray.arc.utils.rememberPreference
import io.github.imaxray.arc.playback.AlbumTransition
import io.github.imaxray.arc.playback.AlbumTransitionMode
import io.github.imaxray.arc.playback.CrossfadePolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.math.roundToInt

/**
 * Per-album transition rules (gapless vs crossfade with optional custom length), persisted under
 * filesDir so no database schema migration is required.
 */
object AlbumCrossfade {
    private val json = Json { ignoreUnknownKeys = true }
    private val mapSerializer = MapSerializer(String.serializer(), AlbumTransition.serializer())
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val fileWriteLock = Any()
    private val _overrides = MutableStateFlow<Map<String, AlbumTransition>>(emptyMap())
    val overrides: StateFlow<Map<String, AlbumTransition>> = _overrides.asStateFlow()

    @Volatile private var loaded = false

    private fun file(context: Context) = File(context.applicationContext.filesDir, "arc-album-crossfade.json")

    private fun titleKey(title: String?): String? =
        CrossfadePolicy.normalizeAlbumTitle(title)?.let { "title:$it" }

    suspend fun load(context: Context) = withContext(Dispatchers.IO) { ensureLoaded(context) }

    fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val stored =
                runCatching {
                    val f = file(context)
                    if (f.exists()) json.decodeFromString(mapSerializer, f.readText()) else emptyMap()
                }.getOrDefault(emptyMap())
            _overrides.value = stored
            loaded = true
        }
    }

    fun get(context: Context, albumId: String?, albumTitle: String?): AlbumTransition? {
        ensureLoaded(context)
        return lookup(_overrides.value, albumId, albumTitle)
    }

    fun lookup(map: Map<String, AlbumTransition>, albumId: String?, albumTitle: String?): AlbumTransition? {
        if (!albumId.isNullOrBlank()) {
            map[albumId]?.let { return it }
        }
        return titleKey(albumTitle)?.let(map::get)
    }

    fun set(context: Context, albumId: String?, albumTitle: String?, transition: AlbumTransition) {
        val appContext = context.applicationContext
        fun applyChange(base: Map<String, AlbumTransition>): Map<String, AlbumTransition> {
            val next = base.toMutableMap()
            val tKey = titleKey(albumTitle)
            if (transition.mode == AlbumTransitionMode.DEFAULT) {
                if (!albumId.isNullOrBlank()) next.remove(albumId)
                if (tKey != null) next.remove(tKey)
            } else {
                if (!albumId.isNullOrBlank()) next[albumId] = transition
                if (tKey != null) next[tKey] = transition
            }
            return next
        }
        val loadedNow =
            synchronized(this) {
                _overrides.value = applyChange(_overrides.value)
                loaded
            }
        ioScope.launch {
            if (!loadedNow) {
                ensureLoaded(appContext)
                synchronized(this@AlbumCrossfade) { _overrides.value = applyChange(_overrides.value) }
            }
            // always the latest map, so two quick changes can't land on disk in the wrong order
            synchronized(fileWriteLock) {
                runCatching {
                    val target = file(appContext)
                    val tmp = File(target.path + ".part")
                    tmp.writeText(json.encodeToString(mapSerializer, _overrides.value))
                    tmp.renameTo(target)
                }
            }
        }
    }
}

@Composable
fun rememberAlbumTransition(albumId: String?, albumTitle: String?): AlbumTransition? {
    val context = LocalContext.current
    LaunchedEffect(context) { AlbumCrossfade.load(context) }
    val all by AlbumCrossfade.overrides.collectAsStateWithLifecycle()
    return remember(all, albumId, albumTitle) { AlbumCrossfade.lookup(all, albumId, albumTitle) }
}

@Composable
fun albumTransitionLabel(transition: AlbumTransition?, globalDurationSeconds: Float): String =
    when (transition?.mode ?: AlbumTransitionMode.DEFAULT) {
        AlbumTransitionMode.DEFAULT -> stringResource(R.string.arc_album_transitions_default)
        AlbumTransitionMode.GAPLESS -> stringResource(R.string.arc_album_transitions_gapless)
        AlbumTransitionMode.CROSSFADE -> {
            val secs = (transition?.seconds ?: globalDurationSeconds).roundToInt().coerceAtLeast(1)
            stringResource(R.string.arc_album_transitions_crossfade_s, secs)
        }
    }

@Composable
fun AlbumCrossfadeDialog(
    albumId: String?,
    albumTitle: String?,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val globalDuration by rememberPreference(CrossfadeDurationKey, 5f)
    val initial = rememberAlbumTransition(albumId, albumTitle)
    var mode by remember(initial) { mutableStateOf(initial?.mode ?: AlbumTransitionMode.DEFAULT) }
    var useGlobalDuration by remember(initial) { mutableStateOf(initial?.seconds == null) }
    var seconds by remember(initial, globalDuration) { mutableFloatStateOf(initial?.seconds ?: globalDuration.coerceIn(1f, 15f)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.arc_album_transitions)) },
        text = {
            Column {
                if (!albumTitle.isNullOrBlank()) {
                    Text(
                        text = albumTitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                }
                listOf(
                    AlbumTransitionMode.DEFAULT to R.string.arc_album_transitions_default,
                    AlbumTransitionMode.GAPLESS to R.string.arc_album_transitions_gapless,
                    AlbumTransitionMode.CROSSFADE to R.string.arc_album_transitions_crossfade,
                ).forEach { (option, labelRes) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { mode = option }
                            .padding(vertical = 4.dp),
                    ) {
                        RadioButton(selected = mode == option, onClick = { mode = option })
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(labelRes), style = MaterialTheme.typography.bodyLarge)
                    }
                }
                if (mode == AlbumTransitionMode.CROSSFADE) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { useGlobalDuration = !useGlobalDuration }
                            .padding(vertical = 2.dp),
                    ) {
                        Checkbox(checked = useGlobalDuration, onCheckedChange = { useGlobalDuration = it })
                        Spacer(Modifier.width(4.dp))
                        Text(
                            stringResource(R.string.arc_album_transitions_use_global, globalDuration.roundToInt()),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    if (!useGlobalDuration) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            pluralStringResource(R.plurals.seconds, seconds.roundToInt(), seconds.roundToInt()),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        ArcSlider(
                            value = seconds,
                            onValueChange = { seconds = it },
                            valueRange = 1f..15f,
                            steps = 14,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val saved =
                        if (mode == AlbumTransitionMode.CROSSFADE) {
                            AlbumTransition(mode, if (useGlobalDuration) null else seconds.roundToInt().toFloat())
                        } else {
                            AlbumTransition(mode, null)
                        }
                    AlbumCrossfade.set(context, albumId, albumTitle, saved)
                    onDismiss()
                },
            ) {
                Text(stringResource(android.R.string.ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}
