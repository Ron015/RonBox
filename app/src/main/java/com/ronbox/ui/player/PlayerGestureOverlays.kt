package com.ronbox.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.SlowMotionVideo
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.ui.geometry.Offset
import androidx.media3.ui.AspectRatioFrameLayout
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class PlayerDragMode {
    NONE,
    HORIZONTAL_SEEK,
    VERTICAL_BRIGHTNESS,
    VERTICAL_VOLUME,
    PINCH_ZOOM
}

/**
 * Supported viewport scaling modes for RonBox internal video players.
 */
enum class PlayerZoomMode(val label: String) {
    FIT("Fit"),
    CROP("Crop"),
    STRETCH("Stretch"),
    CUSTOM("Custom");

    fun toResizeMode(): Int = when (this) {
        FIT, CUSTOM -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        CROP -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        STRETCH -> AspectRatioFrameLayout.RESIZE_MODE_FILL
    }

    companion object {
        fun fromResizeMode(resizeMode: Int, zoomScale: Float): PlayerZoomMode = when {
            abs(zoomScale - 1.0f) > 0.03f -> CUSTOM
            resizeMode == AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> CROP
            resizeMode == AspectRatioFrameLayout.RESIZE_MODE_FILL -> STRETCH
            else -> FIT
        }
    }
}

/**
 * Cycles through Fit -> Crop -> Stretch (resets custom zoom scale to 1.0f).
 */
fun nextPlayerResizeMode(currentResizeMode: Int, isCustomZoom: Boolean): Int {
    if (isCustomZoom) return AspectRatioFrameLayout.RESIZE_MODE_FIT
    return when (currentResizeMode) {
        AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
        else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
    }
}

/**
 * Formats milliseconds into `H:MM:SS` or `MM:SS`.
 */
fun formatSeekTimestamp(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0) String.format("%d:%02d:%02d", h, m, s) else String.format("%02d:%02d", m, s)
}

/**
 * Formats a signed seek delta like `+00:45` or `-01:12`.
 */
fun formatSeekDelta(deltaMs: Long): String {
    val sign = if (deltaMs >= 0L) "+" else "-"
    val absMs = abs(deltaMs)
    return "$sign${formatSeekTimestamp(absMs)}"
}

/**
 * Formats playback speed cleanly (`2.0x`, `1.5x`, `2.5x`, etc.).
 */
fun formatSpeedHudLabel(speed: Float): String {
    val rounded = (speed * 10f).roundToInt() / 10f
    return if (rounded % 1f == 0f) "${rounded.toInt()}.0x" else "${rounded}x"
}

/**
 * Unified, conflict-free player gesture handler for:
 * - Single tap: toggle controls
 * - Double tap (left = -10s, center = play/pause, right = +10s)
 * - Consecutive taps after double tap on left/right: immediately extend seek by ±10s with cumulative sum
 * - Two-finger pinch & pan: zoom the entire player viewport smoothly (Fit, Crop, Stretch, Custom)
 * - Horizontal drag: fast forward / rewind scrubbing
 * - Vertical drag: left = brightness, right = volume
 * - Long press: 2.0x fast forward, then slide horizontally while holding to adjust speed (0.5x..4.0x in 0.5x steps)
 */
