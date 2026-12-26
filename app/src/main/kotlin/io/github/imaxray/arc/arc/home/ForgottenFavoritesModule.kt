package io.github.imaxray.arc.arc.home

import io.github.imaxray.arc.utils.rememberPreference
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.imaxray.arc.R
import io.github.imaxray.arc.db.entities.Song
import io.github.imaxray.arc.extensions.toMediaItem

@Composable
internal fun forgottenShown(env: HomeEnv): List<Song> {
    val forgotten by env.viewModel.forgottenFavorites.collectAsStateWithLifecycle()
    return forgotten.notOnDial(env)
}

@Composable
fun ForgottenFavoritesModule(env: HomeEnv) {
    val songs = forgottenShown(env).ifEmpty { return }
    val title = stringResource(R.string.forgotten_favorites)
    Column {
        ModuleHeader(
            title = title,
            onPlay = if (env.isListenTogetherGuest) null else { { env.playAll(title, songs.map { it.toMediaItem() }) } },
        )
        val rows by rememberPreference(ForgottenRowsSetting.key, ForgottenRowsSetting.default)
        HomeSongRows(env, songs, rows = minOf(rows, songs.size))
    }
}
