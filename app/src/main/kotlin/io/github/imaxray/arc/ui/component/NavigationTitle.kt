/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.ui.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import io.github.imaxray.arc.arc.CapsLabel
import io.github.imaxray.arc.arc.home.LocalHomeEdit
import io.github.imaxray.arc.arc.home.ModuleHeaderHeight
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.imaxray.arc.R

/** A section's name inside a page, in the small caps of Home's modules. With a [label] the title itself is the subject (an artist's name) and stays large. */
@Composable
fun NavigationTitle(
    title: String,
    modifier: Modifier = Modifier,
    label: String? = null,
    thumbnail: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    onPlayAllClick: (() -> Unit)? = null,
) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal))
            .then(
                // on Home, holding a title edits Home, as with Arc's own module titles
                LocalHomeEdit.current?.let { edit -> Modifier.combinedClickable(onClick = onClick ?: {}, onLongClick = edit.enter) }
                    ?: Modifier.clickable(enabled = onClick != null) { onClick?.invoke() },
            )
            .heightIn(min = ModuleHeaderHeight)
            .padding(horizontal = 12.dp),
    ) {
        thumbnail?.invoke()
        Column(Modifier.weight(1f)) {
            CapsLabel(label ?: title)
            if (label != null) {
                Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        onPlayAllClick?.let {
            IconButton(onClick = it, modifier = Modifier.offset(x = 12.dp)) {
                Icon(painterResource(R.drawable.play), contentDescription = stringResource(R.string.play_all), tint = quiet, modifier = Modifier.size(22.dp))
            }
        }
        if (onClick != null) {
            Icon(painterResource(R.drawable.navigate_next), contentDescription = null, tint = quiet, modifier = Modifier.size(22.dp))
        }
    }
}
