package com.ronbox.ui.player

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
import android.provider.MediaStore
import android.view.TextureView
import android.widget.Toast
import androidx.compose.runtime.*
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import kotlinx.coroutines.delay
import kotlin.math.abs

@Stable
class MxPlayerProState {
    var showDialog by mutableStateOf(false)
    var sleepTimerRemainingSec by mutableStateOf(0)
    var loopPointAMs by mutableStateOf<Long?>(null)
    var loopPointBMs by mutableStateOf<Long?>(null)
    var audioBoostPercent by mutableStateOf(0)
    var repeatMode by mutableStateOf(Player.REPEAT_MODE_OFF)
    var skipSilenceEnabled by mutableStateOf(false)
    var isPlayerMuted by mutableStateOf(false)
    var eqPresetId by mutableStateOf("normal")
    var eqBandGains by mutableStateOf(listOf(0f, 0f, 0f, 0f, 0f))
    var eqBandLabels by mutableStateOf(listOf("60Hz", "230Hz", "910Hz", "3.6k", "14k"))
    var subSizeScale by mutableStateOf(1.0f)
    var subPosition by mutableStateOf("bottom")
    var subColorHex by mutableStateOf("white")
    var subStyle by mutableStateOf("outline")
    var videoZoomScale by mutableStateOf(1.0f)
    var videoPanX by mutableStateOf(0f)
    var videoPanY by mutableStateOf(0f)
    var isVideoMirrored by mutableStateOf(false)
    var nightDimLevel by mutableStateOf(0f)
    var controlsAutoHideSec by mutableStateOf(4)
    var orientationMode by mutableStateOf("auto")

    var loudnessEnhancer: LoudnessEnhancer? = null
    var audioEqualizer: Equalizer? = null

    val hasActiveTool: Boolean
        get() = sleepTimerRemainingSec > 0 ||
            loopPointAMs != null ||
            audioBoostPercent > 0 ||
            eqPresetId != "normal" ||
            isVideoMirrored ||
            abs(videoZoomScale - 1.0f) > 0.03f ||
            skipSilenceEnabled ||
            repeatMode != Player.REPEAT_MODE_OFF

    fun resetZoom() {
        videoZoomScale = 1.0f
        videoPanX = 0f
        videoPanY = 0f
    }

    fun resetSubtitleStyle() {
        subSizeScale = 1.0f
        subPosition = "bottom"
        subColorHex = "white"
        subStyle = "outline"
    }

    fun releaseAudioEffects() {
        try {
            loudnessEnhancer?.release()
        } catch (_: Throwable) {}
        loudnessEnhancer = null
        try {
            audioEqualizer?.release()
        } catch (_: Throwable) {}
        audioEqualizer = null
    }
}

fun applyMxSubtitleAndSurfaceStyle(
    view: PlayerView,
    proState: MxPlayerProState,
    resizeMode: Int,
    isControllerVisible: Boolean,
    isFullscreen: Boolean
) {
    view.resizeMode = resizeMode
    // Mirroring stays on the video surface so subtitles remain readable;
    // pinch/custom player zoom & pan are applied to the full player viewport container.
    view.videoSurfaceView?.let { sv ->
        sv.scaleX = if (proState.isVideoMirrored) -1f else 1f
        sv.scaleY = 1f
    }
    val subFgColor = when (proState.subColorHex) {
        "yellow" -> AndroidColor.parseColor("#FFE042")
        "cyan" -> AndroidColor.parseColor("#38BDF8")
        "green" -> AndroidColor.parseColor("#4ADE80")
        "orange" -> AndroidColor.parseColor("#FB923C")
        else -> AndroidColor.WHITE
    }
    val subBgColor = if (proState.subStyle == "box") {
        AndroidColor.argb(175, 0, 0, 0)
    } else {
        AndroidColor.TRANSPARENT
    }
    val subEdgeType = when (proState.subStyle) {
        "shadow" -> CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
        "box", "none" -> CaptionStyleCompat.EDGE_TYPE_NONE
        else -> CaptionStyleCompat.EDGE_TYPE_OUTLINE
    }
    view.subtitleView?.setStyle(
        CaptionStyleCompat(
            subFgColor,
            subBgColor,
            AndroidColor.TRANSPARENT,
            subEdgeType,
            AndroidColor.BLACK,
            null
        )
    )
    view.subtitleView?.setFractionalTextSize(
        SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * proState.subSizeScale
    )
    val posExtraDp = when (proState.subPosition) {
        "low" -> 42
        "mid" -> 96
        "high" -> 160
        else -> 0
    }
    val bottomSubPadDp = (when {
        isControllerVisible && isFullscreen -> 88
        isControllerVisible -> 52
        else -> 8
    }) + posExtraDp
    val bottomSubPadPx = (bottomSubPadDp * view.resources.displayMetrics.density).toInt()
    view.subtitleView?.setPadding(0, 0, 0, bottomSubPadPx)
}

