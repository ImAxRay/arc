package io.github.imaxray.arc.arc.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import io.github.imaxray.arc.R
import io.github.imaxray.arc.constants.ListThumbnailSize
import io.github.imaxray.arc.constants.ThumbnailCornerRadius
import io.github.imaxray.arc.db.entities.Album
import io.github.imaxray.arc.db.entities.Artist
import io.github.imaxray.arc.db.entities.Playlist
import io.github.imaxray.arc.db.entities.Song
import io.github.imaxray.arc.ui.component.NavigationTitle
import io.github.imaxray.arc.utils.rememberPreference

/** "Similar to" rows, one per seed from the library, as many as the gear allows. */
@Composable
fun SimilarToModule(env: HomeEnv) {
    val recommendations by env.viewModel.similarRecommendations.collectAsStateWithLifecycle()
    val rows by rememberPreference(SimilarRowsSetting.key, SimilarRowsSetting.default)
    Column {
        recommendations.orEmpty().take(rows).forEachIndexed { index, recommendation ->
            key(index, recommendation.title.id) {
                NavigationTitle(
                    label = stringResource(R.string.similar_to),
                    title = recommendation.title.title,
                    thumbnail =
                        recommendation.title.thumbnailUrl?.let { thumbnailUrl ->
                            {
                                val shape = if (recommendation.title is Artist) CircleShape else RoundedCornerShape(ThumbnailCornerRadius)
                                AsyncImage(model = thumbnailUrl, contentDescription = null, modifier = Modifier.size(ListThumbnailSize).clip(shape))
                            }
                        },
                    onClick =
                        when (val seed = recommendation.title) {
                            is Song -> seed.album?.let { album -> { env.navController.navigate("album/${album.id}") } }
                            is Album -> { { env.navController.navigate("album/${seed.id}") } }
                            is Artist -> { { env.navController.navigate("artist/${seed.id}") } }
                            is Playlist -> null
                        },
                )
                HomeYtRow(env, recommendation.items, "home_similar_$index")
            }
        }
    }
}
