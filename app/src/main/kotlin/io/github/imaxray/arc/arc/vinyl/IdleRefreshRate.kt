package io.github.imaxray.arc.arc.vinyl

import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.delay

private const val SETTLE_MS = 2_000L

/**
 * While [enabled] and nobody has touched the returned modifier's area for a moment, asks for the display's 60 Hz mode,
 * so a steadily spinning record isn't drawn at 90 or 120 Hz. Any touch gives the full rate back at once.
 */
@Composable
fun idleRefreshRate(enabled: Boolean): Modifier {
    var pressed by remember { mutableStateOf(false) }
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(pressed) {
        settled = false
        if (!pressed) {
            // long enough for a fling or a thrown record to finish at the full rate
            delay(SETTLE_MS)
            settled = true
        }
    }
    val view = LocalView.current
    val idle = enabled && settled
    DisposableEffect(idle) {
        val window = (view.context as? Activity)?.window
        val display = view.display
        if (!idle || window == null || display == null) return@DisposableEffect onDispose { }
        val current = display.mode
        val sameSize = display.supportedModes.filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
        val low = sameSize.filter { it.refreshRate >= 59f }.minByOrNull { it.refreshRate }
        if (low == null || low.refreshRate >= sameSize.maxOf { it.refreshRate } - 1f) return@DisposableEffect onDispose { }
        window.attributes = window.attributes.apply { preferredDisplayModeId = low.modeId }
        onDispose { window.attributes = window.attributes.apply { preferredDisplayModeId = 0 } }
    }
    return Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                pressed = awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed }
            }
        }
    }
}
