package com.ronbox.ui.player

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import com.ronbox.data.preferences.PreferencesManager
import com.ronbox.ui.theme.CinematicRed
import com.ronbox.ui.theme.TextPrimary
import com.ronbox.ui.theme.TextSecondary
import kotlin.math.abs
import kotlin.math.roundToInt

/** Speed presets extending up to 8x */
val unifiedPlayerSpeedPresets = listOf(
    0.25f to "0.25x",
    0.5f to "0.5x",
    0.75f to "0.75x",
    1.0f to "1.0x",
    1.25f to "1.25x",
    1.5f to "1.5x",
    1.75f to "1.75x",
    2.0f to "2.0x",
    2.5f to "2.5x",
    3.0f to "3.0x",
    4.0f to "4.0x",
    5.0f to "5.0x",
    6.0f to "6.0x",
    8.0f to "8.0x"
)

fun formatSpeedLabel(speed: Float): String {
    val rounded = (speed * 100f).roundToInt() / 100f
    return if (rounded % 1f == 0f) "${rounded.toInt()}.0x" else "${rounded}x"
}

/**
 * Unified single-menu Playback Settings using the classic Playback Settings visual theme
 * (ObsidianDark surface, clean white icon + label rows, CinematicRed bold active value).
 * Merges every Pro Tools control into one place with speeds up to 8x and deep subtitle options.
 */
