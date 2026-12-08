package com.iduanju.jiebudiao.music

import androidx.lifecycle.viewModelScope

import android.app.Activity
import android.os.Build
import androidx.activity.compose.PredictiveBackHandler
import androidx.core.view.WindowCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.input.pointer.util.VelocityTracker
import com.iduanju.jiebudiao.ui.components.DesignTokens
import com.iduanju.jiebudiao.ui.components.BlurredCover
import com.iduanju.jiebudiao.ui.components.DoodleCrayonWave
import com.iduanju.jiebudiao.ui.components.DoodleSparkle
import com.iduanju.jiebudiao.ui.components.LocalAnimatedVisibilityScope
import com.iduanju.jiebudiao.ui.components.LocalReduceMotion
import com.iduanju.jiebudiao.ui.components.Motion
import com.iduanju.jiebudiao.ui.components.continuitySharedBounds
import com.iduanju.jiebudiao.ui.components.continuitySharedElement
import com.iduanju.jiebudiao.ui.components.ymDashedRim
import com.iduanju.jiebudiao.ui.components.ymDockSurface
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.iduanju.jiebudiao.IdjApp
import com.iduanju.jiebudiao.ui.LocalNavigate
import com.iduanju.jiebudiao.ui.components.LocalLayoutMetrics
import com.iduanju.jiebudiao.ui.home.rootBottomInset
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

// ── Full-Screen Now Playing Overlay (Phone DreamField + Tablet 33⅓ rpm Vinyl) ───────────────────────

