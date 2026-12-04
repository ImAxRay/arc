package com.metrolist.music.arc

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.ColorSpace
import android.graphics.HardwareRenderer
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.hardware.HardwareBuffer
import android.media.Image
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

val ArcHomeBackgroundKey = stringPreferencesKey("arcHomeBackground")

enum class HomeBackground { FIELD, BLADES, LIGHTS, WAVES, OFF }

/** What Home draws behind its content; shaders need Android 13 and fall back to the waves before it. */
@Composable
fun HomeBackdrop(
    style: HomeBackground,
    background: Color,
    tint: Color,
    secondary: Color = tint,
    tertiary: Color = tint,
    paused: Boolean = false,
) {
    val dark = background.luminance() < 0.5f
    when {
        style == HomeBackground.FIELD && Build.VERSION.SDK_INT >= 33 -> HomeField(FieldLook.Lines, dark = dark, paused = paused)
        style == HomeBackground.BLADES && Build.VERSION.SDK_INT >= 33 -> HomeField(FieldLook.Blades, dark = dark, paused = paused)
        style == HomeBackground.LIGHTS && Build.VERSION.SDK_INT >= 33 -> HomeLights(dark = dark, primary = tint, secondary = secondary, tertiary = tertiary, paused = paused)
        style != HomeBackground.OFF -> HomeWaves(tint, paused = paused)
    }
}

// Tuned on the laptop demo (demo/home-background.html, Field and Blades modes) with the user.
private enum class FieldLook(val zoom: Float, val grid: Float, val width: Float, val wash: Float, val tintMix: Float, val scale: Float) {
    // thin lines drawn sharp at full resolution
    Lines(zoom = 3.5f, grid = 0.48f, width = 0.001f, wash = 0f, tintMix = 0.42f, scale = 1f),
    // zoomed in, washed in rainbow and soft, so a picture at 15% of the screen's resolution scaled up looks the same
    Blades(zoom = 1.3f, grid = 0.57f, width = 0.0095f, wash = 0.93f, tintMix = 0.01f, scale = 0.15f),
}

private const val FPS = 9
private const val TIME_SCALE = 1.5f
private const val TURN = 0.01f

// Starts somewhere new each launch (the slice takes hours to come back round), then is kept across visits.
private var fieldSeconds = Random.nextFloat() * 20_000f

/**
 * sin over four-dimensional numbers, seen on a flat slice that turns very slowly, drawn as thin grid lines where its
 * output crosses whole numbers. Each line is white in the middle with faint rainbow edges, split wider and glowing a
 * little where it faces a slowly circling light. One small GPU shader a few times a second; it stands
 * still in battery saver or with animations off, and stops with Home.
 */
@RequiresApi(33)
@Composable
private fun HomeField(look: FieldLook, dark: Boolean, paused: Boolean = false, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val still = rememberVisualsStill() || remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var frame by remember { mutableStateOf<ImageBitmap?>(null) }
    // the renderer survives pauses; only the ticker stops
    var activeRenderer by remember { mutableStateOf<FieldRenderer?>(null) }
    DisposableEffect(size, look, dark) {
        if (size.width == 0 || size.height == 0) return@DisposableEffect onDispose {}
        val renderer = FieldRenderer(size, look, dark) { frame = it }
        activeRenderer = renderer
        renderer.render(fieldSeconds)
        onDispose {
            if (activeRenderer === renderer) activeRenderer = null
            renderer.release()
        }
    }
    LaunchedEffect(activeRenderer, still, paused) {
        val renderer = activeRenderer ?: return@LaunchedEffect
        if (still || paused) return@LaunchedEffect
        // waits on the frame clock, so it stops while Arc is in the background
        var last = withFrameMillis { it }
        while (true) {
            delay(1000L / FPS)
            val now = withFrameMillis { it }
            fieldSeconds += (now - last).coerceAtMost(3000L / FPS) / 1000f
            last = now
            renderer.render(fieldSeconds)
        }
    }
    Box(
        modifier
            .fillMaxSize()
            .onSizeChanged { size = it }
            .drawBehind {
                frame?.let { drawImage(it, dstSize = size, filterQuality = FilterQuality.Low) }
            },
    )
}

