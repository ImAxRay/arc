package io.github.imaxray.arc.arc

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlin.math.roundToInt

/** How far the two halves of a foldable run into each other: fully when it lies flat, not at all from about a right angle on. */
internal fun foldMix(degrees: Float): Float = ((degrees - 95f) / 80f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

/** [foldMix] of this device's hinge, listened to while [active]; 1 on anything that doesn't fold. */
@Composable
internal fun rememberFoldMix(active: Boolean): Float {
    val context = LocalContext.current
    var target by remember { mutableFloatStateOf(1f) }
    if (Build.VERSION.SDK_INT >= 30) {
        DisposableEffect(active) {
            val sensors = context.getSystemService(SensorManager::class.java)
            val hinge = sensors?.getDefaultSensor(Sensor.TYPE_HINGE_ANGLE)
            val listener =
                object : SensorEventListener {
                    override fun onSensorChanged(event: SensorEvent) {
                        target = foldMix(event.values[0])
                    }

                    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
                }
            if (active && hinge != null) sensors.registerListener(listener, hinge, SensorManager.SENSOR_DELAY_UI)
            onDispose { sensors?.unregisterListener(listener) }
        }
    }
    // some hinges only report a few angles, so the way between them is filled in, in steps small enough not to show
    val mix = animateFloatAsState(target, spring(1f, 220f), label = "foldMix")
    val steps by remember { derivedStateOf { (mix.value * 60f).roundToInt() / 60f } }
    return steps
}