fun Modifier.ronBoxPlayerGestures(
    enabled: Boolean,
    stepPxPerHalfSpeed: Float,
    horizontalSeekEnabled: Boolean = true,
    verticalGesturesEnabled: Boolean = true,
    longPressSpeedEnabled: Boolean = true,
    pinchZoomEnabled: Boolean = true,
    longPressBaseSpeed: Float = 2.0f,
    isActiveSeekChain: (side: String) -> Boolean,
    onSingleTap: () -> Unit,
    onDoubleTap: (side: String) -> Unit,
    onSeekChainExtend: (side: String) -> Unit,
    onHorizontalSeekStart: () -> Unit,
    onHorizontalSeekDrag: (totalDxPx: Float, viewWidthPx: Float) -> Unit,
    onHorizontalSeekEnd: () -> Unit,
    onVerticalDragStart: (isLeft: Boolean) -> Unit,
    onVerticalDragDelta: (isLeft: Boolean, deltaYPx: Float, viewHeightPx: Float) -> Unit,
    onVerticalDragEnd: () -> Unit,
    onLongPressSpeedStart: () -> Boolean,
    onLongPressSpeedChange: (newSpeed: Float) -> Unit,
    onLongPressSpeedEnd: () -> Unit,
    onPinchZoomStart: () -> Unit = {},
    onPinchZoomChange: (zoomChange: Float, panChange: Offset, viewWidthPx: Float, viewHeightPx: Float) -> Unit = { _, _, _, _ -> },
    onPinchZoomEnd: () -> Unit = {}
): Modifier = this.pointerInput(
    enabled,
    stepPxPerHalfSpeed,
    horizontalSeekEnabled,
    verticalGesturesEnabled,
    longPressSpeedEnabled,
    pinchZoomEnabled,
    longPressBaseSpeed
) {
    if (!enabled) {
        // Locked mode: block seeks/drags/zoom/long-press, but still let single taps reveal the unlock pill!
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var dragged = false
            val touchSlop = viewConfiguration.touchSlop
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                    if (!dragged) onSingleTap()
                    break
                }
                if (abs(change.position.x - down.position.x) > touchSlop ||
                    abs(change.position.y - down.position.y) > touchSlop
                ) {
                    dragged = true
                }
            }
        }
        return@pointerInput
    }
    val touchSlop = viewConfiguration.touchSlop
    val longPressTimeout = viewConfiguration.longPressTimeoutMillis
    val doubleTapTimeout = viewConfiguration.doubleTapTimeoutMillis
    val stepPx = stepPxPerHalfSpeed.coerceAtLeast(24f)

    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val width = size.width.toFloat().coerceAtLeast(1f)
        val height = size.height.toFloat().coerceAtLeast(1f)
        val downPos = down.position

        val side = when {
            downPos.x < width * 0.35f -> "left"
            downPos.x > width * 0.65f -> "right"
            else -> "center"
        }

        var dragMode = PlayerDragMode.NONE
        var isTap = false
        var longPressActive = false
        var lastY = downPos.y
        var lastSpeed = longPressBaseSpeed
        var speedAnchorX = downPos.x

        try {
            withTimeout(longPressTimeout) {
                while (true) {
                    val event = awaitPointerEvent()
                    val pressedCount = event.changes.count { it.pressed }
                    if (pressedCount > 1) {
                        dragMode = if (pinchZoomEnabled) PlayerDragMode.PINCH_ZOOM else PlayerDragMode.NONE
                        return@withTimeout
                    }
                    val change = event.changes.firstOrNull { it.id == down.id }
                    if (change == null || !change.pressed) {
                        isTap = true
                        return@withTimeout
                    }
                    val dx = change.position.x - downPos.x
                    val dy = change.position.y - downPos.y
                    if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                        dragMode = if (abs(dx) >= abs(dy)) {
                            if (horizontalSeekEnabled) PlayerDragMode.HORIZONTAL_SEEK else PlayerDragMode.NONE
                        } else if (!verticalGesturesEnabled) {
                            PlayerDragMode.NONE
                        } else if (downPos.x < width * 0.5f) {
                            PlayerDragMode.VERTICAL_BRIGHTNESS
                        } else {
                            PlayerDragMode.VERTICAL_VOLUME
                        }
                        speedAnchorX = change.position.x
                        lastY = change.position.y
                        change.consume()
                        return@withTimeout
                    }
                }
            }
        } catch (_: PointerEventTimeoutCancellationException) {
            // Finger held still past long-press timeout -> start configured fast-forward speed hold!
            if (longPressSpeedEnabled && onLongPressSpeedStart()) {
                longPressActive = true
                lastSpeed = longPressBaseSpeed
                speedAnchorX = downPos.x
            }
        }

        if (longPressActive) {
            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val pressedCount = event.changes.count { it.pressed }
                    if (pressedCount > 1 && pinchZoomEnabled) {
                        onLongPressSpeedEnd()
                        longPressActive = false
                        dragMode = PlayerDragMode.PINCH_ZOOM
                        break
                    }
                    val change = event.changes.firstOrNull { it.id == down.id }
                    if (change == null || !change.pressed) break
                    val dx = change.position.x - speedAnchorX
                    val steps = (dx / stepPx).roundToInt()
                    val targetSpeed = (longPressBaseSpeed + steps * 0.5f).coerceIn(0.5f, 4.0f)
                    if (targetSpeed != lastSpeed) {
                        lastSpeed = targetSpeed
                        onLongPressSpeedChange(targetSpeed)
                    }
                    change.consume()
                }
            } finally {
                if (longPressActive) onLongPressSpeedEnd()
            }
            if (dragMode != PlayerDragMode.PINCH_ZOOM) return@awaitEachGesture
        }

        when (dragMode) {
            PlayerDragMode.PINCH_ZOOM -> {
                onPinchZoomStart()
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }
                        if (pressedCount == 0) break
                        if (pressedCount >= 2) {
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            if (zoomChange != 1f || panChange != Offset.Zero) {
                                onPinchZoomChange(zoomChange, panChange, width, height)
                            }
                            event.changes.forEach { it.consume() }
                        }
                    }
                } finally {
                    onPinchZoomEnd()
                }
                return@awaitEachGesture
            }

            PlayerDragMode.HORIZONTAL_SEEK -> {
                var switchedToPinch = false
                onHorizontalSeekStart()
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (pinchZoomEnabled && event.changes.count { it.pressed } >= 2) {
                            switchedToPinch = true
                            break
                        }
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null || !change.pressed) break
                        val totalDx = change.position.x - downPos.x
                        onHorizontalSeekDrag(totalDx, width)
                        change.consume()
                    }
                } finally {
                    onHorizontalSeekEnd()
                }
                if (switchedToPinch) {
                    onPinchZoomStart()
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressedCount = event.changes.count { it.pressed }
                            if (pressedCount == 0) break
                            if (pressedCount >= 2) {
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                if (zoomChange != 1f || panChange != Offset.Zero) {
                                    onPinchZoomChange(zoomChange, panChange, width, height)
                                }
                                event.changes.forEach { it.consume() }
                            }
                        }
                    } finally {
                        onPinchZoomEnd()
                    }
                }
                return@awaitEachGesture
            }

            PlayerDragMode.VERTICAL_BRIGHTNESS, PlayerDragMode.VERTICAL_VOLUME -> {
                val isLeft = dragMode == PlayerDragMode.VERTICAL_BRIGHTNESS
                var switchedToPinch = false
                onVerticalDragStart(isLeft)
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (pinchZoomEnabled && event.changes.count { it.pressed } >= 2) {
                            switchedToPinch = true
                            break
                        }
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null || !change.pressed) break
                        val dy = change.position.y - lastY
                        lastY = change.position.y
                        onVerticalDragDelta(isLeft, dy, height)
                        change.consume()
                    }
                } finally {
                    onVerticalDragEnd()
                }
                if (switchedToPinch) {
                    onPinchZoomStart()
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressedCount = event.changes.count { it.pressed }
                            if (pressedCount == 0) break
                            if (pressedCount >= 2) {
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                if (zoomChange != 1f || panChange != Offset.Zero) {
                                    onPinchZoomChange(zoomChange, panChange, width, height)
                                }
                                event.changes.forEach { it.consume() }
                            }
                        }
                    } finally {
                        onPinchZoomEnd()
                    }
                }
                return@awaitEachGesture
            }

            PlayerDragMode.NONE -> Unit
        }

        if (!isTap) return@awaitEachGesture

        // If the user is actively chaining seek taps right after a double tap on the same side,
        // extend by 10s IMMEDIATELY without waiting for double-tap timeout!
        if ((side == "left" || side == "right") && isActiveSeekChain(side)) {
            onSeekChainExtend(side)
            return@awaitEachGesture
        }

        // Wait briefly for a possible second tap (double-tap).
        val secondDown = withTimeoutOrNull(doubleTapTimeout) {
            awaitFirstDown(requireUnconsumed = false)
        }
        if (secondDown == null) {
            onSingleTap()
            return@awaitEachGesture
        }

        // Wait for second tap release (or abort if user drags)
        val secondSide = when {
            secondDown.position.x < width * 0.35f -> "left"
            secondDown.position.x > width * 0.65f -> "right"
            else -> "center"
        }
        var secondTapReleased = false
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == secondDown.id }
            if (change == null || !change.pressed) {
                secondTapReleased = true
                break
            }
            if ((change.position - secondDown.position).getDistance() > touchSlop) {
                break
            }
        }
        if (secondTapReleased && secondSide == side) {
            onDoubleTap(side)
        }
    }
}