/**
 * Draws the field into pictures of its own on the GPU, so the shader runs only when the field moves; Home redrawing for
 * anything else just shows the last picture. The picture on screen stays open until the next one is ready.
 */
@RequiresApi(33)
private class FieldRenderer(screen: IntSize, look: FieldLook, dark: Boolean, private val onFrame: (ImageBitmap) -> Unit) {
    private val size = IntSize(
        (screen.width * look.scale).roundToInt().coerceAtLeast(8),
        (screen.height * look.scale).roundToInt().coerceAtLeast(8),
    )
    private val shader = RuntimeShader(FIELD).apply {
        setFloatUniform("res", size.width.toFloat(), size.height.toFloat())
        setFloatUniform("dark", if (dark) 1f else 0f)
        setFloatUniform("zoom", look.zoom)
        setFloatUniform("grid", look.grid)
        setFloatUniform("width", look.width)
        setFloatUniform("wash", look.wash)
        setFloatUniform("tintMix", look.tintMix)
        setFloatUniform("aa", if (look.scale < 1f) 1f else 0f)
    }
    private val paint = Paint().apply { shader = this@FieldRenderer.shader }
    private val reader = ImageReader.newInstance(
        size.width,
        size.height,
        PixelFormat.RGBA_8888,
        3,
        HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT,
    )
    private val node = RenderNode("HomeField").apply { setPosition(0, 0, size.width, size.height) }
    private val renderer = HardwareRenderer().apply {
        setSurface(reader.surface)
        setContentRoot(node)
        isOpaque = false
    }
    private var shown: Image? = null
    private var released = false

    init {
        reader.setOnImageAvailableListener({
            val image = it.acquireLatestImage() ?: return@setOnImageAvailableListener
            if (released) {
                image.close()
                return@setOnImageAvailableListener
            }
            val buffer = image.hardwareBuffer
            val bitmap = buffer?.let { b -> Bitmap.wrapHardwareBuffer(b, ColorSpace.get(ColorSpace.Named.SRGB)) }
            buffer?.close()
            if (bitmap == null) {
                image.close()
                return@setOnImageAvailableListener
            }
            onFrame(bitmap.asImageBitmap())
            shown?.close()
            shown = image
        }, Handler(Looper.getMainLooper()))
    }

    fun render(seconds: Float) {
        val t = seconds * TIME_SCALE
        val a = t * TURN
        shader.setFloatUniform("t", t)
        shader.setFloatUniform("su", normalized(1f, 0.35f * sin(a * 1.3f), 0.25f * sin(a * 0.7f + 1f), 0.3f * sin(a * 0.9f + 2f)))
        shader.setFloatUniform("sw", normalized(0.2f * sin(a * 0.8f), cos(a * 0.5f), 0.7f * sin(a * 0.5f), 0.6f * sin(a * 0.5f + 0.6f)))
        shader.setFloatUniform("sc", floatArrayOf(1.2f * sin(a * 0.6f), 0.4f * sin(a * 0.45f + 1f), 0.4f * cos(a * 0.37f), 0.3f * sin(a * 0.29f + 2f)))
        val canvas = node.beginRecording()
        canvas.drawColor(android.graphics.Color.TRANSPARENT, BlendMode.CLEAR)
        canvas.drawPaint(paint)
        node.endRecording()
        renderer.createRenderRequest().syncAndDraw()
    }

    fun release() {
        released = true
        renderer.destroy()
        node.discardDisplayList()
        reader.close()
        shown = null
    }
}

private fun normalized(x: Float, y: Float, z: Float, w: Float): FloatArray {
    val l = sqrt(x * x + y * y + z * z + w * w)
    return floatArrayOf(x / l, y / l, z / l, w / l)
}

