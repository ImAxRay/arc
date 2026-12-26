package io.github.imaxray.arc.arc

import androidx.compose.ui.graphics.drawscope.Stroke

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Carries a setting's title from the settings home (recent or search result) to the page it opens,
 * where the row with that title is scrolled into view and pulsed.
 */
object SettingsHighlight {
    var pending: String? = null
    internal var targetCoordinates by mutableStateOf<LayoutCoordinates?>(null)
    internal var targetShape: Shape? = null
    /** For a group title: the group is lit from its first card down, so the title stays above as its label. */
    internal var targetTopFrom: LayoutCoordinates? = null
    internal val pulse = Animatable(0f)
}

private const val NAV_SETTLE_MS = 450L
private const val SCROLL_SETTLE_MS = 380L

/** Hosts the highlight inside a settings group: finds the pending row, scrolls to it and draws the pulse. */
@Composable
fun Modifier.settingsHighlight(): Modifier {
    val view = LocalView.current
    val fallbackCorner = LocalArcCorners.current.tileDp
    val color = MaterialTheme.colorScheme.primary
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }

    LaunchedEffect(Unit) {
        if (SettingsHighlight.pending == null) return@LaunchedEffect
        // Waits out the page transition, so the settings home's own copy of the title is gone.
        delay(NAV_SETTLE_MS)
        val wanted = SettingsHighlight.pending ?: return@LaunchedEffect
        SettingsHighlight.pending = null
        val root = { (view as? RootForTest)?.semanticsOwner?.unmergedRootSemanticsNode }
        val found = root()?.let { findTitle(it, wanted, view.width.toFloat()) } ?: return@LaunchedEffect
        val row = found.clickableAncestor() ?: found
        val scroller = generateSequence(found.parent) { it.parent }
            .firstOrNull { it.config.getOrNull(SemanticsActions.ScrollBy) != null }
        if (scroller != null) {
            // boundsInRoot is clipped to the viewport, so a row below the fold reads as empty
            val dy = row.positionInRoot.y + row.size.height / 2f - scroller.boundsInRoot.center.y
            if (kotlin.math.abs(dy) > 1f) {
                scroller.config.getOrNull(SemanticsActions.ScrollBy)?.action?.invoke(0f, dy)
                delay(SCROLL_SETTLE_MS)
            }
        }
        val settled = root()?.let { findTitle(it, wanted, view.width.toFloat()) } ?: return@LaunchedEffect
        // Track the live LayoutCoordinates of the setting node itself (not a frozen screen-space rect),
        // so scrolling or swiping Settings keeps the highlight frame locked 1:1 to the option.
        val card = settled.cardAncestor()
        val group = if (card == null && settled.clickableAncestor() == null) settled.groupAncestor() else null
        val firstCard = group?.cardDescendant()
        val targetNode = card ?: settled.clickableAncestor() ?: group ?: settled
        SettingsHighlight.targetShape = (card ?: firstCard)?.config?.getOrNull(SettingsCardShape)
        SettingsHighlight.targetTopFrom = firstCard?.layoutInfo?.coordinates
        SettingsHighlight.targetCoordinates = targetNode.layoutInfo.coordinates
        try {
            repeat(3) {
                SettingsHighlight.pulse.animateTo(1f, tween(220))
                SettingsHighlight.pulse.animateTo(0.25f, tween(380))
            }
            SettingsHighlight.pulse.animateTo(0f, tween(300))
        } finally {
            SettingsHighlight.targetCoordinates = null
            SettingsHighlight.targetShape = null
            SettingsHighlight.targetTopFrom = null
            SettingsHighlight.pulse.snapTo(0f)
        }
    }

    return this
        .onGloballyPositioned { coordinates = it }
        .drawWithContent {
            drawContent()
            val targetCoords = SettingsHighlight.targetCoordinates ?: return@drawWithContent
            val groupCoords = coordinates ?: return@drawWithContent
            if (!targetCoords.isAttached || !groupCoords.isAttached) return@drawWithContent
            var local = groupCoords.localBoundingBoxOf(targetCoords, clipBounds = false)
            SettingsHighlight.targetTopFrom?.takeIf { it.isAttached }?.let {
                local = local.copy(top = groupCoords.localBoundingBoxOf(it, clipBounds = false).top)
            }
            if (local.bottom <= 0f || local.top >= size.height || local.right <= 0f || local.left >= size.width) {
                return@drawWithContent
            }
            val pulse = SettingsHighlight.pulse.value
            val shape = SettingsHighlight.targetShape ?: RoundedCornerShape(fallbackCorner)
            val outline = shape.createOutline(local.size, layoutDirection, this)
            val strokePx = 2.dp.toPx()
            translate(local.left, local.top) {
                drawOutline(outline, color.copy(alpha = 0.4f * pulse))
                drawOutline(outline, color.copy(alpha = pulse), style = Stroke(strokePx))
            }
        }
}

private fun findTitle(node: SemanticsNode, wanted: String, windowWidth: Float): SemanticsNode? {
    val texts = node.config.getOrNull(SemanticsProperties.Text)
    // The page navigated from keeps an unplaced copy of the title (the search result) for a moment.
    // Group titles show in caps, so case is ignored.
    if (texts != null && texts.any { it.text.equals(wanted, ignoreCase = true) } && node.layoutInfo.isPlaced &&
        node.positionInRoot.x + node.size.width / 2f in 0f..windowWidth
    ) return node
    for (child in node.children) findTitle(child, wanted, windowWidth)?.let { return it }
    return null
}

const val SETTINGS_GROUP_TAG = "settingsGroup"

/** The shape of the card a settings row sits in, so the highlight can trace the card itself. */
val SettingsCardShape = SemanticsPropertyKey<Shape>("SettingsCardShape")
var SemanticsPropertyReceiver.settingsCardShape by SettingsCardShape

private fun SemanticsNode.cardDescendant(): SemanticsNode? {
    if (config.getOrNull(SettingsCardShape) != null) return this
    for (child in children) child.cardDescendant()?.let { return it }
    return null
}

private fun SemanticsNode.cardAncestor(): SemanticsNode? =
    generateSequence(this) { it.parent }.firstOrNull { it.config.getOrNull(SettingsCardShape) != null }

private fun SemanticsNode.groupAncestor(): SemanticsNode? =
    generateSequence(this) { it.parent }.firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == SETTINGS_GROUP_TAG }

private fun SemanticsNode.clickableAncestor(): SemanticsNode? =
    generateSequence(this) { it.parent }.firstOrNull { it.config.getOrNull(SemanticsActions.OnClick) != null }
