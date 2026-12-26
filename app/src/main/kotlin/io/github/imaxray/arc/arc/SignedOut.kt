package io.github.imaxray.arc.arc

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import io.github.imaxray.arc.utils.dataStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

/**
 * Accounts that stopped answering as signed in, usually after the Google password was changed, which ends every
 * session. The app tells the user once and offers to sign in again, instead of quietly losing the library.
 */
object SignedOut {
    val youTube = MutableStateFlow(false)
    val drive = MutableStateFlow(false)

    private const val REMIND_EVERY_MS = 24 * 60 * 60 * 1000L

    /** True when the sign-in reminder [name] hasn't shown in the last day, and marks it shown. */
    suspend fun remindNow(context: Context, name: String): Boolean {
        val key = longPreferencesKey("arcRemindedAt_$name")
        val now = System.currentTimeMillis()
        if (context.dataStore.data.first()[key]?.let { now - it < REMIND_EVERY_MS } == true) return false
        context.dataStore.edit { it[key] = now }
        return true
    }
}
