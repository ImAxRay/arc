package io.github.imaxray.arc.arc

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import io.github.imaxray.arc.R
import io.github.imaxray.arc.utils.dataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val LookAskedKey = booleanPreferencesKey("arcLookAsked")
private val ReflectionAskedKey = booleanPreferencesKey("arcReflectionAsked")

/**
 * Asked once on first start: the visual mode, which sets every heavy visual, then whether the player keeps its cover
 * reflection. Closing either keeps the defaults. People who already picked a look get only the second question.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FirstLookChoice() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // 0 = visual mode, 1 = cover reflection, null = nothing to ask
    var step by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(Unit) {
        val prefs = context.dataStore.data.first()
        step = when {
            prefs[LookAskedKey] != true -> 0
            prefs[ReflectionAskedKey] != true -> 1
            else -> null
        }
    }
    val shown = step ?: return

    fun choose(mode: VisualMode?) {
        step = 1
        scope.launch {
            context.dataStore.edit {
                it[LookAskedKey] = true
                if (mode != null) it.applyVisualMode(mode)
            }
        }
    }

    fun reflect(keep: Boolean) {
        step = null
        scope.launch {
            context.dataStore.edit {
                it[ReflectionAskedKey] = true
                it[ArcCoverReflectionKey] = keep
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (shown == 0) choose(VisualMode.NORMAL) else reflect(true) },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            Text(stringResource(if (shown == 0) R.string.arc_look_title else R.string.arc_reflection_ask_title), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(if (shown == 0) R.string.arc_look_desc else R.string.arc_reflection_ask_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (shown == 0) {
                    listOf(VisualMode.NORMAL, VisualMode.FULL, VisualMode.SAVER).forEach { mode ->
                        LookCard(if (mode == VisualMode.SAVER) HomeBackground.OFF else HomeBackground.FIELD, mode.label, mode.desc) { choose(mode) }
                    }
                } else {
                    LookCard(HomeBackground.FIELD, R.string.arc_reflection_keep, R.string.arc_reflection_keep_desc) { reflect(true) }
                    LookCard(HomeBackground.OFF, R.string.arc_reflection_plain, R.string.arc_reflection_plain_desc) { reflect(false) }
                }
            }
        }
    }
}

@Composable
private fun LookCard(backdrop: HomeBackground, title: Int, desc: Int, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .tapBounce()
            .clip(shape)
            .border(1.dp, colors.outlineVariant, shape)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.background),
        ) {
            HomeBackdrop(backdrop, colors.background, colors.primary, colors.secondary, colors.tertiary)
        }
        Spacer(Modifier.width(14.dp))
        Column {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(stringResource(desc), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}
