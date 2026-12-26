package io.github.imaxray.arc.arc

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import io.github.imaxray.arc.ui.screens.Screens

private const val MELT_MS = 250
private const val FADE_MS = 200
private const val NEAR = 1.02f
private const val FAR = 0.98f

/** How screens change: tabs slide towards the side they sit on, everything else melts. */
class ScreenMotion(private val tabs: Map<String, Int>) {
    fun enter(from: String?, to: String?, back: Boolean): EnterTransition {
        val side = tabSide(from, to)
        return when {
            side != 0 -> slideInHorizontally { side * it / 8 } + fadeIn(tween(FADE_MS))
            fadesOnly(from, to) -> fadeIn(tween(MELT_MS))
            else -> fadeIn(tween(MELT_MS)) + scaleIn(tween(MELT_MS), initialScale = if (back) FAR else NEAR)
        }
    }

    fun exit(from: String?, to: String?, back: Boolean): ExitTransition {
        val side = tabSide(from, to)
        return when {
            side != 0 -> slideOutHorizontally { -side * it / 8 } + fadeOut(tween(FADE_MS))
            fadesOnly(from, to) -> fadeOut(tween(FADE_MS))
            else -> fadeOut(tween(FADE_MS)) + scaleOut(tween(MELT_MS), targetScale = if (back) NEAR else FAR)
        }
    }

    private fun tabSide(from: String?, to: String?): Int {
        val a = tabs[from] ?: return 0
        val b = tabs[to] ?: return 0
        return b.compareTo(a)
    }

    // The search field sits in the same place on both screens, so scaling them would make it jump.
    private fun fadesOnly(from: String?, to: String?) = Visuals.still.value || (isSearch(from) && isSearch(to))

    private fun isSearch(route: String?) = route == Screens.Search.route || route?.startsWith("search/") == true
}