@Composable
fun UnifiedPlayerSettingsRows(
    context: Context,
    prefs: PreferencesManager,
    proState: MxPlayerProState,
    isCastConnected: Boolean,
    onCastClick: () -> Unit,
    currentDubLabel: String,
    dubRowTitle: String,
    currentSubtitleLabel: String,
    currentQualityLabel: String,
    selectedSpeed: Float,
    isTvShow: Boolean,
    isHardwareDecoder: Boolean,
    onToggleDecoder: () -> Unit,
    currentResizeMode: Int,
    onResizeModeChange: (Int) -> Unit,
    onNightModeChange: (Boolean) -> Unit,
    currentPositionMs: Long,
    onCaptureScreenshot: () -> Unit,
    onOpenExternalPlayer: () -> Unit,
    onOpenExternalDownloader: () -> Unit,
    onNavigateSubSheet: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        // ── CORE PLAYBACK ──
        OldThemeSettingsSectionHeader("PLAYBACK")

        OldThemeSettingRow(
            icon = if (isCastConnected) Icons.Filled.CastConnected else Icons.Filled.Cast,
            title = "Cast to TV",
            value = if (isCastConnected) "Connected" else "Not connected",
            valueColor = if (isCastConnected) Color(0xFF10B981) else CinematicRed,
            onClick = onCastClick
        )
        OldThemeSettingRow(
            icon = Icons.AutoMirrored.Filled.VolumeUp,
            title = dubRowTitle,
            value = currentDubLabel,
            onClick = { onNavigateSubSheet("language") }
        )
        OldThemeSettingRow(
            icon = Icons.Filled.HighQuality,
            title = "Video Quality",
            value = currentQualityLabel,
            onClick = { onNavigateSubSheet("quality") }
        )
        OldThemeSettingRow(
            icon = Icons.Filled.Speed,
            title = "Playback Speed",
            value = formatSpeedLabel(selectedSpeed),
            onClick = { onNavigateSubSheet("speed") }
        )
        if (isTvShow) {
            OldThemeSettingRow(
                icon = Icons.AutoMirrored.Filled.MenuBook,
                title = "Episodes List",
                value = "View",
                onClick = { onNavigateSubSheet("episodes") }
            )
        }

        // ── SUBTITLES ──
        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = Color.White.copy(alpha = 0.08f))
        OldThemeSettingsSectionHeader("SUBTITLES")

        OldThemeSettingRow(
            icon = Icons.Filled.ClosedCaption,
            title = "Subtitle Track",
            value = currentSubtitleLabel,
            onClick = { onNavigateSubSheet("subtitle") }
        )
        OldThemeSettingRow(
            icon = Icons.Filled.Subtitles,
            title = "Subtitle Style & Size",
            value = "${(proState.subSizeScale * 100).roundToInt()}% · ${proState.subColorHex.replaceFirstChar { it.uppercase() }}",
            onClick = { onNavigateSubSheet("subtitle_style") }
        )

        // ── AUDIO & SOUND ──
        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = Color.White.copy(alpha = 0.08f))
        OldThemeSettingsSectionHeader("AUDIO & SOUND")

        OldThemeSettingRow(
            icon = Icons.Filled.GraphicEq,
            title = "Equalizer & Boost",
            value = buildString {
                append(proState.eqPresetId.replaceFirstChar { it.uppercase() })
                if (proState.audioBoostPercent > 0) append(" · +${proState.audioBoostPercent}%")
            },
            onClick = { onNavigateSubSheet("eq") }
        )
        OldThemeToggleRow(
            icon = Icons.Filled.VoiceOverOff,
            title = "Skip Silence",
            checked = proState.skipSilenceEnabled,
            onCheckedChange = {
                proState.skipSilenceEnabled = it
                prefs.playerSkipSilenceDefault = it
            }
        )
        OldThemeToggleRow(
            icon = if (proState.isPlayerMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
            title = "Mute Audio",
            checked = proState.isPlayerMuted,
            onCheckedChange = { proState.isPlayerMuted = it }
        )

        // ── VIDEO & DISPLAY ──
        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = Color.White.copy(alpha = 0.08f))
        OldThemeSettingsSectionHeader("VIDEO & DISPLAY")

        OldThemeSettingRow(
            icon = Icons.Filled.Memory,
            title = "Decoder Mode",
            value = if (isHardwareDecoder) "HW (Hardware)" else "SW (Software)",
            onClick = onToggleDecoder
        )
        val resizeLabel = when (currentResizeMode) {
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "Zoom"
            AspectRatioFrameLayout.RESIZE_MODE_FILL -> "Stretch"
            else -> "Fit"
        }
        OldThemeSettingRow(
            icon = Icons.Filled.AspectRatio,
            title = "Aspect Ratio",
            value = resizeLabel,
            onClick = {
                val next = when (currentResizeMode) {
                    AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                    else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                }
                onResizeModeChange(next)
                proState.resetZoom()
                prefs.playerDefaultResizeMode = when (next) {
                    AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "zoom"
                    AspectRatioFrameLayout.RESIZE_MODE_FILL -> "fill"
                    else -> "fit"
                }
            }
        )
        OldThemeToggleRow(
            icon = Icons.Filled.Flip,
            title = "Mirror / Flip Video",
            checked = proState.isVideoMirrored,
            onCheckedChange = { proState.isVideoMirrored = it }
        )
        OldThemeSettingRow(
            icon = Icons.Filled.Bedtime,
            title = "Night Dimmer",
            value = if (proState.nightDimLevel <= 0.01f) "Off" else "${(proState.nightDimLevel * 100).roundToInt()}%",
            onClick = {
                val next = when {
                    proState.nightDimLevel < 0.05f -> 0.25f
                    proState.nightDimLevel < 0.35f -> 0.45f
                    proState.nightDimLevel < 0.55f -> 0.65f
                    else -> 0f
                }
                proState.nightDimLevel = next
                onNightModeChange(next > 0.01f)
            }
        )
        OldThemeSettingRow(
            icon = Icons.Filled.ScreenRotation,
            title = "Orientation",
            value = proState.orientationMode.replaceFirstChar { it.uppercase() },
            onClick = {
                proState.orientationMode = when (proState.orientationMode) {
                    "auto" -> "landscape"
                    "landscape" -> "portrait"
                    else -> "auto"
                }
            }
        )
        OldThemeSettingRow(
            icon = Icons.Filled.Timer,
            title = "Controls Auto-Hide",
            value = if (proState.controlsAutoHideSec == 0) "Never" else "${proState.controlsAutoHideSec}s",
            onClick = {
                val next = when (proState.controlsAutoHideSec) {
                    2 -> 4
                    4 -> 6
                    6 -> 10
                    10 -> 0
                    else -> 2
                }
                proState.controlsAutoHideSec = next
                prefs.playerAutoHideSeconds = next
            }
        )

        // ── TOOLS & EXTRAS ──
        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = Color.White.copy(alpha = 0.08f))
        OldThemeSettingsSectionHeader("TOOLS & EXTRAS")

        OldThemeSettingRow(
            icon = Icons.Filled.BedtimeOff,
            title = "Sleep Timer",
            value = if (proState.sleepTimerRemainingSec > 0) formatSleepRemaining(proState.sleepTimerRemainingSec) else "Off",
            onClick = { onNavigateSubSheet("sleep_timer") }
        )
        OldThemeSettingRow(
            icon = Icons.Filled.Repeat,
            title = "Repeat Mode",
            value = when (proState.repeatMode) {
                Player.REPEAT_MODE_ONE -> "Repeat One"
                Player.REPEAT_MODE_ALL -> "Repeat All"
                else -> "Off"
            },
            onClick = {
                proState.repeatMode = when (proState.repeatMode) {
                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ONE
                    Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_ALL
                    else -> Player.REPEAT_MODE_OFF
                }
            }
        )
        OldThemeSettingRow(
            icon = Icons.Filled.Loop,
            title = "A–B Loop",
            value = when {
                proState.loopPointAMs != null && proState.loopPointBMs != null ->
                    "${formatPlayerTimestamp(proState.loopPointAMs!!)}–${formatPlayerTimestamp(proState.loopPointBMs!!)}"
                proState.loopPointAMs != null -> "A: ${formatPlayerTimestamp(proState.loopPointAMs!!)}"
                else -> "Tap to set A"
            },
            onClick = {
                when {
                    proState.loopPointAMs == null -> {
                        proState.loopPointAMs = currentPositionMs.coerceAtLeast(0L)
                        Toast.makeText(context, "Loop point A set", Toast.LENGTH_SHORT).show()
                    }
                    proState.loopPointBMs == null -> {
                        if (currentPositionMs > proState.loopPointAMs!!) {
                            proState.loopPointBMs = currentPositionMs
                            Toast.makeText(context, "A–B Loop active", Toast.LENGTH_SHORT).show()
                        } else {
                            proState.loopPointAMs = null
                            Toast.makeText(context, "Loop cleared", Toast.LENGTH_SHORT).show()
                        }
                    }
                    else -> {
                        proState.loopPointAMs = null
                        proState.loopPointBMs = null
                        Toast.makeText(context, "A–B Loop cleared", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
        OldThemeSettingRow(
            icon = Icons.Filled.Screenshot,
            title = "Capture Screenshot",
            value = "Save",
            onClick = onCaptureScreenshot
        )
        OldThemeSettingRow(
            icon = Icons.AutoMirrored.Filled.OpenInNew,
            title = "Open External Player",
            value = "Launch",
            onClick = onOpenExternalPlayer
        )
        OldThemeSettingRow(
            icon = Icons.Filled.Download,
            title = "External Downloader",
            value = "Send",
            onClick = onOpenExternalDownloader
        )
    }
}

@Composable
fun UnifiedSpeedSelectorContent(
    currentSpeed: Float,
    onSpeedChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Custom Speed (0.25x – 8.0x)", color = TextSecondary, fontSize = 12.sp)
            Text(formatSpeedLabel(currentSpeed), color = CinematicRed, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = currentSpeed.coerceIn(0.25f, 8.0f),
            onValueChange = { raw ->
                val snapped = (raw * 4f).roundToInt() / 4f
                onSpeedChange(snapped.coerceIn(0.25f, 8.0f))
            },
            valueRange = 0.25f..8.0f,
            colors = SliderDefaults.colors(
                thumbColor = CinematicRed,
                activeTrackColor = CinematicRed,
                inactiveTrackColor = Color.White.copy(alpha = 0.16f)
            )
        )
        val chunked = unifiedPlayerSpeedPresets.chunked(3)
        chunked.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                row.forEach { (speedVal, label) ->
                    val isSelected = abs(currentSpeed - speedVal) < 0.04f
                    Button(
                        onClick = { onSpeedChange(speedVal) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isSelected) Color(0xFF115E59) else Color(0xFF2D2D30)
                        ),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                        modifier = Modifier.weight(1f).height(44.dp)
                    ) {
                        Text(
                            text = label,
                            color = if (isSelected) Color(0xFF2DD4BF) else Color.White,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
fun UnifiedSubtitleStyleContent(
    proState: MxPlayerProState,
    prefs: PreferencesManager
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Font Size", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text("${(proState.subSizeScale * 100).roundToInt()}%", color = CinematicRed, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = proState.subSizeScale.coerceIn(0.6f, 2.2f),
            onValueChange = {
                proState.subSizeScale = it
                prefs.playerDefaultSubtitleScale = it
            },
            valueRange = 0.6f..2.2f,
            colors = SliderDefaults.colors(
                thumbColor = CinematicRed,
                activeTrackColor = CinematicRed,
                inactiveTrackColor = Color.White.copy(alpha = 0.16f)
            )
        )

        Text("Text Color", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            listOf("white" to "White", "yellow" to "Yellow", "cyan" to "Cyan", "green" to "Green", "orange" to "Orange").forEach { (hex, label) ->
                val active = proState.subColorHex == hex
                Button(
                    onClick = {
                        proState.subColorHex = hex
                        prefs.playerDefaultSubtitleColor = hex
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = if (active) Color(0xFF115E59) else Color(0xFF2D2D30)),
                    contentPadding = PaddingValues(horizontal = 4.dp),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f).height(40.dp)
                ) {
                    Text(label, color = if (active) Color(0xFF2DD4BF) else Color.White, fontSize = 11.sp, maxLines = 1)
                }
            }
        }

        Text("Background / Edge Style", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            listOf("outline" to "Outline", "box" to "Box", "shadow" to "Shadow", "none" to "Clean").forEach { (id, label) ->
                val active = proState.subStyle == id
                Button(
                    onClick = {
                        proState.subStyle = id
                        prefs.playerDefaultSubtitleStyle = id
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = if (active) Color(0xFF115E59) else Color(0xFF2D2D30)),
                    contentPadding = PaddingValues(horizontal = 4.dp),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f).height(40.dp)
                ) {
                    Text(label, color = if (active) Color(0xFF2DD4BF) else Color.White, fontSize = 11.5.sp, maxLines = 1)
                }
            }
        }

        Text("Vertical Position", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            listOf("bottom" to "Bottom", "middle" to "Middle", "top" to "Top").forEach { (id, label) ->
                val active = proState.subPosition == id
                Button(
                    onClick = {
                        proState.subPosition = id
                        prefs.playerDefaultSubtitlePosition = id
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = if (active) Color(0xFF115E59) else Color(0xFF2D2D30)),
                    contentPadding = PaddingValues(horizontal = 6.dp),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f).height(40.dp)
                ) {
                    Text(label, color = if (active) Color(0xFF2DD4BF) else Color.White, fontSize = 12.sp, maxLines = 1)
                }
            }
        }

        TextButton(
            onClick = {
                proState.resetSubtitleStyle()
                prefs.playerDefaultSubtitleScale = 1.0f
                prefs.playerDefaultSubtitleColor = "white"
                prefs.playerDefaultSubtitleStyle = "outline"
                prefs.playerDefaultSubtitlePosition = "bottom"
            },
            modifier = Modifier.align(Alignment.End)
        ) {
            Text("Reset to Default", color = CinematicRed, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun UnifiedEqAndBoostContent(
    proState: MxPlayerProState,
    prefs: PreferencesManager
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Audio Boost (Loudness)", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(if (proState.audioBoostPercent > 0) "+${proState.audioBoostPercent}%" else "Off", color = CinematicRed, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = proState.audioBoostPercent.toFloat().coerceIn(0f, 200f),
            onValueChange = {
                val v = (it / 5f).roundToInt() * 5
                proState.audioBoostPercent = v
                prefs.playerDefaultAudioBoost = v
            },
            valueRange = 0f..200f,
            colors = SliderDefaults.colors(
                thumbColor = CinematicRed,
                activeTrackColor = CinematicRed,
                inactiveTrackColor = Color.White.copy(alpha = 0.16f)
            )
        )

        Text("Equalizer Presets", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        mxEqPresets.chunked(3).forEach { row ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { preset ->
                    val active = proState.eqPresetId == preset.id
                    Button(
                        onClick = {
                            proState.eqPresetId = preset.id
                            proState.eqBandGains = preset.gains
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = if (active) Color(0xFF115E59) else Color(0xFF2D2D30)),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).height(42.dp)
                    ) {
                        Text(preset.label, color = if (active) Color(0xFF2DD4BF) else Color.White, fontSize = 12.sp, maxLines = 1)
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
fun UnifiedSleepTimerContent(
    sleepTimerRemainingSec: Int,
    onSelectMinutes: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        val options = listOf(0 to "Off", 15 to "15 min", 30 to "30 min", 45 to "45 min", 60 to "60 min", 90 to "90 min")
        options.chunked(2).forEach { row ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (mins, label) ->
                    val active = if (mins == 0) sleepTimerRemainingSec == 0 else abs(sleepTimerRemainingSec / 60 - mins) <= 1 && sleepTimerRemainingSec > 0
                    Button(
                        onClick = { onSelectMinutes(mins) },
                        colors = ButtonDefaults.buttonColors(containerColor = if (active) Color(0xFF115E59) else Color(0xFF2D2D30)),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).height(46.dp)
                    ) {
                        Text(label, color = if (active) Color(0xFF2DD4BF) else Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
private fun OldThemeSettingsSectionHeader(title: String) {
    Text(
        text = title,
        color = TextSecondary.copy(alpha = 0.72f),
        fontSize = 10.5.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp,
        modifier = Modifier.padding(top = 6.dp, bottom = 4.dp)
    )
}

@Composable
private fun OldThemeSettingRow(
    icon: ImageVector,
    title: String,
    value: String,
    valueColor: Color = CinematicRed,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(14.dp))
            Text(title, color = Color.White, fontSize = 14.sp)
        }
        Text(value, color = valueColor, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun OldThemeToggleRow(
    icon: ImageVector,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(14.dp))
            Text(title, color = Color.White, fontSize = 14.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = CinematicRed
            )
        )
    }
}
