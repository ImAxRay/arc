package io.github.imaxray.arc.arc

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey

val SpeedDialRowsKey = intPreferencesKey("arcSpeedDialRows")
/** Off (the default), speed dial's shortcut tiles sit on neutral Surface 2; on, they take the theme's tint. */
val ArcTintedDialKey = booleanPreferencesKey("arcTintedDial")
val SpeedDialRowChoices = listOf(3, 4, 5)