private const val FIELD = """
uniform float2 res;
uniform float t;
uniform float dark;
uniform float4 su;
uniform float4 sw;
uniform float4 sc;
uniform float zoom;
uniform float grid;
uniform float width;
uniform float wash;
uniform float tintMix;
uniform float aa;

const float GLOW = 0.09;
const float BLOOM_AT = 4.6;
const float DENSITY = 4.0;
const float SPLIT = 1.0;
const float PRISM = 0.6;
const float SHEEN = 0.6;
const float LIGHT_TURN = 0.15;
const float STRENGTH = 0.11;

// sin of a quaternion a + v: sin(a)cosh|v| + cos(a)sinh|v| v/|v|
float4 field(float2 p) {
    float4 q = sc + p.x * su + p.y * sw;
    float r = length(q.yzw);
    float e = exp(r);
    float k = r > 1e-4 ? 0.5 * (e - 1.0 / e) / r : 1.0;
    return float4(sin(q.x) * 0.5 * (e + 1.0 / e), cos(q.x) * k * q.yzw);
}

float3 spectrum(float h) { return 0.5 + 0.5 * cos(6.28318 * (h + float3(0.0, 0.33, 0.67))); }

// One family of lines: v crosses whole numbers on them and g is how fast v changes per pixel. Drawn as five copies from
// red to blue set a little apart, so the middle adds up to white and only the edges show colour, like light through
// glass; lines facing the light split more and glow a little. At low resolution (aa) a line steeper than a pixel is
// widened and dimmed to match, or the scaled-up picture shows it as a staircase.
float3 gridLine(float v, float2 g, float fade, float light) {
    float facing = 0.5 + 0.5 * cos(atan(g.y, g.x) - light);
    float gp = length(g);
    float w = width + aa * 0.25 * gp * gp;
    fade *= sqrt(width / w);
    float s = SPLIT * sqrt(width) * (1.0 + PRISM * (2.0 * facing - 1.0));
    float3 c = float3(0.0);
    float3 sum = float3(0.0);
    for (int k = 0; k < 5; k++) {
        float3 hue = spectrum(-0.67 * float(k) / 4.0);
        float d = abs(fract(v + (float(k) / 4.0 - 0.5) * s + 0.5) - 0.5);
        c += hue * exp(-d * d / w);
        sum += hue;
    }
    return c / sum * fade * (1.0 + SHEEN * (facing * facing - 0.4));
}

half4 main(float2 xy) {
    float2 p = float2(xy.x - 0.5 * res.x, 0.5 * res.y - xy.y) / res.y * zoom;
    float px = zoom / res.y;
    float4 f = field(p);
    float4 fx = field(p + float2(px, 0.0)) - f;
    float4 fy = field(p + float2(0.0, px)) - f;
    float m = length(f);
    float level = log(1.0 + m);
    float bloom = pow(smoothstep(BLOOM_AT, BLOOM_AT + 2.0, level), 2.0);
    float fade = exp(-m * 0.15);
    float light = t * LIGHT_TURN;
    float3 col = float3(GLOW * bloom);
    if (wash > 0.0) {
        // rainbow from where the output points, greyed toward white by tintMix; the soft normalise fades to grey where
        // the direction flips (yzw passing through zero) instead of jumping to the opposite colour
        float3 rainbow = mix(0.5 + 0.5 * f.yzw / (length(f.yzw) + 0.5), float3(atan(length(f.yzw), f.x) / 3.14159), 0.3);
        col += wash * mix(rainbow, float3(dot(rainbow, float3(0.333)) * 1.6), tintMix) * (0.4 + 0.6 * smoothstep(0.0, 2.0, level));
    }
    col += grid * (gridLine(f.x * DENSITY, float2(fx.x, fy.x) * DENSITY, fade, light)
            + gridLine(f.y * DENSITY, float2(fx.y, fy.y) * DENSITY, fade, light));
    col *= STRENGTH;
    float alpha = clamp(max(col.r, max(col.g, col.b)), 0.0, 1.0);
    col = min(col, float3(alpha));
    // on a light theme the same light is drawn as ink: white lines turn dark, colours turn to their opposites
    return half4(dark > 0.5 ? col : float3(alpha) - col, alpha);
}
"""

