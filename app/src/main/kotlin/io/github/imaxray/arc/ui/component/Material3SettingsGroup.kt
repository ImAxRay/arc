/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.ui.component

import androidx.compose.ui.semantics.testTag

import androidx.compose.ui.semantics.semantics

import io.github.imaxray.arc.arc.scrollSection
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.imaxray.arc.R
import io.github.imaxray.arc.arc.settingsHighlight
import io.github.imaxray.arc.arc.settingsCardShape

/**
 * A Material 3 Expressive style settings group component
 * @param title The title of the settings group
 * @param items List of settings items to display
 */
@Composable
fun Material3SettingsGroup(
    title: String? = null,
    items: List<Material3SettingsItem>,
    useLowContrast: Boolean = false,
    @DrawableRes icon: Int? = null,
    /** Whether a card starts and ends here, for groups drawn one row at a time. */
    first: Boolean = true,
    last: Boolean = true,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .settingsHighlight()
            .semantics { testTag = io.github.imaxray.arc.arc.SETTINGS_GROUP_TAG }
            .scrollSection(title, icon)
    ) {
        // Section title
        title?.let {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 10.dp),
            ) {
                // Same small caps as Home's section labels; the accent colour is kept for state.
                val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                if (icon != null) {
                    Icon(painterResource(icon), null, tint = labelColor, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = it.uppercase(),
                    style = io.github.imaxray.arc.arc.ArcType.CapsLabel,
                    color = labelColor,
                )
            }
        }

        // Settings items
        val corners = io.github.imaxray.arc.arc.LocalArcCorners.current
        val outerR = if (corners == io.github.imaxray.arc.arc.ArcCornerStyle.ROUNDED) 24.dp else corners.pillDp
        // one card per group: rows meet with a hairline between them
        val innerR = 0.dp
        // Switches draw their off thumb and border in outline, which nearly vanishes on the dark cards.
        val scheme = MaterialTheme.colorScheme
        val hairline = scheme.outlineVariant
        val rowScheme = remember(scheme) { scheme.copy(outline = scheme.onSurfaceVariant) }
        MaterialTheme(colorScheme = rowScheme) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            items.forEachIndexed { index, item ->
                val above = if (first && index == 0) outerR else innerR
                val below = if (last && index == items.size - 1) outerR else innerR
                val shape = RoundedCornerShape(topStart = above, topEnd = above, bottomStart = below, bottomEnd = below)

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { settingsCardShape = shape }
                        .animateContentSize(),
                    shape = shape,
                    colors = CardDefaults.cardColors(
                        containerColor = if (!useLowContrast) {
                            MaterialTheme.colorScheme.surfaceContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        }
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                ) {
                    if (index > 0 || !first) androidx.compose.material3.HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = 1.dp, color = hairline)
                    Material3SettingsItemRow(item = item)
                }
            }
        }
        }
    }
}

/**
 * Individual settings item row with Material 3 styling
 */
@Composable
internal fun Material3SettingsItemRow(
    item: Material3SettingsItem
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val newSettings = io.github.imaxray.arc.arc.rememberNewSettings()
    val isNew = item.newId != null && item.newId in newSettings
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                enabled = item.enabled && item.onClick != null,
                onLongClick = item.onLongClick,
                onLongClickLabel = item.longClickLabel,
                onClick = {
                    item.newId?.let { io.github.imaxray.arc.arc.NewSettings.seen(context, it) }
                    item.onClick?.invoke()
                }
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Custom leading content or Icon with background
        if (item.leadingContent != null) {
            item.leadingContent.invoke()
            Spacer(modifier = Modifier.width(16.dp))
        } else if (item.icon != null) {
            val iconTint = when {
                !item.enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                item.isHighlighted -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            if (item.showBadge) {
                BadgedBox(badge = { Badge(containerColor = MaterialTheme.colorScheme.error) }) {
                    Icon(painter = item.icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(24.dp))
                }
            } else {
                Icon(painter = item.icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(24.dp))
            }

            Spacer(modifier = Modifier.width(16.dp))
        }

        // Title and description
        Column(
            modifier = Modifier.weight(1f)
        ) {
            // Title content
            ProvideTextStyle(
 io.github.imaxray.arc.arc.ArcType.RowTitle.copy(
                    color = if (!item.enabled) 
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                    else
                        MaterialTheme.colorScheme.onSurface
                )
            ) {
                if (isNew) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f, fill = false)) { item.title() }
                        Spacer(modifier = Modifier.width(8.dp))
                        io.github.imaxray.arc.arc.NewTag()
                    }
                } else {
                    item.title()
                }
            }

            // Description if provided
            item.description?.let { desc ->
                Spacer(modifier = Modifier.height(2.dp))
                ProvideTextStyle(
                    io.github.imaxray.arc.arc.ArcType.Body.copy(
                        color = if (!item.enabled)
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                        else
                            MaterialTheme.colorScheme.onSurfaceVariant
                    )
                ) {
                    desc()
                }
            }
        }

        // Trailing content
        item.trailingContent?.let { trailing ->
            Spacer(modifier = Modifier.width(8.dp))
            trailing()
        }
        if (item.opensPage) {
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                painterResource(R.drawable.navigate_next),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (item.enabled) 0.6f else 0.3f),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/**
 * Data class for Material 3 settings item
 */
data class Material3SettingsItem(
    val icon: Painter? = null,
    val leadingContent: (@Composable () -> Unit)? = null,
    val title: @Composable () -> Unit,
    val description: (@Composable () -> Unit)? = null,
    val trailingContent: (@Composable () -> Unit)? = null,
    val showBadge: Boolean = false,
    val isHighlighted: Boolean = false,
    val enabled: Boolean = true,
    val opensPage: Boolean = false,
    val onClick: (() -> Unit)? = null,
    val onLongClick: (() -> Unit)? = null,
    val longClickLabel: String? = null,
    /** Id in [io.github.imaxray.arc.arc.NewSettings]: the row wears a NEW tag until it's tapped. */
    val newId: String? = null,
)
