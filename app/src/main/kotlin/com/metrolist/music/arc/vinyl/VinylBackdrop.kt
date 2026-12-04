package com.metrolist.music.arc.vinyl

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale

/**
 * The cover's colours melted across the screen. Expects a tiny pre-blurred bitmap from
 * [buildBlurredBackdrop] so upscaling on the GPU needs no full-screen blur RenderEffect pass.
 */
@Composable
internal fun VinylBackdrop(backdrop: ImageBitmap?, modifier: Modifier = Modifier) {
    if (com.metrolist.music.arc.rememberVisualsStill()) return
    Crossfade(targetState = backdrop, label = "vinylBackdrop", modifier = modifier) { image ->
        if (image == null) return@Crossfade
        Box(Modifier.fillMaxSize()) {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.Medium,
                modifier = Modifier.fillMaxSize(),
            )
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)))
        }
    }
}
