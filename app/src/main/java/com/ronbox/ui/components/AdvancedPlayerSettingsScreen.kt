package com.ronbox.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Swipe
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ronbox.data.preferences.PreferencesManager
import com.ronbox.ui.player.ExternalPlayerApp
import com.ronbox.ui.player.ExternalPlayerHelper
import com.ronbox.ui.player.formatSpeedLabel
import com.ronbox.ui.player.unifiedPlayerSpeedPresets
import com.ronbox.ui.theme.CinematicRed
import com.ronbox.ui.theme.ObsidianCard
import com.ronbox.ui.theme.ObsidianDark
import com.ronbox.ui.theme.TextPrimary
import com.ronbox.ui.theme.TextSecondary
import kotlin.math.roundToInt

/**
 * Full-screen professional Player Settings page launched from Global Settings
 * (replaces the old AlertDialog popup).
 */
@Composable
fun AdvancedPlayerSettingsScreen(
    prefs: PreferencesManager,
    onBack: () -> Unit,
    onSettingsChanged: () -> Unit = {}
) {
    val context = LocalContext.current

    BackHandler {
        onSettingsChanged()
        onBack()
    }

    // External player state
    var rememberExternalPlayer by remember { mutableStateOf(prefs.rememberExternalPlayer) }
    var savedPlayerPkg by remember { mutableStateOf(prefs.preferredExternalPlayerPackage) }
    var savedPlayerLabel by remember { mutableStateOf(prefs.preferredExternalPlayerLabel) }
    var externalPopupEnabled by remember { mutableStateOf(prefs.externalNextEpisodePopupEnabled) }
    var overlayAllowed by remember { mutableStateOf(ExternalPlayerHelper.hasOverlayPermission(context)) }
    var showPlayerPicker by remember { mutableStateOf(false) }
    val installedPlayers = remember(showPlayerPicker) {
        if (showPlayerPicker) ExternalPlayerHelper.getInstalledVideoPlayers(context) else emptyList()
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                overlayAllowed = ExternalPlayerHelper.hasOverlayPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Playback defaults
    var defaultSpeed by remember { mutableStateOf(prefs.playerDefaultSpeed) }
    var defaultResize by remember { mutableStateOf(prefs.playerDefaultResizeMode) }
    var autoHideSec by remember { mutableStateOf(prefs.playerAutoHideSeconds) }
    var autoPlayNext by remember { mutableStateOf(prefs.playerAutoPlayNext) }
    var skipSilence by remember { mutableStateOf(prefs.playerSkipSilenceDefault) }

    // Subtitle defaults
    var subScale by remember { mutableStateOf(prefs.playerDefaultSubtitleScale) }
    var subColor by remember { mutableStateOf(prefs.playerDefaultSubtitleColor) }
    var subStyle by remember { mutableStateOf(prefs.playerDefaultSubtitleStyle) }
    var subPosition by remember { mutableStateOf(prefs.playerDefaultSubtitlePosition) }

    // Audio defaults
    var audioBoost by remember { mutableStateOf(prefs.playerDefaultAudioBoost) }

    // Gestures & seeking
    var doubleTapStep by remember { mutableStateOf(prefs.playerDoubleTapSeekSec) }
    var hSeekEnabled by remember { mutableStateOf(prefs.playerHorizontalSeekEnabled) }
    var hSeekRangeSec by remember { mutableStateOf(prefs.playerHorizontalSeekRangeSec) }
    var longPressEnabled by remember { mutableStateOf(prefs.playerLongPressSpeedEnabled) }
    var longPressSpeed by remember { mutableStateOf(prefs.playerLongPressDefaultSpeed) }
    var verticalGesturesEnabled by remember { mutableStateOf(prefs.playerVerticalGesturesEnabled) }

    // Episode controls
    var skipIntroEnabled by remember { mutableStateOf(prefs.skipIntroEnabled) }
    var nextEpMode by remember { mutableStateOf(prefs.nextEpisodeTimingMode) }
    var nextEpCustomMins by remember { mutableStateOf(prefs.nextEpisodeCustomMinutes) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
    ) {
        // Sticky top bar
        Surface(
            color = ObsidianDark,
            tonalElevation = 0.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            onSettingsChanged()
                            onBack()
                        },
                        modifier = Modifier.testTag("player_settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = TextPrimary
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Player Settings",
                            color = TextPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Speed up to 8x, subtitles, audio, gestures & external player",
                            color = TextSecondary,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.07f))
            }
        }

        // Scrollable content grouped into clean M3 cards
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // ── PLAYBACK & SPEED ──
            FullScreenSettingsSection(icon = Icons.Filled.PlayArrow, title = "PLAYBACK & SPEED") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Default Playback Speed",
                        color = TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = formatSpeedLabel(defaultSpeed),
                        color = CinematicRed,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Slider(
                    value = defaultSpeed.coerceIn(0.25f, 8.0f),
                    onValueChange = { raw ->
                        val snapped = ((raw * 4f).roundToInt() / 4f).coerceIn(0.25f, 8.0f)
                        defaultSpeed = snapped
                        prefs.playerDefaultSpeed = snapped
                        onSettingsChanged()
                    },
                    valueRange = 0.25f..8.0f,
                    colors = SliderDefaults.colors(
                        thumbColor = CinematicRed,
                        activeTrackColor = CinematicRed,
                        inactiveTrackColor = Color.White.copy(alpha = 0.16f)
                    )
                )
                FullScreenChipRow(
                    title = "Speed Presets (0.25x – 8.0x)",
                    options = unifiedPlayerSpeedPresets,
                    selected = defaultSpeed,
                    onSelect = {
                        defaultSpeed = it
                        prefs.playerDefaultSpeed = it
                        onSettingsChanged()
                    }
                )

                SectionDivider()

                FullScreenChipRow(
                    title = "Default Aspect Ratio",
                    options = listOf("fit" to "Fit", "zoom" to "Zoom", "fill" to "Stretch"),
                    selected = defaultResize,
                    onSelect = {
                        defaultResize = it
                        prefs.playerDefaultResizeMode = it
                        onSettingsChanged()
                    }
                )

                SectionDivider()

                FullScreenChipRow(
                    title = "Controls Auto-Hide",
                    options = listOf(2 to "2s", 3 to "3s", 4 to "4s", 6 to "6s", 10 to "10s", 0 to "Never"),
                    selected = autoHideSec,
                    onSelect = {
                        autoHideSec = it
                        prefs.playerAutoHideSeconds = it
                        onSettingsChanged()
                    }
                )

                SectionDivider()

                FullScreenToggleRow(
                    title = "Auto-Play Next Episode",
                    subtitle = "Automatically advance when an episode ends",
                    checked = autoPlayNext,
                    onToggle = {
                        autoPlayNext = it
                        prefs.playerAutoPlayNext = it
                        onSettingsChanged()
                    }
                )

                SectionDivider()

                FullScreenToggleRow(
                    title = "Skip Silence by Default",
                    subtitle = "Automatically skip quiet gaps in dialogue",
                    checked = skipSilence,
                    onToggle = {
                        skipSilence = it
                        prefs.playerSkipSilenceDefault = it
                        onSettingsChanged()
                    }
                )
            }

            // ── SUBTITLES & APPEARANCE ──
            FullScreenSettingsSection(icon = Icons.Filled.Subtitles, title = "SUBTITLES & APPEARANCE") {
                // Live preview strip
                val previewTextColor = when (subColor) {
                    "yellow" -> Color(0xFFFACC15)
                    "cyan" -> Color(0xFF22D3EE)
                    "green" -> Color(0xFF4ADE80)
                    "orange" -> Color(0xFFFB923C)
                    else -> Color.White
                }
                val previewBgColor = when (subStyle) {
                    "box" -> Color.Black.copy(alpha = 0.72f)
                    else -> Color.Transparent
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(68.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF0E0E12))
                        .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp)),
                    contentAlignment = when (subPosition) {
                        "top" -> Alignment.TopCenter
                        "middle" -> Alignment.Center
                        else -> Alignment.BottomCenter
                    }
                ) {
                    Box(
                        modifier = Modifier
                            .padding(vertical = 8.dp, horizontal = 12.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(previewBgColor)
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "Subtitle Preview",
                            color = previewTextColor,
                            fontSize = (13f * subScale.coerceIn(0.6f, 1.8f)).sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Default Subtitle Size", color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    Text("${(subScale * 100).roundToInt()}%", color = CinematicRed, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                }
                Slider(
                    value = subScale.coerceIn(0.6f, 2.2f),
                    onValueChange = {
                        subScale = it
                        prefs.playerDefaultSubtitleScale = it
                        onSettingsChanged()
                    },
                    valueRange = 0.6f..2.2f,
                    colors = SliderDefaults.colors(
                        thumbColor = CinematicRed,
                        activeTrackColor = CinematicRed,
                        inactiveTrackColor = Color.White.copy(alpha = 0.16f)
                    )
                )
                FullScreenChipRow(
                    title = "Size Presets",
                    options = listOf(0.8f to "Small", 1.0f to "Normal", 1.25f to "Large", 1.5f to "XL", 1.9f to "Huge"),
                    selected = subScale,
                    onSelect = {
                        subScale = it
                        prefs.playerDefaultSubtitleScale = it
                        onSettingsChanged()
                    }
                )

                SectionDivider()

                FullScreenChipRow(
                    title = "Text Color",
                    options = listOf(
                        "white" to "White",
                        "yellow" to "Yellow",
                        "cyan" to "Cyan",
                        "green" to "Green",
                        "orange" to "Orange"
                    ),
                    selected = subColor,
                    onSelect = {
                        subColor = it
                        prefs.playerDefaultSubtitleColor = it
                        onSettingsChanged()
                    }
                )

                SectionDivider()

                FullScreenChipRow(
                    title = "Background / Edge Style",
                    options = listOf(
                        "outline" to "Outline",
                        "box" to "Box",
                        "shadow" to "Shadow",
                        "none" to "Clean"
                    ),
                    selected = subStyle,
                    onSelect = {
                        subStyle = it
                        prefs.playerDefaultSubtitleStyle = it
                        onSettingsChanged()
                    }
                )

                SectionDivider()

                FullScreenChipRow(
                    title = "Vertical Position",
                    options = listOf("bottom" to "Bottom", "middle" to "Middle", "top" to "Top"),
                    selected = subPosition,
                    onSelect = {
                        subPosition = it
                        prefs.playerDefaultSubtitlePosition = it
                        onSettingsChanged()
                    }
                )

                TextButton(
                    onClick = {
                        subScale = 1.0f
                        subColor = "white"
                        subStyle = "outline"
                        subPosition = "bottom"
                        prefs.playerDefaultSubtitleScale = 1.0f
                        prefs.playerDefaultSubtitleColor = "white"
                        prefs.playerDefaultSubtitleStyle = "outline"
                        prefs.playerDefaultSubtitlePosition = "bottom"
                        onSettingsChanged()
                    },
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("Reset Subtitle Defaults", color = CinematicRed, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
            }

            // ── AUDIO & LOUDNESS ──
            FullScreenSettingsSection(icon = Icons.Filled.GraphicEq, title = "AUDIO & LOUDNESS") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Default Audio Boost", color = TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = if (audioBoost > 0) "+${audioBoost}%" else "Off",
                        color = CinematicRed,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Slider(
                    value = audioBoost.toFloat().coerceIn(0f, 200f),
                    onValueChange = {
                        val v = (it / 5f).roundToInt() * 5
                        audioBoost = v
                        prefs.playerDefaultAudioBoost = v
                        onSettingsChanged()
                    },
                    valueRange = 0f..200f,
                    colors = SliderDefaults.colors(
                        thumbColor = CinematicRed,
                        activeTrackColor = CinematicRed,
                        inactiveTrackColor = Color.White.copy(alpha = 0.16f)
                    )
                )
                FullScreenChipRow(
                    title = "Boost Presets (up to +200%)",
                    options = listOf(0 to "Off", 25 to "+25%", 50 to "+50%", 100 to "+100%", 150 to "+150%", 200 to "+200%"),
                    selected = audioBoost,
                    onSelect = {
                        audioBoost = it
                        prefs.playerDefaultAudioBoost = it
                        onSettingsChanged()
                    }
                )
            }

            // ── GESTURES & SEEKING ──
            FullScreenSettingsSection(icon = Icons.Filled.Swipe, title = "GESTURES & SEEKING") {
                FullScreenChipRow(
                    title = "Double-Tap / Chain-Tap Seek",
                    options = listOf(5 to "5s", 10 to "10s", 15 to "15s", 20 to "20s", 30 to "30s"),
                    selected = doubleTapStep,
                    onSelect = {
                        doubleTapStep = it
                        prefs.playerDoubleTapSeekSec = it
                        onSettingsChanged()
                    }
                )

                SectionDivider()

                FullScreenToggleRow(
                    title = "Horizontal Swipe Seek",
                    subtitle = "Drag left or right to fast forward / rewind",
                    checked = hSeekEnabled,
                    onToggle = {
                        hSeekEnabled = it
                        prefs.playerHorizontalSeekEnabled = it
                        onSettingsChanged()
                    }
                )

                if (hSeekEnabled) {
                    Spacer(modifier = Modifier.height(4.dp))
                    FullScreenChipRow(
                        title = "Swipe Sensitivity (per screen width)",
                        options = listOf(0 to "Auto", 30 to "30s", 60 to "60s", 90 to "90s", 120 to "120s", 180 to "180s"),
                        selected = hSeekRangeSec,
                        onSelect = {
                            hSeekRangeSec = it
                            prefs.playerHorizontalSeekRangeSec = it
                            onSettingsChanged()
                        }
                    )
                }

                SectionDivider()

                FullScreenToggleRow(
                    title = "Long-Press Speed Control",
                    subtitle = "Hold for fast forward & slide horizontally to tune speed",
                    checked = longPressEnabled,
                    onToggle = {
                        longPressEnabled = it
                        prefs.playerLongPressSpeedEnabled = it
                        onSettingsChanged()
                    }
                )

                if (longPressEnabled) {
                    Spacer(modifier = Modifier.height(4.dp))
                    FullScreenChipRow(
                        title = "Initial Hold Speed (up to 8x)",
                        options = listOf(
                            1.5f to "1.5x",
                            2.0f to "2.0x",
                            2.5f to "2.5x",
                            3.0f to "3.0x",
                            4.0f to "4.0x",
                            6.0f to "6.0x",
                            8.0f to "8.0x"
                        ),
                        selected = longPressSpeed,
                        onSelect = {
                            longPressSpeed = it
                            prefs.playerLongPressDefaultSpeed = it
                            onSettingsChanged()
                        }
                    )
                }

                SectionDivider()

                FullScreenToggleRow(
                    title = "Brightness & Volume Swipes",
                    subtitle = "Drag vertically on left for brightness, right for volume",
                    checked = verticalGesturesEnabled,
                    onToggle = {
                        verticalGesturesEnabled = it
                        prefs.playerVerticalGesturesEnabled = it
                        onSettingsChanged()
                    }
                )
            }

            // ── EPISODE CONTROLS ──
            FullScreenSettingsSection(icon = Icons.Filled.Speed, title = "EPISODE CONTROLS") {
                FullScreenToggleRow(
                    title = "Skip Intro Button",
                    subtitle = "Show Skip Intro on supported episodes",
                    checked = skipIntroEnabled,
                    onToggle = {
                        skipIntroEnabled = it
                        prefs.skipIntroEnabled = it
                        onSettingsChanged()
                    }
                )

                SectionDivider()

                Text(
                    text = "Next Episode Button Timing",
                    fontSize = 13.5.sp,
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(4.dp))
                val timingOptions = listOf(
                    Triple("ending_5m", "Ending 5 min", "Show during the last 5 minutes"),
                    Triple("from_start", "From start", "Always show from the start of episode"),
                    Triple("custom", "Custom", "Choose custom minutes before end")
                )
                timingOptions.forEach { (modeId, title, desc) ->
                    val isSelected = nextEpMode == modeId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isSelected) CinematicRed.copy(alpha = 0.14f) else Color.Transparent)
                            .clickable {
                                nextEpMode = modeId
                                prefs.nextEpisodeTimingMode = modeId
                                onSettingsChanged()
                            }
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = {
                                nextEpMode = modeId
                                prefs.nextEpisodeTimingMode = modeId
                                onSettingsChanged()
                            },
                            colors = RadioButtonDefaults.colors(
                                selectedColor = CinematicRed,
                                unselectedColor = TextSecondary
                            )
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Column {
                            Text(
                                text = title,
                                color = TextPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                            )
                            Text(desc, color = TextSecondary, fontSize = 11.5.sp)
                        }
                    }
                }
                if (nextEpMode == "custom") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Slider(
                            value = nextEpCustomMins.toFloat(),
                            onValueChange = {
                                val v = it.toInt()
                                nextEpCustomMins = v
                                prefs.nextEpisodeCustomMinutes = v
                                onSettingsChanged()
                            },
                            valueRange = 1f..15f,
                            steps = 13,
                            modifier = Modifier.weight(1f),
                            colors = SliderDefaults.colors(
                                thumbColor = CinematicRed,
                                activeTrackColor = CinematicRed,
                                inactiveTrackColor = Color.White.copy(alpha = 0.18f)
                            )
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(CinematicRed.copy(alpha = 0.16f))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "${nextEpCustomMins}m",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                        }
                    }
                }
            }

            // ── EXTERNAL PLAYER ──
            FullScreenSettingsSection(icon = Icons.Filled.Tv, title = "EXTERNAL PLAYER") {
                FullScreenToggleRow(
                    title = "Remember Last External Player",
                    subtitle = "Play Next/Prev episodes directly without asking each time",
                    checked = rememberExternalPlayer,
                    onToggle = {
                        rememberExternalPlayer = it
                        prefs.rememberExternalPlayer = it
                        onSettingsChanged()
                    }
                )

                SectionDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = "Preferred External Player",
                            color = TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (savedPlayerLabel.isNotBlank()) savedPlayerLabel else "Always ask on first launch",
                            color = if (savedPlayerLabel.isNotBlank()) Color(0xFF2DD4BF) else TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (savedPlayerPkg.isNotBlank()) {
                        IconButton(
                            onClick = {
                                prefs.clearPreferredExternalPlayer()
                                savedPlayerPkg = ""
                                savedPlayerLabel = ""
                                onSettingsChanged()
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = "Clear remembered player",
                                tint = Color(0xFFFCA5A5),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { showPlayerPicker = true },
                        modifier = Modifier.testTag("choose_external_player_button"),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Choose Player", color = TextPrimary, fontSize = 12.5.sp)
                    }
                    if (savedPlayerPkg.isNotBlank()) {
                        TextButton(
                            onClick = {
                                prefs.clearPreferredExternalPlayer()
                                savedPlayerPkg = ""
                                savedPlayerLabel = ""
                                onSettingsChanged()
                            }
                        ) {
                            Text("Always Ask", color = TextSecondary, fontSize = 12.5.sp)
                        }
                    }
                }

                SectionDivider()

                FullScreenToggleRow(
                    title = "Floating Episode Toolbar",
                    subtitle = if (externalPopupEnabled && !overlayAllowed) {
                        "Tap to grant 'Display over other apps' permission"
                    } else {
                        "Prev, Episodes, Download, Next over external players"
                    },
                    subtitleColor = if (externalPopupEnabled && !overlayAllowed) Color(0xFFFBBF24) else TextSecondary,
                    checked = externalPopupEnabled,
                    onToggle = { checked ->
                        externalPopupEnabled = checked
                        prefs.externalNextEpisodePopupEnabled = checked
                        if (checked && !ExternalPlayerHelper.hasOverlayPermission(context)) {
                            ExternalPlayerHelper.openOverlayPermissionSettings(context)
                        }
                        onSettingsChanged()
                    }
                )
                if (externalPopupEnabled && !overlayAllowed) {
                    TextButton(
                        onClick = { ExternalPlayerHelper.openOverlayPermissionSettings(context) },
                        modifier = Modifier.testTag("grant_overlay_permission_button")
                    ) {
                        Text(
                            text = "Grant Overlay Permission",
                            color = CinematicRed,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showPlayerPicker) {
        FullScreenExternalPlayerPickerDialog(
            players = installedPlayers,
            currentPackage = savedPlayerPkg,
            onSelect = { app ->
                prefs.setPreferredExternalPlayer(app.packageName, app.className, app.label)
                savedPlayerPkg = app.packageName
                savedPlayerLabel = app.label
                showPlayerPicker = false
                onSettingsChanged()
            },
            onDismiss = { showPlayerPicker = false }
        )
    }
}

@Composable
private fun FullScreenSettingsSection(
    icon: ImageVector,
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = CinematicRed,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = title,
                color = TextSecondary.copy(alpha = 0.85f),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = ObsidianCard),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content
            )
        }
    }
}