private const val LIGHTS_FPS = 24
private const val LIGHTS_SCALE = 0.20f

private var lightsSeconds = Random.nextFloat() * 1_000f

/**
 * Three large, velvety glowing blobs drifting slowly across the dark background in the active theme's
 * palette (with the third softly breathing behind the bottom mini player). Rendered at 10% resolution
 * with GPU bilinear filtering at 24 FPS: butter-smooth, zero hard edges, and lighter than Blades.
 */
@RequiresApi(33)
@Composable
private fun HomeLights(
    dark: Boolean,
    primary: Color,
    secondary: Color,
    tertiary: Color,
    paused: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val still = rememberVisualsStill() || remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var frame by remember { mutableStateOf<ImageBitmap?>(null) }
    // the renderer survives player opens; only the ticker stops
    var activeRenderer by remember { mutableStateOf<LightsRenderer?>(null) }
    DisposableEffect(size, dark, primary, secondary, tertiary) {
        if (size.width == 0 || size.height == 0) return@DisposableEffect onDispose {}
        val renderer = LightsRenderer(size, dark, primary, secondary, tertiary) { frame = it }
        activeRenderer = renderer
        renderer.render(lightsSeconds)
        onDispose {
            if (activeRenderer === renderer) activeRenderer = null
            renderer.release()
        }
    }
    LaunchedEffect(activeRenderer, still, paused) {
        val renderer = activeRenderer ?: return@LaunchedEffect
        if (still || paused) return@LaunchedEffect
        var last = withFrameMillis { it }
        while (true) {
            delay(1000L / LIGHTS_FPS)
            val now = withFrameMillis { it }
            lightsSeconds = (lightsSeconds + (now - last).coerceAtMost(3000L / LIGHTS_FPS) / 1000f) % 10_000f
            last = now
            renderer.render(lightsSeconds)
        }
    }
    Box(
        modifier
            .fillMaxSize()
            .onSizeChanged { size = it }
            .drawBehind {
                frame?.let { drawImage(it, dstSize = size, filterQuality = FilterQuality.Medium) }
            },
    )
}

@RequiresApi(33)
private class LightsRenderer(
    screen: IntSize,
    dark: Boolean,
    primary: Color,
    secondary: Color,
    tertiary: Color,
    private val onFrame: (ImageBitmap) -> Unit,
) {
    private val size = IntSize(
        (screen.width * LIGHTS_SCALE).roundToInt().coerceAtLeast(16),
        (screen.height * LIGHTS_SCALE).roundToInt().coerceAtLeast(16),
    )
    private val shader = RuntimeShader(LIGHTS_SHADER).apply {
        setFloatUniform("res", size.width.toFloat(), size.height.toFloat())
        setFloatUniform("dark", if (dark) 1f else 0f)
        setFloatUniform("c0", primary.red, primary.green, primary.blue)
        setFloatUniform("c1", tertiary.red, tertiary.green, tertiary.blue)
        setFloatUniform("c2", secondary.red, secondary.green, secondary.blue)
    }
    private val paint = Paint().apply { shader = this@LightsRenderer.shader }
    private val reader = ImageReader.newInstance(
        size.width,
        size.height,
        PixelFormat.RGBA_8888,
        3,
        HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT,
    )
    private val node = RenderNode("HomeLights").apply { setPosition(0, 0, size.width, size.height) }
    private val renderer = HardwareRenderer().apply {
        setSurface(reader.surface)
        setContentRoot(node)
        isOpaque = false
    }
    private var shown: Image? = null
    private var released = false

    init {
        reader.setOnImageAvailableListener({
            val image = it.acquireLatestImage() ?: return@setOnImageAvailableListener
            if (released) {
                image.close()
                return@setOnImageAvailableListener
            }
            val buffer = image.hardwareBuffer
            val bitmap = buffer?.let { b -> Bitmap.wrapHardwareBuffer(b, ColorSpace.get(ColorSpace.Named.SRGB)) }
            buffer?.close()
            if (bitmap == null) {
                image.close()
                return@setOnImageAvailableListener
            }
            onFrame(bitmap.asImageBitmap())
            shown?.close()
            shown = image
        }, Handler(Looper.getMainLooper()))
    }

    fun render(seconds: Float) {
        shader.setFloatUniform("t", seconds)
        val canvas = node.beginRecording()
        canvas.drawColor(android.graphics.Color.TRANSPARENT, BlendMode.CLEAR)
        canvas.drawPaint(paint)
        node.endRecording()
        renderer.createRenderRequest().syncAndDraw()
    }

    fun release() {
        released = true
        renderer.destroy()
        node.discardDisplayList()
        reader.close()
        shown = null
    }
}

