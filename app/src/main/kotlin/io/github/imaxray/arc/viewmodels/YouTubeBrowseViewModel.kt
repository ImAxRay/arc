/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.viewmodels

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.imaxray.arc.innertube.YouTube
import io.github.imaxray.arc.innertube.models.filterYoutubeShorts
import io.github.imaxray.arc.innertube.pages.BrowseResult
import io.github.imaxray.arc.constants.HideExplicitKey
import io.github.imaxray.arc.constants.HideVideoSongsKey
import io.github.imaxray.arc.constants.HideYoutubeShortsKey
import io.github.imaxray.arc.utils.dataStore
import io.github.imaxray.arc.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class YouTubeBrowseViewModel
@Inject
constructor(
    @ApplicationContext val context: Context,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {
    private val browseId = savedStateHandle.get<String>("browseId")!!
    private val params = savedStateHandle.get<String>("params")

    val result = MutableStateFlow<BrowseResult?>(null)
    val loadFailed = MutableStateFlow(false)

    init {
        load()
    }

    fun load() {
        loadFailed.value = false
        viewModelScope.launch {
            val prefs = context.dataStore.data.first()
            val hideExplicit = prefs[HideExplicitKey] ?: false
            val hideVideoSongs = prefs[HideVideoSongsKey] ?: false
            val hideYoutubeShorts = prefs[HideYoutubeShortsKey] ?: false
            YouTube
                .browse(browseId, params)
                .onSuccess {
                    result.value = it
                        .filterExplicit(hideExplicit)
                        .filterVideoSongs(hideVideoSongs)
                        .filterYoutubeShorts(hideYoutubeShorts)
                }.onFailure {
                    reportException(it)
                    loadFailed.value = true
                }
        }
    }
}
