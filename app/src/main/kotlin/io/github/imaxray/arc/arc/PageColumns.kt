package io.github.imaxray.arc.arc

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.imaxray.arc.library.ListRow
import io.github.imaxray.arc.library.Sectioned

/** Two columns as soon as each is about as wide as a phone. */
internal fun pageColumns(width: Dp): Int = if (width >= 720.dp) 2 else 1

/** How many rows of a list sit side by side on this page. */
val LocalPageColumns = compositionLocalOf { 1 }

/** True where a row is so much wider than a phone's that it can name the album as well. */
val roomyRows: Boolean
    @Composable get() = LocalPageColumns.current > 1 && LocalConfiguration.current.screenWidthDp / LocalPageColumns.current >= 480

/** Set around a line of columns that already keeps clear of the slider as a whole. */
internal val LocalClearOfRail = compositionLocalOf { false }

/** The rows of [list], as a plain list or in [columns]. [key] and [content] get headers as well as items. */
fun <T> LazyListScope.columnRows(
    list: Sectioned<T>,
    columns: Int,
    key: (ListRow<T>) -> Any,
    contentType: (ListRow<T>) -> Any? = { null },
    headers: Boolean = true,
    content: @Composable LazyItemScope.(ListRow<T>) -> Unit,
) {
    items(list.lines(columns, headers), key = { key(it.first()) }, contentType = { contentType(it.first()) }) { line ->
        if (columns == 1 || line.first() is ListRow.Header) {
            content(line.first())
        } else {
            Columns(columns, line, key, Modifier.railClearance(list)) { content(it) }
        }
    }
}

/** [items] side by side in [columns], reading across; just like itemsIndexed when that is 1. */
fun <T> LazyListScope.columnItems(
    items: List<T>,
    columns: Int,
    key: (Int, T) -> Any,
    contentType: (T) -> Any? = { null },
    /** The list whose slider the columns keep clear of. */
    rail: Sectioned<*>? = null,
    content: @Composable LazyItemScope.(Int, T) -> Unit,
) {
    if (columns == 1) {
        itemsIndexed(items, key, { _, item -> contentType(item) }, content)
        return
    }
    items(items.withIndex().chunked(columns), key = { key(it.first().index, it.first().value) }, contentType = { contentType(it.first().value) }) { line ->
        Columns(columns, line, { key(it.index, it.value) }, if (rail != null) Modifier.railClearance(rail) else Modifier) { content(it.index, it.value) }
    }
}

@Composable
private fun <T> LazyItemScope.Columns(columns: Int, line: List<T>, id: (T) -> Any, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) {
    CompositionLocalProvider(LocalClearOfRail provides true) {
        Row(modifier.fillMaxWidth().padding(horizontal = 8.dp).animateItem(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            line.forEach { item -> key(id(item)) { Box(Modifier.weight(1f)) { content(item) } } }
            repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}