// Pure analytic Gaussian blobs: infinitely smooth with zero hard edges and subtle OLED anti-banding dither.
private const val LIGHTS_SHADER = """
uniform float2 res;
uniform float t;
uniform float dark;
uniform float3 c0;
uniform float3 c1;
uniform float3 c2;

float dither(float2 p) {
    float n = fract(sin(dot(p, float2(12.9898, 78.233))) * 43758.5453);
    return (n - 0.5) / 255.0;
}

// Strips the white pastel floor from Material 3 dark-theme tones so lights stay deep and rich, never milky.
float3 deepHue(float3 c, float3 fallback) {
    float floorW = min(c.r, min(c.g, c.b));
    float3 pure = max(c - float3(floorW * 0.94), float3(0.0));
    float peak = max(pure.r, max(pure.g, pure.b));
    if (peak < 0.04) return fallback;
    return pow(pure / peak, float3(1.35));
}

float blob(float2 uv, float aspect, float2 center, float invR2) {
    float2 d = float2((uv.x - center.x) * aspect, uv.y - center.y);
    return exp(-dot(d, d) * invR2);
}

half4 main(float2 xy) {
    float2 uv = xy / res;
    float aspect = res.x / max(res.y, 1.0);
    float s = t * 0.16;

    // Three compact, moody glowing lights drifting slowly across plenty of open dark background.
    float2 p0 = float2(0.24 + 0.20 * sin(s * 0.73), 0.20 + 0.12 * cos(s * 0.59));
    float2 p1 = float2(0.76 + 0.18 * cos(s * 0.61 + 1.2), 0.50 + 0.16 * sin(s * 0.53 + 0.8));
    float2 p2 = float2(0.46 + 0.22 * sin(s * 0.47 + 2.4), 0.84 + 0.05 * cos(s * 0.67));

    float b0 = blob(uv, aspect, p0, 52.0 + 6.0 * sin(s * 0.41));
    float b1 = blob(uv, aspect, p1, 64.0 + 7.0 * cos(s * 0.37));
    float b2 = blob(uv, aspect, p2, 58.0 + 6.0 * sin(s * 0.49 + 1.0));

    float3 col0 = deepHue(c0, float3(0.18, 0.44, 1.0));
    float3 col1 = deepHue(c1, float3(0.58, 0.18, 0.96));
    float3 col2 = deepHue(c2, float3(0.08, 0.68, 0.88));

    float3 sum = col0 * b0 + col1 * b1 + col2 * b2;
    float total = b0 + b1 + b2;

    if (dark > 0.5) {
        float3 col = (1.0 - exp(-sum * 1.1)) * 0.22;
        col = max(col + float3(dither(xy)), float3(0.0));
        float a = clamp(max(col.r, max(col.g, col.b)), 0.0, 1.0);
        return half4(half3(min(col, float3(a))), half(a));
    } else {
        float a = clamp((1.0 - exp(-total * 1.1)) * 0.13 + dither(xy), 0.0, 0.16);
        float3 wash = clamp(sum / max(total, 0.001), 0.0, 1.0);
        return half4(half3(wash * a), half(a));
    }
}
"""
