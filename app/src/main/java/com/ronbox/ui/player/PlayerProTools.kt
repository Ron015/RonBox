package com.ronbox.ui.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import com.ronbox.ui.theme.*
import kotlin.math.roundToInt

fun formatPlayerTimestamp(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val hrs = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hrs > 0) String.format("%d:%02d:%02d", hrs, mins, secs)
    else String.format("%02d:%02d", mins, secs)
}

fun formatSleepRemaining(seconds: Int): String {
    val m = seconds / 60
    val s = seconds % 60
    return if (m > 0) "${m}m ${String.format("%02d", s)}s" else "${s}s"
}

data class EqPreset(
    val id: String,
    val label: String,
    val gains: List<Float> // 5 bands in normalized -1f..1f
)

val mxEqPresets = listOf(
    EqPreset("normal", "Normal", listOf(0f, 0f, 0f, 0f, 0f)),
    EqPreset("bass", "Bass+", listOf(0.8f, 0.55f, 0.1f, 0f, 0.1f)),
    EqPreset("vocal", "Vocal", listOf(-0.2f, 0.1f, 0.6f, 0.7f, 0.25f)),
    EqPreset("cinema", "Cinema", listOf(0.55f, 0.2f, -0.1f, 0.35f, 0.6f)),
    EqPreset("rock", "Rock", listOf(0.6f, 0.25f, -0.15f, 0.35f, 0.65f)),
    EqPreset("pop", "Pop", listOf(-0.1f, 0.3f, 0.5f, 0.3f, -0.1f)),
    EqPreset("flat", "Flat", listOf(0f, 0f, 0f, 0f, 0f))
)