/**
 * Center HUD displayed while scrubbing horizontally across the player.
 */
@Composable
fun HorizontalSeekHud(
    visible: Boolean,
    deltaMs: Long,
    targetPosMs: Long,
    durationMs: Long,
    modifier: Modifier = Modifier
) {
    val isForward = deltaMs >= 0L
    val progress = if (durationMs > 0L) (targetPosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(100)) + scaleIn(tween(100)),
        exit = fadeOut(tween(160)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black.copy(alpha = 0.72f))
                .border(0.75.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = if (isForward) Icons.Filled.FastForward else Icons.Filled.FastRewind,
                    contentDescription = if (isForward) "Fast forward" else "Rewind",
                    tint = Color(0xFF2DD4BF),
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = formatSeekDelta(deltaMs),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (durationMs > 0L) {
                        "• ${formatSeekTimestamp(targetPosMs)}/${formatSeekTimestamp(durationMs)}"
                    } else {
                        "• ${formatSeekTimestamp(targetPosMs)}"
                    },
                    color = Color.White.copy(alpha = 0.78f),
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            if (durationMs > 0L) {
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .width(96.dp)
                        .height(2.5.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.White.copy(alpha = 0.22f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progress)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color(0xFF2DD4BF))
                    )
                }
            }
        }
    }
}

