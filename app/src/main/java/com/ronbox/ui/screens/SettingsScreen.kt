package com.ronbox.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.MergeType
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.launch
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.ronbox.R
import com.ronbox.ui.theme.*
import com.ronbox.ui.viewmodel.MovieViewModel
import android.widget.Toast

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: MovieViewModel,
    onNavigateToHistory: () -> Unit = {},
    onNavigateToWatchlist: () -> Unit = {},
    onNavigateToManageCategories: () -> Unit = {},
    onBack: () -> Unit = {}
) {
    var showLoginForm by remember { mutableStateOf(false) }
    var showMxNoLoginDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var showPlayerSettingsScreen by remember { mutableStateOf(false) }
    val globalPrefs = remember(context) { com.ronbox.data.preferences.PreferencesManager(context) }
    var playerSummaryVersion by remember { mutableStateOf(0) }
    val history by viewModel.historyList.collectAsState()
    val favorites by viewModel.favoritesList.collectAsState()

    val groupedHistory = remember(history) {
        history.groupBy { it.subjectId }.map { it.value.first() }
    }

    LaunchedEffect(viewModel.isLoggedIn, viewModel.isAniFam) {
        if (viewModel.isLoggedIn) {
            viewModel.checkUserSession()
            showLoginForm = false
            if (viewModel.isAniFam) {
                viewModel.syncAniFamHistory()
            }
        }
    }

    if (showPlayerSettingsScreen) {
        com.ronbox.ui.components.AdvancedPlayerSettingsScreen(
            prefs = globalPrefs,
            onBack = {
                playerSummaryVersion++
                showPlayerSettingsScreen = false
            },
            onSettingsChanged = {
                playerSummaryVersion++
            }
        )
        return
    }

    BackHandler(enabled = showLoginForm) {
        showLoginForm = false
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        if (viewModel.isLoggedIn || !showLoginForm) {
            val user = viewModel.currentUserProfile
            var showEditNicknameDialog by remember { mutableStateOf(false) }
            var editNickname by remember { mutableStateOf(user?.nickname ?: "") }

            val photoPickerLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                contract = androidx.activity.result.contract.ActivityResultContracts.GetContent()
            ) { uri: android.net.Uri? ->
                if (uri != null) {
                    try {
                        val inputStream = context.contentResolver.openInputStream(uri)
                        val bytes = inputStream?.readBytes()
                        if (bytes != null) {
                            viewModel.uploadAvatarAndModifyProfile(
                                nickname = user?.nickname ?: "",
                                imageBytes = bytes,
                                onSuccess = {
                                    Toast.makeText(context, "Avatar updated", Toast.LENGTH_SHORT).show()
                                },
                                onError = { err ->
                                    Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                                }
                            )
                        }
                    } catch (e: Exception) {
                        Toast.makeText(context, "Failed to load image: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                }
            }

            if (showMxNoLoginDialog) {
                AlertDialog(
                    onDismissRequest = { showMxNoLoginDialog = false },
                    containerColor = ObsidianCard,
                    title = {
                        Text(
                            text = "Not Supported",
                            color = TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    text = {
                        Image(
                            painter = painterResource(id = R.drawable.img_mx_cat_1),
                            contentDescription = "Not Supported",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(240.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                    },
                    confirmButton = {
                        Button(
                            onClick = { showMxNoLoginDialog = false },
                            colors = ButtonDefaults.buttonColors(containerColor = CinematicRed)
                        ) {
                            Text("Got It", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                )
            }

            if (showEditNicknameDialog && viewModel.isLoggedIn) {
                AlertDialog(
                    onDismissRequest = { showEditNicknameDialog = false },
                    title = { Text("Edit Nickname", color = TextPrimary, fontWeight = FontWeight.Bold) },
                    text = {
                        OutlinedTextField(
                            value = editNickname,
                            onValueChange = { editNickname = it },
                            label = { Text("Nickname") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary,
                                focusedBorderColor = CinematicRed,
                                unfocusedBorderColor = Color.Gray.copy(alpha = 0.3f)
                            )
                        )
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                viewModel.updateProfile(
                                    nickname = editNickname,
                                    avatar = user?.avatar ?: "",
                                    onSuccess = {
                                        Toast.makeText(context, "Nickname updated", Toast.LENGTH_SHORT).show()
                                        showEditNicknameDialog = false
                                    },
                                    onError = { err ->
                                        Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                                    }
                                )
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = CinematicRed)
                        ) {
                            Text("Save", fontWeight = FontWeight.Bold)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showEditNicknameDialog = false }) {
                            Text("Cancel", color = TextSecondary)
                        }
                    },
                    containerColor = ObsidianCard
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.Top
            ) {
                // Settings Header (Account & Profile live on the Profile button)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("settings_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = TextPrimary
                            )
                        }
                        Column {
                            Text(
                                text = "Settings",
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Text(
                                text = "Global preferences & controls",
                                fontSize = 11.5.sp,
                                color = TextSecondary
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = CinematicRed.copy(alpha = 0.16f),
                        border = BorderStroke(0.75.dp, CinematicRed.copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = "v2.2.4",
                            color = CinematicRed,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Section Label: PREFERENCES
                Text(
                    text = "PREFERENCES",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextSecondary.copy(alpha = 0.8f),
                    letterSpacing = 1.sp,
                    modifier = Modifier.padding(start = 6.dp, bottom = 8.dp)
                )

                // Group 2: Content & Feed Preferences (Location + Manage Categories + Manage Providers)
                var showLocationDialog by remember { mutableStateOf(false) }
                var showProviderDialog by remember { mutableStateOf(false) }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // App Mode Row (Movie-Series / Mangas / Music — backend always uses all providers & URLs)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showProviderDialog = true }
                                .padding(14.dp)
                                .testTag("settings_app_mode_row"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(CinematicRed.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = when (viewModel.appUiMode) {
                                            com.ronbox.data.preferences.PreferencesManager.MODE_MANGAS -> Icons.AutoMirrored.Filled.MenuBook
                                            com.ronbox.data.preferences.PreferencesManager.MODE_MUSIC -> Icons.Filled.MusicNote
                                            else -> Icons.Filled.Movie
                                        },
                                        contentDescription = "App Mode",
                                        tint = CinematicRed,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = "App Mode",
                                        fontSize = 15.sp,
                                        color = TextPrimary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = when (viewModel.appUiMode) {
                                            com.ronbox.data.preferences.PreferencesManager.MODE_MANGAS -> "Mangas · All sources & languages active"
                                            com.ronbox.data.preferences.PreferencesManager.MODE_MUSIC -> "Music · All audio services active"
                                            else -> "Movie-Series · All backends & URLs active"
                                        },
                                        fontSize = 12.sp,
                                        color = TextSecondary,
                                        maxLines = 2
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.Filled.ChevronRight,
                                contentDescription = "Switch App Mode",
                                tint = TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        if (!viewModel.isMxPlayer && !viewModel.isPikaShow) {
                            HorizontalDivider(
                                color = Color.White.copy(alpha = 0.06f),
                                thickness = 1.dp,
                                modifier = Modifier.padding(horizontal = 14.dp)
                            )
                        }

                        // Preferences: Watch Together (W2G) for AniFam, Location for MovieBox
                        if (viewModel.isAniFam) {
                            var showW2GScreen by remember { mutableStateOf(false) }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.loadPublicW2GRooms()
                                        showW2GScreen = true
                                    }
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.Groups,
                                        contentDescription = "Watch Together",
                                        tint = TextPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column {
                                        Text(
                                            text = "Watch Together (W2G)",
                                            fontSize = 15.sp,
                                            color = TextPrimary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "Browse live rooms & join party",
                                            fontSize = 12.sp,
                                            color = TextSecondary
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = Icons.Filled.ChevronRight,
                                    contentDescription = "Navigate",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            if (showW2GScreen) {
                                WatchTogetherHubDialog(
                                    viewModel = viewModel,
                                    onDismiss = { showW2GScreen = false }
                                )
                            }

                            HorizontalDivider(
                                color = Color.White.copy(alpha = 0.06f),
                                thickness = 1.dp,
                                modifier = Modifier.padding(horizontal = 14.dp)
                            )
                        } else if (false && viewModel.isMovieBox) {
                            // Location Selection Row (MovieBox only - hidden while MovieBox enforces IP-based region)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showLocationDialog = true }
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.LocationOn,
                                        contentDescription = "Location",
                                        tint = TextPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column {
                                        Text(
                                            text = "Location",
                                            fontSize = 15.sp,
                                            color = TextPrimary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = when (viewModel.customCountryIso.lowercase()) {
                                                "us" -> "United States"
                                                "au" -> "Australia"
                                                "de" -> "Germany"
                                                "nl" -> "Netherlands"
                                                "fr" -> "France"
                                                "it" -> "Italy"
                                                "mx" -> "Mexico"
                                                "id" -> "Indonesia"
                                                "ph" -> "Philippines"
                                                "my" -> "Malaysia"
                                                "br" -> "Brazil"
                                                "ru" -> "Russia"
                                                "ke" -> "Kenya"
                                                "ng" -> "Nigeria"
                                                "ci" -> "Cote D'Ivoire"
                                                "dz" -> "Algeria"
                                                "pk" -> "Pakistan"
                                                "bd" -> "Bangladesh"
                                                else -> "India"
                                            },
                                            fontSize = 12.sp,
                                            color = TextSecondary
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = Icons.Filled.ChevronRight,
                                    contentDescription = "Navigate",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            HorizontalDivider(
                                color = Color.White.copy(alpha = 0.06f),
                                thickness = 1.dp,
                                modifier = Modifier.padding(horizontal = 14.dp)
                            )
                        }

                        if (!viewModel.isMxPlayer && !viewModel.isPikaShow) {
                            // Manage Categories Row
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onNavigateToManageCategories() }
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.List,
                                        contentDescription = "Manage Categories",
                                        tint = TextPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column {
                                        Text(
                                            text = "Manage Categories",
                                            fontSize = 15.sp,
                                            color = TextPrimary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "Add or remove Home Feed tabs",
                                            fontSize = 12.sp,
                                            color = TextSecondary
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = Icons.Filled.ChevronRight,
                                    contentDescription = "Navigate",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            HorizontalDivider(
                                color = Color.White.copy(alpha = 0.06f),
                                thickness = 1.dp,
                                modifier = Modifier.padding(horizontal = 14.dp)
                            )
                        }

                        // Download Preferences Row inside PREFERENCES
                        val downloadPrefs = remember { com.ronbox.data.preferences.PreferencesManager(context) }
                        var showDownloadPrefsDialog by remember { mutableStateOf(false) }
                        var downloadStorageMode by remember { mutableStateOf(downloadPrefs.downloadStorageMode) }
                        val sdCardDir = remember {
                            val extDirs = context.getExternalFilesDirs(android.os.Environment.DIRECTORY_DOWNLOADS)
                            if (extDirs != null && extDirs.size > 1) {
                                (1 until extDirs.size).mapNotNull { extDirs[it] }.firstOrNull {
                                    android.os.Environment.getExternalStorageState(it) == android.os.Environment.MEDIA_MOUNTED
                                }
                            } else null
                        }
                        val storageLabel = if (downloadStorageMode == "sdcard" && sdCardDir != null) "SD Card" else "Phone Storage"

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showDownloadPrefsDialog = true }
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.Download,
                                    contentDescription = "Download",
                                    tint = TextPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = "Download",
                                        fontSize = 15.sp,
                                        color = TextPrimary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "${viewModel.maxParallelDownloads} parallel • $storageLabel",
                                        fontSize = 12.sp,
                                        color = TextSecondary
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.Filled.ChevronRight,
                                contentDescription = "Navigate",
                                tint = TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        if (showDownloadPrefsDialog) {
                            fun formatFreeGb(dir: java.io.File?): String {
                                if (dir == null) return ""
                                return try {
                                    val stat = android.os.StatFs(dir.absolutePath)
                                    val freeGb = stat.availableBytes / (1024.0 * 1024.0 * 1024.0)
                                    String.format("%.1f GB free", freeGb)
                                } catch (_: Exception) {
                                    ""
                                }
                            }
                            val internalDir = remember {
                                android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
                                    ?: context.filesDir
                            }
                            val internalFree = remember { formatFreeGb(internalDir) }
                            val sdFree = remember(sdCardDir) { formatFreeGb(sdCardDir) }

                            AlertDialog(
                                onDismissRequest = { showDownloadPrefsDialog = false },
                                containerColor = ObsidianCard,
                                shape = RoundedCornerShape(20.dp),
                                title = {
                                    Text(
                                        text = "Download Preferences",
                                        color = TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 18.sp
                                    )
                                },
                                text = {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .verticalScroll(rememberScrollState())
                                    ) {
                                        // Parallel Downloads
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.CallSplit,
                                                contentDescription = "Parallel downloads",
                                                tint = TextPrimary,
                                                modifier = Modifier
                                                    .size(20.dp)
                                                    .rotate(180f)
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column {
                                                Text(
                                                    text = "Parallel downloads",
                                                    fontSize = 14.sp,
                                                    color = TextPrimary,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    text = "Items downloaded in parallel",
                                                    fontSize = 11.sp,
                                                    color = TextSecondary
                                                )
                                            }
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 4.dp, bottom = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Slider(
                                                value = viewModel.maxParallelDownloads.toFloat(),
                                                onValueChange = { viewModel.setParallelDownloads(it.toInt()) },
                                                valueRange = 1f..10f,
                                                steps = 8,
                                                modifier = Modifier.weight(1f),
                                                colors = SliderDefaults.colors(
                                                    thumbColor = CinematicRed,
                                                    activeTrackColor = CinematicRed,
                                                    inactiveTrackColor = Color.White.copy(alpha = 0.18f),
                                                    activeTickColor = Color.White.copy(alpha = 0.5f),
                                                    inactiveTickColor = Color.White.copy(alpha = 0.2f)
                                                )
                                            )
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(CinematicRed.copy(alpha = 0.16f))
                                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "${viewModel.maxParallelDownloads}",
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = TextPrimary
                                                )
                                            }
                                        }

                                        HorizontalDivider(
                                            color = Color.White.copy(alpha = 0.08f),
                                            thickness = 1.dp,
                                            modifier = Modifier.padding(vertical = 8.dp)
                                        )

                                        // Concurrent Connections
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.MergeType,
                                                contentDescription = "Concurrent connections",
                                                tint = TextPrimary,
                                                modifier = Modifier
                                                    .size(20.dp)
                                                    .rotate(180f)
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column {
                                                Text(
                                                    text = "Concurrent connections",
                                                    fontSize = 14.sp,
                                                    color = TextPrimary,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    text = "Connections per download",
                                                    fontSize = 11.sp,
                                                    color = TextSecondary
                                                )
                                            }
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 4.dp, bottom = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Slider(
                                                value = viewModel.maxConcurrentConnections.toFloat(),
                                                onValueChange = { viewModel.setConcurrentConnections(it.toInt()) },
                                                valueRange = 1f..32f,
                                                steps = 30,
                                                modifier = Modifier.weight(1f),
                                                colors = SliderDefaults.colors(
                                                    thumbColor = CinematicRed,
                                                    activeTrackColor = CinematicRed,
                                                    inactiveTrackColor = Color.White.copy(alpha = 0.18f),
                                                    activeTickColor = Color.White.copy(alpha = 0.4f),
                                                    inactiveTickColor = Color.White.copy(alpha = 0.15f)
                                                )
                                            )
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(CinematicRed.copy(alpha = 0.16f))
                                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "${viewModel.maxConcurrentConnections}",
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = TextPrimary
                                                )
                                            }
                                        }

                                        HorizontalDivider(
                                            color = Color.White.copy(alpha = 0.08f),
                                            thickness = 1.dp,
                                            modifier = Modifier.padding(vertical = 8.dp)
                                        )

                                        // Download Location
                                        Text(
                                            text = "Download Location",
                                            fontSize = 13.sp,
                                            color = TextSecondary,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(bottom = 8.dp)
                                        )

                                        val isPhoneSelected = downloadStorageMode != "sdcard" || sdCardDir == null
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(if (isPhoneSelected) CinematicRed.copy(alpha = 0.14f) else Color.Transparent)
                                                .clickable {
                                                    downloadStorageMode = "internal"
                                                    downloadPrefs.downloadStorageMode = "internal"
                                                }
                                                .padding(horizontal = 8.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            RadioButton(
                                                selected = isPhoneSelected,
                                                onClick = {
                                                    downloadStorageMode = "internal"
                                                    downloadPrefs.downloadStorageMode = "internal"
                                                },
                                                colors = RadioButtonDefaults.colors(
                                                    selectedColor = CinematicRed,
                                                    unselectedColor = TextSecondary
                                                )
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Column {
                                                Text(
                                                    text = "Phone Storage",
                                                    color = TextPrimary,
                                                    fontSize = 14.sp,
                                                    fontWeight = if (isPhoneSelected) FontWeight.SemiBold else FontWeight.Normal
                                                )
                                                val sub = if (internalFree.isNotEmpty()) "Download/RonBox ($internalFree)" else "Download/RonBox"
                                                Text(sub, color = TextSecondary, fontSize = 11.sp)
                                            }
                                        }

                                        Spacer(modifier = Modifier.height(4.dp))

                                        val isSdSelected = downloadStorageMode == "sdcard" && sdCardDir != null
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(if (isSdSelected) CinematicRed.copy(alpha = 0.14f) else Color.Transparent)
                                                .clickable(enabled = sdCardDir != null) {
                                                    downloadStorageMode = "sdcard"
                                                    downloadPrefs.downloadStorageMode = "sdcard"
                                                }
                                                .padding(horizontal = 8.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            RadioButton(
                                                selected = isSdSelected,
                                                enabled = sdCardDir != null,
                                                onClick = {
                                                    if (sdCardDir != null) {
                                                        downloadStorageMode = "sdcard"
                                                        downloadPrefs.downloadStorageMode = "sdcard"
                                                    }
                                                },
                                                colors = RadioButtonDefaults.colors(
                                                    selectedColor = CinematicRed,
                                                    unselectedColor = TextSecondary
                                                )
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Column {
                                                Text(
                                                    text = if (sdCardDir != null) "SD Card" else "SD Card (Not detected)",
                                                    color = if (sdCardDir != null) TextPrimary else TextSecondary.copy(alpha = 0.5f),
                                                    fontSize = 14.sp,
                                                    fontWeight = if (isSdSelected) FontWeight.SemiBold else FontWeight.Normal
                                                )
                                                Text(
                                                    text = if (sdCardDir != null) {
                                                        if (sdFree.isNotEmpty()) "External SD ($sdFree)" else "External SD Storage"
                                                    } else {
                                                        "Insert an SD card to store downloads externally"
                                                    },
                                                    color = TextSecondary.copy(alpha = if (sdCardDir != null) 1f else 0.6f),
                                                    fontSize = 11.sp
                                                )
                                            }
                                        }

                                        HorizontalDivider(
                                            color = Color.White.copy(alpha = 0.08f),
                                            thickness = 1.dp,
                                            modifier = Modifier.padding(vertical = 12.dp)
                                        )

                                        var useExternalDownloader by remember { mutableStateOf(downloadPrefs.useExternalDownloader) }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(if (useExternalDownloader) CinematicRed.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.04f))
                                                .clickable {
                                                    useExternalDownloader = !useExternalDownloader
                                                    downloadPrefs.useExternalDownloader = useExternalDownloader
                                                }
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                                Text(
                                                    text = "Use External Downloader",
                                                    fontSize = 14.sp,
                                                    color = TextPrimary,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    text = "Send downloads to 1DM, ADM, or browser",
                                                    fontSize = 11.sp,
                                                    color = TextSecondary
                                                )
                                            }
                                            Switch(
                                                checked = useExternalDownloader,
                                                onCheckedChange = {
                                                    useExternalDownloader = it
                                                    downloadPrefs.useExternalDownloader = it
                                                },
                                                colors = SwitchDefaults.colors(
                                                    checkedThumbColor = Color.White,
                                                    checkedTrackColor = CinematicRed
                                                )
                                            )
                                        }
                                    }
                                },
                                confirmButton = {
                                    TextButton(onClick = { showDownloadPrefsDialog = false }) {
                                        Text("Done", color = CinematicRed, fontWeight = FontWeight.Bold)
                                    }
                                }
                            )
                        }

                        HorizontalDivider(
                            color = Color.White.copy(alpha = 0.06f),
                            thickness = 1.dp,
                            modifier = Modifier.padding(horizontal = 14.dp)
                        )

                        // Player Preferences Row inside PREFERENCES (opens full-screen Player Settings)
                        val skipIntroEnabled = remember(playerSummaryVersion) { globalPrefs.skipIntroEnabled }
                        val nextEpTimingMode = remember(playerSummaryVersion) { globalPrefs.nextEpisodeTimingMode }
                        val nextEpCustomMins = remember(playerSummaryVersion) { globalPrefs.nextEpisodeCustomMinutes }
                        val defaultSpeedVal = remember(playerSummaryVersion) { globalPrefs.playerDefaultSpeed }
                        val nextEpSummary = when (nextEpTimingMode) {
                            "from_start" -> "From Start"
                            "custom" -> "Last ${nextEpCustomMins}m"
                            else -> "Last 5m"
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showPlayerSettingsScreen = true }
                                .padding(14.dp)
                                .testTag("settings_player_row"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF2DD4BF).copy(alpha = 0.14f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = "Player",
                                        tint = Color(0xFF2DD4BF),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = "Player Settings",
                                        fontSize = 15.sp,
                                        color = TextPrimary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "${com.ronbox.ui.player.formatSpeedLabel(defaultSpeedVal)} · Subtitles · Intro ${if (skipIntroEnabled) "On" else "Off"} · Next $nextEpSummary",
                                        fontSize = 12.sp,
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.Filled.ChevronRight,
                                contentDescription = "Open Player Settings",
                                tint = TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }


                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Section Label: NETWORK
                Text(
                    text = "NETWORK",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextSecondary.copy(alpha = 0.8f),
                    letterSpacing = 1.sp,
                    modifier = Modifier.padding(start = 6.dp, bottom = 8.dp)
                )

                val prefs = remember { com.ronbox.data.preferences.PreferencesManager(context) }
                var selectedDohId by remember { mutableStateOf(prefs.dohProvider) }
                var customDohInput by remember { mutableStateOf(prefs.dohCustomUrl) }
                var showDohDialog by remember { mutableStateOf(false) }

                val currentDohOption = com.ronbox.data.network.DohProviderOption.fromId(selectedDohId)
                val currentDohLabel = if (currentDohOption == com.ronbox.data.network.DohProviderOption.CUSTOM && customDohInput.isNotBlank()) {
                    "Custom (${customDohInput.removePrefix("https://").substringBefore("/")})"
                } else {
                    currentDohOption.displayName
                }

                if (showDohDialog) {
                    var tempSelectedId by remember { mutableStateOf(selectedDohId) }
                    var tempCustomUrl by remember { mutableStateOf(customDohInput) }
                    var isTestingDns by remember { mutableStateOf(false) }
                    var dnsSpeedResults by remember { mutableStateOf<Map<String, Long?>>(emptyMap()) }
                    val dnsScope = rememberCoroutineScope()
                    val fastestDohId = remember(dnsSpeedResults) {
                        dnsSpeedResults
                            .filter { it.key != com.ronbox.data.preferences.PreferencesManager.DOH_OFF && it.value != null }
                            .minByOrNull { it.value!! }
                            ?.key
                    }

                    AlertDialog(
                        onDismissRequest = { showDohDialog = false },
                        containerColor = ObsidianCard,
                        shape = RoundedCornerShape(20.dp),
                        title = {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "DNS over HTTPS",
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp
                                )
                                TextButton(
                                    enabled = !isTestingDns,
                                    onClick = {
                                        isTestingDns = true
                                        dnsScope.launch {
                                            val results = com.ronbox.data.network.AppDohDns.benchmarkProviders(tempCustomUrl)
                                            dnsSpeedResults = results
                                            val best = results
                                                .filter { it.key != com.ronbox.data.preferences.PreferencesManager.DOH_OFF && it.value != null }
                                                .minByOrNull { it.value!! }
                                                ?.key
                                            if (best != null) {
                                                tempSelectedId = best
                                            }
                                            isTestingDns = false
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    if (isTestingDns) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            color = CinematicRed,
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Testing...", color = CinematicRed, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    } else {
                                        Icon(
                                            imageVector = Icons.Filled.Speed,
                                            contentDescription = "Test DNS Speed",
                                            tint = CinematicRed,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Test Speed", color = CinematicRed, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        },
                        text = {
                            Column(
                                modifier = Modifier.verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = "Encrypts DNS queries for posters, metadata & streams.",
                                    color = TextSecondary,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(bottom = 6.dp)
                                )
                                com.ronbox.data.network.DohProviderOption.entries.forEach { option ->
                                    val isSelected = tempSelectedId == option.id
                                    val hasResult = dnsSpeedResults.containsKey(option.id)
                                    val latencyMs = dnsSpeedResults[option.id]
                                    val isFastest = fastestDohId == option.id
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (isSelected) CinematicRed.copy(alpha = 0.14f) else Color.Transparent)
                                            .clickable { tempSelectedId = option.id }
                                            .padding(horizontal = 8.dp, vertical = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(
                                            selected = isSelected,
                                            onClick = { tempSelectedId = option.id },
                                            colors = RadioButtonDefaults.colors(
                                                selectedColor = CinematicRed,
                                                unselectedColor = TextSecondary
                                            )
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = option.displayName,
                                                    color = TextPrimary,
                                                    fontSize = 14.sp,
                                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                                )
                                                if (isFastest) {
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        text = "FASTEST",
                                                        color = Color(0xFF4CAF50),
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        modifier = Modifier
                                                            .background(Color(0xFF4CAF50).copy(alpha = 0.16f), RoundedCornerShape(4.dp))
                                                            .padding(horizontal = 4.dp, vertical = 1.dp)
                                                    )
                                                }
                                            }
                                            Text(
                                                text = option.subtitle,
                                                color = TextSecondary,
                                                fontSize = 11.sp
                                            )
                                        }
                                        if (hasResult && !(option == com.ronbox.data.network.DohProviderOption.CUSTOM && tempCustomUrl.isBlank() && latencyMs == null)) {
                                            val badgeColor = when {
                                                latencyMs == null -> Color(0xFFEF5350)
                                                latencyMs <= 80L -> Color(0xFF4CAF50)
                                                latencyMs <= 180L -> Color(0xFFFFB74D)
                                                else -> Color(0xFFEF5350)
                                            }
                                            val badgeText = if (latencyMs != null) "${latencyMs} ms" else "Failed"
                                            Text(
                                                text = badgeText,
                                                color = badgeColor,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier
                                                    .background(badgeColor.copy(alpha = 0.14f), RoundedCornerShape(6.dp))
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                if (tempSelectedId == com.ronbox.data.preferences.PreferencesManager.DOH_CUSTOM) {
                                    OutlinedTextField(
                                        value = tempCustomUrl,
                                        onValueChange = { tempCustomUrl = it },
                                        label = { Text("Custom DoH URL", color = TextSecondary, fontSize = 12.sp) },
                                        placeholder = { Text("https://dns.example.com/dns-query", color = TextSecondary.copy(alpha = 0.5f), fontSize = 12.sp) },
                                        singleLine = true,
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedTextColor = TextPrimary,
                                            unfocusedTextColor = TextPrimary,
                                            focusedBorderColor = CinematicRed,
                                            unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                                            cursorColor = CinematicRed
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 8.dp, bottom = 4.dp)
                                    )
                                }
                            }
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    val trimmedUrl = tempCustomUrl.trim()
                                    if (tempSelectedId == com.ronbox.data.preferences.PreferencesManager.DOH_CUSTOM && !trimmedUrl.startsWith("https://", ignoreCase = true)) {
                                        android.widget.Toast.makeText(context, "Enter a valid https:// DoH URL", android.widget.Toast.LENGTH_SHORT).show()
                                        return@TextButton
                                    }
                                    prefs.dohProvider = tempSelectedId
                                    prefs.dohCustomUrl = trimmedUrl
                                    com.ronbox.data.network.AppDohDns.reload(prefs)
                                    selectedDohId = tempSelectedId
                                    customDohInput = trimmedUrl
                                    showDohDialog = false
                                }
                            ) {
                                Text("Save", color = CinematicRed, fontWeight = FontWeight.Bold)
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showDohDialog = false }) {
                                Text("Cancel", color = TextSecondary)
                            }
                        }
                    )
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showDohDialog = true }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Dns,
                            contentDescription = "DNS over HTTPS",
                            tint = CinematicRed,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "DNS over HTTPS (DoH)",
                                fontSize = 15.sp,
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = currentDohLabel,
                                fontSize = 12.sp,
                                color = TextSecondary
                            )
                        }
                        Icon(
                            imageVector = Icons.Filled.ChevronRight,
                            contentDescription = "Select DNS",
                            tint = TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    HorizontalDivider(
                        color = Color.White.copy(alpha = 0.06f),
                        thickness = 1.dp,
                        modifier = Modifier.padding(horizontal = 14.dp)
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                viewModel.updateBlockAdultContent(!viewModel.blockAdultContent)
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag("block_adult_content_row"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Shield,
                            contentDescription = "Block Adult Content",
                            tint = if (viewModel.blockAdultContent) Color(0xFF4ADE80) else TextSecondary,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(
                                text = "Block Adult & 18+ Content",
                                fontSize = 15.sp,
                                color = TextPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (viewModel.blockAdultContent) {
                                    "Active across all providers, search & manga"
                                } else {
                                    "Off — explicit & 18+ titles may appear"
                                },
                                fontSize = 12.sp,
                                color = TextSecondary
                            )
                        }
                        Switch(
                            checked = viewModel.blockAdultContent,
                            onCheckedChange = { viewModel.updateBlockAdultContent(it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = Color(0xFF16A34A)
                            ),
                            modifier = Modifier.testTag("block_adult_content_switch")
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // v2.0 Extra Controls: Playback, Downloads, Pinned & Cache
                val pinnedListSettings by viewModel.pinnedItems.collectAsState()
                var showClearPinnedDialog by remember { mutableStateOf(false) }

                Text(
                    text = "PLAYBACK & STORAGE",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextSecondary.copy(alpha = 0.8f),
                    letterSpacing = 1.sp,
                    modifier = Modifier.padding(start = 6.dp, bottom = 8.dp)
                )

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // Auto-play Next Episode
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.updatePlayerAutoPlayNext(!viewModel.playerAutoPlayNext) }
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                .testTag("settings_autoplay_next_row"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.SkipNext, contentDescription = "Auto-Play Next", tint = AccentAmber, modifier = Modifier.size(22.dp))
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                Text("Auto-Play Next Episode", fontSize = 15.sp, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                                Text("Automatically queue next episode when finished", fontSize = 12.sp, color = TextSecondary)
                            }
                            Switch(
                                checked = viewModel.playerAutoPlayNext,
                                onCheckedChange = { viewModel.updatePlayerAutoPlayNext(it) },
                                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = CinematicRed)
                            )
                        }

                        HorizontalDivider(color = Color.White.copy(alpha = 0.06f), thickness = 1.dp, modifier = Modifier.padding(horizontal = 14.dp))

                        // Auto-Enable Subtitles
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.updateAutoEnableSubtitles(!viewModel.autoEnableSubtitles) }
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                .testTag("settings_auto_subs_row"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.Subtitles, contentDescription = "Subtitles", tint = Color(0xFF60A5FA), modifier = Modifier.size(22.dp))
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                Text("Auto-Enable Subtitles", fontSize = 15.sp, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                                Text("Turn on English captions automatically for subbed titles", fontSize = 12.sp, color = TextSecondary)
                            }
                            Switch(
                                checked = viewModel.autoEnableSubtitles,
                                onCheckedChange = { viewModel.updateAutoEnableSubtitles(it) },
                                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = CinematicRed)
                            )
                        }

                        HorizontalDivider(color = Color.White.copy(alpha = 0.06f), thickness = 1.dp, modifier = Modifier.padding(horizontal = 14.dp))

                        // Hardware Video Decoder
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.updatePreferHardwareDecoder(!viewModel.preferHardwareDecoder) }
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                .testTag("settings_hw_decoder_row"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.Speed, contentDescription = "Hardware Decoder", tint = Color(0xFF4ADE80), modifier = Modifier.size(22.dp))
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                Text("Hardware Video Decoder", fontSize = 15.sp, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                                Text("Smoother 1080p/4K playback and lower battery use", fontSize = 12.sp, color = TextSecondary)
                            }
                            Switch(
                                checked = viewModel.preferHardwareDecoder,
                                onCheckedChange = { viewModel.updatePreferHardwareDecoder(it) },
                                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = CinematicRed)
                            )
                        }

                        HorizontalDivider(color = Color.White.copy(alpha = 0.06f), thickness = 1.dp, modifier = Modifier.padding(horizontal = 14.dp))

                        // Wi-Fi Only Downloads
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.updateWifiOnlyDownloads(!viewModel.wifiOnlyDownloads) }
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                                .testTag("settings_wifi_only_row"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.Wifi, contentDescription = "Wi-Fi Only", tint = Color(0xFF38BDF8), modifier = Modifier.size(22.dp))
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                Text("Wi-Fi Only Downloads", fontSize = 15.sp, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                                Text("Pause background downloads on mobile data", fontSize = 12.sp, color = TextSecondary)
                            }
                            Switch(
                                checked = viewModel.wifiOnlyDownloads,
                                onCheckedChange = { viewModel.updateWifiOnlyDownloads(it) },
                                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = CinematicRed)
                            )
                        }

                        HorizontalDivider(color = Color.White.copy(alpha = 0.06f), thickness = 1.dp, modifier = Modifier.padding(horizontal = 14.dp))

                        // Pinned Titles Manager
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = pinnedListSettings.isNotEmpty()) { showClearPinnedDialog = true }
                                .padding(14.dp)
                                .testTag("settings_pinned_row"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.PushPin, contentDescription = "Pinned Items", tint = AccentAmber, modifier = Modifier.size(22.dp))
                                Spacer(modifier = Modifier.width(14.dp))
                                Column {
                                    Text("Pinned Movies & Series", fontSize = 15.sp, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        if (pinnedListSettings.isEmpty()) "None pinned yet — tap pin on any title"
                                        else "${pinnedListSettings.size} pinned · Tap to clear all",
                                        fontSize = 12.sp,
                                        color = TextSecondary
                                    )
                                }
                            }
                            if (pinnedListSettings.isNotEmpty()) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = "Clear Pinned", tint = TextSecondary, modifier = Modifier.size(18.dp))
                            }
                        }

                        HorizontalDivider(color = Color.White.copy(alpha = 0.06f), thickness = 1.dp, modifier = Modifier.padding(horizontal = 14.dp))

                        // Clear Cache & Refresh Feeds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.clearAllAppCaches(context)
                                    Toast.makeText(context, "Cache cleared & feeds refreshing", Toast.LENGTH_SHORT).show()
                                }
                                .padding(14.dp)
                                .testTag("settings_clear_cache_row"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.CleaningServices, contentDescription = "Clear Cache", tint = Color(0xFFF472B6), modifier = Modifier.size(22.dp))
                                Spacer(modifier = Modifier.width(14.dp))
                                Column {
                                    Text("Clear Cache & Refresh Feeds", fontSize = 15.sp, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                                    Text("Frees image & catalog cache and reloads live data", fontSize = 12.sp, color = TextSecondary)
                                }
                            }
                            Icon(Icons.Filled.Refresh, contentDescription = "Refresh", tint = TextSecondary, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                if (showClearPinnedDialog) {
                    AlertDialog(
                        onDismissRequest = { showClearPinnedDialog = false },
                        containerColor = ObsidianCard,
                        title = { Text("Clear Pinned Titles?", color = TextPrimary, fontWeight = FontWeight.Bold) },
                        text = { Text("Remove all ${pinnedListSettings.size} pinned movies & series from your Home screen?", color = TextSecondary) },
                        confirmButton = {
                            TextButton(onClick = {
                                viewModel.clearAllPinnedSubjects()
                                showClearPinnedDialog = false
                                Toast.makeText(context, "Cleared pinned items", Toast.LENGTH_SHORT).show()
                            }) {
                                Text("Clear", color = CinematicRed, fontWeight = FontWeight.Bold)
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showClearPinnedDialog = false }) {
                                Text("Cancel", color = TextSecondary)
                            }
                        }
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Section Label: ABOUT & COMMUNITY
                Text(
                    text = "ABOUT & COMMUNITY",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextSecondary.copy(alpha = 0.8f),
                    letterSpacing = 1.sp,
                    modifier = Modifier.padding(start = 6.dp, bottom = 8.dp)
                )

                // Group 3: Community & Updates
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {

                        // Instagram Row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    try {
                                        val intent = android.content.Intent(
                                            android.content.Intent.ACTION_VIEW,
                                            android.net.Uri.parse("https://www.instagram.com/Ron015_/")
                                        )
                                        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                        context.startActivity(intent)
                                    } catch (_: Exception) { }
                                }
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.CameraAlt,
                                    contentDescription = "Instagram",
                                    tint = CinematicRed,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = "Instagram",
                                        fontSize = 15.sp,
                                        color = TextPrimary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "@Ron015_",
                                        fontSize = 12.sp,
                                        color = TextSecondary
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.Filled.ChevronRight,
                                contentDescription = "Navigate",
                                tint = TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        HorizontalDivider(
                            color = Color.White.copy(alpha = 0.06f),
                            thickness = 1.dp,
                            modifier = Modifier.padding(horizontal = 14.dp)
                        )

                        // GitHub Row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    try {
                                        val intent = android.content.Intent(
                                            android.content.Intent.ACTION_VIEW,
                                            android.net.Uri.parse("https://github.com/Ron015")
                                        )
                                        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                        context.startActivity(intent)
                                    } catch (_: Exception) { }
                                }
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Code,
                                contentDescription = "GitHub",
                                tint = CinematicRed,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "GitHub",
                                    color = TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "github.com/Ron015",
                                    color = TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                            Icon(
                                imageVector = Icons.Filled.ChevronRight,
                                contentDescription = "Navigate",
                                tint = TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        HorizontalDivider(
                            color = Color.White.copy(alpha = 0.06f),
                            thickness = 1.dp,
                            modifier = Modifier.padding(horizontal = 14.dp)
                        )

                        // Check for Updates Row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !viewModel.isCheckingUpdate) {
                                    viewModel.checkForUpdates(isManualCheck = true) { hasUpdate, message ->
                                        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                                    }
                                }
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.SystemUpdate,
                                    contentDescription = "Check for Updates",
                                    tint = CinematicRed,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = "Check for Updates",
                                        fontSize = 15.sp,
                                        color = TextPrimary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    val appVersion = remember {
                                        try {
                                            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0"
                                        } catch (e: Exception) { "1.0" }
                                    }
                                    Text(
                                        text = if (viewModel.isCheckingUpdate) "Checking Ron015/RonBox releases..." else "Current: v$appVersion • Ron015/RonBox",
                                        fontSize = 12.sp,
                                        color = TextSecondary
                                    )
                                }
                            }
                            if (viewModel.isCheckingUpdate) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = CinematicRed,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.ChevronRight,
                                    contentDescription = "Check",
                                    tint = TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                if (showProviderDialog) {
                    val modes = listOf(
                        Triple(
                            com.ronbox.data.preferences.PreferencesManager.MODE_MOVIES_SERIES,
                            "Movie-Series",
                            "Unified UI · All video backends, OTT hubs & URLs active"
                        ),
                        Triple(
                            com.ronbox.data.preferences.PreferencesManager.MODE_MANGAS,
                            "Mangas",
                            "Manga reader UI · All sources & languages active"
                        ),
                        Triple(
                            com.ronbox.data.preferences.PreferencesManager.MODE_MUSIC,
                            "Music",
                            "Music player UI · All audio services active"
                        )
                    )
                    AlertDialog(
                        onDismissRequest = { showProviderDialog = false },
                        title = {
                            Column {
                                Text("Select App Mode", color = TextPrimary, fontWeight = FontWeight.Bold)
                                Text(
                                    text = "Switches UI only — backend always uses all sources",
                                    color = TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                        },
                        text = {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                modes.forEach { (modeId, label, subtitle) ->
                                    val isSelected = viewModel.appUiMode == modeId
                                    val icon = when (modeId) {
                                        com.ronbox.data.preferences.PreferencesManager.MODE_MANGAS -> Icons.AutoMirrored.Filled.MenuBook
                                        com.ronbox.data.preferences.PreferencesManager.MODE_MUSIC -> Icons.Filled.MusicNote
                                        else -> Icons.Filled.Movie
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (isSelected) CinematicRed.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.04f))
                                            .clickable {
                                                viewModel.switchAppMode(modeId)
                                                showProviderDialog = false
                                            }
                                            .padding(14.dp)
                                            .testTag("mode_option_$modeId"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(38.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(if (isSelected) CinematicRed.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.08f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = icon,
                                                    contentDescription = label,
                                                    tint = if (isSelected) CinematicRed else TextPrimary,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column {
                                                Text(
                                                    text = label,
                                                    color = TextPrimary,
                                                    fontSize = 16.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    text = subtitle,
                                                    color = TextSecondary,
                                                    fontSize = 11.sp
                                                )
                                            }
                                        }
                                        RadioButton(
                                            selected = isSelected,
                                            onClick = {
                                                viewModel.switchAppMode(modeId)
                                                showProviderDialog = false
                                            },
                                            colors = RadioButtonDefaults.colors(selectedColor = CinematicRed)
                                        )
                                    }
                                }
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = { showProviderDialog = false }) {
                                Text("Close", color = TextSecondary)
                            }
                        },
                        containerColor = ObsidianCard
                    )
                }

                if (showLocationDialog) {
                    AlertDialog(
                        onDismissRequest = { showLocationDialog = false },
                        title = { Text("Select Region", color = TextPrimary, fontWeight = FontWeight.Bold) },
                        text = {
                            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                                val regions = listOf(
                                    Triple("40401", "in", "India"),
                                    Triple("90101", "us", "United States"),
                                    Triple("50501", "au", "Australia"),
                                    Triple("26201", "de", "Germany"),
                                    Triple("20408", "nl", "Netherlands"),
                                    Triple("20801", "fr", "France"),
                                    Triple("22201", "it", "Italy"),
                                    Triple("334020", "mx", "Mexico"),
                                    Triple("51010", "id", "Indonesia"),
                                    Triple("51502", "ph", "Philippines"),
                                    Triple("50212", "my", "Malaysia"),
                                    Triple("72402", "br", "Brazil"),
                                    Triple("25001", "ru", "Russia"),
                                    Triple("63902", "ke", "Kenya"),
                                    Triple("62120", "ng", "Nigeria"),
                                    Triple("61203", "ci", "Cote D'Ivoire"),
                                    Triple("60301", "dz", "Algeria"),
                                    Triple("41001", "pk", "Pakistan"),
                                    Triple("47001", "bd", "Bangladesh")
                                )
                                regions.forEach { reg ->
                                    val isSelected = viewModel.customMcc == reg.first && viewModel.customCountryIso == reg.second
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                viewModel.applyCustomSandbox(reg.first, reg.second)
                                                showLocationDialog = false
                                            }
                                            .padding(vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(
                                            selected = isSelected,
                                            onClick = {
                                                viewModel.applyCustomSandbox(reg.first, reg.second)
                                                showLocationDialog = false
                                            },
                                            colors = RadioButtonDefaults.colors(selectedColor = CinematicRed)
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Text(reg.third, color = TextPrimary, fontSize = 16.sp)
                                    }
                                }
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = { showLocationDialog = false }) {
                                Text("Close", color = TextSecondary)
                            }
                        },
                        containerColor = ObsidianCard
                    )
                }


                Spacer(modifier = Modifier.height(48.dp))
            }
        } else {
            AuthSheet(viewModel = viewModel, onDismiss = { showLoginForm = false })
        }
    }
}