fun captureVideoScreenshot(context: Context, playerView: PlayerView?) {
    try {
        val tv = playerView?.videoSurfaceView as? TextureView
        val bmp = tv?.bitmap
        if (bmp != null) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "RonBox_${System.currentTimeMillis()}.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/RonBox")
                }
            }
            val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 95, out)
                }
                Toast.makeText(context, "Screenshot saved to Pictures/RonBox", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Unable to save screenshot", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(context, "Video frame unavailable yet", Toast.LENGTH_SHORT).show()
        }
    } catch (_: Throwable) {
        Toast.makeText(context, "Screenshot failed", Toast.LENGTH_SHORT).show()
    }
}

@Composable
fun MxPlayerProEffectsHost(
    context: Context,
    exoPlayer: ExoPlayer,
    proState: MxPlayerProState,
    selectedSpeed: Float,
    onSpeedChange: (Float) -> Unit,
    currentResizeMode: Int,
    onResizeModeChange: (Int) -> Unit,
    onNightModeChange: (Boolean) -> Unit,
    onOpenExternalPlayer: () -> Unit = {},
    onOpenExternalDownloader: () -> Unit = {},
    getPlayerView: () -> PlayerView?
) {
    DisposableEffect(exoPlayer) {
        onDispose {
            proState.releaseAudioEffects()
        }
    }

    // Sleep Timer countdown
    LaunchedEffect(proState.sleepTimerRemainingSec > 0) {
        while (proState.sleepTimerRemainingSec > 0) {
            delay(1000)
            proState.sleepTimerRemainingSec = (proState.sleepTimerRemainingSec - 1).coerceAtLeast(0)
            if (proState.sleepTimerRemainingSec == 0) {
                exoPlayer.playWhenReady = false
                Toast.makeText(context, "Sleep timer finished — playback paused", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // A-B Repeat Loop
    LaunchedEffect(proState.loopPointAMs, proState.loopPointBMs) {
        val pointA = proState.loopPointAMs
        val pointB = proState.loopPointBMs
        if (pointA != null && pointB != null && pointB > pointA) {
            while (true) {
                delay(200)
                if (exoPlayer.isPlaying && exoPlayer.currentPosition >= pointB) {
                    exoPlayer.seekTo(pointA)
                }
            }
        }
    }

    // Audio Boost (lazy LoudnessEnhancer init)
    LaunchedEffect(proState.audioBoostPercent, exoPlayer) {
        try {
            if (proState.audioBoostPercent > 0) {
                val enhancer = proState.loudnessEnhancer ?: run {
                    val sessionId = exoPlayer.audioSessionId
                    if (sessionId != C.AUDIO_SESSION_ID_UNSET) {
                        LoudnessEnhancer(sessionId).also { proState.loudnessEnhancer = it }
                    } else null
                }
                enhancer?.apply {
                    setTargetGain(proState.audioBoostPercent * 10)
                    enabled = true
                }
            } else {
                proState.loudnessEnhancer?.apply {
                    setTargetGain(0)
                    enabled = false
                }
            }
        } catch (_: Throwable) {}
    }

    // Repeat mode, Skip Silence, Mute, Orientation
    LaunchedEffect(proState.repeatMode, exoPlayer) {
        exoPlayer.repeatMode = proState.repeatMode
    }
    LaunchedEffect(proState.skipSilenceEnabled, exoPlayer) {
        exoPlayer.skipSilenceEnabled = proState.skipSilenceEnabled
    }
    LaunchedEffect(proState.isPlayerMuted, exoPlayer) {
        exoPlayer.volume = if (proState.isPlayerMuted) 0f else 1.0f
    }
    LaunchedEffect(proState.orientationMode) {
        val act = context as? Activity ?: return@LaunchedEffect
        act.requestedOrientation = when (proState.orientationMode) {
            "landscape" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            "portrait" -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    // 5-Band Hardware Equalizer (lazy init only when adjusted)
    LaunchedEffect(proState.eqBandGains, exoPlayer) {
        val hasAdjustment = proState.eqBandGains.any { abs(it) > 0.02f }
        try {
            if (hasAdjustment || proState.audioEqualizer != null) {
                val eq = proState.audioEqualizer ?: run {
                    val sessionId = exoPlayer.audioSessionId
                    if (sessionId != C.AUDIO_SESSION_ID_UNSET) {
                        Equalizer(0, sessionId).also { created ->
                            created.enabled = true
                            val count = created.numberOfBands.toInt().coerceAtMost(5)
                            proState.eqBandLabels = (0 until count).map { idx ->
                                val hz = created.getCenterFreq(idx.toShort()) / 1000
                                if (hz >= 1000) "${hz / 1000}k" else "${hz}Hz"
                            }
                            proState.audioEqualizer = created
                        }
                    } else null
                }
                eq?.let { instance ->
                    val range = instance.bandLevelRange
                    val minMb = range[0].toInt()
                    val maxMb = range[1].toInt()
                    val bandCount = instance.numberOfBands.toInt().coerceAtMost(proState.eqBandGains.size)
                    for (b in 0 until bandCount) {
                        val norm = proState.eqBandGains[b].coerceIn(-1f, 1f)
                        val level = (if (norm >= 0f) norm * maxMb else -norm * minMb).toInt().coerceIn(minMb, maxMb)
                        instance.setBandLevel(b.toShort(), level.toShort())
                    }
                    instance.enabled = hasAdjustment
                }
            }
        } catch (_: Throwable) {}
    }

    if (proState.showDialog) {
        PlayerProToolsDialog(
            currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
            currentSpeed = selectedSpeed,
            onSpeedChange = onSpeedChange,
            audioBoostPercent = proState.audioBoostPercent,
            onAudioBoostChange = { proState.audioBoostPercent = it },
            sleepTimerRemainingSec = proState.sleepTimerRemainingSec,
            onSelectSleepTimerMinutes = { mins ->
                proState.sleepTimerRemainingSec = mins * 60
                Toast.makeText(
                    context,
                    if (mins > 0) "Sleep timer set for ${mins}m" else "Sleep timer turned off",
                    Toast.LENGTH_SHORT
                ).show()
            },
            loopPointAMs = proState.loopPointAMs,
            loopPointBMs = proState.loopPointBMs,
            onSetLoopA = {
                proState.loopPointAMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                val b = proState.loopPointBMs
                if (b != null && b <= proState.loopPointAMs!!) proState.loopPointBMs = null
                Toast.makeText(context, "Loop point A set", Toast.LENGTH_SHORT).show()
            },
            onSetLoopB = {
                val now = exoPlayer.currentPosition.coerceAtLeast(0L)
                val a = proState.loopPointAMs
                if (a != null && now > a) {
                    proState.loopPointBMs = now
                    Toast.makeText(context, "A–B Loop active", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Set point A earlier than point B", Toast.LENGTH_SHORT).show()
                }
            },
            onClearLoop = {
                proState.loopPointAMs = null
                proState.loopPointBMs = null
                Toast.makeText(context, "A–B Loop cleared", Toast.LENGTH_SHORT).show()
            },
            onStepSeekMs = { delta ->
                val target = (exoPlayer.currentPosition + delta).coerceIn(0L, exoPlayer.duration.coerceAtLeast(0L))
                exoPlayer.seekTo(target)
            },
            repeatMode = proState.repeatMode,
            onRepeatModeChange = { proState.repeatMode = it },
            skipSilenceEnabled = proState.skipSilenceEnabled,
            onSkipSilenceChange = {
                proState.skipSilenceEnabled = it
                Toast.makeText(context, if (it) "Skip silence enabled" else "Skip silence off", Toast.LENGTH_SHORT).show()
            },
            isMuted = proState.isPlayerMuted,
            onToggleMute = { proState.isPlayerMuted = !proState.isPlayerMuted },
            eqPresetId = proState.eqPresetId,
            eqBandGains = proState.eqBandGains,
            eqBandLabels = proState.eqBandLabels,
            onSelectEqPreset = { preset ->
                proState.eqPresetId = preset.id
                proState.eqBandGains = preset.gains
            },
            onEqBandChange = { idx, value ->
                proState.eqPresetId = "custom"
                proState.eqBandGains = proState.eqBandGains.toMutableList().also { if (idx in it.indices) it[idx] = value }
            },
            subSizeScale = proState.subSizeScale,
            onSubSizeChange = { proState.subSizeScale = it },
            subPosition = proState.subPosition,
            onSubPositionChange = { proState.subPosition = it },
            subColorHex = proState.subColorHex,
            onSubColorChange = { proState.subColorHex = it },
            subStyle = proState.subStyle,
            onSubStyleChange = { proState.subStyle = it },
            onResetSubStyle = { proState.resetSubtitleStyle() },
            resizeMode = currentResizeMode,
            onResizeModeChange = { mode ->
                onResizeModeChange(mode)
                proState.resetZoom()
                getPlayerView()?.resizeMode = mode
            },
            videoZoomScale = proState.videoZoomScale,
            onVideoZoomChange = { scale ->
                proState.videoZoomScale = scale
                if (kotlin.math.abs(scale - 1.0f) <= 0.03f) {
                    proState.videoPanX = 0f
                    proState.videoPanY = 0f
                }
            },
            isVideoMirrored = proState.isVideoMirrored,
            onToggleMirror = { proState.isVideoMirrored = !proState.isVideoMirrored },
            nightDimLevel = proState.nightDimLevel,
            onNightDimLevelChange = {
                proState.nightDimLevel = it
                onNightModeChange(it > 0.01f)
            },
            controlsAutoHideSec = proState.controlsAutoHideSec,
            onControlsAutoHideSecChange = { proState.controlsAutoHideSec = it },
            orientationMode = proState.orientationMode,
            onOrientationModeChange = { proState.orientationMode = it },
            onCaptureScreenshot = { captureVideoScreenshot(context, getPlayerView()) },
            onOpenExternalPlayer = onOpenExternalPlayer,
            onOpenExternalDownloader = onOpenExternalDownloader,
            onDismiss = { proState.showDialog = false }
        )
    }
}

fun setPlayerSystemBarsVisible(activity: Activity?, visible: Boolean) {
    val window = activity?.window ?: return
    val controller = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
    if (visible) {
        controller.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
    } else {
        controller.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
    }
}

