package com.metrolist.music.arc

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.metrolist.music.LocalDatabase
import com.metrolist.music.LocalPlayerAwareWindowInsets
import com.metrolist.music.LocalPlayerConnection
import com.metrolist.music.R
import com.metrolist.music.db.entities.Song
import com.metrolist.music.extensions.toMediaItem
import com.metrolist.music.playback.queues.ListQueue
import com.metrolist.music.ui.component.IconButton
import com.metrolist.music.ui.component.SongListItem
import com.metrolist.music.ui.utils.backToMain
import io.github.imaxray.arc.playback.AddonLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One add-on's Played list (songs that played from it) or Missed list (songs it didn't have when asked), newest first.
 * Playing the Missed list asks the add-on again even when it's set to skip known misses.
 */
@Composable
fun AddonListScreen(navController: NavController, base: String, startMissed: Boolean) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { AddonLists.load(context) } }
    val logs by AddonLists.byAddon.collectAsStateWithLifecycle()
    val catalogs by AddonLists.catalogs.collectAsStateWithLifecycle()
    val addons by remember { Addons.list(context) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val name = addons.firstOrNull { it.base == base }?.name ?: base
    var missed by rememberSaveable { mutableStateOf(startMissed) }
    val log = logs[base] ?: AddonLog()
    val catalog = catalogs[base]?.takeIf { it.answered }
    val ids = remember(log, missed) {
        if (missed) log.missed.entries.sortedByDescending { it.value.at }.map { it.key } else log.played.entries.sortedByDescending { it.value }.map { it.key }
    }
    val songs by produceState(emptyList<Song>(), ids) {
        value = withContext(Dispatchers.IO) {
            val found = ids.chunked(500).flatMap { database.getSongsByIds(it) }.associateBy { it.id }
            ids.mapNotNull { found[it] }
        }
    }
    var confirmClear by remember { mutableStateOf(false) }
    if (confirmClear) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmClear = false },
            text = { Text(stringResource(R.string.arc_addon_clear_confirm, ids.size)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    scope.launch { AddonLists.clear(context, base, missed) }
                }) { Text(stringResource(R.string.arc_addon_clear_list)) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
    val queueTitle = "$name · ${stringResource(if (missed) R.string.arc_addon_missed else R.string.arc_addon_played)}"

    fun play(index: Int) {
        val conn = playerConnection ?: return
        if (missed) AddonLists.retry(base, songs.map { it.id })
        conn.playQueue(ListQueue(title = queueTitle, items = songs.map { it.toMediaItem() }, startIndex = index))
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues()) {
            item(key = "head") {
                Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 8.dp)) {
                    Text(ids.size.toString(), fontSize = 64.sp, fontWeight = FontWeight.Thin, lineHeight = 64.sp)
                    Text(name, style = MaterialTheme.typography.titleMedium)
                    if (catalog != null) {
                        Text(
                            stringResource(R.string.arc_addon_has, catalog.ids.size, DateUtils.getRelativeTimeSpanString(catalog.at)),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        stringResource(if (missed) R.string.arc_addon_missed_desc else R.string.arc_addon_played_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp)) {
                        FilterChip(selected = !missed, onClick = { missed = false }, label = { Text(stringResource(R.string.arc_addon_played) + " · " + log.played.size) })
                        FilterChip(selected = missed, onClick = { missed = true }, label = { Text(stringResource(R.string.arc_addon_missed) + " · " + log.missed.size) })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        FilledTonalButton(enabled = songs.isNotEmpty(), onClick = { play(0) }) {
                            Icon(painterResource(R.drawable.play), contentDescription = null)
                            Text(stringResource(R.string.play_all), modifier = Modifier.padding(start = 8.dp))
                        }
                        Box(Modifier.weight(1f))
                        TextButton(enabled = ids.isNotEmpty(), onClick = { confirmClear = true }) {
                            Text(stringResource(R.string.arc_addon_clear_list))
                        }
                    }
                }
            }
            itemsIndexed(songs, key = { _, song -> song.id }) { index, song ->
                val miss = log.missed[song.id]
                val at = miss?.at ?: log.played[song.id] ?: 0L
                val parts =
                    buildList {
                        add(DateUtils.getRelativeTimeSpanString(at).toString())
                        miss?.from?.let { add(stringResource(R.string.arc_addon_played_from, sourceName(it))) }
                        if (miss != null && catalog != null && song.id in catalog.ids) add(stringResource(R.string.arc_addon_here_now))
                    }
                SongListItem(
                    song = song,
                    subtitleOverride = parts.joinToString(" · "),
                    modifier = Modifier.clickable { play(index) },
                )
            }
        }
        TopAppBar(
            title = {},
            navigationIcon = {
                IconButton(onClick = navController::navigateUp, onLongClick = navController::backToMain) {
                    Icon(painterResource(R.drawable.arrow_back), contentDescription = null)
                }
            },
        )
    }
}

@Composable
private fun sourceName(from: String): String =
    when (from) {
        "YOUTUBE" -> stringResource(R.string.arc_source_youtube)
        "DOWNLOADS" -> stringResource(R.string.arc_source_downloads)
        else -> from
    }