@Composable
fun WatchTogetherHubDialog(
    viewModel: MovieViewModel,
    onDismiss: () -> Unit
) {
    var showJoinCodeDialog by remember { mutableStateOf(false) }
    var showAuthSheet by remember { mutableStateOf(false) }
    var inputCode by remember { mutableStateOf("") }
    var joinError by remember { mutableStateOf<String?>(null) }
    var isJoining by remember { mutableStateOf(false) }
    val context = LocalContext.current

    LaunchedEffect(viewModel.isLoggedIn) {
        if (viewModel.isLoggedIn) {
            showAuthSheet = false
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = ObsidianDark
        ) {
            Scaffold(
                containerColor = ObsidianDark,
                topBar = {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = onDismiss) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "Watch Together",
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "Live anime parties",
                                    fontSize = 12.sp,
                                    color = TextSecondary
                                )
                            }
                        }

                        // '+' Button requested by user to enter room code!
                        IconButton(
                            onClick = {
                                if (!viewModel.isLoggedIn) {
                                    showAuthSheet = true
                                    return@IconButton
                                }
                                inputCode = ""
                                joinError = null
                                showJoinCodeDialog = true
                            },
                            modifier = Modifier
                                .background(CinematicRed, CircleShape)
                                .size(40.dp)
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Add Room Code", tint = Color.White)
                        }
                    }
                }
            ) { padding ->
                Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                    if (viewModel.isLoadingW2GRooms) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = CinematicRed)
                        }
                    } else if (viewModel.w2gPublicRooms.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                Icons.Filled.Groups,
                                contentDescription = null,
                                tint = TextSecondary.copy(alpha = 0.5f),
                                modifier = Modifier.size(64.dp)
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = "No Public Rooms Streaming",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Tap the + button above to join with a code, or create your own room from the watch page!",
                                fontSize = 13.sp,
                                color = TextSecondary,
                                textAlign = TextAlign.Center
                            )
                        }
                    } else {
                        androidx.compose.foundation.lazy.LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            item {
                                Text(
                                    text = "PUBLIC LIVE ROOMS (${viewModel.w2gPublicRooms.size})",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = TextSecondary.copy(alpha = 0.8f),
                                    letterSpacing = 1.sp,
                                    modifier = Modifier.padding(bottom = 4.dp)
                                )
                            }
                            items(viewModel.w2gPublicRooms, key = { it.public_id }) { room ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (!viewModel.isLoggedIn) {
                                                showAuthSheet = true
                                                return@clickable
                                            }
                                            viewModel.joinW2GRoomByCode(
                                                code = room.public_id,
                                                onSuccess = { onDismiss() },
                                                onError = { err -> Toast.makeText(context, err, Toast.LENGTH_SHORT).show() }
                                            )
                                        },
                                    colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        val posterUrl = room.anime?.fullPosterUrl ?: ""
                                        AsyncImage(
                                            model = posterUrl,
                                            contentDescription = room.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(width = 60.dp, height = 85.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                        )

                                        Spacer(modifier = Modifier.width(14.dp))

                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = room.anime?.displayName ?: room.name ?: "Anime Room",
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )

                                            Spacer(modifier = Modifier.height(4.dp))

                                            Text(
                                                text = "Episode ${room.episode?.episodeNumber ?: 1} • Host: ${room.host?.name ?: "Host"}",
                                                fontSize = 12.sp,
                                                color = TextSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )

                                            Spacer(modifier = Modifier.height(8.dp))

                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Surface(
                                                    color = CinematicRed.copy(alpha = 0.2f),
                                                    shape = RoundedCornerShape(4.dp)
                                                ) {
                                                    Text(
                                                        text = "🔴 LIVE",
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = CinematicRed,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }

                                                Surface(
                                                    color = Color.White.copy(alpha = 0.1f),
                                                    shape = RoundedCornerShape(4.dp)
                                                ) {
                                                    Text(
                                                        text = (room.track ?: "SUB").uppercase(),
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = TextPrimary,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }

                                                Text(
                                                    text = "👥 ${room.members ?: 1}",
                                                    fontSize = 11.sp,
                                                    color = TextSecondary
                                                )
                                            }
                                        }

                                        Icon(
                                            Icons.Filled.ChevronRight,
                                            contentDescription = "Join",
                                            tint = TextSecondary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (showJoinCodeDialog) {
                        AlertDialog(
                            onDismissRequest = { showJoinCodeDialog = false },
                            containerColor = ObsidianCard,
                            title = {
                                Text(
                                    text = "Join Watch Party",
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp
                                )
                            },
                            text = {
                                Column {
                                    Text(
                                        text = "Enter your friend's 12-character room code:",
                                        color = TextSecondary,
                                        fontSize = 13.sp
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    OutlinedTextField(
                                        value = inputCode,
                                        onValueChange = { inputCode = it },
                                        placeholder = { Text("e.g. xnqlrpw9x1aa", color = TextSecondary.copy(alpha = 0.5f)) },
                                        singleLine = true,
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = CinematicRed,
                                            unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                                            focusedTextColor = TextPrimary,
                                            unfocusedTextColor = TextPrimary
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    if (joinError != null) {
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(text = joinError!!, color = Color(0xFFEF4444), fontSize = 12.sp)
                                    }
                                }
                            },
                            confirmButton = {
                                Button(
                                    onClick = {
                                        val code = inputCode.trim()
                                        if (code.isEmpty()) {
                                            joinError = "Please enter room code"
                                            return@Button
                                        }
                                        isJoining = true
                                        viewModel.joinW2GRoomByCode(
                                            code = code,
                                            onSuccess = {
                                                isJoining = false
                                                showJoinCodeDialog = false
                                                onDismiss()
                                            },
                                            onError = { err ->
                                                isJoining = false
                                                joinError = err
                                            }
                                        )
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = CinematicRed),
                                    enabled = !isJoining
                                ) {
                                    if (isJoining) {
                                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(16.dp))
                                    } else {
                                        Text("Join", fontWeight = FontWeight.Bold)
                                    }
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = { showJoinCodeDialog = false }) {
                                    Text("Cancel", color = TextSecondary)
                                }
                            }
                        )
                    }

                    if (showAuthSheet) {
                        Dialog(
                            onDismissRequest = { showAuthSheet = false },
                            properties = DialogProperties(usePlatformDefaultWidth = false)
                        ) {
                            Surface(
                                modifier = Modifier.fillMaxSize(),
                                color = ObsidianDark
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .statusBarsPadding()
                                        .navigationBarsPadding()
                                        .padding(16.dp)
                                ) {
                                    AuthSheet(
                                        viewModel = viewModel,
                                        onDismiss = { showAuthSheet = false }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
