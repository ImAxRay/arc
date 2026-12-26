package io.github.imaxray.arc.arc

import androidx.datastore.preferences.core.mutablePreferencesOf
import org.junit.Assert.assertEquals
import org.junit.Test

class VisualModeTest {
    @Test
    fun neverAskedOrDismissedIsNormal() {
        assertEquals(VisualMode.NORMAL, visualMode(mutablePreferencesOf()))
    }

    @Test
    fun choseSmootherIsSaver() {
        val prefs = mutablePreferencesOf(ArcHomeBackgroundKey to HomeBackground.OFF.name, ArcTiltCoversKey to false, ArcMotionCoversKey to false)
        assertEquals(VisualMode.SAVER, visualMode(prefs))
    }

    @Test
    fun prettierOrTiltByHandIsFull() {
        assertEquals(VisualMode.FULL, visualMode(mutablePreferencesOf(ArcTiltCoversKey to true)))
    }

    @Test
    fun storedModeWins() {
        assertEquals(VisualMode.NORMAL, visualMode(mutablePreferencesOf(ArcVisualModeKey to "NORMAL", ArcTiltCoversKey to true)))
    }

    @Test
    fun normalAndFullEnableLiquidAndSaverLeavesSwitchesAlone() {
        val prefs = mutablePreferencesOf(ArcLiquidMotionKey to false, ArcMotionCoversKey to false)
        prefs.applyVisualMode(VisualMode.NORMAL)
        assertEquals(true, prefs[ArcLiquidMotionKey])
        assertEquals(true, prefs[ArcMotionCoversKey])
        prefs.applyVisualMode(VisualMode.SAVER)
        assertEquals(VisualMode.SAVER, visualMode(prefs))
        assertEquals(true, prefs[ArcLiquidMotionKey])
        assertEquals(true, prefs[ArcMotionCoversKey])
        prefs[ArcLiquidMotionKey] = false
        prefs.applyVisualMode(VisualMode.FULL)
        assertEquals(true, prefs[ArcLiquidMotionKey])
        assertEquals(VisualMode.FULL, visualMode(prefs))
    }
}
