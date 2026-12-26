package io.github.imaxray.arc.arc

import androidx.compose.ui.unit.dp
import android.graphics.BlendMode
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import io.github.imaxray.arc.utils.rememberEnumPreference

/** The water Home shares with the player docked beside it; null without a dock. */
val LocalDockWater = compositionLocalOf<WaterRipples?> { null }

/** Home's water carried on past its edge: the same swells and the same dots, moving with the same scroll. */
@Composable
internal fun WaterBeyond(water: WaterRipples, modifier: Modifier) {
    val style by rememberEnumPreference(ArcHomeWaterStyleKey, HomeWaterStyle.SWELLS)
    if (style == HomeWaterStyle.OFF || rememberVisualsStill()) return
    RunWater(water, style, covered = ArcLineSignals.playerExpanded)
    if (style == HomeWaterStyle.GLYPHS || Build.VERSION.SDK_INT < 33) return
    val shader = remember { HomeWaterShader() }
    val boost = rememberDaylightBoost()
    var at by remember { mutableStateOf(Offset.Zero) }
    Canvas(modifier.onPlaced { at = it.positionInRoot() }) {
        water.tick.floatValue
        shader.update(size.width, size.height, density, water, style.shaderMode, boost.value)
        val from = at - water.origin
        drawIntoCanvas { canvas ->
            canvas.save()
            canvas.translate(-from.x, -from.y)
            canvas.nativeCanvas.drawRect(from.x, from.y, from.x + size.width, from.y + size.height, shader.paint)
            canvas.restore()
        }
    }
}

/**
 * Breaks the inner edge of a docked panel up into the water's dots over [seam], so the page and the player run into each
 * other. The swells push the edge back and forth, further the faster the page scrolls, and [EdgeMotion] adds the rest.
 */
internal fun Modifier.dissolveIntoPage(water: WaterRipples, onLeft: Boolean, seam: Dp): Modifier =
    composed {
        val shader = remember { if (Build.VERSION.SDK_INT >= 33) SeamShader() else null }
        var at by remember { mutableStateOf(Offset.Zero) }
        onPlaced { at = it.positionInRoot() }
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                if (seam < 1.dp) return@drawWithContent
                if (shader != null && Build.VERSION.SDK_INT >= 33) {
                    water.tick.floatValue
                    water.edge.tick.floatValue
                    shader.update(size.width, density, seam.value, onLeft, at - water.origin, water, Color.Transparent)
                    drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, size.width, size.height, shader.paint) }
                } else {
                    val inner = if (onLeft) size.width else 0f
                    val outer = if (onLeft) size.width - seam.toPx() else seam.toPx()
                    drawRect(Brush.horizontalGradient(0f to Color.Transparent, 1f to Color.Black, startX = inner, endX = outer), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
                }
            }
    }

/** The other half of [dissolveIntoPage]: the page's own last [strip] breaks up into its [ground], so rows don't end in a straight cut. */
internal fun Modifier.breakUpAtDock(water: WaterRipples, dockOnLeft: Boolean, strip: Dp, ground: Color): Modifier =
    composed {
        val shader = remember { if (Build.VERSION.SDK_INT >= 33) SeamShader(over = true) else null }
        var at by remember { mutableStateOf(Offset.Zero) }
        onPlaced { at = it.positionInRoot() }
            .drawWithContent {
                drawContent()
                val reach = strip.toPx()
                val left = if (dockOnLeft) 0f else size.width - reach
                if (shader != null && Build.VERSION.SDK_INT >= 33) {
                    water.tick.floatValue
                    water.edge.tick.floatValue
                    shader.update(size.width, density, strip.value, !dockOnLeft, at - water.origin, water, ground)
                    drawIntoCanvas { it.nativeCanvas.drawRect(left, 0f, left + reach, size.height, shader.paint) }
                } else {
                    val edge = if (dockOnLeft) 0f else size.width
                    drawRect(Brush.horizontalGradient(0f to ground, 1f to ground.copy(alpha = 0f), startX = edge, endX = if (dockOnLeft) reach else size.width - reach))
                }
            }
    }

@RequiresApi(33)
private class SeamShader(over: Boolean = false) {
    private val shader = RuntimeShader(SEAM_AGSL)
    private val waves = FloatArray(EdgeMotion.WAVES * 3)
    val paint =
        Paint().apply {
            shader = this@SeamShader.shader
            if (!over) blendMode = BlendMode.DST_IN
        }

