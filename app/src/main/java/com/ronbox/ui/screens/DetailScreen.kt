package com.ronbox.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.LinearEasing
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.ronbox.data.local.FavoriteEntity
import com.ronbox.data.local.HistoryEntity
import com.ronbox.data.model.Episode
import com.ronbox.data.model.MovieSubject
import com.ronbox.data.model.StreamItem
import com.ronbox.data.model.SubtitleItem
import com.ronbox.ui.theme.*
import com.ronbox.ui.components.SheetActionMode
import com.ronbox.ui.components.TrailerPlayerDialog
import com.ronbox.ui.components.UniversalDownloadSheet
import com.ronbox.data.network.TmdbOttService
import com.ronbox.ui.viewmodel.MovieViewModel
import com.ronbox.ui.viewmodel.ActiveDownload
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import android.net.Uri
import android.content.Intent
import com.ronbox.R
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.rotate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(viewModel: MovieViewModel) {
    val subject = viewModel.selectedSubject ?: return
    val isFav by viewModel.isFavoriteFlow(subject.id).collectAsState(false)
    val context = LocalContext.current
    var downloadOptions by remember(subject.id) { mutableStateOf<com.ronbox.download.DownloadOptions?>(null) }
    var sheetActionMode by remember(subject.id) { mutableStateOf(SheetActionMode.DOWNLOAD) }
    var preparingMode by remember(subject.id) { mutableStateOf<SheetActionMode?>(null) }
    var trailerInfo by remember(subject.id) { mutableStateOf<TmdbOttService.TrailerInfo?>(null) }
    var isLoadingTrailer by remember(subject.id) { mutableStateOf(false) }
    var showTrailerDialog by remember(subject.id) { mutableStateOf(false) }
    val downloadScope = rememberCoroutineScope()

    LaunchedEffect(subject.id, subject.name, subject.isTvShow, subject.year) {
        isLoadingTrailer = true
        val trailerSubjectId = if (subject.id.startsWith("cinemeta_")) {
            subject.id.substringAfterLast('_')
        } else {
            subject.id
        }
        trailerInfo = runCatching {
            TmdbOttService.fetchTrailer(
                title = subject.name,
                isTvShow = subject.isTvShow,
                year = subject.year,
                subjectId = trailerSubjectId
            )
        }.getOrNull()
        isLoadingTrailer = false
    }

    LaunchedEffect(subject.id, subject.name, subject.isTvShow, subject.year) {
        viewModel.resolveAvailableServers(subject)
    }

    val isCurrentAniFam = remember(subject.id, viewModel.activeProvider) {
        com.ronbox.data.network.AvailableServersResolver.detectProviderId(
            subject.id,
            viewModel.activeProvider
        ) == com.ronbox.data.preferences.PreferencesManager.PROVIDER_ANIFAM
    }

    fun openActionSheet(mode: SheetActionMode, episode: Episode? = null) {
        if (preparingMode != null) return
        preparingMode = mode
        downloadScope.launch {
            val options = runCatching { viewModel.prepareDownloadOptions(subject, episode) }.getOrNull()
            preparingMode = null
            if (options == null) {
                android.widget.Toast.makeText(
                    context,
                    when (mode) {
                        SheetActionMode.EXTERNAL_PLAYER -> "Stream qualities are unavailable for this title"
                        SheetActionMode.EXTERNAL_DOWNLOAD -> "Download links are unavailable for this title"
                        SheetActionMode.DOWNLOAD -> "Download options are unavailable for this title"
                    },
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            } else {
                sheetActionMode = mode
                downloadOptions = options
            }
        }
    }

    fun openDownloadSheet(episode: Episode? = null) {
        openActionSheet(SheetActionMode.DOWNLOAD, episode)
    }

    fun triggerQuickPlay() {
        if (!subject.isTvShow) {
            viewModel.selectMovieDirect()
        } else {
            val firstEp = viewModel.episodesList.firstOrNull()
            if (firstEp != null) {
                viewModel.selectEpisode(firstEp)
            } else {
                android.widget.Toast.makeText(
                    context,
                    "Episodes are still loading...",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    BackHandler {
        viewModel.selectedSubject = null
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
    ) {
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            // Backdrop and poster cover
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                ) {
                    val optimalBackdropUrl = androidx.compose.runtime.remember(subject.backdrop, subject.poster) {
                        val sourceUrl = subject.backdrop?.ifBlank { null } ?: subject.poster
                        com.ronbox.util.ImageOptimizer.getOptimalUrl(sourceUrl, 1080)
                    }
                    val appContext = LocalContext.current.applicationContext
                    val ambientColor = androidx.compose.runtime.remember(subject.averageHue) {
                        com.ronbox.util.ImageOptimizer.parseAverageHue(subject.averageHue)
                    }
                    val placeholderPainter = androidx.compose.runtime.remember(ambientColor) {
                        androidx.compose.ui.graphics.painter.ColorPainter(ambientColor)
                    }
                    val backdropRequest = androidx.compose.runtime.remember(appContext, optimalBackdropUrl) {
                        coil.request.ImageRequest.Builder(appContext)
                            .data(optimalBackdropUrl)
                            .memoryCacheKey(optimalBackdropUrl)
                            .diskCacheKey(optimalBackdropUrl)
                            .size(width = 720, height = 420)
                            .precision(coil.size.Precision.INEXACT)
                            .allowHardware(true)
                            .crossfade(false)
                            .build()
                    }

                    AsyncImage(
                        model = backdropRequest,
                        contentDescription = subject.name,
                        contentScale = ContentScale.Crop,
                        placeholder = placeholderPainter,
                        error = placeholderPainter,
                        modifier = Modifier.fillMaxSize()
                    )
                    // Backdrop gradient
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Black.copy(alpha = 0.5f),
                                        ObsidianDark
                                    )
                                )
                            )
                    )

                    // Close Button
                    IconButton(
                        onClick = { viewModel.selectedSubject = null },
                        modifier = Modifier
                            .statusBarsPadding()
                            .padding(top = 16.dp, start = 16.dp)
                            .align(Alignment.TopStart)
                            .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(20.dp))
                            .testTag("detail_close_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }

                    // Prominent Play Button directly on the selected movie backdrop image
                    Surface(
                        onClick = { triggerQuickPlay() },
                        shape = CircleShape,
                        color = CinematicRed.copy(alpha = 0.90f),
                        border = BorderStroke(2.dp, Color.White.copy(alpha = 0.85f)),
                        shadowElevation = 8.dp,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(64.dp)
                            .testTag("detail_backdrop_play_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = "Play ${subject.name}",
                                tint = Color.White,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                    }

                    // Trailer pill button on bottom-right of the selected movie image
                    if (trailerInfo != null) {
                        Surface(
                            onClick = { showTrailerDialog = true },
                            shape = RoundedCornerShape(24.dp),
                            color = Color.Black.copy(alpha = 0.72f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 16.dp, bottom = 14.dp)
                                .heightIn(min = 48.dp)
                                .testTag("detail_trailer_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.OndemandVideo,
                                    contentDescription = "Watch Trailer",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Trailer",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    } else if (isLoadingTrailer) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 16.dp, bottom = 18.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(Color.Black.copy(alpha = 0.5f))
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 1.5.dp,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = "Trailer",
                                    color = Color.White.copy(alpha = 0.8f),
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            }

            // Title block
            item {
                Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = subject.name,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        if (!subject.isTvShow) {
                            IconButton(onClick = {
                                openDownloadSheet(null)
                            }) {
                                Icon(
                                    imageVector = Icons.Filled.Download,
                                    contentDescription = "Download Movie",
                                    tint = TextPrimary,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                        val pinnedList by viewModel.pinnedItems.collectAsState()
                        val isPinned = remember(pinnedList, subject.id) {
                            pinnedList.any { it.id == subject.id }
                        }
                        IconButton(
                            onClick = {
                                val nowPinned = viewModel.togglePinSubject(subject)
                                android.widget.Toast.makeText(
                                    context,
                                    if (nowPinned) "Pinned to Home" else "Unpinned",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            },
                            modifier = Modifier.testTag("detail_pin_button")
                        ) {
                            Icon(
                                imageVector = if (isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                                contentDescription = if (isPinned) "Unpin" else "Pin to Home",
                                tint = if (isPinned) AccentAmber else TextPrimary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        IconButton(onClick = { viewModel.toggleFavorite(subject) }) {
                            Icon(
                                imageVector = if (isFav) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                                contentDescription = "Favorite",
                                tint = if (isFav) CinematicRed else TextPrimary,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (!subject.rating.isNullOrBlank() && subject.rating != "Not available" && subject.rating != "0" && subject.rating != "0.0") {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.Star, contentDescription = "Rating", tint = AccentAmber, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(subject.rating, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }
                        }
                        if (!subject.year.isNullOrBlank() && subject.year != "Not available") {
                            Text(subject.year, color = TextSecondary, fontSize = 14.sp)
                        }
                        if (!subject.duration.isNullOrBlank() && subject.duration != "Not available") {
                            Text(subject.duration, color = TextSecondary, fontSize = 14.sp)
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Genres row
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        subject.genres.forEach { gen ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = ObsidianCard),
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                Text(
                                    text = gen,
                                    fontSize = 11.sp,
                                    color = TextSecondary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    // Audio Language / Dubs row
                    val audioDisplay = when {
                        subject.dubs.isNotEmpty() -> subject.dubs.joinToString(", ")
                        subject.resourceDetectors.isNotEmpty() -> subject.resourceDetectors.joinToString(", ") { it.name }
                        else -> "Not available"
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 8.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "Audio Language", tint = TextSecondary, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Audio: $audioDisplay",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Description text
                    Text(
                        text = subject.description.ifEmpty { "No description available for this item." },
                        fontSize = 14.sp,
                        color = TextSecondary,
                        lineHeight = 20.sp
                    )

                    // Inline Trailer Thumbnail Card
                    trailerInfo?.let { trailer ->
                        Spacer(modifier = Modifier.height(18.dp))
                        Text(
                            text = "Official Trailer",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(ObsidianCard)
                                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                                .clickable { showTrailerDialog = true }
                                .testTag("detail_trailer_thumbnail")
                        ) {
                            AsyncImage(
                                model = trailer.thumbnailUrl,
                                contentDescription = trailer.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(
                                                Color.Black.copy(alpha = 0.15f),
                                                Color.Black.copy(alpha = 0.72f)
                                            )
                                        )
                                    )
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(CinematicRed.copy(alpha = 0.92f))
                                    .border(2.dp, Color.White.copy(alpha = 0.85f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = "Play Trailer",
                                    tint = Color.White,
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    color = CinematicRed,
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text(
                                        text = "TRAILER",
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                Text(
                                    text = trailer.name,
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    // Live Cast / Characters Section
                    if (subject.cast.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = if (isCurrentAniFam) "Characters" else "Cast",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            modifier = Modifier.padding(bottom = 16.dp)
                        ) {
                            items(subject.cast) { actor ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.width(80.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(60.dp)
                                            .clip(androidx.compose.foundation.shape.CircleShape)
                                            .background(ObsidianCard)
                                    ) {
                                        if (actor.avatar.isNotEmpty()) {
                                            coil.compose.AsyncImage(
                                                model = actor.avatar,
                                                contentDescription = actor.name,
                                                contentScale = ContentScale.Crop, placeholder = androidx.compose.ui.graphics.painter.ColorPainter(androidx.compose.ui.graphics.Color.DarkGray), error = androidx.compose.ui.graphics.painter.ColorPainter(androidx.compose.ui.graphics.Color.DarkGray),
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Box(
                                                modifier = Modifier.fillMaxSize(),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Person,
                                                    contentDescription = "Avatar placeholder",
                                                    tint = TextSecondary,
                                                    modifier = Modifier.size(28.dp)
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = actor.name,
                                        fontSize = 11.sp,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Text(
                                        text = actor.role.ifEmpty { if (isCurrentAniFam) "Character" else "Cast" },
                                        fontSize = 9.sp,
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }

                    // More Like This Section
                    if (viewModel.detailRecommendations.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "More Like This",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(bottom = 16.dp)
                        ) {
                            items(viewModel.detailRecommendations) { movie ->
                                MovieGridItem(movie) {
                                    viewModel.selectSubject(movie)
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Online servers selector — clean labels (Server 1, Server 2...) with ping status; offline hidden
                    val serverList = viewModel.availableServers.filterNot { it.isReachable == false }
                    val isScanningServers = viewModel.isLoadingServers
                    if (serverList.isNotEmpty() || isScanningServers) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 16.dp)
                                .testTag("available_servers_section")
                        ) {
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
                                        imageVector = Icons.Filled.Dns,
                                        contentDescription = "Servers",
                                        tint = CinematicRed,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column {
                                        Text(
                                            text = "Servers (${serverList.size})",
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = TextPrimary
                                        )
                                        Text(
                                            text = "Online servers · sorted by ping",
                                            fontSize = 11.sp,
                                            color = TextSecondary
                                        )
                                    }
                                    if (isScanningServers) {
                                        CircularProgressIndicator(
                                            color = AccentAmber,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { viewModel.resolveAvailableServers(subject, forceRefresh = true) },
                                    modifier = Modifier.testTag("refresh_servers_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Refresh,
                                        contentDescription = "Re-check servers",
                                        tint = TextSecondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(
                                    items = serverList,
                                    key = { it.id }
                                ) { endpoint ->
                                    val isSelected = endpoint.isActive
                                    val pingMs = endpoint.latencyMs
                                    val dotColor = when {
                                        isSelected -> Color(0xFF4ADE80)
                                        pingMs != null && pingMs < 400 -> Color(0xFF4ADE80)
                                        pingMs != null && pingMs < 900 -> Color(0xFFFBBF24)
                                        else -> Color(0xFF60A5FA)
                                    }
                                    Surface(
                                        onClick = {
                                            viewModel.selectInbuiltServer(endpoint)
                                            android.widget.Toast.makeText(
                                                context,
                                                "Switched to ${endpoint.displayName}",
                                                android.widget.Toast.LENGTH_SHORT
                                            ).show()
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isSelected) CinematicRed.copy(alpha = 0.22f) else ObsidianCard,
                                        border = BorderStroke(
                                            width = if (isSelected) 1.5.dp else 1.dp,
                                            color = if (isSelected) CinematicRed else Color.White.copy(alpha = 0.14f)
                                        ),
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("server_chip_${endpoint.displayName.replace(" ", "_").lowercase()}")
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(8.dp)
                                                    .clip(CircleShape)
                                                    .background(dotColor)
                                            )
                                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                                Text(
                                                    text = endpoint.displayName,
                                                    color = if (isSelected) Color.White else TextPrimary,
                                                    fontSize = 12.5.sp,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                val pingLabel = when {
                                                    isSelected && pingMs != null -> "Active · ${pingMs}ms"
                                                    pingMs != null -> "${pingMs}ms"
                                                    isSelected -> "Active"
                                                    else -> "Online"
                                                }
                                                Text(
                                                    text = pingLabel,
                                                    color = if (isSelected) Color(0xFFBBF7D0) else TextSecondary,
                                                    fontSize = 10.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = endpoint.serverUrl,
                                                    color = TextSecondary.copy(alpha = 0.65f),
                                                    fontSize = 9.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Action buttons (4 buttons for Movies)
                    if (!subject.isTvShow && !viewModel.isLoadingEpisodes) {
                        // 1. Primary Stream HD button
                        Button(
                            onClick = {
                                viewModel.selectMovieDirect()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = CinematicRed),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .testTag("play_movie_button"),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = "Play")
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                "Stream Movie in High Definition",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // 2. Play in External Player (with quality selector)
                        OutlinedButton(
                            onClick = {
                                openActionSheet(SheetActionMode.EXTERNAL_PLAYER, null)
                            },
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = Color(0xFF0D9488).copy(alpha = 0.16f),
                                contentColor = Color.White
                            ),
                            border = BorderStroke(1.dp, Color(0xFF2DD4BF).copy(alpha = 0.65f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .testTag("external_player_button"),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            if (preparingMode == SheetActionMode.EXTERNAL_PLAYER) {
                                CircularProgressIndicator(
                                    color = Color(0xFF2DD4BF),
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Loading qualities...", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            } else {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Play in External Player", tint = Color(0xFF2DD4BF))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    "Play in External Player",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // 3. Download Movie (in-app downloader with quality selector)
                        OutlinedButton(
                            onClick = {
                                openActionSheet(SheetActionMode.DOWNLOAD, null)
                            },
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = ObsidianCard,
                                contentColor = Color.White
                            ),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .testTag("download_movie_button"),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            if (preparingMode == SheetActionMode.DOWNLOAD) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Loading options...", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            } else {
                                Icon(Icons.Filled.Download, contentDescription = "Download Movie", tint = Color.White)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    "Download Movie",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // 4. Download through External Downloader (with quality selector)
                        OutlinedButton(
                            onClick = {
                                openActionSheet(SheetActionMode.EXTERNAL_DOWNLOAD, null)
                            },
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = Color(0xFF2563EB).copy(alpha = 0.16f),
                                contentColor = Color.White
                            ),
                            border = BorderStroke(1.dp, Color(0xFF60A5FA).copy(alpha = 0.65f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 50.dp)
                                .testTag("external_downloader_button"),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            if (preparingMode == SheetActionMode.EXTERNAL_DOWNLOAD) {
                                CircularProgressIndicator(
                                    color = Color(0xFF60A5FA),
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Loading download links...", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            } else {
                                Icon(Icons.Filled.Downloading, contentDescription = "Download via External Downloader", tint = Color(0xFF60A5FA))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    "Download via External Downloader",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    } else {
                        if (!isCurrentAniFam) {
                            Text(
                                text = "Seasons",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                modifier = Modifier.padding(bottom = 12.dp)
                            )

                            // Season Selector Horizontal chips
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(bottom = 16.dp)
                            ) {
                                items(viewModel.seasonsList) { s ->
                                    FilterChip(
                                        selected = viewModel.selectedSeason == s,
                                        onClick = { viewModel.loadEpisodesForSeason(s) },
                                        label = { Text("Season $s") },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = CinematicRed,
                                            selectedLabelColor = Color.White,
                                            containerColor = ObsidianCard,
                                            labelColor = TextSecondary
                                        ),
                                        border = null
                                    )
                                }
                            }
                        }

                        if (!viewModel.isLoadingEpisodes && viewModel.episodesList.isNotEmpty()) {
                            val defaultEp = viewModel.episodesList.firstOrNull()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        openActionSheet(SheetActionMode.EXTERNAL_PLAYER, defaultEp)
                                    },
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = Color(0xFF0D9488).copy(alpha = 0.16f),
                                        contentColor = Color.White
                                    ),
                                    border = BorderStroke(1.dp, Color(0xFF2DD4BF).copy(alpha = 0.65f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("series_external_player_button"),
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    if (preparingMode == SheetActionMode.EXTERNAL_PLAYER) {
                                        CircularProgressIndicator(
                                            color = Color(0xFF2DD4BF),
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Icon(
                                            Icons.AutoMirrored.Filled.OpenInNew,
                                            contentDescription = "External Player",
                                            tint = Color(0xFF2DD4BF),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "External Player",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                OutlinedButton(
                                    onClick = {
                                        openActionSheet(SheetActionMode.EXTERNAL_DOWNLOAD, defaultEp)
                                    },
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = Color(0xFF2563EB).copy(alpha = 0.16f),
                                        contentColor = Color.White
                                    ),
                                    border = BorderStroke(1.dp, Color(0xFF60A5FA).copy(alpha = 0.65f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("series_external_downloader_button"),
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    if (preparingMode == SheetActionMode.EXTERNAL_DOWNLOAD) {
                                        CircularProgressIndicator(
                                            color = Color(0xFF60A5FA),
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Icon(
                                            Icons.Filled.Downloading,
                                            contentDescription = "External Downloader",
                                            tint = Color(0xFF60A5FA),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "External DL",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // TV Show Episodes List Section
            if (subject.isTvShow) {
                if (viewModel.isLoadingEpisodes) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(28.dp),
                                    color = CinematicRed,
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "Loading episodes...",
                                    color = TextSecondary,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                } else if (viewModel.episodesList.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No episodes available for this season",
                                color = TextSecondary,
                                fontSize = 14.sp
                            )
                        }
                    }
                } else {
                    items(viewModel.episodesList) { ep ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 6.dp)
                                .clickable {
                                    viewModel.selectEpisode(ep)
                                }
                                .background(ObsidianCard, RoundedCornerShape(8.dp))
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = ep.stillPath.ifEmpty { subject.poster },
                                contentDescription = ep.title,
                                contentScale = ContentScale.Crop, placeholder = androidx.compose.ui.graphics.painter.ColorPainter(androidx.compose.ui.graphics.Color.DarkGray), error = androidx.compose.ui.graphics.painter.ColorPainter(androidx.compose.ui.graphics.Color.DarkGray),
                                modifier = Modifier
                                    .size(width = 80.dp, height = 50.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Episode ${ep.episodeNumber}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = AccentAmber
                                )
                                Text(
                                    text = ep.title,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = {
                                    openActionSheet(SheetActionMode.EXTERNAL_DOWNLOAD, ep)
                                },
                                modifier = Modifier.testTag("external_download_episode_${ep.episodeNumber}")
                            ) {
                                Icon(
                                    Icons.Filled.Downloading,
                                    contentDescription = "External Download Episode",
                                    tint = Color(0xFF60A5FA),
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    openDownloadSheet(ep)
                                },
                                modifier = Modifier.testTag("download_episode_${ep.episodeNumber}")
                            ) {
                                Icon(
                                    Icons.Filled.Download,
                                    contentDescription = "Download Episode",
                                    tint = Color.White.copy(alpha = 0.85f),
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                            Icon(Icons.Filled.PlayCircleFilled, contentDescription = "Play", tint = CinematicRed, modifier = Modifier.size(30.dp))
                        }
                    }
                }
            }

            // Bottom space
            item {
                Spacer(modifier = Modifier.height(40.dp))
            }
        }

        downloadOptions?.let { options ->
            val activeMode = sheetActionMode
            UniversalDownloadSheet(
                options = options,
                actionMode = activeMode,
                servers = viewModel.availableServers.filterNot { it.isReachable == false },
                onSelectServer = { viewModel.selectInbuiltServer(it) },
                resolveVariant = { opts, resId, ep -> viewModel.resolveDownloadVariant(opts, resId, ep) },
                onDismiss = { downloadOptions = null },
                onConfirm = { choice ->
                    downloadOptions = null
                    when (activeMode) {
                        SheetActionMode.DOWNLOAD ->
                            viewModel.downloadWithChoice(context, options.subject, choice)
                        SheetActionMode.EXTERNAL_PLAYER ->
                            viewModel.openExternalPlayerWithChoice(context, options.subject, choice)
                        SheetActionMode.EXTERNAL_DOWNLOAD ->
                            viewModel.openExternalDownloaderWithChoice(context, options.subject, choice)
                    }
                }
            )
        }

        if (showTrailerDialog && trailerInfo != null) {
            TrailerPlayerDialog(
                title = subject.name,
                trailer = trailerInfo!!,
                onDismiss = { showTrailerDialog = false }
            )
        }
    }
}
