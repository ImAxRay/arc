/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package io.github.imaxray.arc.ui.component

import android.annotation.SuppressLint
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import android.text.Layout
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import io.github.imaxray.arc.LocalDatabase
import io.github.imaxray.arc.LocalListenTogetherManager
import io.github.imaxray.arc.LocalPlayerConnection
import io.github.imaxray.arc.listentogether.RoomRole
import kotlinx.coroutines.withTimeoutOrNull
import io.github.imaxray.arc.R
import io.github.imaxray.arc.constants.AiProviderKey
import io.github.imaxray.arc.constants.AiSystemPromptKey
import io.github.imaxray.arc.constants.DeeplApiKey
import io.github.imaxray.arc.constants.DeeplFormalityKey
import io.github.imaxray.arc.constants.LyricsRomanizeAsMainKey
import io.github.imaxray.arc.constants.LyricsRomanizeCyrillicByLineKey
import io.github.imaxray.arc.constants.LyricsRomanizeList
import io.github.imaxray.arc.constants.OpenRouterApiKey
import io.github.imaxray.arc.constants.OpenRouterBaseUrlKey
import io.github.imaxray.arc.constants.OpenRouterDefaultBaseUrl
import io.github.imaxray.arc.constants.OpenRouterDefaultModel
import io.github.imaxray.arc.constants.OpenRouterModelKey
import io.github.imaxray.arc.constants.ShowIntervalIndicatorKey
import io.github.imaxray.arc.constants.TranslateLanguageKey
import io.github.imaxray.arc.constants.TranslateModeKey
import io.github.imaxray.arc.db.entities.LyricsEntity.Companion.LYRICS_NOT_FOUND
import io.github.imaxray.arc.lyrics.LyricsEntry
import io.github.imaxray.arc.lyrics.LyricsTranslationHelper
import io.github.imaxray.arc.lyrics.LyricsUtils.findActiveLineIndices
import io.github.imaxray.arc.lyrics.lyricsTextLooksSynced
import io.github.imaxray.arc.ui.component.shimmer.ShimmerHost
import io.github.imaxray.arc.ui.component.shimmer.TextPlaceholder
import io.github.imaxray.arc.ui.screens.settings.LyricsPosition
import io.github.imaxray.arc.ui.screens.settings.defaultList
import io.github.imaxray.arc.ui.utils.fadingEdge
import io.github.imaxray.arc.utils.ComposeToImage
import io.github.imaxray.arc.utils.rememberPreference
import io.github.imaxray.arc.viewmodels.LyricsViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

private const val LYRICS_ANCHOR_RATIO = 0.35f
// When the lyrics offset bottom sheet is open, raise the active line into the open space above the sheet.
private const val LYRICS_OFFSET_SYNC_ANCHOR_RATIO = 0.14f
private val LYRICS_ITEM_FALLBACK_HEIGHT_DP = 68.dp
private val LYRICS_ITEM_GAP_DP = 16.dp
private val LYRICS_FADE_TOP_DP = 48.dp
private val LYRICS_FADE_BOTTOM_DP = 64.dp
private val LYRICS_SHORT_DP = 260.dp
private val LYRICS_SHORT_FADE_DP = 20.dp

/** How hard a new line pushes the dotted edge beside the lyrics. */
private const val LYRICS_EDGE_WAVE = 0.7f
private const val LYRICS_STAGGER_DELAY_PER_DISTANCE = 20
private const val LYRICS_STAGGER_DELAY_MAX_MS = 200
private const val LYRICS_PREVIEW_TIME = 8000L

