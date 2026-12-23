package com.example.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.WindowManager
import androidx.annotation.OptIn
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeMute
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import com.example.ui.theme.LocalThemeColor
import com.example.ui.theme.MazzardFontFamily
import com.example.ui.theme.PureWhite
import com.example.util.PipManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

private fun Context.findActivity(): Activity? {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

private enum class GestureAction {
    NONE,
    HORIZONTAL_SEEK,
    VERTICAL_BRIGHTNESS,
    VERTICAL_VOLUME
}

/**
 * Premium custom Compose controller overlay for ExoPlayer direct stream playback.
 * Features:
 * - Picture-in-Picture (PiP) support with auto-enter on Android 12+ and dedicated PiP button
 * - Swipe-to-adjust-brightness (left half vertical swipe) with visual HUD
 * - Swipe-to-adjust-volume (right half vertical swipe) with visual HUD
 * - Swipe-to-seek / Scrub preview (horizontal swipe) with real-time delta HUD
 * - Double-tap left/right to seek 10s with animated visual ripples
 * - Tap-to-seek on timeline slider
 * - Lock Screen toggle (prevents accidental touches in landscape)
 * - Playback Speed selector (0.5x to 2.0x)
 * - Aspect Ratio toggle (Fit, Zoom/Crop, Stretch)
 * - Auto-hide controls with smooth alpha transitions
 */
@OptIn(UnstableApi::class)
@Composable
fun NativePlayerOverlay(
    player: ExoPlayer,
    animeTitle: String,
    episodeSubtitle: String,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    onResizeModeChange: ((Int) -> Unit)? = null,
    currentResizeMode: Int = AspectRatioFrameLayout.RESIZE_MODE_FIT
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val themeColor = LocalThemeColor.current
    val coroutineScope = rememberCoroutineScope()
    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }

    val isInPipMode by PipManager.isInPipMode.collectAsState()

    var isPlaying by remember { mutableStateOf(player.isPlaying) }
    var isBuffering by remember { mutableStateOf(player.playbackState == Player.STATE_BUFFERING) }
    var currentPositionMs by remember { mutableLongStateOf(player.currentPosition) }
    var durationMs by remember { mutableLongStateOf(player.duration.coerceAtLeast(0L)) }
    var bufferedPositionMs by remember { mutableLongStateOf(player.bufferedPosition) }

    var controlsVisible by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var showSubtitleDialog by remember { mutableStateOf(false) }
    var selectedQualityLabel by remember { mutableStateOf("Auto") }
    var selectedSubtitleLabel by remember { mutableStateOf("Off") }
    var currentSpeed by remember { mutableFloatStateOf(player.playbackParameters.speed) }

    // Double-tap seek animation states
    var doubleTapSeekLeftCount by remember { mutableIntStateOf(0) }
    var doubleTapSeekRightCount by remember { mutableIntStateOf(0) }
    var showLeftSeekOverlay by remember { mutableStateOf(false) }
    var showRightSeekOverlay by remember { mutableStateOf(false) }

    // User scrubbing state (Slider)
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableLongStateOf(0L) }

    // Swipe Gesture HUD states
    var showBrightnessHud by remember { mutableStateOf(false) }
    var brightnessPercent by remember { mutableIntStateOf(50) }

    var showVolumeHud by remember { mutableStateOf(false) }
    var volumePercent by remember { mutableIntStateOf(50) }

    var showSeekHud by remember { mutableStateOf(false) }
    var seekDeltaSeconds by remember { mutableLongStateOf(0L) }
    var targetSeekPositionMs by remember { mutableLongStateOf(0L) }

    // Haptic feedback helper
    val triggerHaptic = remember(context) {
        {
            try {
                val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                if (vibrator != null && vibrator.hasVibrator()) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        vibrator.vibrate(VibrationEffect.createOneShot(18, VibrationEffect.DEFAULT_AMPLITUDE))
                    } else {
                        @Suppress("DEPRECATION")
                        vibrator.vibrate(18)
                    }
                }
            } catch (_: Exception) {}
        }
    }

    // Auto-enter PiP on Android 12+ while video is playing
    DisposableEffect(activity, isPlaying) {
        PipManager.setAutoEnterEnabled(activity, isPlaying)
        onDispose {
            PipManager.setAutoEnterEnabled(activity, false)
        }
    }

    // Observe player playback events
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    durationMs = player.duration.coerceAtLeast(0L)
                }
            }
            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                currentSpeed = playbackParameters.speed
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
        }
    }

    // Position polling loop
    LaunchedEffect(isPlaying, isScrubbing) {
        while (true) {
            if (!isScrubbing) {
                currentPositionMs = player.currentPosition.coerceAtLeast(0L)
                durationMs = player.duration.coerceAtLeast(0L)
                bufferedPositionMs = player.bufferedPosition.coerceAtLeast(0L)
            }
            delay(250)
        }
    }

    // Auto-hide controls timer
    LaunchedEffect(controlsVisible, isPlaying, isScrubbing, isLocked, showBrightnessHud, showVolumeHud, showSeekHud) {
        if (controlsVisible && isPlaying && !isScrubbing && !isLocked && !showBrightnessHud && !showVolumeHud && !showSeekHud) {
            delay(4000)
            controlsVisible = false
        }
    }

    // Dismiss double-tap seek overlays
    LaunchedEffect(doubleTapSeekLeftCount) {
        if (doubleTapSeekLeftCount > 0) {
            showLeftSeekOverlay = true
            delay(700)
            showLeftSeekOverlay = false
            doubleTapSeekLeftCount = 0
        }
    }

    LaunchedEffect(doubleTapSeekRightCount) {
        if (doubleTapSeekRightCount > 0) {
            showRightSeekOverlay = true
            delay(700)
            showRightSeekOverlay = false
            doubleTapSeekRightCount = 0
        }
    }

    // When in PiP mode, completely hide all controls and HUDs for borderless playback
    if (isInPipMode) {
        return
    }

    val density = LocalDensity.current

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(isLocked, durationMs) {
                val touchSlopPx = with(density) { 16.dp.toPx() }

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val startOffset = down.position
                    val startTime = System.currentTimeMillis()

                    var initialBrightness = activity?.window?.attributes?.screenBrightness ?: -1f
                    if (initialBrightness < 0f) initialBrightness = 0.5f

                    val maxVol = audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15
                    val initialVol = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 7
                    val startVideoPos = player.currentPosition

                    var currentGesture = GestureAction.NONE
                    var isDragActive = false
                    var totalDragX = 0f
                    var totalDragY = 0f

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break

                        if (!change.pressed) {
                            // Touch released (UP)
                            if (isDragActive) {
                                if (currentGesture == GestureAction.HORIZONTAL_SEEK) {
                                    triggerHaptic()
                                    player.seekTo(targetSeekPositionMs)
                                    currentPositionMs = targetSeekPositionMs
                                }
                                coroutineScope.launch {
                                    delay(900)
                                    showBrightnessHud = false
                                    showVolumeHud = false
                                    showSeekHud = false
                                }
                            } else {
                                // TAP or DOUBLE TAP detection
                                val pressDuration = System.currentTimeMillis() - startTime
                                if (pressDuration < 300) {
                                    triggerHaptic()
                                    controlsVisible = !controlsVisible
                                }
                            }
                            break
                        }

                        val posChange = change.positionChange()
                        totalDragX += posChange.x
                        totalDragY += posChange.y

                        if (!isLocked && !isDragActive && (abs(totalDragX) > touchSlopPx || abs(totalDragY) > touchSlopPx)) {
                            isDragActive = true
                            currentGesture = if (abs(totalDragX) > abs(totalDragY)) {
                                GestureAction.HORIZONTAL_SEEK
                            } else {
                                if (startOffset.x < size.width * 0.5f) {
                                    GestureAction.VERTICAL_BRIGHTNESS
                                } else {
                                    GestureAction.VERTICAL_VOLUME
                                }
                            }
                        }

                        if (isDragActive && !isLocked) {
                            change.consume()
                            when (currentGesture) {
                                GestureAction.VERTICAL_BRIGHTNESS -> {
                                    // Swipe up increases brightness; swipe down decreases
                                    val deltaRatio = -totalDragY / size.height.toFloat()
                                    val newBrightness = (initialBrightness + deltaRatio * 1.5f).coerceIn(0.01f, 1.0f)
                                    activity?.let { act ->
                                        val lp = act.window.attributes
                                        lp.screenBrightness = newBrightness
                                        act.window.attributes = lp
                                    }
                                    brightnessPercent = (newBrightness * 100).toInt()
                                    showBrightnessHud = true
                                    showVolumeHud = false
                                    showSeekHud = false
                                }
                                GestureAction.VERTICAL_VOLUME -> {
                                    // Swipe up increases volume; swipe down decreases
                                    val deltaRatio = -totalDragY / size.height.toFloat()
                                    val volDelta = (deltaRatio * maxVol.toFloat() * 1.5f).toInt()
                                    val newVol = (initialVol + volDelta).coerceIn(0, maxVol)
                                    audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, newVol, 0)
                                    volumePercent = ((newVol.toFloat() / maxVol.toFloat()) * 100).toInt()
                                    showVolumeHud = true
                                    showBrightnessHud = false
                                    showSeekHud = false
                                }
                                GestureAction.HORIZONTAL_SEEK -> {
                                    // Horizontal drag scrubs video position (full screen = 90 seconds delta)
                                    val deltaRatio = totalDragX / size.width.toFloat()
                                    val deltaSec = (deltaRatio * 90f).toLong()
                                    seekDeltaSeconds = deltaSec
                                    val totalDur = if (durationMs > 0) durationMs else 1L
                                    targetSeekPositionMs = (startVideoPos + (deltaSec * 1000L)).coerceIn(0L, totalDur)
                                    showSeekHud = true
                                    showBrightnessHud = false
                                    showVolumeHud = false
                                }
                                GestureAction.NONE -> Unit
                            }
                        }
                    }
                }
            }
    ) {
        // ==========================================
        // 1. DOUBLE-TAP SEEK ANIMATION OVERLAYS
        // ==========================================
        AnimatedVisibility(
            visible = showLeftSeekOverlay,
            enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.8f),
            exit = fadeOut(tween(250)),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 36.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.65f))
                    .border(1.dp, Color.White.copy(alpha = 0.2f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Filled.Replay10,
                        contentDescription = "Rewind",
                        tint = PureWhite,
                        modifier = Modifier.size(32.dp)
                    )
                    Text(
                        text = "-${doubleTapSeekLeftCount}s",
                        color = PureWhite,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MazzardFontFamily
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = showRightSeekOverlay,
            enter = fadeIn(tween(150)) + scaleIn(initialScale = 0.8f),
            exit = fadeOut(tween(250)),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 36.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.65f))
                    .border(1.dp, Color.White.copy(alpha = 0.2f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Filled.Forward10,
                        contentDescription = "Forward",
                        tint = PureWhite,
                        modifier = Modifier.size(32.dp)
                    )
                    Text(
                        text = "+${doubleTapSeekRightCount}s",
                        color = PureWhite,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = MazzardFontFamily
                    )
                }
            }
        }

        // ==========================================
        // 2. HORIZONTAL SWIPE SEEK HUD
        // ==========================================
        AnimatedVisibility(
            visible = showSeekHud,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(150)),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color.Black.copy(alpha = 0.85f),
                border = androidx.compose.foundation.BorderStroke(1.dp, themeColor.copy(alpha = 0.5f))
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val sign = if (seekDeltaSeconds >= 0) "+$seekDeltaSeconds" else "$seekDeltaSeconds"
                    Text(
                        text = "${sign}s",
                        color = themeColor,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = MazzardFontFamily
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${formatDuration(targetSeekPositionMs)} / ${formatDuration(durationMs)}",
                        color = PureWhite,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = MazzardFontFamily
                    )
                }
            }
        }

        // ==========================================
        // 3. BRIGHTNESS & VOLUME VERTICAL HUDs
        // ==========================================
        AnimatedVisibility(
            visible = showBrightnessHud,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(150)),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 28.dp)
        ) {
            GestureStatusHud(
                icon = when {
                    brightnessPercent > 60 -> Icons.Filled.BrightnessHigh
                    brightnessPercent > 25 -> Icons.Filled.BrightnessMedium
                    else -> Icons.Filled.BrightnessLow
                },
                label = "Brightness",
                percent = brightnessPercent,
                themeColor = themeColor
            )
        }

        AnimatedVisibility(
            visible = showVolumeHud,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(150)),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 28.dp)
        ) {
            GestureStatusHud(
                icon = when {
                    volumePercent > 50 -> Icons.AutoMirrored.Filled.VolumeUp
                    volumePercent > 0 -> Icons.AutoMirrored.Filled.VolumeDown
                    else -> Icons.AutoMirrored.Filled.VolumeMute
                },
                label = "Volume",
                percent = volumePercent,
                themeColor = themeColor
            )
        }

        // ==========================================
        // 4. BUFFERING OVERLAY
        // ==========================================
        if (isBuffering && !showSeekHud && !showBrightnessHud && !showVolumeHud) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(64.dp)
                    .background(Color.Black.copy(alpha = 0.55f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    color = themeColor,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(36.dp)
                )
            }
        }

        // ==========================================
        // 5. LOCKED CONTROLS OVERLAY (When locked)
        // ==========================================
        if (isLocked) {
            AnimatedVisibility(
                visible = controlsVisible,
                enter = fadeIn(tween(200)),
                exit = fadeOut(tween(200)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color.Black.copy(alpha = 0.78f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, themeColor.copy(alpha = 0.7f)),
                    modifier = Modifier.clickable {
                        triggerHaptic()
                        isLocked = false
                        controlsVisible = true
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = "Unlock Controls",
                            tint = themeColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Tap to Unlock",
                            color = PureWhite,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MazzardFontFamily
                        )
                    }
                }
            }
            return@Box
        }

        // ==========================================
        // 6. MAIN CONTROLS OVERLAY (Fade in / out)
        // ==========================================
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(200)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.80f),
                                Color.Black.copy(alpha = 0.28f),
                                Color.Black.copy(alpha = 0.28f),
                                Color.Black.copy(alpha = 0.86f)
                            )
                        )
                    )
            ) {
                // TOP BAR
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isFullscreen) {
                        IconButton(
                            onClick = {
                                triggerHaptic()
                                onToggleFullscreen()
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Exit Fullscreen",
                                tint = PureWhite
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = animeTitle,
                            color = PureWhite,
                            fontSize = if (isFullscreen) 15.sp else 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = MazzardFontFamily,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = episodeSubtitle,
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = if (isFullscreen) 12.sp else 11.sp,
                            fontFamily = MazzardFontFamily,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Aspect Ratio Toggle (Fit -> Zoom -> Fill)
                    if (onResizeModeChange != null) {
                        val aspectLabel = when (currentResizeMode) {
                            AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "Zoom"
                            AspectRatioFrameLayout.RESIZE_MODE_FILL -> "Stretch"
                            else -> "Fit"
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color.White.copy(alpha = 0.14f),
                            modifier = Modifier
                                .padding(end = 6.dp)
                                .clickable {
                                    triggerHaptic()
                                    val nextMode = when (currentResizeMode) {
                                        AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                        AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                                        else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                                    }
                                    onResizeModeChange(nextMode)
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AspectRatio,
                                    contentDescription = "Aspect Ratio",
                                    tint = PureWhite,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = aspectLabel,
                                    color = PureWhite,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = MazzardFontFamily
                                )
                            }
                        }
                    }

                    // Lock Button
                    IconButton(
                        onClick = {
                            triggerHaptic()
                            isLocked = true
                            controlsVisible = true
                        },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.LockOpen,
                            contentDescription = "Lock Controls",
                            tint = PureWhite,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }

                // ==========================================
                // CENTER CONTROLS: -10s | PLAY/PAUSE | +10s
                // ==========================================
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(32.dp)
                ) {
                    IconButton(
                        onClick = {
                            triggerHaptic()
                            val target = (player.currentPosition - 10000L).coerceAtLeast(0L)
                            player.seekTo(target)
                            currentPositionMs = target
                            doubleTapSeekLeftCount = 10
                        },
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Replay10,
                            contentDescription = "Rewind 10s",
                            tint = PureWhite,
                            modifier = Modifier.size(30.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(themeColor.copy(alpha = 0.90f))
                            .clickable {
                                triggerHaptic()
                                if (player.isPlaying) {
                                    player.pause()
                                } else {
                                    player.play()
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = com.example.ui.theme.LocalOnThemeColor.current,
                            modifier = Modifier.size(32.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            triggerHaptic()
                            val total = player.duration.coerceAtLeast(0L)
                            val target = (player.currentPosition + 10000L).coerceAtMost(if (total > 0) total else Long.MAX_VALUE)
                            player.seekTo(target)
                            currentPositionMs = target
                            doubleTapSeekRightCount = 10
                        },
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Forward10,
                            contentDescription = "Forward 10s",
                            tint = PureWhite,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }

                // ==========================================
                // SKIP INTRO BUTTON (Bottom-End above timeline)
                // ==========================================
                val isIntroWindow = currentPositionMs in 10_000L..105_000L && durationMs > 180_000L
                AnimatedVisibility(
                    visible = isIntroWindow && !isLocked,
                    enter = fadeIn(tween(250)) + slideInHorizontally { it / 2 },
                    exit = fadeOut(tween(250)) + slideOutHorizontally { it / 2 },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = 58.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xE614151C),
                        border = androidx.compose.foundation.BorderStroke(1.dp, themeColor),
                        modifier = Modifier.clickable {
                            triggerHaptic()
                            val target = (currentPositionMs + 85_000L).coerceAtMost(durationMs)
                            player.seekTo(target)
                            currentPositionMs = target
                            android.widget.Toast.makeText(context, "Skipped Intro (+85s)", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FastForward,
                                contentDescription = "Skip Intro",
                                tint = themeColor,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Skip Intro +85s",
                                color = PureWhite,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = MazzardFontFamily
                            )
                        }
                    }
                }

                // ==========================================
                // BOTTOM BAR: SLIDER + TIMESTAMPS + SPEED/QUALITY/PIP/FULLSCREEN
                // ==========================================
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    val displayPos = if (isScrubbing) scrubPositionMs else currentPositionMs
                    val totalDuration = if (durationMs > 0) durationMs else 1L
                    val progressFloat = (displayPos.toFloat() / totalDuration.toFloat()).coerceIn(0f, 1f)
                    val bufferedFloat = (bufferedPositionMs.toFloat() / totalDuration.toFloat()).coerceIn(0f, 1f)

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(26.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(Color.White.copy(alpha = 0.22f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(bufferedFloat)
                                    .fillMaxHeight()
                                    .background(Color.White.copy(alpha = 0.4f))
                            )
                        }

                        Slider(
                            value = progressFloat,
                            onValueChange = { newVal ->
                                isScrubbing = true
                                scrubPositionMs = (newVal * totalDuration).toLong()
                            },
                            onValueChangeFinished = {
                                isScrubbing = false
                                player.seekTo(scrubPositionMs)
                                currentPositionMs = scrubPositionMs
                                triggerHaptic()
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = themeColor,
                                activeTrackColor = themeColor,
                                inactiveTrackColor = Color.Transparent
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${formatDuration(displayPos)} / ${formatDuration(durationMs)}",
                            color = PureWhite,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = MazzardFontFamily
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            // Speed Chip
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color.White.copy(alpha = 0.14f),
                                modifier = Modifier.clickable {
                                    triggerHaptic()
                                    showSpeedDialog = true
                                }
                            ) {
                                Text(
                                    text = "${if (currentSpeed == 1.0f) "1.0" else currentSpeed}x",
                                    color = if (currentSpeed != 1.0f) themeColor else PureWhite,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = MazzardFontFamily,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }

                            // Subtitle Selector Chip
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color.White.copy(alpha = 0.14f),
                                modifier = Modifier.clickable {
                                    triggerHaptic()
                                    showSubtitleDialog = true
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Subtitles,
                                        contentDescription = "Subtitles",
                                        tint = if (selectedSubtitleLabel != "Off") themeColor else PureWhite,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = selectedSubtitleLabel,
                                        color = if (selectedSubtitleLabel != "Off") themeColor else PureWhite,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = MazzardFontFamily
                                    )
                                }
                            }

                            // Quality Selector Chip
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color.White.copy(alpha = 0.14f),
                                modifier = Modifier.clickable {
                                    triggerHaptic()
                                    showQualityDialog = true
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.HighQuality,
                                        contentDescription = "Quality",
                                        tint = if (selectedQualityLabel != "Auto") themeColor else PureWhite,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = selectedQualityLabel,
                                        color = if (selectedQualityLabel != "Auto") themeColor else PureWhite,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = MazzardFontFamily
                                    )
                                }
                            }

                            // Picture-in-Picture Button
                            IconButton(
                                onClick = {
                                    triggerHaptic()
                                    PipManager.enterPip(activity)
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PictureInPictureAlt,
                                    contentDescription = "Picture in Picture",
                                    tint = PureWhite,
                                    modifier = Modifier.size(17.dp)
                                )
                            }

                            // Fullscreen Toggle Button
                            IconButton(
                                onClick = {
                                    triggerHaptic()
                                    onToggleFullscreen()
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = if (isFullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                                    contentDescription = if (isFullscreen) "Exit Fullscreen" else "Fullscreen",
                                    tint = PureWhite,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // ==========================================
    // 6. PLAYBACK SPEED POPUP DIALOG
    // ==========================================
    if (showSpeedDialog) {
        AlertDialog(
            onDismissRequest = { showSpeedDialog = false },
            title = {
                Text(
                    text = "Playback Speed",
                    color = PureWhite,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MazzardFontFamily
                )
            },
            text = {
                Column {
                    listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { speed ->
                        val isSelected = currentSpeed == speed
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSelected) themeColor.copy(alpha = 0.18f) else Color.Transparent)
                                .clickable {
                                    triggerHaptic()
                                    player.playbackParameters = PlaybackParameters(speed)
                                    currentSpeed = speed
                                    showSpeedDialog = false
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${speed}x ${if (speed == 1.0f) "(Normal)" else ""}",
                                color = if (isSelected) themeColor else PureWhite,
                                fontSize = 14.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                fontFamily = MazzardFontFamily
                            )
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = "Selected",
                                    tint = themeColor,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showSpeedDialog = false }) {
                    Text("Close", color = Color.White)
                }
            },
            containerColor = Color(0xFF161722),
            shape = RoundedCornerShape(16.dp)
        )
    }

    // ==========================================
    // 7. QUALITY / ADAPTIVE BITRATE DIALOG
    // ==========================================
    if (showQualityDialog) {
        val qualityOptions = listOf(
            Triple("Auto", "Adaptive (Network Speed)", Pair(0, 0)),
            Triple("1080p", "Full HD (High Bitrate)", Pair(1920, 1080)),
            Triple("720p", "HD (Balanced)", Pair(1280, 720)),
            Triple("480p", "SD (Data Saver)", Pair(854, 480)),
            Triple("360p", "Low (Very Low Data)", Pair(640, 360))
        )
        AlertDialog(
            onDismissRequest = { showQualityDialog = false },
            title = {
                Text(
                    text = "Streaming Quality",
                    color = PureWhite,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MazzardFontFamily
                )
            },
            text = {
                Column {
                    qualityOptions.forEach { (label, subtitle, resolution) ->
                        val isSelected = selectedQualityLabel == label
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSelected) themeColor.copy(alpha = 0.18f) else Color.Transparent)
                                .clickable {
                                    triggerHaptic()
                                    selectedQualityLabel = label
                                    if (label == "Auto") {
                                        player.trackSelectionParameters = player.trackSelectionParameters
                                            .buildUpon()
                                            .clearVideoSizeConstraints()
                                            .build()
                                    } else {
                                        player.trackSelectionParameters = player.trackSelectionParameters
                                            .buildUpon()
                                            .setMaxVideoSize(resolution.first, resolution.second)
                                            .build()
                                    }
                                    showQualityDialog = false
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = label,
                                    color = if (isSelected) themeColor else PureWhite,
                                    fontSize = 14.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    fontFamily = MazzardFontFamily
                                )
                                Text(
                                    text = subtitle,
                                    color = Color.White.copy(alpha = 0.6f),
                                    fontSize = 11.sp,
                                    fontFamily = MazzardFontFamily
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = "Selected",
                                    tint = themeColor,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showQualityDialog = false }) {
                    Text("Close", color = Color.White)
                }
            },
            containerColor = Color(0xFF161722),
            shape = RoundedCornerShape(16.dp)
        )
    }

    // ==========================================
    // 8. SUBTITLE SELECTION DIALOG
    // ==========================================
    if (showSubtitleDialog) {
        val tracks = player.currentTracks
        val subtitleOptions = remember(tracks) {
            val list = mutableListOf<Pair<String, String>>()
            list.add("off" to "Off")
            for (group in tracks.groups) {
                if (group.type == androidx.media3.common.C.TRACK_TYPE_TEXT) {
                    for (i in 0 until group.length) {
                        val format = group.getTrackFormat(i)
                        val lang = format.language ?: "und"
                        val name = format.label ?: if (lang == "und") "Track ${i + 1}" else lang.replaceFirstChar { it.uppercase() }
                        list.add(lang to name)
                    }
                }
            }
            list
        }

        AlertDialog(
            onDismissRequest = { showSubtitleDialog = false },
            title = {
                Text(
                    text = "Subtitles / Captions",
                    color = PureWhite,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = MazzardFontFamily
                )
            },
            text = {
                Column {
                    if (subtitleOptions.size <= 1) {
                        Text(
                            text = "No subtitle tracks available for this stream.",
                            color = Color.White.copy(alpha = 0.7f),
                            fontSize = 13.sp,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    } else {
                        subtitleOptions.forEach { (code, name) ->
                            val isSelected = (code == "off" && selectedSubtitleLabel == "Off") || (selectedSubtitleLabel == name)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isSelected) themeColor.copy(alpha = 0.18f) else Color.Transparent)
                                    .clickable {
                                        triggerHaptic()
                                        if (code == "off") {
                                            selectedSubtitleLabel = "Off"
                                            player.trackSelectionParameters = player.trackSelectionParameters
                                                .buildUpon()
                                                .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, true)
                                                .build()
                                        } else {
                                            selectedSubtitleLabel = name
                                            player.trackSelectionParameters = player.trackSelectionParameters
                                                .buildUpon()
                                                .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, false)
                                                .setPreferredTextLanguage(code)
                                                .build()
                                        }
                                        showSubtitleDialog = false
                                    }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = name,
                                    color = if (isSelected) themeColor else PureWhite,
                                    fontSize = 14.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    fontFamily = MazzardFontFamily
                                )
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = "Selected",
                                        tint = themeColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showSubtitleDialog = false }) {
                    Text("Close", color = Color.White)
                }
            },
            containerColor = Color(0xFF161722),
            shape = RoundedCornerShape(16.dp)
        )
    }
}

/**
 * Floating vertical HUD for Brightness and Volume swipe gestures
 */
@Composable
private fun GestureStatusHud(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    percent: Int,
    themeColor: Color
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color.Black.copy(alpha = 0.82f),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.2f))
    ) {
        Column(
            modifier = Modifier
                .width(56.dp)
                .padding(vertical = 14.dp, horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = themeColor,
                modifier = Modifier.size(24.dp)
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Vertical Level Bar
            Box(
                modifier = Modifier
                    .width(6.dp)
                    .height(80.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color.White.copy(alpha = 0.2f)),
                contentAlignment = Alignment.BottomCenter
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight((percent / 100f).coerceIn(0f, 1f))
                        .background(themeColor)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "$percent%",
                color = PureWhite,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = MazzardFontFamily,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * Format milliseconds to mm:ss or hh:mm:ss string
 */
private fun formatDuration(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val seconds = totalSeconds % 60
    val minutes = (totalSeconds / 60) % 60
    val hours = totalSeconds / 3600
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}