    fun update(width: Float, dp: Float, seam: Float, onLeft: Boolean, from: Offset, water: WaterRipples, ground: Color) {
        shader.setFloatUniform("ground", ground.red, ground.green, ground.blue, ground.alpha)
        shader.setFloatUniform("width", width)
        shader.setFloatUniform("dp", dp)
        shader.setFloatUniform("seam", seam)
        shader.setFloatUniform("onLeft", if (onLeft) 1f else 0f)
        shader.setFloatUniform("from", from.x, from.y)
        shader.setFloatUniform("scroll", water.scrollOffsetX, water.scrollOffsetY)
        shader.setFloatUniform("phase", water.motionPhase)
        shader.setFloatUniform("energy", water.motionEnergy)
        val edge = water.edge
        shader.setFloatUniform("drift", edge.drift)
        shader.setFloatUniform("flow", edge.flow)
        shader.setFloatUniform("lean", edge.lean)
        shader.setFloatUniform("line", edge.lineY - water.origin.y, edge.line)
        for (i in 0 until EdgeMotion.WAVES) {
            waves[i * 3] = edge.waveY[i] - water.origin.y
            waves[i * 3 + 1] = edge.waveAge[i]
            waves[i * 3 + 2] = edge.waveAmp[i] * (1f - edge.waveAge[i] / EdgeMotion.WAVE_SECONDS)
        }
        shader.setFloatUniform("waves", waves)
    }
}

// The swells and the dot grid are the ones in WATER_AGSL, so the edge is made of the same water.
private const val SEAM_AGSL = """
uniform float width;
uniform float dp;
uniform float seam;
uniform float onLeft;
uniform float2 from;
uniform float2 scroll;
uniform float phase;
uniform float energy;
uniform float4 ground;
uniform float drift;
uniform float flow;
uniform float lean;
uniform float2 line;
uniform float3 waves[3];

float bayer4(float2 p) {
    float2 a = mod(floor(p), 2.0);
    float2 b = mod(floor(p / 2.0), 2.0);
    float hi = 2.0 * mod(a.x + a.y, 2.0) + a.y;
    float lo = 2.0 * mod(b.x + b.y, 2.0) + b.y;
    return (4.0 * hi + lo + 0.5) / 16.0;
}

half4 main(float2 xy) {
    float cellPx = max(2.0, floor(dp * 2.2));
    float2 cell = floor((xy + from) / cellPx);
    float2 p = (cell + 0.5) * cellPx;
    float2 w = (p + scroll * float2(0.65, 0.68)) / dp;
    float diagA = w.y * 0.82 + w.x * 0.57;
    float diagB = w.x * 0.82 - w.y * 0.57;
    float swell = sin(diagA * 0.021 + phase * 0.36 + sin(diagB * 0.014 + phase * 0.18) * 1.10);
    float x = p.x - from.x;
    float inside = (onLeft > 0.5 ? width - x : x) / dp;
    float side = onLeft > 0.5 ? 1.0 : -1.0;
    // what pushes the player's edge out pushes the page's own edge back
    float outward = ground.a > 0.0 ? -1.0 : 1.0;
    float along = (p.y + scroll.y * 0.68 - flow) / dp;
    float tide = sin(along * 0.024 - drift * 0.9 + 1.3 * sin(along * 0.009 + drift * 0.31));
    float push = (swell * 0.45 + tide * 0.55) * (0.46 + 0.30 * energy);
    float sung = (p.y - line.x) / dp / 38.0;
    push += line.y * 0.55 * exp(-sung * sung);
    for (int i = 0; i < 3; i++) {
        float front = (abs(p.y - waves[i].x) / dp - waves[i].y * 300.0) / 34.0;
        push += waves[i].z * exp(-front * front);
    }
    push = push * outward + lean * side * 0.5;
    float t = inside / seam;
    // however far it is pushed, it never fills up to the cut itself
    float shown = smoothstep(0.0, 1.0, t + push * (1.0 - t)) * smoothstep(0.0, 0.25, t);
    bool dot = shown > bayer4(cell);
    // with a ground, that is what fills the gaps; without one this is a mask
    if (ground.a > 0.0) return dot ? half4(0.0) : half4(half3(ground.rgb), 1.0);
    return half4(dot ? 1.0 : 0.0);
}
"""