private const val LYRICS_DRIFT_SHARE = 0.85f
private const val LYRICS_DRIFT_SPRING = 4.5f

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)
@SuppressLint("UnusedBoxWithConstraintsScope", "StringFormatInvalid")
@Composable
fun ExperimentalLyrics(
    sliderPositionProvider: () -> Long?,
    modifier: Modifier = Modifier,
    showLyrics: Boolean,
    lyricsViewModel: LyricsViewModel = hiltViewModel()
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val database = LocalDatabase.current
    val density = LocalDensity.current
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val configuration = LocalConfiguration.current
    val listenTogetherManager = LocalListenTogetherManager.current
    val listenTogetherRole = listenTogetherManager?.role?.collectAsStateWithLifecycle(RoomRole.NONE)
    val isGuest = listenTogetherRole?.value == RoomRole.GUEST
    val isPlayerPlayingState = playerConnection.isPlaying.collectAsStateWithLifecycle()

    // Arc keeps lyrics centred.
    val lyricsTextPosition = LyricsPosition.CENTER
    val changeLyrics = true
    val romanizeLyricsList = rememberPreference(LyricsRomanizeList, "")
    val romanizeAsMain by rememberPreference(LyricsRomanizeAsMainKey, false)
    val romanizeCyrillicByLine by rememberPreference(LyricsRomanizeCyrillicByLineKey, false)
    val respectAgentPositioning = true
    val showIntervalIndicator by rememberPreference(ShowIntervalIndicatorKey, true)
    
    // AI Translation Preferences
    val openRouterApiKey by rememberPreference(OpenRouterApiKey, "")
    val deeplApiKey by rememberPreference(DeeplApiKey, "")
    val aiProvider by rememberPreference(AiProviderKey, "OpenRouter")
    val openRouterBaseUrl by rememberPreference(OpenRouterBaseUrlKey, OpenRouterDefaultBaseUrl)
    val openRouterModel by rememberPreference(OpenRouterModelKey, OpenRouterDefaultModel)
    val translateLanguage by rememberPreference(TranslateLanguageKey, "en")
    val translateMode by rememberPreference(TranslateModeKey, "Literal")
    val deeplFormality by rememberPreference(DeeplFormalityKey, "default")
    val aiSystemPrompt by rememberPreference(AiSystemPromptKey, "")
    
    val scope = rememberCoroutineScope()

    val mediaMetadata by playerConnection.mediaMetadata.collectAsStateWithLifecycle()
    val translationStatus by LyricsTranslationHelper.status.collectAsStateWithLifecycle()
    val currentLyricsEntity by playerConnection.currentLyrics.collectAsStateWithLifecycle(initialValue = null)
    var lastValidLyricsEntity by remember { mutableStateOf<io.github.imaxray.arc.db.entities.LyricsEntity?>(null) }
    
    LaunchedEffect(currentLyricsEntity) {
        if (currentLyricsEntity != null) {
            lastValidLyricsEntity = currentLyricsEntity
        }
    }
    
    val lyricsEntity = remember(currentLyricsEntity, translationStatus) {
        if (currentLyricsEntity != null) {
            currentLyricsEntity
        } else if (translationStatus is LyricsTranslationHelper.TranslationStatus.Translating || translationStatus is LyricsTranslationHelper.TranslationStatus.Success) {
            lastValidLyricsEntity
        } else {
            null
        }
    }
    val currentSong by playerConnection.currentSong.collectAsStateWithLifecycle(initialValue = null)
    val lyrics = remember(lyricsEntity) { lyricsEntity?.lyrics?.trim() }

    val enabledLanguages = remember(romanizeLyricsList.value) {
        if (romanizeLyricsList.value.isEmpty()) {
            defaultList
        } else {
            romanizeLyricsList.value.split(",").map { entry ->
                val (lang, checked) = entry.split(":")
                Pair(lang, checked.toBoolean())
            }
        }.filter { it.second }.map { it.first }
    }

    val lines by lyricsViewModel.lines.collectAsStateWithLifecycle()
    val mergedLyricsList by lyricsViewModel.mergedLyricsList.collectAsStateWithLifecycle()

    LaunchedEffect(lyrics, enabledLanguages, romanizeCyrillicByLine, showIntervalIndicator) {
        lyricsViewModel.processLyrics(lyrics, enabledLanguages, romanizeCyrillicByLine, showIntervalIndicator)
    }

    val isSynced = remember(lyrics) { lyricsTextLooksSynced(lyrics) }
    val hasWordTimings = remember(lines) { lines.any { it.words?.isNotEmpty() == true } }

    DisposableEffect(Unit) {
        LyricsTranslationHelper.setCompositionActive(true)
        onDispose {
            LyricsTranslationHelper.setCompositionActive(false)
            LyricsTranslationHelper.cancelTranslation()
        }
    }
    
    LaunchedEffect(lines, lyricsEntity, translateLanguage, translateMode) {
        if (lines.isNotEmpty() && lyricsEntity != null) {
            LyricsTranslationHelper.loadTranslationsFromDatabase(
                lyrics = lines,
                lyricsEntity = lyricsEntity,
                targetLanguage = translateLanguage,
                mode = translateMode
            )
        }
    }
    
    LaunchedEffect(
        showLyrics, 
        lines, 
        aiProvider, 
        openRouterApiKey, 
        deeplApiKey, 
        openRouterBaseUrl, 
        openRouterModel, 
        translateLanguage, 
        translateMode,
        deeplFormality,
        aiSystemPrompt,
        currentSong,
        database
    ) {
        LyricsTranslationHelper.manualTrigger.collectLatest {
            val effectiveApiKey = if (aiProvider == "DeepL") deeplApiKey else openRouterApiKey
            if (showLyrics && lines.isNotEmpty() && effectiveApiKey.isNotBlank()) {
                LyricsTranslationHelper.translateLyrics(
                    lyrics = lines,
                    targetLanguage = translateLanguage,
                    apiKey = openRouterApiKey,
                    baseUrl = openRouterBaseUrl,
                    model = openRouterModel,
                    mode = translateMode,
                    scope = scope,
                    context = context,
                    provider = aiProvider,
                    deeplApiKey = deeplApiKey,
                    deeplFormality = deeplFormality,
                    useStreaming = true,
                    songId = currentSong?.id ?: "",
                    database = database,
                    systemPrompt = aiSystemPrompt,
                )
            } else if (effectiveApiKey.isBlank()) {
                Toast.makeText(context, context.getString(R.string.ai_api_key_required), Toast.LENGTH_SHORT).show()
            }
        }
    }
    
    LaunchedEffect(lines) {
        LyricsTranslationHelper.clearTranslationsTrigger.collectLatest {
            lines.forEach { it.translatedTextFlow.value = null }
        }
    }

    val expressiveAccent = MaterialTheme.colorScheme.primary

    var activeLineIndices by remember { mutableStateOf(emptySet<Int>()) }
    var scrollTargetIndex by rememberSaveable { mutableIntStateOf(-1) }
    var previousScrollActiveIndices by remember { mutableStateOf(emptySet<Int>()) }
    
    var currentPositionState by remember { mutableLongStateOf(0L) }
    var deferredCurrentLineIndex by rememberSaveable { mutableIntStateOf(0) }
    var lastPreviewTime by rememberSaveable { mutableLongStateOf(0L) }
    var isSeeking by remember { mutableStateOf(false) }
    var showProgressDialog by remember { mutableStateOf(false) }
    var showShareDialog by remember { mutableStateOf(false) }
    var showColorPickerDialog by remember { mutableStateOf(false) }
    var shareDialogData by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    var isSelectionModeActive by rememberSaveable { mutableStateOf(false) }
    val selectedIndices = remember { mutableStateListOf<Int>() }
    var showMaxSelectionToast by remember { mutableStateOf(false) }
    val isLyricsProviderShown = lyricsEntity != null && lyricsEntity.provider != "Unknown" && lyricsEntity.provider != "Manual" && !isSelectionModeActive
    var isAutoScrollEnabled by rememberSaveable { mutableStateOf(true) }

    BackHandler(enabled = isSelectionModeActive) {
        isSelectionModeActive = false
        selectedIndices.clear()
    }

    val maxSelectionLimit = 5
    LaunchedEffect(showMaxSelectionToast) {
        if (showMaxSelectionToast) {
            Toast.makeText(context, context.getString(R.string.max_selection_limit, maxSelectionLimit), Toast.LENGTH_SHORT).show()
            showMaxSelectionToast = false
        }
    }

    LaunchedEffect(lyrics, lines) {
        if (lyrics.isNullOrEmpty() || lines.isEmpty()) {
            activeLineIndices = emptySet()
            return@LaunchedEffect
        }
        
        var lastPlayerPos = playerConnection.player.currentPosition
        var lastUpdateTime = System.currentTimeMillis()
        var lastEffectivePosition = -1L
        var lastComputedEffective = Long.MIN_VALUE
        
        while (isActive) {
            val sliderNow = sliderPositionProvider()
            val playingNow = isPlayerPlayingState.value
            if (!playingNow && sliderNow == null && lastComputedEffective != Long.MIN_VALUE) {
                // Suspend while paused instead of spinning at 60-120 Hz; wake immediately on play/scrub
                // and check at 4 Hz for external seeks while paused.
                withTimeoutOrNull(250L) {
                    snapshotFlow { isPlayerPlayingState.value || sliderPositionProvider() != null }.first { it }
                }
            } else {
                withFrameNanos { _ -> }
            }
            val now = System.currentTimeMillis()
            val sliderPosition = sliderPositionProvider()
            isSeeking = sliderPosition != null
            
            val position = if (isSeeking) {
                sliderPosition!!
            } else {
                val playerPos = playerConnection.player.currentPosition
                val playing = playerConnection.player.isPlaying
                // A pause would otherwise count towards the next estimate and push the lyrics ahead on resume.
                if (playerPos != lastPlayerPos || !playing) {
                    lastPlayerPos = playerPos
                    lastUpdateTime = now
                }
                val elapsed = (now - lastUpdateTime).coerceAtMost(500L)
                lastPlayerPos + (if (playing) elapsed else 0)
            }
            
            currentPositionState = position
            
            val lyricsOffset = currentSong?.song?.lyricsOffset ?: 0
            val effectivePosition = position + lyricsOffset
            if (effectivePosition == lastComputedEffective && !isSeeking) continue
            lastComputedEffective = effectivePosition
            
            // A seek, a tapped line or a restart moves the position in one go; the scroll target follows it either way.
            val jumped = lastEffectivePosition >= 0 && abs(effectivePosition - lastEffectivePosition) > LYRICS_JUMP_MS
            lastEffectivePosition = effectivePosition
            if (jumped) {
                scrollTargetIndex = mainLineAt(lines, effectivePosition)
                previousScrollActiveIndices = emptySet()
            }

            val initialActiveIndices = findActiveLineIndices(lines, effectivePosition)
            val scrollActiveIndicesRaw = findActiveLineIndices(lines, effectivePosition + (if (hasWordTimings) 0L else 250L))
            
            val scrollActiveIndices = scrollActiveIndicesRaw.toMutableSet()
            for (i in scrollActiveIndicesRaw) {
                if (lines.getOrNull(i)?.isBackground == true) {
                    for (j in i - 1 downTo 0) {
                        if (lines.getOrNull(j)?.isBackground == false) {
                            scrollActiveIndices.add(j)
                            break
                        }
                    }
                }
            }
            
            // An ad-lib lights up on its own; its main line only holds the scroll (above), so a finished line doesn't light up again.
            val newActiveIndices = initialActiveIndices

            val scrollMax = scrollActiveIndices
                .filter { lines.getOrNull(it)?.isBackground == false }
                .maxOrNull() ?: (scrollActiveIndices.maxOrNull() ?: -1)

            val isCurrentTargetStillActive = scrollTargetIndex in scrollActiveIndices
            val anyStillActive = scrollActiveIndices.isNotEmpty()

            val shouldScroll = when {
                isSeeking -> true
                // If current target just ended and there are other active lines, scroll to the new max
                !isCurrentTargetStillActive && anyStillActive && scrollMax > scrollTargetIndex -> true
                
                // If current target just ended and no other active lines
                !isCurrentTargetStillActive && !anyStillActive && previousScrollActiveIndices.isNotEmpty() -> true
                
                // If we don't have a target yet and lines became active
                scrollTargetIndex == -1 && anyStillActive -> true
                
                // New line started while nothing was active before
                previousScrollActiveIndices.isEmpty() && anyStillActive && scrollMax > scrollTargetIndex -> true

                else -> false
            }

            if (shouldScroll) {
                val targetToScroll = when {
                    isSeeking -> scrollMax.takeIf { it != -1 } ?: mainLineAt(lines, effectivePosition)
                    !isCurrentTargetStillActive && anyStillActive -> scrollMax
                    !isCurrentTargetStillActive && !anyStillActive ->
                        lines.indices.firstOrNull { !lines[it].isBackground && lines[it].time > effectivePosition } ?: scrollTargetIndex
                    else -> scrollMax
                }
                if (targetToScroll != -1 && (isSeeking || targetToScroll > scrollTargetIndex)) {
                    scrollTargetIndex = targetToScroll
                }
            }

            
            previousScrollActiveIndices = scrollActiveIndices
            activeLineIndices = newActiveIndices
        }
    }

    LaunchedEffect(isSeeking, lastPreviewTime) {
        if (isSeeking) {
            lastPreviewTime = 0L
        } else if (lastPreviewTime != 0L) {
            delay(LYRICS_PREVIEW_TIME)
            lastPreviewTime = 0L
        }
    }

    LaunchedEffect(scrollTargetIndex, isAutoScrollEnabled) {
        if (scrollTargetIndex != -1 && isAutoScrollEnabled) {
            deferredCurrentLineIndex = scrollTargetIndex
        }
    }

    var userManualOffset by remember { mutableFloatStateOf(0f) }
    var reanchoring by remember { mutableStateOf(false) }
    LaunchedEffect(lyrics, lines) {
        isAutoScrollEnabled = true
        userManualOffset = 0f
        scrollTargetIndex = -1
        deferredCurrentLineIndex = 0
        isSelectionModeActive = false
        selectedIndices.clear()
        previousScrollActiveIndices = emptySet()
    }
    
    var flingJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val velocityTracker = remember { VelocityTracker() }
    val decayAnimSpec = remember { exponentialDecay<Float>(frictionMultiplier = 1.8f) }
    // Everything measured belongs to one list. A new song's text arrives a frame or more before its lines,
    // so keying on the text too wiped the heights of lines still on screen and they drew on top of each other.
    val listGeneration = remember(mergedLyricsList) { Any() }
    val itemHeights = remember(listGeneration) { mutableStateMapOf<Int, Int>() }
    var isInitialLayout by remember(listGeneration) { mutableStateOf(true) }
    val layingOut by rememberUpdatedState(isInitialLayout)

    val activeListIndex by remember(mergedLyricsList, deferredCurrentLineIndex) {
        derivedStateOf {
            resolveActiveLyricsListIndex(mergedLyricsList, deferredCurrentLineIndex)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val lyricsTop = remember { mutableFloatStateOf(0f) }

    BoxWithConstraints(
        contentAlignment = Alignment.TopCenter,
        modifier = modifier.fillMaxSize().padding(bottom = 12.dp).onPlaced { lyricsTop.floatValue = it.positionInRoot().y }
    ) {
        val maxHeightPx = constraints.maxHeight.toFloat()
        val anchorRatio by animateFloatAsState(
            targetValue =
                if (io.github.imaxray.arc.ui.utils.LyricsSyncState.offsetDialogOpen) {
                    LYRICS_OFFSET_SYNC_ANCHOR_RATIO
                } else {
                    LYRICS_ANCHOR_RATIO
                },
            animationSpec = tween(260, easing = FastOutSlowInEasing),
            label = "lyricsAnchorRatio",
        )
        // split screen or a flip phone's outer screen: room for about one line, so it starts near the top with short fades
        val short = maxHeight < LYRICS_SHORT_DP
        val anchorY = if (short) with(density) { LYRICS_SHORT_FADE_DP.toPx() } else maxHeightPx * anchorRatio
        val lineHeightPx = with(density) { LYRICS_ITEM_FALLBACK_HEIGHT_DP.toPx() }
        val indicatorHeightPx = with(density) { 72.dp.toPx() }
        
        // Use a more permissive fallback for constraints to prevent "locks" if items are not measured yet
        val constraintLineHeightPx = with(density) { 120.dp.toPx() }
        val itemGapPx = with(density) { LYRICS_ITEM_GAP_DP.toPx() }
        val maxOffsetTopPadPx = with(density) { 40.dp.toPx() }

        val layoutMetrics by remember(activeListIndex, mergedLyricsList, lineHeightPx, indicatorHeightPx, constraintLineHeightPx, itemGapPx, maxOffsetTopPadPx) {
            derivedStateOf {
                val map = HashMap<Int, Float>(mergedLyricsList.size)
                if (activeListIndex == -1 || mergedLyricsList.isEmpty()) {
                    return@derivedStateOf Triple(map, 0f, 0f)
                }
                map[activeListIndex] = 0f
                var currentY = 0f
                var totalAbove = 0.0
                for (i in activeListIndex - 1 downTo 0) {
                    val item = mergedLyricsList[i]
                    val below = mergedLyricsList[i + 1]
                    val measured = itemHeights[i]?.toFloat()
                    val height = measured ?: (if (item is LyricsListItem.Indicator) indicatorHeightPx else lineHeightPx)
                    val constraintHeight = measured ?: (if (item is LyricsListItem.Indicator) indicatorHeightPx else constraintLineHeightPx)
                    val gap = if ((below as? LyricsListItem.Line)?.entry?.isBackground == true || below is LyricsListItem.Indicator) 0f else itemGapPx
                    currentY -= (height + gap)
                    totalAbove += (constraintHeight + gap).toDouble()
                    map[i] = currentY
                }
                currentY = 0f
                var totalBelow = 0.0
                for (i in activeListIndex until mergedLyricsList.size - 1) {
                    val currentItem = mergedLyricsList[i]
                    val nextItem = mergedLyricsList[i + 1]
                    val measured = itemHeights[i]?.toFloat()
                    val height = measured ?: (if (currentItem is LyricsListItem.Indicator) indicatorHeightPx else lineHeightPx)
                    val constraintHeight = measured ?: (if (currentItem is LyricsListItem.Indicator) indicatorHeightPx else constraintLineHeightPx)
                    val gap = if ((nextItem as? LyricsListItem.Line)?.entry?.isBackground == true || nextItem is LyricsListItem.Indicator) 0f else itemGapPx
                    currentY += (height + gap)
                    totalBelow += (constraintHeight + gap).toDouble()
                    map[i + 1] = currentY
                }
                Triple(map, -totalBelow.toFloat(), maxOffsetTopPadPx + totalAbove.toFloat())
            }
        }
        val (positions, minOffset, maxOffset) = layoutMetrics

        // Clamp to real content bounds only. minOffset/maxOffset already use conservative height
        // fallbacks (constraintLineHeightPx) for items not yet measured; a large buffer here caused
        // effectively unbounded overscroll away from the lyrics.
        val scrollClampMin = minOf(minOffset, maxOffset)
        val scrollClampMax = maxOf(minOffset, maxOffset)
        // The drag handler below is only created once, so it has to read these fresh or it keeps the limits from before any line was measured.
        val latestClampMin by rememberUpdatedState(scrollClampMin)
        val latestClampMax by rememberUpdatedState(scrollClampMax)

        LaunchedEffect(scrollClampMin, scrollClampMax) {
            if (userManualOffset < scrollClampMin || userManualOffset > scrollClampMax) {
                userManualOffset = userManualOffset.coerceIn(scrollClampMin, scrollClampMax)
            }
        }

        LaunchedEffect(isAutoScrollEnabled, lines) {
            if (isAutoScrollEnabled) {
                val start = userManualOffset
                if (abs(start) < 1f) {
                    userManualOffset = 0f
                    return@LaunchedEffect
                }
                val anim = Animatable(start)
                var lastValue = start
                anim.animateTo(0f, tween((abs(start) / 4f).toInt().coerceIn(200, 600), easing = FastOutSlowInEasing)) {
                    userManualOffset += (value - lastValue)
                    lastValue = value
                }
                userManualOffset = 0f
            }
        }

        LaunchedEffect(showLyrics, listGeneration) {
            if (showLyrics && mergedLyricsList.isNotEmpty()) {
                isInitialLayout = true
                snapshotFlow { 
                    val windowStart = (activeListIndex - 8).coerceAtLeast(0)
                    val windowEnd = (activeListIndex + 12).coerceAtMost(mergedLyricsList.size - 1)
                    (windowStart..windowEnd).all { itemHeights.containsKey(it) } 
                }.first { it }
                isInitialLayout = false
            }
        }

        // When jumping significantly, we might want to reset isInitialLayout to prevent jumps
        LaunchedEffect(activeListIndex) {
            if (mergedLyricsList.isNotEmpty()) {
                val windowStart = (activeListIndex - 3).coerceAtLeast(0)
                val windowEnd = (activeListIndex + 3).coerceAtMost(mergedLyricsList.size - 1)
                val needsMeasurement = (windowStart..windowEnd).any { !itemHeights.containsKey(it) }
                if (needsMeasurement) {
                    isInitialLayout = true
                    snapshotFlow { 
                        (windowStart..windowEnd).all { itemHeights.containsKey(it) } 
                    }.first { it }
                    isInitialLayout = false
                }
            }
        }

        // Synced lyrics scroll as one continuous motion instead of jumping from line to line. When the
        // active line changes the layout shifts, and this offset absorbs that shift in the same frame so
        // nothing moves. A spring then follows a target that creeps most of the way to the next line.
        val passiveDrift = remember { mutableFloatStateOf(0f) }
        val driftSpeed = remember { floatArrayOf(0f) }
        LaunchedEffect(listGeneration) {
            flingJob?.cancel()
            passiveDrift.floatValue = 0f
            driftSpeed[0] = 0f
        }
        val seenAnchor = remember(mergedLyricsList) { intArrayOf(activeListIndex) }
        val seenPositions = remember(mergedLyricsList) { arrayOfNulls<Map<Int, Float>>(1) }
        if (seenAnchor[0] != activeListIndex) {
            // Seeks and a freshly opened view jump straight to their line instead of gliding there from the top.
            if (isSynced && !reanchoring && activeListIndex - seenAnchor[0] in 1..3) {
                passiveDrift.floatValue += seenPositions[0]?.get(activeListIndex) ?: 0f
            }
            seenAnchor[0] = activeListIndex
        }
        SideEffect { seenPositions[0] = positions }
        val latestPositions by rememberUpdatedState(positions)
        val driftTarget =
            remember(activeListIndex, mergedLyricsList) {
                resolveLyricsDriftTarget(mergedLyricsList, activeListIndex)
            }
        val latestDriftTarget by rememberUpdatedState(driftTarget)
        val edge = io.github.imaxray.arc.arc.LocalLyricsEdge.current
        if (edge != null && isSynced) {
            val latestAnchorY by rememberUpdatedState(anchorY)
            val latestIndex by rememberUpdatedState(activeListIndex)
            LaunchedEffect(edge, listGeneration) {
                var seenLine = -1
                var seenY = 0f
                snapshotFlow {
                    val index = latestIndex
                    val y = lyricsTop.floatValue + latestAnchorY + userManualOffset + passiveDrift.floatValue + (itemHeights[index] ?: 0) / 2f
                    Triple(index, y, activeLineIndices.isNotEmpty() && isAutoScrollEnabled)
                }.collect { (index, y, sung) ->
                    if (index == seenLine) edge.flowBy(y - seenY) else if (sung && seenLine != -1) edge.wave(y, LYRICS_EDGE_WAVE)
                    // while the list is held it shows no line of its own to swell beside
                    edge.followLine(y.takeIf { sung })
                    seenLine = index
                    seenY = y
                }
            }
            DisposableEffect(edge) { onDispose { edge.followLine(null) } }
        }
        LaunchedEffect(isSynced) {
            if (!isSynced) return@LaunchedEffect
            var last = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                val seconds = ((now - last) / 1_000_000_000f).coerceAtMost(0.05f)
                last = now
                // Suspend when user holds the list, or once settled while paused, instead of spinning every frame.
                if (!isAutoScrollEnabled) {
                    driftSpeed[0] = 0f
                    snapshotFlow { isAutoScrollEnabled }.first { it }
                    last = withFrameNanos { it }
                    continue
                }
                val target = latestDriftTarget
                val wanted =
                    if (target != null && !isSeeking) {
                        val (start, end, nextListIndex) = target
                        val position = currentPositionState + (currentSong?.song?.lyricsOffset ?: 0)
                        val progress = ((position - start).toFloat() / (end - start).coerceAtLeast(1L)).coerceIn(0f, 1f)
                        -LYRICS_DRIFT_SHARE * progress * (latestPositions[nextListIndex] ?: 0f)
                    } else {
                        0f
                    }
                val offset = passiveDrift.floatValue
                if (!isPlayerPlayingState.value && abs(wanted - offset) < 0.25f && abs(driftSpeed[0]) < 1f) {
                    passiveDrift.floatValue = wanted
                    driftSpeed[0] = 0f
                    val settledPos = currentPositionState
                    snapshotFlow {
                        isPlayerPlayingState.value ||
                            currentPositionState != settledPos ||
                            latestDriftTarget != target ||
                            abs(passiveDrift.floatValue - wanted) >= 0.25f
                    }.first { it }
                    last = withFrameNanos { it }
                    continue
                }
                driftSpeed[0] +=
                    (LYRICS_DRIFT_SPRING * LYRICS_DRIFT_SPRING * (wanted - offset) - 2f * LYRICS_DRIFT_SPRING * driftSpeed[0]) * seconds
                passiveDrift.floatValue = offset + driftSpeed[0] * seconds
            }
        }

        // Moves the layout's anchor to a line without anything moving on screen, so the only
        // animation left is the short trip from where that line already is. Without this the
        // lines and the scroll offset animate separately and the text whips back to the start.
        val reanchorTo = { lineIndex: Int ->
            flingJob?.cancel()
            if (mergedLyricsList.isNotEmpty()) {
                val listIdx = resolveActiveLyricsListIndex(mergedLyricsList, lineIndex)
                userManualOffset += positions[listIdx] ?: 0f
            }
            deferredCurrentLineIndex = lineIndex
            scrollTargetIndex = lineIndex
            reanchoring = true
            isAutoScrollEnabled = true
            scope.launch {
                repeat(3) { withFrameNanos { } }
                reanchoring = false
            }
        }

        val latestResyncLyrics by rememberUpdatedState(
            newValue = {
                flingJob?.cancel()
                val target = mainLineAt(lines, currentPositionState + (currentSong?.song?.lyricsOffset ?: 0))
                    .takeIf { it != -1 } ?: scrollTargetIndex
                if (target != -1) {
                    reanchorTo(target)
                }
                isAutoScrollEnabled = true
            },
        )

        LyricsTranslationHeader(
            status = translationStatus,
            modifier = Modifier.zIndex(1f).padding(top = 56.dp)
        )

        if (lyrics == LYRICS_NOT_FOUND) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(text = stringResource(R.string.lyrics_not_found), fontSize = 20.sp, color = MaterialTheme.colorScheme.secondary, modifier = Modifier.alpha(0.5f))
            }
        } else if (lyrics == null && (translationStatus is LyricsTranslationHelper.TranslationStatus.Idle || translationStatus is LyricsTranslationHelper.TranslationStatus.Error)) {
             Column(modifier = Modifier.padding(top = 100.dp)) {
                 ShimmerHost { repeat(10) { Box(contentAlignment = when (lyricsTextPosition) {
                     LyricsPosition.LEFT -> Alignment.CenterStart; LyricsPosition.CENTER -> Alignment.Center; else -> Alignment.CenterEnd
                 }, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp)) { TextPlaceholder() } } }
             }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .fadingEdge(top = if (short) LYRICS_SHORT_FADE_DP else LYRICS_FADE_TOP_DP, bottom = if (short) LYRICS_SHORT_FADE_DP else LYRICS_FADE_BOTTOM_DP)
                    .clipToBounds()
                    .nestedScroll(remember {
                        object : NestedScrollConnection {
                            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                                if (source == NestedScrollSource.UserInput) isAutoScrollEnabled = false
                                if (!isSelectionModeActive) lastPreviewTime = System.currentTimeMillis()
                                return super.onPostScroll(consumed, available, source)
                            }
                            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                                isAutoScrollEnabled = false
                                if (!isSelectionModeActive) lastPreviewTime = System.currentTimeMillis()
                                return super.onPostFling(consumed, available)
                            }
                        }
                    })
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                if (layingOut) continue
                                flingJob?.cancel()
                                velocityTracker.resetTracking()
                                isAutoScrollEnabled = false
                                lastPreviewTime = System.currentTimeMillis()
                                velocityTracker.addPosition(down.uptimeMillis, down.position)
                                verticalDrag(down.id) { change ->
                                    val next = (userManualOffset + change.positionChange().y).coerceIn(latestClampMin, latestClampMax)
                                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                                    // at either end the drag goes on to the player (pull down to close, up for the queue)
                                    if (next != userManualOffset) {
                                        userManualOffset = next
                                        change.consume()
                                    }
                                }
                                val velocity = velocityTracker.calculateVelocity().y
                                flingJob = scope.launch {
                                    AnimationState(initialValue = userManualOffset, initialVelocity = velocity).animateDecay(decayAnimSpec) {
                                        val clamped = value.coerceIn(latestClampMin, latestClampMax)
                                        userManualOffset = clamped
                                        if (value != clamped) cancelAnimation()
                                    }
                                }
                            }
                        }
                    }
            ) {
                val lyricsOffsetVal = (currentSong?.song?.lyricsOffset ?: 0).toLong()
                // the position changes every frame, so it is only read in draw blocks and derived states, never here
                val effectivePosition = { currentPositionState + lyricsOffsetVal }
                
                if (isLyricsProviderShown) {
                    val targetProviderBase = anchorY + (positions[0] ?: 0f) - with(density) { 32.dp.toPx() }
                    val animatedProviderBase =
                        if (!isSynced) {
                            animateFloatAsState(
                                targetValue = targetProviderBase,
                                animationSpec = if (isInitialLayout || !isAutoScrollEnabled || reanchoring) snap()
                                else tween(750, 0, FastOutSlowInEasing),
                                label = "lyricsProviderOffset",
                            )
                        } else {
                            null
                        }
                    val providerLink = LyricsProviderLinks[lyricsEntity.provider]
                    val providerName = LyricsProviderDisplayNames[lyricsEntity.provider] ?: lyricsEntity.provider
                    Text(
                        text = stringResource(R.string.lyrics_from_provider, listOfNotNull(providerName, providerLink).joinToString(" ")),
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), textAlign = TextAlign.Center,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .graphicsLayer { translationY = (if (reanchoring || isSynced) targetProviderBase else animatedProviderBase?.value ?: targetProviderBase) + userManualOffset + (if (isSynced) passiveDrift.floatValue else 0f) }
                            .then(if (providerLink != null) Modifier.clickable { uriHandler.openUri("https://$providerLink") } else Modifier)
                            .padding(horizontal = 24.dp, vertical = 4.dp)
                    )
                }

                mergedLyricsList.forEachIndexed { listIndex, listItem ->
                    // a new list gets fresh items, so every line measures itself again (an equal line kept its old height)
                    key(listGeneration, listItem) {
                        val distance = abs(listIndex - activeListIndex)
                        val targetOffset = anchorY + positions.getOrDefault(listIndex, (listIndex - activeListIndex) * lineHeightPx)
                        val frozenOffset = remember { mutableFloatStateOf(targetOffset) }
                        if (isAutoScrollEnabled || isInitialLayout) frozenOffset.floatValue = targetOffset
                        val animatedOffset =
                            if (!isSynced) {
                                animateFloatAsState(
                                    targetValue = if (isAutoScrollEnabled) targetOffset else frozenOffset.floatValue,
                                    animationSpec = if (isInitialLayout || !isAutoScrollEnabled || reanchoring) snap()
                                    else tween(750, (distance * LYRICS_STAGGER_DELAY_PER_DISTANCE).coerceAtMost(LYRICS_STAGGER_DELAY_MAX_MS), FastOutSlowInEasing),
                                    label = "lyricStaggeredOffset_$listIndex",
                                )
                            } else {
                                null
                            }

                        Box(
                            modifier = Modifier.fillMaxWidth().layout { m, c -> 
                                val p = m.measure(c.copy(maxHeight = Constraints.Infinity))
                                layout(p.width, 0) { p.place(0, 0) }
                            }.graphicsLayer {
                                // a layer translation, not offset: the slow drift would step a whole pixel every few frames
                                val base =
                                    when {
                                        reanchoring -> targetOffset
                                        isSynced -> if (isAutoScrollEnabled || isInitialLayout) targetOffset else frozenOffset.floatValue
                                        else -> animatedOffset?.value ?: targetOffset
                                    }
                                translationY = base + userManualOffset + (if (isSynced) passiveDrift.floatValue else 0f)
                            }
                        ) {
                            when (listItem) {
                                is LyricsListItem.Indicator -> {
                                    val visible by remember(listItem, lyricsOffsetVal) {
                                        derivedStateOf {
                                            isAutoScrollEnabled && effectivePosition() in listItem.gapStartMs..(listItem.gapEndMs - 650L)
                                        }
                                    }
                                    IntervalIndicator(listItem.gapStartMs, listItem.gapEndMs - 650L, effectivePosition, visible, expressiveAccent,
                                        Modifier.fillMaxWidth().onSizeChanged { itemHeights[listIndex] = it.height }.padding(horizontal = 24.dp).wrapContentWidth(Alignment.CenterHorizontally))
                                }
                                is LyricsListItem.Line -> {
                                    val index = listItem.index
                                    val item = listItem.entry
                                    val isActiveLine = activeLineIndices.contains(index)
                                    val pairedMainLineIndex = if (item.isBackground) (index - 1 downTo 0).firstOrNull { lines.getOrNull(it)?.isBackground == false } ?: -1 else -1
                                    
                                    val gapStart = if (item.isBackground && pairedMainLineIndex != -1) lines[pairedMainLineIndex].time else null
                                    val isInGapWithMain by remember(gapStart, item.time, lyricsOffsetVal) {
                                        derivedStateOf { gapStart != null && effectivePosition() in gapStart..item.time }
                                    }
                                    
                                    // Once shown, an ad-lib stays until its line is a few lines back, by then off screen,
                                    // so it never leaves a hole or pulls the lines under it up mid-song.
                                    val bgVisible = item.isBackground && (!isSynced || activeLineIndices.contains(pairedMainLineIndex) || activeLineIndices.contains(index) || isInGapWithMain)
                                    
                                    LyricsLine(
                                        index = index,
                                        // an ad-lib sits on the same side as the line it belongs to
                                        item = if (item.isBackground && item.agent == null && pairedMainLineIndex >= 0) item.copy(agent = lines[pairedMainLineIndex].agent) else item,
                                        isSynced = isSynced,
                                        isActiveLine = isActiveLine,
                                        bgVisible = bgVisible, isSelected = selectedIndices.contains(index),
                                        isSelectionModeActive = isSelectionModeActive, position = { currentPositionState },
                                        lyricsOffset = (currentSong?.song?.lyricsOffset ?: 0).toLong(),
                                        playerConnection = playerConnection, lyricsTextSize = 36f, lyricsLineSpacing = 1.3f,
                                        expressiveAccent = expressiveAccent, lyricsTextPosition = lyricsTextPosition,
                                        respectAgentPositioning = respectAgentPositioning, isAutoScrollEnabled = isAutoScrollEnabled,
                                        displayedCurrentLineIndex = deferredCurrentLineIndex, romanizeAsMain = romanizeAsMain,
                                        enabledLanguages = enabledLanguages, romanizeLyrics = currentSong?.romanizeLyrics != false,
                                        onSizeChanged = { itemHeights[listIndex] = it },
                                        onClick = {
                                            if (isSelectionModeActive) {
                                                if (selectedIndices.contains(index)) {
                                                    selectedIndices.remove(index)
                                                    if (selectedIndices.isEmpty()) isSelectionModeActive = false
                                                } else if (selectedIndices.size < maxSelectionLimit) selectedIndices.add(index)
                                                else showMaxSelectionToast = true
                                            } else if (changeLyrics && !isGuest) {
                                                if (item.time < playerConnection.player.duration + 30000L) {
                                                    playerConnection.seekTo((item.time - (currentSong?.song?.lyricsOffset ?: 0)).coerceAtLeast(0))
                                                }
                                                reanchorTo(index)
                                                lastPreviewTime = 0L
                                            }
                                        },
                                        onLongClick = {
                                            if (!isSelectionModeActive) {
                                                isSelectionModeActive = true
                                                selectedIndices.add(index)
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        io.github.imaxray.arc.arc.ShoutBalloons(
            trigger = activeLineIndices.firstOrNull { lines.getOrNull(it)?.isShout == true } ?: -1,
        )

        LyricsActionOverlay(
            modifier = Modifier.align(Alignment.BottomCenter),
            isAutoScrollEnabled = isAutoScrollEnabled, isSynced = isSynced,
            isSelectionModeActive = isSelectionModeActive, anySelected = selectedIndices.isNotEmpty(),
            onSyncClick = latestResyncLyrics,
            onCancelSelection = { isSelectionModeActive = false; selectedIndices.clear() },
            onShareSelection = {
                val text = selectedIndices.sorted().mapNotNull { lines.getOrNull(it)?.text }.joinToString("\n")
                if (text.isNotBlank()) {
                    shareDialogData = Triple(text, mediaMetadata?.title ?: "", mediaMetadata?.artists?.joinToString { it.name } ?: "")
                    showShareDialog = true
                }
                isSelectionModeActive = false; selectedIndices.clear()
            }
        )
    }

    if (showProgressDialog) {
        BasicAlertDialog(onDismissRequest = {}) {
            Card(shape = MaterialTheme.shapes.medium, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Box(Modifier.padding(32.dp)) { Text(stringResource(R.string.generating_image) + "\n" + stringResource(R.string.please_wait)) }
            }
        }
    }

    if (showShareDialog && shareDialogData != null) {
        val (txt, title, arts) = shareDialogData!!
        LyricsShareDialog(
            txt = txt, title = title, arts = arts, songId = mediaMetadata?.id ?: "",
            onDismiss = { showShareDialog = false },
            onShareAsImage = {
                showShareDialog = false
                showColorPickerDialog = true
            }
        )
    }

    if (showColorPickerDialog && shareDialogData != null) {
        val (txt, title, arts) = shareDialogData!!
        LyricsColorPickerDialog(
            txt = txt, title = title, arts = arts, thumbnailUrl = mediaMetadata?.thumbnailUrl,
            lyricsTextPosition = lyricsTextPosition,
            onDismiss = { showColorPickerDialog = false },
            onShare = { bgColor, textColor, secTextColor, style ->
                showColorPickerDialog = false
                showProgressDialog = true
                scope.launch {
                    try {
                        val image = ComposeToImage.createLyricsImage(
                            context, mediaMetadata?.thumbnailUrl, title, arts, txt,
                            (configuration.screenWidthDp * density.density).toInt(),
                            (configuration.screenHeightDp * density.density).toInt(),
                            bgColor.toArgb(),
                            when(style) {
                                LyricsBackgroundStyle.SOLID -> LyricsBackgroundStyle.SOLID
                                LyricsBackgroundStyle.BLUR -> LyricsBackgroundStyle.BLUR
                                LyricsBackgroundStyle.GRADIENT -> LyricsBackgroundStyle.GRADIENT
                            },
                            textColor.toArgb(), secTextColor.toArgb(),
                            when (lyricsTextPosition) {
                                LyricsPosition.LEFT -> Layout.Alignment.ALIGN_NORMAL
                                LyricsPosition.CENTER -> Layout.Alignment.ALIGN_CENTER
                                else -> Layout.Alignment.ALIGN_OPPOSITE
                            }
                        )
                        val uri = ComposeToImage.saveBitmapAsFile(context, image, "lyrics_${System.currentTimeMillis()}")
                        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                            type = "image/png"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }, context.getString(R.string.share_lyrics)))
                    } catch (e: Exception) {
                        Toast.makeText(context, context.getString(R.string.failed_to_create_image, e.message), Toast.LENGTH_SHORT).show()
                    } finally {
                        showProgressDialog = false
                    }
                }
            }
        )
    }
}

private const val LYRICS_JUMP_MS = 1500L

/** The last main (not ad-lib) line that has started by [position], or -1 before the first one. */
private fun mainLineAt(lines: List<LyricsEntry>, position: Long) =
    lines.indexOfLast { !it.isBackground && it.time <= position }
