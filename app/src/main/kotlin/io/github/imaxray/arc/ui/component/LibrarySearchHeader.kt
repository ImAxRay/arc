/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.ui.component

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import io.github.imaxray.arc.arc.ArcMotion
import io.github.imaxray.arc.arc.ArcType
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import io.github.imaxray.arc.R
import io.github.imaxray.arc.utils.rememberPreference
import androidx.compose.runtime.setValue
import androidx.datastore.preferences.core.intPreferencesKey

@Composable
fun LibrarySearchHeader(
    isSearchActive: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onBack: () -> Unit,
    keyboardController: SoftwareKeyboardController?,
    modifier: Modifier = Modifier,
    inactiveContent: @Composable RowScope.() -> Unit,
) {
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(isSearchActive) {
        if (isSearchActive) {
            focusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth(),
    ) {
        if (isSearchActive) {
            TextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = {
                    Text(
                        text = stringResource(R.string.search_library),
                        style = MaterialTheme.typography.titleMedium,
                    )
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.titleMedium,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboardController?.hide() }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                ),
                modifier =
                    Modifier
                        .weight(1f)
                        .focusRequester(focusRequester),
            )

            IconButton(onClick = onBack) {
                Icon(
                    painter = painterResource(R.drawable.close),
                    contentDescription = stringResource(R.string.close),
                )
            }
        } else {
            inactiveContent()
        }
    }
}

@Composable
fun LibrarySearchEmptyPlaceholder(
    modifier: Modifier = Modifier,
    icon: Int = R.drawable.search,
    text: String? = null,
) {
    EmptyPlaceholder(
        icon = icon,
        text = text ?: stringResource(R.string.no_results_found),
        modifier = modifier,
    )
}

/** [count] is null while the list loads; the last saved count stands in, so the header never reads 0 on the way in. */
@Composable
fun rememberShownCount(key: String, count: Int?, searching: Boolean): Int {
    var saved by androidx.compose.runtime.key(key) { rememberPreference(intPreferencesKey(key), -1) }
    LaunchedEffect(count, searching) {
        if (count != null && !searching && saved != count) saved = count
    }
    return count ?: saved.coerceAtLeast(0)
}

/**
 * A list's thin count ("42 SONGS") with its actions beside it. Search grows out of its icon into the field, the count
 * steps aside, and Back takes the field's left end; closing runs it backwards.
 */
@Composable
fun CountSearchHeader(
    count: Int,
    label: String,
    isSearchActive: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onOpen: () -> Unit,
    onBack: () -> Unit,
    keyboardController: SoftwareKeyboardController?,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val focusRequester = remember { FocusRequester() }
    val open by animateFloatAsState(if (isSearchActive) 1f else 0f, ArcMotion.snappy(), label = "searchGrow")
    LaunchedEffect(isSearchActive) {
        if (isSearchActive) {
            focusRequester.requestFocus()
            keyboardController?.show()
        }
    }
    BackHandler(enabled = isSearchActive, onBack = onBack)
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(modifier.fillMaxWidth().height(56.dp).padding(start = 16.dp, end = 8.dp)) {
        val grown = open.coerceIn(0f, 1f)
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier =
                Modifier.align(Alignment.CenterStart).graphicsLayer {
                    alpha = 1f - grown
                    translationX = -grown * 24.dp.toPx()
                },
        ) {
            Text(count.toString(), style = ArcType.SectionNumeral, color = colors.onSurface, modifier = Modifier.alignByBaseline())
            Text(label.uppercase(), style = ArcType.CapsLabel, color = colors.onSurfaceVariant, modifier = Modifier.alignByBaseline())
        }
        if (grown < 1f) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 48.dp).graphicsLayer { alpha = 1f - grown },
            ) {
                CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) { actions() }
            }
        }
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .width(lerp(48.dp, maxWidth, open).coerceIn(48.dp, maxWidth))
                .height(48.dp)
                .clip(CircleShape)
                .background(colors.surfaceContainerHigh.copy(alpha = grown)),
        ) {
            if (isSearchActive || grown > 0.3f) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxSize().graphicsLayer { alpha = grown }) {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.arrow_back), contentDescription = stringResource(R.string.close), tint = colors.onSurfaceVariant)
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = onSearchQueryChange,
                        singleLine = true,
                        textStyle = ArcType.RowTitle.copy(color = colors.onSurface),
                        cursorBrush = SolidColor(colors.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { keyboardController?.hide() }),
                        decorationBox = { field ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (searchQuery.isEmpty()) Text(stringResource(R.string.search_library), style = ArcType.RowTitle, color = colors.onSurfaceVariant, maxLines = 1)
                                field()
                            }
                        },
                        modifier = Modifier.weight(1f).padding(end = 16.dp).focusRequester(focusRequester),
                    )
                }
            } else {
                IconButton(onClick = onOpen, modifier = Modifier.align(Alignment.Center)) {
                    Icon(painterResource(R.drawable.search), contentDescription = stringResource(R.string.search), tint = colors.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun ViewTypeButton(viewType: io.github.imaxray.arc.constants.LibraryViewType, onToggle: () -> Unit) {
    val grid = viewType == io.github.imaxray.arc.constants.LibraryViewType.GRID
    IconButton(onClick = onToggle) {
        Icon(
            painter = painterResource(if (grid) R.drawable.grid_view else R.drawable.list),
            contentDescription = stringResource(if (grid) R.string.switch_to_list_view else R.string.switch_to_grid_view),
        )
    }
}
