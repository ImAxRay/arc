/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.extensions

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import io.github.imaxray.arc.innertube.utils.parseCookieString
import io.github.imaxray.arc.constants.InnerTubeCookieKey
import io.github.imaxray.arc.constants.YtmSyncKey
import io.github.imaxray.arc.utils.dataStore
import kotlinx.coroutines.flow.first

suspend fun Context.isSyncEnabled(): Boolean {
    val prefs = dataStore.data.first()
    return (prefs[YtmSyncKey] ?: true) &&
        "SAPISID" in parseCookieString(prefs[InnerTubeCookieKey] ?: "") &&
        isInternetConnected()
}

fun Context.isInternetConnected(): Boolean {
    val connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val networkCapabilities = connectivityManager.getNetworkCapabilities(connectivityManager.activeNetwork)
    return networkCapabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ?: false
}