@Composable
fun MusicNowPlayingOverlay(
    onDismissDragProgress: (Float) -> Unit = {},
) {
    val player = IdjApp.instance.musicPlayer
    val store = IdjApp.instance.musicStore
    val track = player.currentTrack
    val metrics = LocalLayoutMetrics.current
    val reduceMotion = LocalReduceMotion.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    var showLyricsOnly by remember { mutableStateOf(false) }
    var showTrans by remember { mutableStateOf(true) }
    var showRoma by remember { mutableStateOf(false) }
    var showSignal by remember { mutableStateOf(false) }
    var showEffects by remember { mutableStateOf(false) }
    var showAlts by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    val altsVm: MusicAltsViewModel = androidx.lifecycle.viewmodel.compose.viewModel(key = "music-alts")
    val alts = altsVm.alts
    val loadingAlts = altsVm.loadingAlts

    val dragOffsetY = remember { Animatable(0f) }
    val predictiveBackProgress = remember { Animatable(0f) }
    val dismissThresholdPx = with(density) { 280.dp.toPx() }.coerceAtLeast(1f)

    val visible = player.showFullPlayer && track != null
    val visibleState = remember { MutableTransitionState(false) }
    visibleState.targetState = visible

    // Keep top status bar & bottom navigation bar fully covered and crisp-white over the dark music canvas,
    // even when the device is in Light Theme or uses 3-button navigation.
    val ctx = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.DisposableEffect(visible, ctx) {
        val window = (ctx as? Activity)?.window
        val ctrl = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        val prevLightStatus = ctrl?.isAppearanceLightStatusBars
        val prevLightNav = ctrl?.isAppearanceLightNavigationBars
        val prevContrast = if (Build.VERSION.SDK_INT >= 29) window?.isNavigationBarContrastEnforced else null
        if (visible && window != null && ctrl != null) {
            ctrl.isAppearanceLightStatusBars = false
            ctrl.isAppearanceLightNavigationBars = false
            if (Build.VERSION.SDK_INT >= 29) {
                window.isNavigationBarContrastEnforced = false
            }
        }
        onDispose {
            if (visible && window != null && ctrl != null) {
                if (prevLightStatus != null) ctrl.isAppearanceLightStatusBars = prevLightStatus
                if (prevLightNav != null) ctrl.isAppearanceLightNavigationBars = prevLightNav
                if (Build.VERSION.SDK_INT >= 29 && prevContrast != null) {
                    window.isNavigationBarContrastEnforced = prevContrast
                }
            }
        }
    }

    // Continuous combined progress across drag & predictive back; drives RootScreen backdrop smoothly on every frame.
    val currentCombinedProgress by remember {
        derivedStateOf {
            maxOf((dragOffsetY.value / dismissThresholdPx).coerceIn(0f, 1f), predictiveBackProgress.value)
        }
    }
    LaunchedEffect(currentCombinedProgress) {
        onDismissDragProgress(currentCombinedProgress)
    }
    // Reset drag/back state only after the exit transition finishes (or before a fresh open), never before closing.
    LaunchedEffect(visibleState.currentState, visibleState.targetState) {
        if (!visibleState.currentState && !visibleState.targetState) {
            dragOffsetY.snapTo(0f)
            predictiveBackProgress.snapTo(0f)
            onDismissDragProgress(0f)
        }
    }

    // System predictive back drives the exact same 1:1 scale-down (to 0.82f) and underlying page restore.
    PredictiveBackHandler(enabled = visible) { progressFlow ->
        try {
            progressFlow.collect { event ->
                predictiveBackProgress.snapTo(event.progress.coerceIn(0f, 1f))
            }
            // Do NOT snap back to 0 before closing; let exit transition continue from the current frame.
            player.showFullPlayer = false
        } catch (_: kotlinx.coroutines.CancellationException) {
            predictiveBackProgress.animateTo(0f, spring(dampingRatio = 0.82f, stiffness = 420f))
        }
    }

    // The shared bounds own the expand/collapse geometry. The layer below only follows gestures.
    AnimatedVisibility(
        visibleState = visibleState,
        modifier = Modifier.fillMaxSize().zIndex(50f),
        enter = fadeIn(tween(if (reduceMotion) Motion.REDUCED_FADE else Motion.SHORT, easing = Motion.ContinuityEase)),
        exit = Motion.outgoingFade(Motion.EXPAND_FULL, reduceMotion),
    ) {
        if (track == null) return@AnimatedVisibility
        val isWide = metrics.widthDp >= 720
        val fav = store.isFavorite(track)
        val dragProgress = currentCombinedProgress
        val cornerDp = if (reduceMotion) 0.dp else (28.dp * dragProgress)

        CompositionLocalProvider(LocalAnimatedVisibilityScope provides this) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        if (!reduceMotion) {
                            val s = 1f - 0.18f * dragProgress // scales smoothly to 0.82f
                            scaleX = s
                            scaleY = s
                            translationY = dragOffsetY.value + (predictiveBackProgress.value * dismissThresholdPx * 0.28f)
                            shape = RoundedCornerShape(cornerDp)
                            clip = cornerDp > 0.dp
                        }
                    }
                    .continuitySharedBounds("music-container-${track.id}")
                    .background(Color(0xFF0A0A0E)) // Opaque panel: never leaks underlying text
                    .nowPlayingDragDismiss(track.id, reduceMotion, dragOffsetY, scope, dismissThresholdPx) { player.showFullPlayer = false },
            ) {
                YMDreamField(coverURL = track.coverURL, isPlaying = player.isPlaying, dimForLyrics = !isWide && showLyricsOnly)

            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            ) {
                // Top Bar
                NowPlayingTopBar(
                    player = player,
                    track = track,
                    onClose = { player.showFullPlayer = false },
                    onOpenSignal = { showSignal = true },
                    onOpenEffects = { showEffects = true },
                )
                if (isWide) {
                    NowPlayingWideContent(
                        track = track,
                        player = player,
                        store = store,
                        fav = fav,
                        showTrans = showTrans,
                        showRoma = showRoma,
                        onToggleTrans = { showTrans = !showTrans },
                        onToggleRoma = { showRoma = !showRoma },
                        onOpenAlts = {
                            showAlts = true
                            altsVm.load { MusicProviderHub.findAlternatives(track, store.nasTracks, store.cookieMap()) }
                        },
                        onOpenQueue = { showQueue = true },
                        onOpenSleep = { showSleep = true },
                    )
                } else {
                    NowPlayingPortraitContent(
                        track = track,
                        player = player,
                        store = store,
                        fav = fav,
                        showLyricsOnly = showLyricsOnly,
                        showTrans = showTrans,
                        showRoma = showRoma,
                        onToggleTrans = { showTrans = !showTrans },
                        onToggleRoma = { showRoma = !showRoma },
                        onShowLyrics = { showLyricsOnly = true },
                        onHideLyrics = { showLyricsOnly = false },
                        onToggleLyrics = { showLyricsOnly = !showLyricsOnly },
                        onOpenAlts = {
                            showAlts = true
                            altsVm.load { MusicProviderHub.findAlternatives(track, store.nasTracks, store.cookieMap()) }
                        },
                        onOpenQueue = { showQueue = true },
                        onOpenSleep = { showSleep = true },
                    )
                }
            }
        }
        }

        // Audio Quality Switcher & Signal Path Dialog
        if (showSignal) {
            NowPlayingSignalDialog(
                player = player,
                store = store,
                track = track,
                onDismiss = { showSignal = false },
                onOpenEffects = { showSignal = false; showEffects = true },
            )
        }

        if (showEffects) {
            MusicEffectsDialog(
                fxStore = player.fxStore,
                routeInfo = player.audioRoute.info,
                onDismiss = { showEffects = false },
            )
        }

        // Alternatives / Switch Source Dialog
        if (showAlts) {
            NowPlayingAltsDialog(
                player = player,
                store = store,
                track = track,
                alts = alts,
                loadingAlts = loadingAlts,
                onDismiss = { showAlts = false },
            )
        }

        // Queue Dialog (supports swipe-left to remove any track smoothly)
        if (showQueue) {
            NowPlayingQueueDialog(player = player, onDismiss = { showQueue = false })
        }

        // Sleep Timer Dialog
        if (showSleep) {
            NowPlayingSleepDialog(player = player, onDismiss = { showSleep = false })
        }
    }
}
