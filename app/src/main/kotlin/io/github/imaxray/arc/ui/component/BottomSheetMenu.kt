/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.ui.component

import io.github.imaxray.arc.ui.theme.MetrolistTheme
import io.github.imaxray.arc.ui.theme.LocalThemeColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalContentColor
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetDefaults
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetState
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.imaxray.arc.arc.ArcPalette

val LocalMenuState = compositionLocalOf { MenuState() }

data class LiquidMenuLook(
    val top: Color,
    val bottom: Color,
    val sheen: Color = lerp(top, ArcPalette.Chalk, 0.22f),
)

@Stable
class MenuState(
    isVisible: Boolean = false,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    var isVisible by mutableStateOf(isVisible)
    var content by mutableStateOf(content)
    var liquid by mutableStateOf<LiquidMenuLook?>(null)

    fun show(content: @Composable ColumnScope.() -> Unit) {
        show(liquid = null, content = content)
    }

    fun show(
        liquid: LiquidMenuLook?,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        this.liquid = liquid
        this.content = content
        isVisible = true
    }

    fun dismiss() {
        isVisible = false
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnimatedBottomSheet(
    isVisible: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState? = null,
    sheetMaxWidth: Dp = BottomSheetDefaults.SheetMaxWidth,
    shape: Shape = BottomSheetDefaults.ExpandedShape,
    containerColor: Color = BottomSheetDefaults.ContainerColor,
    contentColor: Color = contentColorFor(containerColor),
    tonalElevation: Dp = 0.dp,
    scrimColor: Color = BottomSheetDefaults.ScrimColor,
    dragHandle: @Composable (() -> Unit)? = { BottomSheetDefaults.DragHandle() },
    contentWindowInsets: @Composable () -> WindowInsets = { BottomSheetDefaults.modalWindowInsets },
    properties: ModalBottomSheetProperties = ModalBottomSheetDefaults.properties,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!isVisible) return

    // Create a fresh sheetState each time the modal mounts so reopening after a dismiss
    // never races stale anchors and gets stuck in Hidden.
    val effectiveSheetState = sheetState ?: rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = effectiveSheetState,
        sheetMaxWidth = sheetMaxWidth,
        shape = shape,
        containerColor = containerColor,
        contentColor = contentColor,
        tonalElevation = tonalElevation,
        scrimColor = scrimColor,
        dragHandle = dragHandle,
        contentWindowInsets = contentWindowInsets,
        properties = properties,
        content = content,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BottomSheetMenu(
    modifier: Modifier = Modifier,
    state: MenuState,
    background: Color = MaterialTheme.colorScheme.surface,
) {
    val focusManager = LocalFocusManager.current
    val liquid = state.liquid
    val sheetCorner = io.github.imaxray.arc.arc.LocalArcCorners.current.sheetDp
    val sheetShape = RoundedCornerShape(topStart = sheetCorner, topEnd = sheetCorner)

    AnimatedBottomSheet(
        isVisible = state.isVisible,
        onDismissRequest = {
            focusManager.clearFocus()
            state.isVisible = false
        },
        shape = sheetShape,
        containerColor = if (liquid != null) Color.Transparent else background,
        contentColor = if (liquid != null) ArcPalette.Chalk else MaterialTheme.colorScheme.onSurface,
        scrimColor = if (liquid != null) Color(0xFF0A0B0E).copy(alpha = 0.62f) else BottomSheetDefaults.ScrimColor,
        dragHandle =
            if (liquid != null) {
                null
            } else {
                {
                    Box(
                        modifier = Modifier
                            .padding(vertical = 12.dp)
                            .size(width = 40.dp, height = 4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f))
                    )
                }
            },
        modifier = modifier.statusBarsPadding()
    ) {
        val liquidModifier =
            if (liquid != null) {
                val topLeftMetallic = lerp(liquid.top, liquid.sheen, 0.24f)
                val midMetallic = liquid.top
                val bottomRightMetallic = lerp(liquid.bottom, Color(0xFF0A0B0E), 0.32f)
                Modifier
                    .clip(sheetShape)
                    .drawBehind {
                        // Opaque base, so the player never shows through the menu.
                        drawRect(Color(0xFF0A0B0E))
                        // A diagonal metal band like the widget's plate, in the cover's own colours.
                        drawRect(
                            brush =
                                Brush.linearGradient(
                                    0f to topLeftMetallic.copy(alpha = 1f),
                                    0.54f to midMetallic.copy(alpha = 1f),
                                    1f to bottomRightMetallic.copy(alpha = 1f),
                                    start = Offset.Zero,
                                    end = Offset(size.width, size.height),
                                ),
                        )
                        // Soft upper-left studio metallic sheen.
                        drawRect(
                            brush =
                                Brush.radialGradient(
                                    0f to liquid.sheen.copy(alpha = 0.24f),
                                    0.65f to liquid.sheen.copy(alpha = 0.06f),
                                    1f to Color.Transparent,
                                    center = Offset(size.width * 0.14f, -size.height * 0.10f),
                                    radius = maxOf(size.width, size.height) * 0.88f,
                                ),
                        )
                        // Subtle lower-right brushed metallic catchlight.
                        drawRect(
                            brush =
                                Brush.radialGradient(
                                    0f to ArcPalette.Chalk.copy(alpha = 0.06f),
                                    1f to Color.Transparent,
                                    center = Offset(size.width * 0.92f, size.height * 0.95f),
                                    radius = maxOf(size.width, size.height) * 0.55f,
                                ),
                        )
                    }
                    .border(
                        width = 1.dp,
                        brush =
                            Brush.verticalGradient(
                                0f to ArcPalette.Chalk.copy(alpha = 0.24f),
                                0.35f to ArcPalette.Chalk.copy(alpha = 0.10f),
                                1f to ArcPalette.Chalk.copy(alpha = 0.04f),
                            ),
                        shape = sheetShape,
                    )
            } else {
                Modifier
            }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(liquidModifier)
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
        ) {
            if (liquid != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(top = 12.dp, bottom = 6.dp)
                        .size(width = 36.dp, height = 3.5.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(ArcPalette.Chalk.copy(alpha = 0.28f))
                )
            }
            if (liquid != null) {
                // its ground is the player's, dark in every theme
                MetrolistTheme(darkTheme = true, themeColor = LocalThemeColor.current) {
                    CompositionLocalProvider(LocalContentColor provides ArcPalette.Chalk) { state.content(this) }
                }
            } else {
                state.content(this)
            }
        }
    }
}