@Composable
fun PlayerProToolsDialog(
    currentPositionMs: Long,
    currentSpeed: Float,
    onSpeedChange: (Float) -> Unit,
    audioBoostPercent: Int,
    onAudioBoostChange: (Int) -> Unit,
    sleepTimerRemainingSec: Int,
    onSelectSleepTimerMinutes: (Int) -> Unit,
    loopPointAMs: Long?,
    loopPointBMs: Long?,
    onSetLoopA: () -> Unit,
    onSetLoopB: () -> Unit,
    onClearLoop: () -> Unit,
    onStepSeekMs: (Long) -> Unit,
    // MX Player Pro additions
    repeatMode: Int = Player.REPEAT_MODE_OFF,
    onRepeatModeChange: (Int) -> Unit = {},
    skipSilenceEnabled: Boolean = false,
    onSkipSilenceChange: (Boolean) -> Unit = {},
    isMuted: Boolean = false,
    onToggleMute: () -> Unit = {},
    eqPresetId: String = "normal",
    eqBandGains: List<Float> = listOf(0f, 0f, 0f, 0f, 0f),
    eqBandLabels: List<String> = listOf("60Hz", "230Hz", "910Hz", "3.6k", "14k"),
    onSelectEqPreset: (EqPreset) -> Unit = {},
    onEqBandChange: (Int, Float) -> Unit = { _, _ -> },
    subSizeScale: Float = 1.0f,
    onSubSizeChange: (Float) -> Unit = {},
    subPosition: String = "bottom",
    onSubPositionChange: (String) -> Unit = {},
    subColorHex: String = "white",
    onSubColorChange: (String) -> Unit = {},
    subStyle: String = "outline",
    onSubStyleChange: (String) -> Unit = {},
    onResetSubStyle: () -> Unit = {},
    resizeMode: Int = AspectRatioFrameLayout.RESIZE_MODE_FIT,
    onResizeModeChange: (Int) -> Unit = {},
    videoZoomScale: Float = 1.0f,
    onVideoZoomChange: (Float) -> Unit = {},
    isVideoMirrored: Boolean = false,
    onToggleMirror: () -> Unit = {},
    nightDimLevel: Float = 0f,
    onNightDimLevelChange: (Float) -> Unit = {},
    controlsAutoHideSec: Int = 4,
    onControlsAutoHideSecChange: (Int) -> Unit = {},
    orientationMode: String = "auto",
    onOrientationModeChange: (String) -> Unit = {},
    onCaptureScreenshot: () -> Unit = {},
    onOpenExternalPlayer: () -> Unit = {},
    onOpenExternalDownloader: () -> Unit = {},
    onDismiss: () -> Unit
) {
    var activeTab by remember { mutableStateOf("playback") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 520.dp)
                .heightIn(max = 580.dp),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = ObsidianCard),
            border = BorderStroke(1.dp, CinematicRed.copy(alpha = 0.35f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Tune,
                            contentDescription = "Pro Controls",
                            tint = CinematicRed,
                            modifier = Modifier.size(22.dp)
                        )
                        Column {
                            Text(
                                text = "Pro Player Tools",
                                color = TextPrimary,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "EQ • Subtitles • Zoom • A–B Loop • Dimmer",
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("pro_tools_close")
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Close", tint = TextSecondary)
                    }
                }

                // Tab Pills
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        Triple("playback", "Play", Icons.Filled.PlayArrow),
                        Triple("audio", "Audio/EQ", Icons.Filled.GraphicEq),
                        Triple("subtitles", "Subs", Icons.Filled.Subtitles),
                        Triple("display", "Display", Icons.Filled.AspectRatio)
                    ).forEach { (id, label, icon) ->
                        val selected = activeTab == id
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (selected) CinematicRed.copy(alpha = 0.22f)
                                    else Color.White.copy(alpha = 0.05f)
                                )
                                .border(
                                    1.dp,
                                    if (selected) CinematicRed else Color.Transparent,
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable { activeTab = id }
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = label,
                                tint = if (selected) CinematicRed else TextSecondary,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = label,
                                color = if (selected) TextPrimary else TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                // Tab Content
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    when (activeTab) {
                        "playback" -> {
                            // External Player & External Downloader quick actions
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ProToggleTile(
                                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                                    label = "External Player",
                                    active = false,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        onDismiss()
                                        onOpenExternalPlayer()
                                    }
                                )
                                ProToggleTile(
                                    icon = Icons.Filled.FileDownload,
                                    label = "External DL",
                                    active = false,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        onDismiss()
                                        onOpenExternalDownloader()
                                    }
                                )
                            }

                            // Repeat Mode
                            SectionLabel(
                                "Repeat Mode",
                                when (repeatMode) {
                                    Player.REPEAT_MODE_ONE -> "Repeat One"
                                    Player.REPEAT_MODE_ALL -> "Repeat All"
                                    else -> "Off"
                                }
                            )
                            OptionChipRow(
                                options = listOf(
                                    Player.REPEAT_MODE_OFF to "Off",
                                    Player.REPEAT_MODE_ONE to "One",
                                    Player.REPEAT_MODE_ALL to "All"
                                ),
                                selected = repeatMode,
                                onSelect = onRepeatModeChange
                            )

                            // Sleep Timer
                            SectionLabel(
                                "Sleep Timer",
                                if (sleepTimerRemainingSec > 0) formatSleepRemaining(sleepTimerRemainingSec) else "Off"
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(0 to "Off", 15 to "15m", 30 to "30m", 45 to "45m", 60 to "60m").forEach { (mins, label) ->
                                    val isActive = (mins == 0 && sleepTimerRemainingSec <= 0) ||
                                        (mins > 0 && sleepTimerRemainingSec > 0 && (sleepTimerRemainingSec + 59) / 60 in (mins - 2)..mins)
                                    ProChip(label = label, isActive = isActive, modifier = Modifier.weight(1f)) {
                                        onSelectSleepTimerMinutes(mins)
                                    }
                                }
                            }

                            // A-B Repeat Loop
                            val loopStatus = when {
                                loopPointAMs != null && loopPointBMs != null ->
                                    "${formatPlayerTimestamp(loopPointAMs)} → ${formatPlayerTimestamp(loopPointBMs)}"
                                loopPointAMs != null -> "A: ${formatPlayerTimestamp(loopPointAMs)}"
                                else -> "Off"
                            }
                            SectionLabel("A–B Repeat Loop", loopStatus)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onSetLoopA,
                                    modifier = Modifier.weight(1f).height(40.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, if (loopPointAMs != null) CinematicRed else Color.White.copy(alpha = 0.2f)),
                                    contentPadding = PaddingValues(horizontal = 6.dp)
                                ) {
                                    Text("Set A", color = if (loopPointAMs != null) CinematicRed else TextPrimary, fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    onClick = onSetLoopB,
                                    modifier = Modifier.weight(1f).height(40.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, if (loopPointBMs != null) CinematicRed else Color.White.copy(alpha = 0.2f)),
                                    contentPadding = PaddingValues(horizontal = 6.dp)
                                ) {
                                    Text("Set B", color = if (loopPointBMs != null) CinematicRed else TextPrimary, fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    onClick = onClearLoop,
                                    modifier = Modifier.weight(1f).height(40.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                                    contentPadding = PaddingValues(horizontal = 6.dp)
                                ) {
                                    Text("Clear", color = TextSecondary, fontSize = 12.sp)
                                }
                            }

                            // Playback Speed
                            SectionLabel("Playback Speed", String.format("%.2fx", currentSpeed))
                            Slider(
                                value = currentSpeed.coerceIn(0.25f, 3.0f),
                                onValueChange = { onSpeedChange((it * 20f).roundToInt() / 20f) },
                                valueRange = 0.25f..3.0f,
                                colors = SliderDefaults.colors(
                                    thumbColor = CinematicRed,
                                    activeTrackColor = CinematicRed,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.16f)
                                )
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                listOf(0.5f to "0.5x", 1.0f to "1x", 1.25f to "1.25x", 1.5f to "1.5x", 2.0f to "2x", 3.0f to "3x").forEach { (spd, lbl) ->
                                    ProChip(
                                        label = lbl,
                                        isActive = kotlin.math.abs(currentSpeed - spd) < 0.03f,
                                        modifier = Modifier.weight(1f)
                                    ) { onSpeedChange(spd) }
                                }
                            }

                            // Precision Step Seek
                            SectionLabel("Precision Step", formatPlayerTimestamp(currentPositionMs))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(-5000L to "-5s", -1000L to "-1s", 1000L to "+1s", 5000L to "+5s").forEach { (delta, label) ->
                                    ProChip(label = label, isActive = false, modifier = Modifier.weight(1f)) {
                                        onStepSeekMs(delta)
                                    }
                                }
                            }

                            // Auto-hide Timer
                            SectionLabel("Auto-Hide Controls", if (controlsAutoHideSec <= 0) "Manual" else "${controlsAutoHideSec}s")
                            OptionChipRow(
                                options = listOf(3 to "3s", 4 to "4s", 8 to "8s", 0 to "Off"),
                                selected = controlsAutoHideSec,
                                onSelect = onControlsAutoHideSecChange
                            )

                            // Orientation Lock
                            SectionLabel("Screen Orientation", orientationMode.replaceFirstChar { it.uppercase() })
                            OptionChipRow(
                                options = listOf("auto" to "Auto", "landscape" to "Landscape", "portrait" to "Portrait"),
                                selected = orientationMode,
                                onSelect = onOrientationModeChange
                            )
                        }

                        "audio" -> {
                            // Mute + Skip Silence
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ProToggleTile(
                                    icon = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                                    label = if (isMuted) "Muted" else "Sound On",
                                    active = isMuted,
                                    modifier = Modifier.weight(1f),
                                    onClick = onToggleMute
                                )
                                ProToggleTile(
                                    icon = Icons.Filled.FastForward,
                                    label = "Skip Silence",
                                    active = skipSilenceEnabled,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onSkipSilenceChange(!skipSilenceEnabled) }
                                )
                            }

                            // Audio Volume Boost
                            SectionLabel("Audio Boost (Loudness)", if (audioBoostPercent > 0) "+$audioBoostPercent%" else "Off")
                            Slider(
                                value = audioBoostPercent.toFloat(),
                                onValueChange = { onAudioBoostChange(it.roundToInt()) },
                                valueRange = 0f..200f,
                                colors = SliderDefaults.colors(
                                    thumbColor = CinematicRed,
                                    activeTrackColor = CinematicRed,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.16f)
                                )
                            )

                            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                            // 5-Band Equalizer Presets
                            SectionLabel("5-Band Equalizer", mxEqPresets.firstOrNull { it.id == eqPresetId }?.label ?: "Custom")
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    mxEqPresets.take(4).forEach { preset ->
                                        ProChip(preset.label, eqPresetId == preset.id, Modifier.weight(1f)) {
                                            onSelectEqPreset(preset)
                                        }
                                    }
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    mxEqPresets.drop(4).forEach { preset ->
                                        ProChip(preset.label, eqPresetId == preset.id, Modifier.weight(1f)) {
                                            onSelectEqPreset(preset)
                                        }
                                    }
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }

                            // 5-Band Sliders
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                val bands = eqBandGains.take(5)
                                bands.forEachIndexed { idx, gain ->
                                    val bandLabel = eqBandLabels.getOrElse(idx) { "B${idx + 1}" }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = bandLabel,
                                            color = TextSecondary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.width(46.dp)
                                        )
                                        Slider(
                                            value = gain.coerceIn(-1f, 1f),
                                            onValueChange = { onEqBandChange(idx, it) },
                                            valueRange = -1f..1f,
                                            modifier = Modifier.weight(1f).height(28.dp),
                                            colors = SliderDefaults.colors(
                                                thumbColor = CinematicRed,
                                                activeTrackColor = CinematicRed,
                                                inactiveTrackColor = Color.White.copy(alpha = 0.14f)
                                            )
                                        )
                                        Text(
                                            text = String.format("%+d", (gain * 15f).roundToInt()),
                                            color = if (kotlin.math.abs(gain) > 0.05f) CinematicRed else TextSecondary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.width(32.dp)
                                        )
                                    }
                                }
                            }
                        }

                        "subtitles" -> {
                            // Subtitle Text Size
                            SectionLabel("Text Size", String.format("%.1fx", subSizeScale))
                            Slider(
                                value = subSizeScale.coerceIn(0.6f, 2.0f),
                                onValueChange = { onSubSizeChange((it * 10f).roundToInt() / 10f) },
                                valueRange = 0.6f..2.0f,
                                colors = SliderDefaults.colors(
                                    thumbColor = CinematicRed,
                                    activeTrackColor = CinematicRed,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.16f)
                                )
                            )

                            // Vertical Position
                            SectionLabel("Vertical Position", subPosition.replaceFirstChar { it.uppercase() })
                            OptionChipRow(
                                options = listOf("bottom" to "Bottom", "low" to "Raised", "mid" to "Higher", "high" to "Top"),
                                selected = subPosition,
                                onSelect = onSubPositionChange
                            )

                            // Text Color
                            SectionLabel("Text Color", subColorHex.replaceFirstChar { it.uppercase() })
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(
                                    Triple("white", "White", Color.White),
                                    Triple("yellow", "Yellow", Color(0xFFFFE042)),
                                    Triple("cyan", "Cyan", Color(0xFF38BDF8)),
                                    Triple("green", "Green", Color(0xFF4ADE80))
                                ).forEach { (id, label, swatch) ->
                                    val selected = subColorHex == id
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(38.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (selected) CinematicRed.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f))
                                            .border(1.dp, if (selected) CinematicRed else Color.Transparent, RoundedCornerShape(10.dp))
                                            .clickable { onSubColorChange(id) },
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(12.dp)
                                                .clip(CircleShape)
                                                .background(swatch)
                                                .border(0.5.dp, Color.Black.copy(alpha = 0.5f), CircleShape)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(label, color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }

                            // Edge / Box Style
                            SectionLabel("Background / Edge Style", subStyle.replaceFirstChar { it.uppercase() })
                            OptionChipRow(
                                options = listOf("outline" to "Outline", "shadow" to "Shadow", "box" to "Black Box", "none" to "Clean"),
                                selected = subStyle,
                                onSelect = onSubStyleChange
                            )

                            OutlinedButton(
                                onClick = onResetSubStyle,
                                modifier = Modifier.fillMaxWidth().height(40.dp),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f))
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Reset Subtitle Styling", color = TextSecondary, fontSize = 12.sp)
                            }
                        }

                        "display" -> {
                            // Player Zoom / Aspect Mode (Fit, Crop, Stretch, Custom)
                            val activeZoomMode = PlayerZoomMode.fromResizeMode(resizeMode, videoZoomScale)
                            SectionLabel(
                                "Player Zoom Mode",
                                if (activeZoomMode == PlayerZoomMode.CUSTOM) "Custom (${(videoZoomScale * 100f).roundToInt()}%)"
                                else activeZoomMode.label
                            )
                            OptionChipRow(
                                options = listOf(
                                    PlayerZoomMode.FIT to "Fit",
                                    PlayerZoomMode.CROP to "Crop",
                                    PlayerZoomMode.STRETCH to "Stretch",
                                    PlayerZoomMode.CUSTOM to "Custom"
                                ),
                                selected = activeZoomMode,
                                onSelect = { mode ->
                                    when (mode) {
                                        PlayerZoomMode.FIT -> {
                                            onResizeModeChange(AspectRatioFrameLayout.RESIZE_MODE_FIT)
                                            onVideoZoomChange(1.0f)
                                        }
                                        PlayerZoomMode.CROP -> {
                                            onResizeModeChange(AspectRatioFrameLayout.RESIZE_MODE_ZOOM)
                                            onVideoZoomChange(1.0f)
                                        }
                                        PlayerZoomMode.STRETCH -> {
                                            onResizeModeChange(AspectRatioFrameLayout.RESIZE_MODE_FILL)
                                            onVideoZoomChange(1.0f)
                                        }
                                        PlayerZoomMode.CUSTOM -> {
                                            onResizeModeChange(AspectRatioFrameLayout.RESIZE_MODE_FIT)
                                            if (kotlin.math.abs(videoZoomScale - 1.0f) <= 0.03f) {
                                                onVideoZoomChange(1.25f)
                                            }
                                        }
                                    }
                                }
                            )

                            // Custom Pinch / Player Zoom Scale
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Custom Player Zoom", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "${(videoZoomScale * 100f).roundToInt()}%",
                                        color = if (kotlin.math.abs(videoZoomScale - 1.0f) > 0.03f) CinematicRed else TextSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (kotlin.math.abs(videoZoomScale - 1.0f) > 0.03f) {
                                        Text(
                                            text = "Reset",
                                            color = CinematicRed,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .clickable { onVideoZoomChange(1.0f) }
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Slider(
                                value = videoZoomScale.coerceIn(0.5f, 3.0f),
                                onValueChange = { onVideoZoomChange((it * 20f).roundToInt() / 20f) },
                                valueRange = 0.5f..3.0f,
                                colors = SliderDefaults.colors(
                                    thumbColor = CinematicRed,
                                    activeTrackColor = CinematicRed,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.16f)
                                )
                            )
                            Text(
                                text = "Tip: Pinch with 2 fingers directly on the player to zoom & pan.",
                                color = TextSecondary,
                                fontSize = 11.sp
                            )

                            // Night Dimmer Intensity
                            SectionLabel("Extra Night Dimmer", if (nightDimLevel > 0.01f) "${(nightDimLevel * 100f).roundToInt()}%" else "Off")
                            Slider(
                                value = nightDimLevel.coerceIn(0f, 0.8f),
                                onValueChange = onNightDimLevelChange,
                                valueRange = 0f..0.8f,
                                colors = SliderDefaults.colors(
                                    thumbColor = Color(0xFFFBBF24),
                                    activeTrackColor = Color(0xFFFBBF24),
                                    inactiveTrackColor = Color.White.copy(alpha = 0.16f)
                                )
                            )

                            // Mirror + Screenshot
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ProToggleTile(
                                    icon = Icons.Filled.Flip,
                                    label = if (isVideoMirrored) "Mirrored" else "Mirror Flip",
                                    active = isVideoMirrored,
                                    modifier = Modifier.weight(1f),
                                    onClick = onToggleMirror
                                )
                                ProToggleTile(
                                    icon = Icons.Filled.Screenshot,
                                    label = "Screenshot",
                                    active = false,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        onDismiss()
                                        onCaptureScreenshot()
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(title: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text(
            text = value,
            color = if (value == "Off" || value == "Manual") TextSecondary else CinematicRed,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun <T> OptionChipRow(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        options.forEach { (value, label) ->
            ProChip(
                label = label,
                isActive = value == selected,
                modifier = Modifier.weight(1f),
                onClick = { onSelect(value) }
            )
        }
    }
}

@Composable
private fun ProChip(
    label: String,
    isActive: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (isActive) CinematicRed.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.06f))
            .border(1.dp, if (isActive) CinematicRed else Color.Transparent, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (isActive) CinematicRed else TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ProToggleTile(
    icon: ImageVector,
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) CinematicRed.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f))
            .border(1.dp, if (active) CinematicRed else Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) CinematicRed else TextPrimary,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            color = if (active) CinematicRed else TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
