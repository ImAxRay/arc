package io.github.imaxray.arc.arc

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.room.withTransaction
import io.github.imaxray.arc.LocalDatabase
import io.github.imaxray.arc.LocalPlayerConnection
import io.github.imaxray.arc.R
import io.github.imaxray.arc.db.MusicDatabase
import io.github.imaxray.arc.db.entities.ArtistEntity
import io.github.imaxray.arc.db.entities.LyricsEntity
import io.github.imaxray.arc.db.entities.Song
import io.github.imaxray.arc.extensions.mediaItems
import io.github.imaxray.arc.extensions.metadata
import io.github.imaxray.arc.extensions.withResolvedArtistNameAliases
import io.github.imaxray.arc.extensions.withUpdatedMetadata
import io.github.imaxray.arc.lyrics.LyricsSearches
import io.github.imaxray.arc.models.MediaMetadata
import io.github.imaxray.arc.models.toMediaMetadata
import io.github.imaxray.arc.ui.component.TextFieldDialog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Gives [song] the user's own title and artists and returns it as saved. Lyrics are looked up by these names, so a song
 * that had none is looked up again; lyrics it already has stay.
 */
suspend fun MusicDatabase.renameSong(song: Song, title: String, artists: List<String> = song.orderedArtists.map { it.name }): Song? {
    withTransaction {
        val current = getSongByIdBlocking(song.id)?.song ?: return@withTransaction
        update(current.copy(title = title.trim().ifEmpty { current.title }))
        if (artists != song.orderedArtists.map { it.name }) {
            replaceSongArtists(
                song.id,
                artists.map { artistByName(it) ?: ArtistEntity(id = ArtistEntity.generateArtistId(), name = it, isLocal = true) },
            )
        }
    }
    LyricsSearches.forget(song.id)
    lyrics(song.id).first()?.takeIf { it.lyrics == LyricsEntity.LYRICS_NOT_FOUND }?.let { none -> withTransaction { delete(none) } }
    return song(song.id).first()
}

/** This queued song under the title and artists it has in the library, which the user may have changed. */
fun MediaMetadata.namedAs(saved: Song): MediaMetadata {
    val named = saved.toMediaMetadata()
    return copy(title = named.title.ifBlank { title }, artists = named.artists.ifEmpty { artists }).withResolvedArtistNameAliases()
}

/** Songs queued from an online list, a link or a radio carry the online names; gives them the saved ones. */
suspend fun Player.useSavedNames(database: MusicDatabase) {
    val ids = mediaItems.mapTo(LinkedHashSet()) { it.mediaId }
    val saved = ids.chunked(900).flatMap { database.getSongsByIds(it) }.associateBy { it.id }
    val queue = mediaItems.toList()
    val named = queue.map { item ->
        val queued = item.metadata ?: return@map item
        val own = saved[item.mediaId]?.let(queued::namedAs) ?: return@map item
        val same = own.title == queued.title && own.artists.map { it.name } == queued.artists.map { it.name }
        if (same) item else item.withUpdatedMetadata(own)
    }
    // One call for all of them: every call makes the player screen read the queue again.
    val first = queue.indices.firstOrNull { named[it] !== queue[it] } ?: return
    val end = queue.indices.last { named[it] !== queue[it] } + 1
    replaceMediaItems(first, end, named.subList(first, end))
}

/** The song's title and artists to edit. [scope] outlives the dialog, which closes before the names are saved. */
@Composable
fun EditSongDialog(song: Song, scope: CoroutineScope, onDismiss: () -> Unit, onSaved: () -> Unit = {}) {
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current
    fun field(text: String) = TextFieldValue(text, TextRange(text.length))
    var title by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(field(song.song.title)) }
    var artists by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(field(song.orderedArtists.joinToString(", ") { it.name })) }

    TextFieldDialog(
        icon = { Icon(painterResource(R.drawable.edit), null) },
        title = { Text(stringResource(R.string.edit_song)) },
        textFields = listOf(stringResource(R.string.song_title) to title, stringResource(R.string.artist_name) to artists),
        onTextFieldsChange = { index, value -> if (index == 0) title = value else artists = value },
        onDoneMultiple = { (newTitle, newArtists) ->
            scope.launch {
                val names = newArtists.split(',').map(String::trim).filter(String::isNotEmpty).distinct()
                database.renameSong(song, newTitle, names)?.let { playerConnection?.refreshSongMetadata(it) }
                onSaved()
            }
        },
        onDismiss = onDismiss,
    )
}

/** Lyrics were found under another title than the song's own: the player offers that title once they are on screen. */
object NameOffers {
    data class Offer(val songId: String, val title: String)

    var current by mutableStateOf<Offer?>(null)
}

@Composable
fun NameOffer(song: MediaMetadata, modifier: Modifier = Modifier) {
    val offer = NameOffers.current?.takeIf { it.songId == song.id && ArcHints.showing == null } ?: return
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current
    val scope = rememberCoroutineScope()
    val shape = remember { RoundedCornerShape(24.dp) }

    Surface(modifier.widthIn(max = 480.dp), shape, MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface) {
        Row(Modifier.padding(start = 20.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.arc_name_offer, offer.title),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false).padding(vertical = 8.dp),
            )
            TextButton(
                onClick = {
                    scope.launch {
                        if (database.song(song.id).first() == null) database.withTransaction { insert(song) }
                        val saved = database.song(song.id).first() ?: return@launch
                        database.renameSong(saved, offer.title)?.let { playerConnection?.refreshSongMetadata(it) }
                        NameOffers.current = null
                    }
                },
            ) { Text(stringResource(R.string.arc_name_offer_yes)) }
            IconButton(onClick = { NameOffers.current = null }) {
                Icon(painterResource(R.drawable.close), stringResource(R.string.kmp_upgrade_later))
            }
        }
    }
}
