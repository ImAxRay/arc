package io.github.imaxray.arc.arc

import android.graphics.Paint
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas

/**
 * Draws the Player's coverGround backdrop with a lightweight single-pass AGSL Bayer dither on
 * Android 13+ (against banding on OLED, without native code or a background animation
 * loop). Uses a fixed screen-space gradient (`0.42..1.0` vertically) so lyrics and full-mode
 * transitions never shift or expose a seam.
 */
fun Modifier.coverGroundDither(
    enabled: Boolean,
    near: () -> Color,
    deep: () -> Color,
    alpha: () -> Float,
): Modifier =
    composed {
        val still = rememberVisualsStill()
        val holder = remember { if (Build.VERSION.SDK_INT >= 33) CoverGroundDitherShader() else null }
        drawBehind {
            if (!enabled) return@drawBehind
            val a = alpha().coerceIn(0f, 1f)
            if (a <= 0.005f) return@drawBehind
            val top = near()
            val bottom = deep()
            if (holder != null && !still && Build.VERSION.SDK_INT >= 33) {
                holder.update(size.width, size.height, top, bottom, a)
                drawIntoCanvas { canvas ->
                    canvas.nativeCanvas.drawRect(0f, 0f, size.width, size.height, holder.paint)
                }
            } else {
                drawRect(
                    brush = Brush.verticalGradient(0f to top, 0.42f to top, 1f to bottom),
                    alpha = a,
                )
            }
        }
    }

@RequiresApi(33)
internal class CoverGroundDitherShader {
    private val shader = RuntimeShader(COVER_GROUND_AGSL)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = this@CoverGroundDitherShader.shader }

    fun update(width: Float, height: Float, near: Color, deep: Color, alpha: Float) {
        shader.setFloatUniform("res", width.coerceAtLeast(1f), height.coerceAtLeast(1f))
        shader.setFloatUniform("cNear", near.red, near.green, near.blue)
        shader.setFloatUniform("cDeep", deep.red, deep.green, deep.blue)
        shader.setFloatUniform("alpha", alpha)
    }
}

// A vertical gradient with 4x4 Bayer and fine grain dither, against banding on OLED.
private const val COVER_GROUND_AGSL = """
uniform float2 res;
uniform float3 cNear;
uniform float3 cDeep;
uniform float alpha;

float bayer4(float2 p) {
    int x = int(mod(floor(p.x), 4.0));
    int y = int(mod(floor(p.y), 4.0));
    int m = 0;
    if (y == 0) {
        m = (x == 0) ? 0 : ((x == 1) ? 8 : ((x == 2) ? 2 : 10));
    } else if (y == 1) {
        m = (x == 0) ? 12 : ((x == 1) ? 4 : ((x == 2) ? 14 : 6));
    } else if (y == 2) {
        m = (x == 0) ? 3 : ((x == 1) ? 11 : ((x == 2) ? 1 : 9));
    } else {
        m = (x == 0) ? 15 : ((x == 1) ? 7 : ((x == 2) ? 13 : 5));
    }
    return (float(m) + 0.5) / 16.0 - 0.5;
}

float hash12(float2 p) {
    float3 p3 = fract(float3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z) - 0.5;
}

half4 main(float2 xy) {
    float2 uv = xy / res;
    float grad = smoothstep(0.42, 1.0, uv.y);
    float3 base = mix(cNear, cDeep, grad);

    // Ordered Bayer + fine micro grain kills 8-bit OLED banding cleanly without introducing visible pattern blotches.
    float grain = (bayer4(xy * 0.5) * 1.6 + hash12(xy) * 0.9) / 255.0;
    float3 col = clamp(base + float3(grain), 0.0, 1.0);
    return half4(half3(col * alpha), half(alpha));
}
"""
