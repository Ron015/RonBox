package com.ronbox.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.ronbox.ui.theme.CinematicRed
import com.ronbox.ui.theme.TextPrimary
import com.ronbox.ui.theme.TextSecondary
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * YouTube-style in-app floating mini player bar.
 * Renders the live ExoPlayer TextureView slot directly so playback continues seamlessly
 * while browsing the rest of the app (without entering Android system PiP).
 */
@Composable
fun InAppMiniPlayerBar(
    title: String,
    subtitle: String,
    posterUrl: String?,
    hasVideoStream: Boolean,
    isPlaying: Boolean,
    isBuffering: Boolean,
    progressMs: Long,
    durationMs: Long,
    hasBottomBar: Boolean,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onClose: () -> Unit,
    videoContent: @Composable () -> Unit
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val expandThresholdPx = with(density) { 52.dp.toPx() }
    val dismissVerticalPx = with(density) { 44.dp.toPx() }
    val dismissHorizontalPx = with(density) { 116.dp.toPx() }

    val offsetX = remember { Animatable(0f) }
    val offsetY = remember { Animatable(0f) }

    val progressFraction = if (durationMs > 0L) {
        (progressMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    val dragFade = (1f - (abs(offsetX.value) / (dismissHorizontalPx * 2f))).coerceIn(0.35f, 1f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(
                start = 10.dp,
                end = 10.dp,
                bottom = if (hasBottomBar) 68.dp else 10.dp
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
                .graphicsLayer {
                    translationX = offsetX.value
                    translationY = offsetY.value
                    alpha = dragFade
                }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragEnd = {
                            scope.launch {
                                when {
                                    offsetY.value < -expandThresholdPx -> {
                                        offsetX.snapTo(0f)
                                        offsetY.snapTo(0f)
                                        onExpand()
                                    }
                                    offsetY.value > dismissVerticalPx || abs(offsetX.value) > dismissHorizontalPx -> {
                                        onClose()
                                    }
                                    else -> {
                                        launch {
                                            offsetX.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                                        }
                                        launch {
                                            offsetY.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                                        }
                                    }
                                }
                            }
                        },
                        onDragCancel = {
                            scope.launch {
                                launch { offsetX.animateTo(0f, spring()) }
                                launch { offsetY.animateTo(0f, spring()) }
                            }
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            scope.launch {
                                if (abs(dragAmount.x) > abs(dragAmount.y) || abs(offsetX.value) > 12f) {
                                    offsetX.snapTo(offsetX.value + dragAmount.x)
                                } else {
                                    offsetY.snapTo((offsetY.value + dragAmount.y).coerceIn(-220f, 160f))
                                }
                            }
                        }
                    )
                }
                .testTag("in_app_mini_player"),
            shape = RoundedCornerShape(14.dp),
            color = Color(0xFF0E1624),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
            shadowElevation = 12.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .clickable { onExpand() },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Live 16:9 video preview (same TextureView / ExoPlayer instance)
                    Box(
                        modifier = Modifier
                            .width(114.dp)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(topStart = 14.dp))
                            .background(Color.Black),
                        contentAlignment = Alignment.Center
                    ) {
                        if (hasVideoStream) {
                            videoContent()
                        } else if (!posterUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = posterUrl,
                                contentDescription = title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        if (isBuffering) {
                            CircularProgressIndicator(
                                color = CinematicRed,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    // Title + subtitle
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 12.dp, end = 4.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = title,
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = subtitle,
                            color = TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Play / Pause control (48.dp touch target)
                    IconButton(
                        onClick = onTogglePlayPause,
                        modifier = Modifier.testTag("mini_player_play_pause")
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    // Close control (48.dp touch target)
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("mini_player_close")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close mini player",
                            tint = TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Thin YouTube-style real-time playback progress bar along bottom edge
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp)
                        .background(Color.White.copy(alpha = 0.12f))
                ) {
                    if (progressFraction > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(progressFraction)
                                .background(CinematicRed)
                        )
                    }
                }
            }
        }
    }
}