/**
 * Top-center pill shown during long-press fast forward + horizontal slide speed adjustment.
 */
@Composable
fun LongPressSpeedHud(
    visible: Boolean,
    speed: Float,
    modifier: Modifier = Modifier
) {
    val speedSteps = listOf(0.5f, 1.0f, 1.5f, 2.0f, 2.5f, 3.0f, 3.5f, 4.0f)

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(100)) + scaleIn(tween(100)),
        exit = fadeOut(tween(150)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(Color.Black.copy(alpha = 0.72f))
                .border(0.75.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(14.dp))
                .padding(horizontal = 9.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = if (speed < 1.0f) Icons.Filled.SlowMotionVideo else Icons.Filled.FastForward,
                    contentDescription = "Playback Speed",
                    tint = Color(0xFF2DD4BF),
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = formatSpeedHudLabel(speed),
                    color = Color.White,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(3.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                speedSteps.forEach { step ->
                    val isActive = abs(speed - step) < 0.1f
                    Box(
                        modifier = Modifier
                            .size(if (isActive) 5.dp else 3.dp)
                            .clip(CircleShape)
                            .background(
                                if (isActive) Color(0xFF2DD4BF)
                                else Color.White.copy(alpha = 0.30f)
                            )
                    )
                }
            }
        }
    }
}

/**
 * Center translucent HUD shown while pinching to zoom or switching player zoom mode
 * (Fit, Crop, Stretch, Custom).
 */
@Composable
fun PlayerZoomHud(
    visible: Boolean,
    zoomMode: PlayerZoomMode,
    zoomScale: Float,
    modifier: Modifier = Modifier
) {
    val pct = (zoomScale * 100f).roundToInt()
    val progress = ((zoomScale - 0.5f) / (3.0f - 0.5f)).coerceIn(0f, 1f)
    val icon = when (zoomMode) {
        PlayerZoomMode.FIT -> Icons.Filled.FitScreen
        PlayerZoomMode.CROP -> Icons.Filled.Crop
        PlayerZoomMode.STRETCH -> Icons.Filled.OpenInFull
        PlayerZoomMode.CUSTOM -> Icons.Filled.ZoomIn
    }
    val subtitle = when (zoomMode) {
        PlayerZoomMode.FIT -> "Original Aspect"
        PlayerZoomMode.CROP -> "Fill & Crop"
        PlayerZoomMode.STRETCH -> "Full Stretch"
        PlayerZoomMode.CUSTOM -> "$pct% Zoom"
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(100)) + scaleIn(tween(100)),
        exit = fadeOut(tween(160)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black.copy(alpha = 0.72f))
                .border(0.75.dp, Color(0xFF2DD4BF).copy(alpha = 0.40f), RoundedCornerShape(10.dp))
                .padding(horizontal = 9.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = zoomMode.label,
                    tint = Color(0xFF2DD4BF),
                    modifier = Modifier.size(12.dp)
                )
                Text(
                    text = if (zoomMode == PlayerZoomMode.CUSTOM) "$pct%" else zoomMode.label.uppercase(),
                    color = Color.White,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.3.sp
                )
            }
            if (zoomMode == PlayerZoomMode.CUSTOM) {
                Spacer(modifier = Modifier.height(3.dp))
                Box(
                    modifier = Modifier
                        .width(72.dp)
                        .height(2.5.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.White.copy(alpha = 0.22f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progress)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color(0xFF2DD4BF))
                    )
                }
            }
        }
    }
}