@Composable
private fun SectionDivider() {
    HorizontalDivider(
        color = Color.White.copy(alpha = 0.06f),
        modifier = Modifier.padding(vertical = 4.dp)
    )
}

@Composable
private fun FullScreenToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onToggle: (Boolean) -> Unit,
    subtitleColor: Color = TextSecondary
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontSize = 14.sp, color = TextPrimary, fontWeight = FontWeight.SemiBold)
            Text(subtitle, fontSize = 11.5.sp, color = subtitleColor)
        }
        Switch(
            checked = checked,
            onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = CinematicRed
            )
        )
    }
}

@Composable
private fun <T> FullScreenChipRow(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            color = TextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(bottom = 6.dp)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            options.forEach { (value, label) ->
                val isSelected = selected == value
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSelected) CinematicRed.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f))
                        .border(
                            width = 1.dp,
                            color = if (isSelected) CinematicRed else Color.White.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable { onSelect(value) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (isSelected) Color.White else TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun FullScreenExternalPlayerPickerDialog(
    players: List<ExternalPlayerApp>,
    currentPackage: String,
    onSelect: (ExternalPlayerApp) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianCard,
        shape = RoundedCornerShape(18.dp),
        title = {
            Text("Choose External Player", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        },
        text = {
            if (players.isEmpty()) {
                Text(
                    text = "No external video players found. Install MX Player, VLC, or MPV.",
                    color = TextSecondary,
                    fontSize = 13.sp
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    players.forEach { app ->
                        val isSelected = app.packageName == currentPackage
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isSelected) CinematicRed.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.04f))
                                .clickable { onSelect(app) }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = app.label,
                                    color = TextPrimary,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = app.packageName,
                                    color = TextSecondary,
                                    fontSize = 10.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = "Selected",
                                    tint = CinematicRed,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = TextSecondary)
            }
        }
    )
}
