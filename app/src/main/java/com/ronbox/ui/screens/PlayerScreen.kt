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
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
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
import com.ronbox.ui.components.DownloadQualityPickerSheet
import com.ronbox.ui.components.SupportUnlockDialog
import com.ronbox.ui.viewmodel.MovieViewModel
import com.ronbox.ui.viewmodel.ActiveDownload
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import android.widget.Toast
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.math.roundToInt


import com.ronbox.ui.player.*

fun loadMediaOnCast(
    castSession: com.google.android.gms.cast.framework.CastSession?,
    streamUrl: String,
    subject: MovieSubject,
    viewModel: com.ronbox.ui.viewmodel.MovieViewModel,
    context: android.content.Context? = null
) {
    if (castSession == null || !castSession.isConnected || streamUrl.isEmpty()) return
    try {
        val remoteMediaClient = castSession.remoteMediaClient ?: return

        val isAniFam = viewModel.isAniFam ||
                streamUrl.contains("zokoanime", ignoreCase = true) ||
                streamUrl.contains("dramahot", ignoreCase = true) ||
                streamUrl.contains("megaplay", ignoreCase = true) ||
                streamUrl.contains("shiora", ignoreCase = true) ||
                streamUrl.contains("embermeadow", ignoreCase = true) ||
                streamUrl.contains("laggedduringcutscene", ignoreCase = true) ||
                streamUrl.contains("anipixcdn", ignoreCase = true)

        val streamToCast = if (isAniFam) {
            viewModel.selectedStream ?: viewModel.playInfo?.streamList?.firstOrNull()
        } else {
            val availableStreams = viewModel.playInfo?.streamList ?: emptyList()
            availableStreams.find { s ->
                val u = s.url.lowercase()
                u.isNotEmpty() && !u.contains("b164fbfb43477929") && !u.contains("/h265/") && !u.contains("h265") && !u.contains("hevc")
            } ?: viewModel.selectedStream
        }

        val rawTargetUrl = streamToCast?.url?.ifEmpty { streamUrl } ?: streamUrl
        val targetCookie = streamToCast?.cookie ?: viewModel.selectedStream?.cookie ?: ""

        val effectiveIsAniFam = isAniFam ||
                rawTargetUrl.contains("zokoanime", ignoreCase = true) ||
                rawTargetUrl.contains("dramahot", ignoreCase = true) ||
                rawTargetUrl.contains("megaplay", ignoreCase = true) ||
                rawTargetUrl.contains("shiora", ignoreCase = true) ||
                rawTargetUrl.contains("embermeadow", ignoreCase = true) ||
                rawTargetUrl.contains("laggedduringcutscene", ignoreCase = true) ||
                rawTargetUrl.contains("anipixcdn", ignoreCase = true)

        val isCastle = viewModel.isCastle ||
                rawTargetUrl.contains("fcxmb.com", ignoreCase = true) ||
                rawTargetUrl.contains("hwnou.com", ignoreCase = true)

        // Resolve phone's LAN IP address for Cast receiver
        val wifiIp = com.ronbox.cast.CastForegroundService.getWifiIpAddress()
        val castUrl = if (isCastle && !rawTargetUrl.contains("preview", ignoreCase = true)) {
            // Castle full CDN stream does not require any headers or proxy - stream 100% direct!
            rawTargetUrl
        } else if (wifiIp != "127.0.0.1") {
            context?.let { com.ronbox.data.network.LocalMovieBoxServer.getInstance(it, 3000).start() }
            val encodedTarget = java.net.URLEncoder.encode(rawTargetUrl, "UTF-8")
            val encodedCookie = java.net.URLEncoder.encode(targetCookie, "UTF-8")
            val aniFamParam = if (effectiveIsAniFam) "&isAniFam=true" else ""
            val castleParam = if (isCastle) "&isCastle=true" else ""
            "http://$wifiIp:3000/cast-proxy?url=$encodedTarget&cookie=$encodedCookie$aniFamParam$castleParam"
        } else {
            rawTargetUrl
        }

        // If media is already loaded for this url, don't reload
        val currentMedia = remoteMediaClient.mediaInfo
        if (currentMedia?.contentId == castUrl || currentMedia?.contentUrl == castUrl ||
            currentMedia?.contentId == rawTargetUrl || currentMedia?.contentUrl == rawTargetUrl) {
            return
        }

        val movieMetadata = com.google.android.gms.cast.MediaMetadata(
            if (subject.isTvShow) com.google.android.gms.cast.MediaMetadata.MEDIA_TYPE_TV_SHOW
            else com.google.android.gms.cast.MediaMetadata.MEDIA_TYPE_MOVIE
        ).apply {
            val title = if (subject.isTvShow) {
                "${subject.name} - S${viewModel.selectedSeason}E${viewModel.currentEpisode?.episodeNumber ?: 1}"
            } else {
                subject.name
            }
            putString(com.google.android.gms.cast.MediaMetadata.KEY_TITLE, title)
            if (subject.isTvShow) {
                putString(com.google.android.gms.cast.MediaMetadata.KEY_SERIES_TITLE, subject.name)
                putInt(com.google.android.gms.cast.MediaMetadata.KEY_SEASON_NUMBER, viewModel.selectedSeason)
                putInt(com.google.android.gms.cast.MediaMetadata.KEY_EPISODE_NUMBER, viewModel.currentEpisode?.episodeNumber ?: 1)
            }
            if (subject.poster.isNotEmpty()) {
                addImage(com.google.android.gms.common.images.WebImage(android.net.Uri.parse(subject.poster)))
            }
        }

        val isM3u8 = rawTargetUrl.contains(".m3u8", ignoreCase = true)
        val isHevc = rawTargetUrl.contains("/h265/", ignoreCase = true) || rawTargetUrl.contains("hevc", ignoreCase = true)
        val mimeType = when {
            isM3u8 -> "application/x-mpegURL"
            isHevc -> "video/mp4; codecs=\"hev1.1.6.L93.B0, mp4a.40.2\""
            else -> "video/mp4"
        }

        val mediaInfo = com.google.android.gms.cast.MediaInfo.Builder(castUrl)
            .setStreamType(com.google.android.gms.cast.MediaInfo.STREAM_TYPE_BUFFERED)
            .setContentType(mimeType)
            .setMetadata(movieMetadata)
            .build()

        val startPosition = viewModel.playbackProgressMs.coerceAtLeast(0L)
        val loadOptions = com.google.android.gms.cast.MediaLoadOptions.Builder()
            .setAutoplay(true)
            .setPlayPosition(startPosition)
            .build()

        val mediaTitle = if (subject.isTvShow) "${subject.name} S${viewModel.selectedSeason}E${viewModel.currentEpisode?.episodeNumber ?: 1}" else subject.name
        if (context != null) {
            com.ronbox.cast.CastForegroundService.start(context, mediaTitle)
        }

        android.util.Log.i("MovieScreens", "Loading media on Cast: url=$castUrl mimeType=$mimeType pos=$startPosition")
        val pendingResult = remoteMediaClient.load(mediaInfo, loadOptions)
        pendingResult.setResultCallback { result ->
            if (result.status.isSuccess) {
                android.util.Log.i("MovieScreens", "Cast media load command acknowledged successfully")
                if (context != null) {
                    com.ronbox.cast.CastForegroundService.start(context, mediaTitle)
                }
            } else {
                android.util.Log.w("MovieScreens", "Cast media load rejected: ${result.status.statusCode} ${result.status.statusMessage}")
            }
        }

        // Pause local player since TV is now playing
        viewModel.isPlaying = false
    } catch (e: Exception) {
        android.util.Log.e("MovieScreens", "Failed to cast media to TV", e)
    }
}

object VideoCacheManager {
    @Volatile
    private var simpleCache: androidx.media3.datasource.cache.SimpleCache? = null

    @Synchronized
    fun getCache(context: android.content.Context): androidx.media3.datasource.cache.SimpleCache {
        if (simpleCache == null) {
            val cacheDir = java.io.File(context.cacheDir, "media_video_cache_v2")
            val evictor = androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor(300L * 1024 * 1024) // 300MB fast LRU disk cache
            val databaseProvider = androidx.media3.database.StandaloneDatabaseProvider(context)
            simpleCache = androidx.media3.datasource.cache.SimpleCache(cacheDir, evictor, databaseProvider)
        }
        return simpleCache!!
    }

    private val volatileQueryParams = setOf(
        "expires", "signature", "key-pair-id", "keyname", "policy",
        "cloudfront-policy", "cloudfront-signature", "cloudfront-key-pair-id",
        "sign", "t", "token", "auth", "md5", "wssecret", "wstime", "sig"
    )

    /**
     * Cache key that strips only ephemeral auth/signature query params while preserving
     * content-identifying query params so distinct videos never collide in cache.
     */
    fun getCacheKey(uri: android.net.Uri): String {
        val path = uri.path ?: ""
        if (uri.scheme == null || uri.authority == null || path.isEmpty()) {
            return uri.toString()
        }
        val base = "${uri.scheme}://${uri.authority}$path"
        val queryNames = try { uri.queryParameterNames } catch (_: Exception) { emptySet() }
        val stableParams = queryNames
            .filter { it.lowercase() !in volatileQueryParams }
            .sorted()
            .mapNotNull { key ->
                val v = uri.getQueryParameter(key)
                if (v != null) "$key=$v" else null
            }
        return if (stableParams.isEmpty()) base else "$base?${stableParams.joinToString("&")}"
    }

    /** Returns true for adaptive manifest playlists that should always be fetched fresh. */
    fun isManifestUri(uri: android.net.Uri): Boolean {
        val raw = uri.toString().lowercase()
        val path = uri.path?.lowercase().orEmpty()
        return path.endsWith(".m3u8") ||
            path.endsWith(".mpd") ||
            raw.contains(".m3u8?") ||
            raw.contains(".mpd?") ||
            raw.contains("index_preview")
    }

    /**
     * Pre-warms the opening chunk of a stream into the 300MB LRU SimpleCache on IO so
     * switching servers mid-playback starts almost instantaneously.
     */
    suspend fun prewarmStreamChunk(
        context: android.content.Context,
        streamUrl: String,
        cookie: String,
        isCastle: Boolean,
        isAniFam: Boolean,
        lengthBytes: Long = 512L * 1024L
    ) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        if (streamUrl.isBlank()) return@withContext
        val uri = android.net.Uri.parse(streamUrl)
        // Skip playlist manifests (fetched fresh); warm progressive MP4/media chunks directly.
        if (isManifestUri(uri)) return@withContext
        try {
            val defaultUa = when {
                isCastle || streamUrl.contains("fcxmb.com") -> "okhttp/4.9.0"
                isAniFam -> "okhttp/4.12.0"
                else -> "MovieBoxPro/16.2.1 (Android 14; com.community.mbox.in)"
            }
            val httpFactory = androidx.media3.datasource.DefaultHttpDataSource.Factory()
                .setUserAgent(defaultUa)
                .setConnectTimeoutMs(6000)
                .setReadTimeoutMs(6000)
                .setAllowCrossProtocolRedirects(true)
            val headers = mutableMapOf<String, String>()
            if (isAniFam || streamUrl.contains("dramahot.top") || streamUrl.contains("zokoanime")) {
                headers["Referer"] = "https://zokoanime.video/"
                headers["Origin"] = "https://zokoanime.video"
            }
            if (cookie.isNotEmpty()) {
                if (cookie.contains("=") && (cookie.contains("Referer=") || cookie.contains("Origin=") || cookie.contains("User-Agent="))) {
                    cookie.split(";").forEach { pair ->
                        val parts = pair.split("=", limit = 2)
                        if (parts.size == 2) headers[parts[0].trim()] = parts[1].trim()
                    }
                    headers.remove("User-Agent")?.let { httpFactory.setUserAgent(it) }
                } else {
                    headers["Cookie"] = cookie
                }
            }
            if (headers.isNotEmpty()) httpFactory.setDefaultRequestProperties(headers)
            val cacheFactory = androidx.media3.datasource.cache.CacheDataSource.Factory()
                .setCache(getCache(context))
                .setUpstreamDataSourceFactory(httpFactory)
                .setCacheKeyFactory { getCacheKey(it.uri) }
                .setFlags(
                    androidx.media3.datasource.cache.CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR or
                        androidx.media3.datasource.cache.CacheDataSource.FLAG_IGNORE_CACHE_FOR_UNSET_LENGTH_REQUESTS
                )
            val spec = androidx.media3.datasource.DataSpec.Builder()
                .setUri(uri)
                .setPosition(0L)
                .setLength(lengthBytes)
                .build()
            androidx.media3.datasource.cache.CacheWriter(
                cacheFactory.createDataSource(),
                spec,
                null,
                null
            ).cache()
        } catch (_: kotlinx.coroutines.CancellationException) {
        } catch (_: Throwable) {}
    }
}


@Composable
private fun OnlinePlayerNotificationBridge(
    context: android.content.Context,
    exoPlayer: ExoPlayer,
    viewModel: MovieViewModel,
    subject: MovieSubject,
    selectedQuality: String?
) {
    val notifTitle = remember(subject.name, subject.isTvShow, viewModel.currentEpisode, viewModel.selectedSeason) {
        val ep = viewModel.currentEpisode
        if (subject.isTvShow && ep != null) {
            "${subject.name} • S${ep.seasonNumber} E${ep.episodeNumber}"
        } else {
            subject.name
        }
    }
    val notifSubtitle = remember(selectedQuality, subject.isTvShow, viewModel.currentEpisode?.title) {
        val q = selectedQuality?.takeIf { it.isNotBlank() }
        val epName = viewModel.currentEpisode?.title?.takeIf { it.isNotBlank() }
        listOfNotNull(epName, q, "RonBox").joinToString(" • ")
    }
    val hasEpisodeNav = (subject.isTvShow || viewModel.episodesList.isNotEmpty()) && viewModel.episodesList.size > 1
    com.ronbox.service.InternalVideoNotificationEffect(
        context = context,
        exoPlayer = exoPlayer,
        title = notifTitle,
        subtitle = notifSubtitle,
        artworkUrl = subject.poster.takeIf { it.isNotBlank() },
        isLive = false,
        onPrev = if (hasEpisodeNav) ({ viewModel.playPreviousEpisode() }) else null,
        onNext = if (hasEpisodeNav) ({ viewModel.playNextEpisode() }) else null,
        onStop = {
            viewModel.isPlaying = false
            viewModel.playInfo = null
        }
    )
}

private fun applyMxPinchZoomDelta(
    proState: com.ronbox.ui.player.MxPlayerProState,
    zoomChange: Float,
    panChange: androidx.compose.ui.geometry.Offset,
    viewW: Float,
    viewH: Float
) {
    val newScale = (proState.videoZoomScale * zoomChange).coerceIn(0.5f, 3.0f)
    proState.videoZoomScale = newScale
    if (newScale > 1.01f) {
        val maxPanX = (viewW * (newScale - 1f)) / 2f
        val maxPanY = (viewH * (newScale - 1f)) / 2f
        proState.videoPanX = (proState.videoPanX + panChange.x).coerceIn(-maxPanX, maxPanX)
        proState.videoPanY = (proState.videoPanY + panChange.y).coerceIn(-maxPanY, maxPanY)
    } else {
        proState.videoPanX = 0f
        proState.videoPanY = 0f
    }
}

@Composable
private fun ZoomModeQuickActionButton(
    resizeMode: Int,
    zoomScale: Float,
    onCycle: (nextResizeMode: Int) -> Unit
) {
    val mode = com.ronbox.ui.player.PlayerZoomMode.fromResizeMode(resizeMode, zoomScale)
    val label = if (mode == com.ronbox.ui.player.PlayerZoomMode.CUSTOM) {
        "${(zoomScale * 100f).roundToInt()}%"
    } else {
        mode.label
    }
    FullscreenQuickActionButton(
        icon = Icons.Filled.AspectRatio,
        label = label,
        onClick = {
            onCycle(
                com.ronbox.ui.player.nextPlayerResizeMode(
                    currentResizeMode = resizeMode,
                    isCustomZoom = mode == com.ronbox.ui.player.PlayerZoomMode.CUSTOM
                )
            )
        }
    )
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    viewModel: MovieViewModel,
    hasBottomBarInMiniMode: Boolean = false
) {
    val playInfo = viewModel.playInfo ?: return
    val isMiniMode = viewModel.isMiniPlayer && viewModel.activeW2GRoom == null
    val subject = (if (isMiniMode) viewModel.activePlaybackSubject else null)
        ?: viewModel.selectedSubject
        ?: return
    val context = LocalContext.current

    val selectedStream = viewModel.selectedStream
    val rawUrl = selectedStream?.url ?: ""
    val streamUrl = if (
        rawUrl.contains("macdn.aoneroom.com", ignoreCase = true) ||
        rawUrl.contains("b164fbfb43", ignoreCase = true) ||
        rawUrl.contains("80da52722ee7de7a4303290af6783424", ignoreCase = true)
    ) "" else rawUrl
    val selectedCookie = selectedStream?.cookie ?: ""
    val subtitleUrl = viewModel.selectedSubtitle?.url

    val previewHeaders = remember(rawUrl, selectedCookie, viewModel.isAniFam) {
        val map = mutableMapOf<String, String>()
        map["User-Agent"] = if (viewModel.isAniFam) "okhttp/4.12.0" else "MovieBoxPro/16.2.1 (Android 14; com.community.mbox.in)"
        if (viewModel.isAniFam || rawUrl.contains("dramahot.top") || rawUrl.contains("zokoanime") || rawUrl.contains("hakunaymatata")) {
            map["Referer"] = "https://zokoanime.video/"
            map["Origin"] = "https://zokoanime.video"
        }
        if (selectedCookie.isNotEmpty()) {
            if (selectedCookie.contains("=") && (selectedCookie.contains("Referer=") || selectedCookie.contains("Origin=") || selectedCookie.contains("User-Agent="))) {
                selectedCookie.split(";").forEach { pair ->
                    val parts = pair.split("=", limit = 2)
                    if (parts.size == 2) map[parts[0].trim()] = parts[1].trim()
                }
            } else {
                map["Cookie"] = selectedCookie
            }
        }
        map
    }

    var activeSheet by remember { mutableStateOf<String?>(null) }
    var showPlayerDownloadQualitySheet by remember { mutableStateOf(false) }
    LaunchedEffect(subject.id) {
        if (viewModel.availableServers.isEmpty()) {
            viewModel.resolveAvailableServers(subject)
        }
    }
    var isDownloadSelectionMode by remember { mutableStateOf(false) }
    var selectedDownloadQuality by remember { mutableStateOf(viewModel.defaultDownloadQuality.ifEmpty { "1080p" }) }
    val selectedDownloadEpisodes = remember { androidx.compose.runtime.mutableStateListOf<com.ronbox.data.model.Episode>() }
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val screenWidth = configuration.screenWidthDp.dp
    val screenHeight = configuration.screenHeightDp.dp
    val isFullscreen = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val playerHeight = minOf(screenWidth * (9f / 16f), screenHeight * 0.32f)
    val globalPlayerPrefs = remember(context) { com.ronbox.data.preferences.PreferencesManager(context) }
    var isControllerVisible by remember { mutableStateOf(true) }
    var isScreenLocked by remember { mutableStateOf(false) }
    var isNightMode by remember { mutableStateOf(false) }
    var isHardwareDecoder by remember { mutableStateOf(true) }
    var currentResizeMode by remember {
        mutableStateOf(
            when (globalPlayerPrefs.playerDefaultResizeMode) {
                "zoom" -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                "fill" -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL
                else -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
            }
        )
    }
    var mainPlayerViewRef by remember { mutableStateOf<androidx.media3.ui.PlayerView?>(null) }

    val audioManager = remember(context) {
        context.getSystemService(android.content.Context.AUDIO_SERVICE) as? android.media.AudioManager
    }
    val proState = remember {
        com.ronbox.ui.player.MxPlayerProState().apply {
            controlsAutoHideSec = globalPlayerPrefs.playerAutoHideSeconds
            subSizeScale = globalPlayerPrefs.playerDefaultSubtitleScale
            subColorHex = globalPlayerPrefs.playerDefaultSubtitleColor
            subStyle = globalPlayerPrefs.playerDefaultSubtitleStyle
            subPosition = globalPlayerPrefs.playerDefaultSubtitlePosition
            audioBoostPercent = globalPlayerPrefs.playerDefaultAudioBoost
            skipSilenceEnabled = globalPlayerPrefs.playerSkipSilenceDefault
        }
    }

    var gestureIndicatorType by remember { mutableStateOf<String?>(null) }
    var gestureIndicatorValue by remember { mutableStateOf(0) }
    var gestureIndicatorDismissTrigger by remember { mutableStateOf(0L) }
    var gestureDragInitialVolume by remember { mutableStateOf(0) }
    var gestureDragInitialBrightness by remember { mutableStateOf(0.5f) }

    LaunchedEffect(gestureIndicatorDismissTrigger) {
        if (gestureIndicatorDismissTrigger > 0L) {
            delay(1000)
            gestureIndicatorType = null
        }
    }

    val effectiveDetectors = remember(
        subject.resourceDetectors,
        subject.dubs,
        viewModel.selectedSubject?.resourceDetectors,
        viewModel.selectedSubject?.dubs,
        viewModel.selectedResource,
        viewModel.playInfo?.subTitleList
    ) {
        val list = mutableListOf<com.ronbox.data.model.ResourceDetector>()
        list.addAll(viewModel.selectedSubject?.resourceDetectors ?: emptyList())
        if (list.isEmpty() && !viewModel.selectedSubject?.dubs.isNullOrEmpty()) {
            list.addAll(viewModel.selectedSubject!!.dubs.map { com.ronbox.data.model.ResourceDetector(it, it) })
        }
        if (list.isEmpty()) list.addAll(subject.resourceDetectors)
        if (list.isEmpty() && subject.dubs.isNotEmpty()) {
            list.addAll(subject.dubs.map { com.ronbox.data.model.ResourceDetector(it, it) })
        }
        list.distinctBy { it.name }
    }

    // Double-tap Gesture Indicator States
    var doubleTapActionText by remember { mutableStateOf<String?>(null) }
    var doubleTapActionSide by remember { mutableStateOf<String?>(null) } // "left", "center", "right"
    var doubleTapCumulativeSec by remember { mutableStateOf(0) }
    var lastSeekChainTapMs by remember { mutableStateOf(0L) }
    var gestureAnimTrigger by remember { mutableStateOf(0L) }
    var isLongPressFastForwarding by remember { mutableStateOf(false) }
    var longPressSpeed by remember { mutableStateOf(2.0f) }
    var speedBeforeLongPress by remember { mutableStateOf(1.0f) }
    var isHorizontalScrubbing by remember { mutableStateOf(false) }
    var horizontalScrubStartMs by remember { mutableStateOf(0L) }
    var horizontalScrubTargetMs by remember { mutableStateOf(0L) }
    var horizontalScrubDeltaMs by remember { mutableStateOf(0L) }
    var lastHorizontalLiveSeekMs by remember { mutableStateOf(0L) }
    var isPinchZooming by remember { mutableStateOf(false) }
    var zoomHudDismissTrigger by remember { mutableStateOf(0L) }
    var isZoomHudVisible by remember { mutableStateOf(false) }

    LaunchedEffect(zoomHudDismissTrigger) {
        if (zoomHudDismissTrigger > 0L) {
            isZoomHudVisible = true
            delay(1100)
            if (!isPinchZooming) {
                isZoomHudVisible = false
            }
        }
    }

    BackHandler(enabled = !isMiniMode) {
        if (activeSheet != null) {
            activeSheet = null
        } else if (isDownloadSelectionMode) {
            isDownloadSelectionMode = false
        } else if (isFullscreen && subject.isTvShow) {
            val activity = context as? android.app.Activity
            if (activity != null) {
                activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                com.ronbox.ui.player.setPlayerSystemBarsVisible(activity, true)
            }
        } else if (viewModel.activeW2GRoom != null) {
            viewModel.leaveActiveW2GRoom()
            viewModel.selectedSubject = null
            viewModel.closePlayer()
            val activity = context as? android.app.Activity
            if (activity != null) {
                activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                com.ronbox.ui.player.setPlayerSystemBarsVisible(activity, true)
            }
        } else {
            // Like YouTube: Back minimizes into the in-app mini player without stopping playback
            viewModel.minimizePlayer()
        }
    }

    // Google Cast Session State & Listener
    var isCastConnected by remember { mutableStateOf(false) }
    var castButtonRef by remember { mutableStateOf<androidx.mediarouter.app.MediaRouteButton?>(null) }
    val castContext = remember {
        try {
            com.google.android.gms.cast.framework.CastContext.getSharedInstance(context)
        } catch (_: Exception) {
            null
        }
    }

    DisposableEffect(castContext, streamUrl) {
        val sessionManager = castContext?.sessionManager
        val castListener = object : com.google.android.gms.cast.framework.SessionManagerListener<com.google.android.gms.cast.framework.CastSession> {
            override fun onSessionStarted(session: com.google.android.gms.cast.framework.CastSession, sessionId: String) {
                isCastConnected = true
                loadMediaOnCast(session, streamUrl, subject, viewModel, context)
            }
            override fun onSessionResumed(session: com.google.android.gms.cast.framework.CastSession, wasSuspended: Boolean) {
                isCastConnected = true
                loadMediaOnCast(session, streamUrl, subject, viewModel, context)
            }
            override fun onSessionEnded(session: com.google.android.gms.cast.framework.CastSession, error: Int) {
                isCastConnected = false
                com.ronbox.cast.CastForegroundService.stop(context)
            }
            override fun onSessionSuspended(session: com.google.android.gms.cast.framework.CastSession, reason: Int) {
                isCastConnected = false
                com.ronbox.cast.CastForegroundService.stop(context)
            }
            override fun onSessionStarting(session: com.google.android.gms.cast.framework.CastSession) {}
            override fun onSessionStartFailed(session: com.google.android.gms.cast.framework.CastSession, error: Int) {
                isCastConnected = false
                com.ronbox.cast.CastForegroundService.stop(context)
            }
            override fun onSessionEnding(session: com.google.android.gms.cast.framework.CastSession) {}
            override fun onSessionResuming(session: com.google.android.gms.cast.framework.CastSession, sessionId: String) {}
            override fun onSessionResumeFailed(session: com.google.android.gms.cast.framework.CastSession, error: Int) {
                isCastConnected = false
                com.ronbox.cast.CastForegroundService.stop(context)
            }
        }

        // Check current session immediately
        val currentSession = sessionManager?.currentCastSession
        if (currentSession != null && currentSession.isConnected) {
            isCastConnected = true
            loadMediaOnCast(currentSession, streamUrl, subject, viewModel, context)
        }

        sessionManager?.addSessionManagerListener(castListener, com.google.android.gms.cast.framework.CastSession::class.java)
        onDispose {
            sessionManager?.removeSessionManagerListener(castListener, com.google.android.gms.cast.framework.CastSession::class.java)
        }
    }

    LaunchedEffect(viewModel.selectedStream, isCastConnected) {
        if (isCastConnected && castContext != null) {
            val session = castContext.sessionManager.currentCastSession
            if (session != null && session.isConnected && viewModel.selectedStream != null) {
                loadMediaOnCast(session, viewModel.selectedStream?.url ?: streamUrl, subject, viewModel, context)
            }
        }
    }

    // Initialize Media3 ExoPlayer
    val exoPlayer = remember {
        val audioAttributes = androidx.media3.common.AudioAttributes.Builder()
            .setUsage(androidx.media3.common.C.USAGE_MEDIA)
            .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
            
        val renderersFactory = androidx.media3.exoplayer.DefaultRenderersFactory(context).apply {
            setExtensionRendererMode(androidx.media3.exoplayer.DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            setEnableDecoderFallback(true)
            setMediaCodecSelector { mimeType, requiresSecure, requiresTunneling ->
                val decoders = androidx.media3.exoplayer.mediacodec.MediaCodecUtil.getDecoderInfos(mimeType, requiresSecure, requiresTunneling)
                if (mimeType.startsWith("video/")) {
                    decoders.sortedWith { d1, d2 ->
                        val n1 = d1.name.lowercase()
                        val n2 = d2.name.lowercase()
                        val sw1 = n1.contains("google") || n1.contains("c2.android") || n1.contains("sw")
                        val sw2 = n2.contains("google") || n2.contains("c2.android") || n2.contains("sw")
                        when {
                            !sw1 && sw2 -> -1 // Priority 1: Hardware decoders (Adreno, Exynos, Mali, Tensor)
                            sw1 && !sw2 -> 1  // Priority 2: Software fallback
                            else -> 0
                        }
                    }
                } else {
                    decoders
                }
            }
        }
        
        // Dynamic Hardware-Based Buffering (Vega-Style)
        val activityManager = context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        val memoryInfo = android.app.ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memoryInfo)
        
        val totalRamBytes = memoryInfo.totalMem
        val heapLimitBytes = activityManager.memoryClass * 1024L * 1024L
        
        val safeBufferBytes = minOf(
            (heapLimitBytes * 0.18).toLong(),
            (totalRamBytes / 64)
        ).toInt()
        val targetBufferBytes = safeBufferBytes.coerceIn(12 * 1024 * 1024, 32 * 1024 * 1024)
        
        val allocator = androidx.media3.exoplayer.upstream.DefaultAllocator(true, androidx.media3.common.C.DEFAULT_BUFFER_SEGMENT_SIZE)
        val loadControl = androidx.media3.exoplayer.DefaultLoadControl.Builder()
            .setAllocator(allocator)
            .setBufferDurationsMs(
                15000,   // minBufferMs (15s minimum buffer for smooth server switches)
                45000,   // maxBufferMs (45s max buffer)
                500,     // bufferForPlaybackMs (fast 0.5s start)
                2000     // bufferForPlaybackAfterRebufferMs (2s smooth recovery)
            )
            .setTargetBufferBytes(targetBufferBytes) // Hard cap so 1080p streams never OOM
            .setPrioritizeTimeOverSizeThresholds(false)
            .setBackBuffer(15000, false) // Keep 15s back buffer for instant seek/recovery
            .build()

        ExoPlayer.Builder(context)
            .setRenderersFactory(renderersFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, false)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build().apply {
                volume = 1.0f
                playWhenReady = viewModel.isPlaying
            }
    }
    // Avoid allocating a second simultaneous ExoPlayer + competing SimpleCache writer/decoder on online streams.
    val previewPlayer: androidx.media3.exoplayer.ExoPlayer? = null

    var currentProgressMs by remember { mutableStateOf(viewModel.playbackProgressMs) }
    var durationMs by remember { mutableStateOf(viewModel.mediaDurationMs) }
    var isSeeking by remember { mutableStateOf(false) }
    var seekPositionMs by remember { mutableStateOf(0L) }
    var seekFraction by remember { mutableStateOf(0f) }
    var lastSeekFinishedTime by remember { mutableStateOf(0L) }
    // Playback error / recovery state
    var isBuffering by remember { mutableStateOf(false) }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var streamRetryKey by remember { mutableStateOf<Any?>(viewModel.currentEpisode?.episodeId ?: rawUrl) }
    var streamRetryCount by remember { mutableStateOf(0) }
    var isRetryingStream by remember { mutableStateOf(false) }
    // Bumps the media LaunchedEffect keys so a re-resolved (possibly identical) URL is rebuilt too
    var mediaRebuildTick by remember { mutableStateOf(0) }

    // Reset retry allowance whenever a new episode/media source becomes active
    LaunchedEffect(viewModel.currentEpisode?.episodeId, streamUrl) {
        streamRetryKey = viewModel.currentEpisode?.episodeId ?: streamUrl
        streamRetryCount = 0
    }

    // Sync native playlist next/prev buttons transitions with ViewModel selections & W2G Live Sync
    DisposableEffect(exoPlayer) {
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                viewModel.isPlaying = playWhenReady
                // Live Sync: If host, broadcast play/pause state and current position
                if (viewModel.isAniFam && viewModel.activeW2GRoom != null && viewModel.isHostingW2G) {
                    val posSec = (exoPlayer.currentPosition / 1000).toInt().coerceAtLeast(0)
                    viewModel.syncW2GPlayback(if (playWhenReady) "play" else "pause", posSec)
                }
            }

            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                val dur = exoPlayer.duration
                if (dur != androidx.media3.common.C.TIME_UNSET && dur > 0L) {
                    durationMs = dur
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                // Live Sync: When video is loaded and ready, set duration and sync initial position
                if (playbackState == androidx.media3.common.Player.STATE_READY) {
                    val dur = exoPlayer.duration
                    if (dur != androidx.media3.common.C.TIME_UNSET && dur > 0L) {
                        durationMs = dur
                    }
                    currentProgressMs = exoPlayer.currentPosition

                    if (viewModel.isAniFam && viewModel.activeW2GRoom != null) {
                        val initialPosMs = (viewModel.activeW2GRoom?.state?.positionSeconds ?: 0) * 1000L
                        if (initialPosMs > 0 && exoPlayer.currentPosition < 1000L) {
                            exoPlayer.seekTo(initialPosMs)
                            currentProgressMs = initialPosMs
                        }
                        if (!viewModel.isHostingW2G) {
                            val hostPlaying = viewModel.activeW2GRoom?.state?.playing == true
                            exoPlayer.playWhenReady = hostPlaying
                            viewModel.isPlaying = hostPlaying
                        }
                    }
                }
            }

            override fun onPositionDiscontinuity(
                oldPosition: androidx.media3.common.Player.PositionInfo,
                newPosition: androidx.media3.common.Player.PositionInfo,
                reason: Int
            ) {
                // Live Sync: If host manually seeks, broadcast seek position
                if (reason == androidx.media3.common.Player.DISCONTINUITY_REASON_SEEK) {
                    if (viewModel.isAniFam && viewModel.activeW2GRoom != null && viewModel.isHostingW2G) {
                        val posSec = (newPosition.positionMs / 1000).toInt().coerceAtLeast(0)
                        viewModel.syncW2GPlayback("seek", posSec)
                    }
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (reason != androidx.media3.common.Player.MEDIA_ITEM_TRANSITION_REASON_AUTO &&
                    reason != androidx.media3.common.Player.MEDIA_ITEM_TRANSITION_REASON_SEEK
                ) {
                    return
                }
                if (mediaItem != null && mediaItem.localConfiguration?.uri?.toString() == "http://dummy.mp4") {
                    val targetEpisodeId = mediaItem.mediaId
                    if (targetEpisodeId == viewModel.currentEpisode?.episodeId) return
                    val targetEpisode = viewModel.episodesList.find { it.episodeId == targetEpisodeId }
                    if (targetEpisode != null) {
                        viewModel.selectEpisode(targetEpisode)
                    }
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
        }
    }

    // Live Sync: Guest auto-follows host playback state and position drift
    androidx.compose.runtime.LaunchedEffect(viewModel.activeW2GRoom?.state) {
        val state = viewModel.activeW2GRoom?.state ?: return@LaunchedEffect
        if (viewModel.isAniFam && !viewModel.isHostingW2G && !viewModel.isGuestWatchingOnOwn && exoPlayer.playbackState != androidx.media3.common.Player.STATE_IDLE) {
            val hostPlaying = state.playing == true
            val targetPosMs = (state.positionSeconds * 1000L).coerceAtLeast(0L)

            // Match play/pause
            if (exoPlayer.playWhenReady != hostPlaying) {
                exoPlayer.playWhenReady = hostPlaying
                viewModel.isPlaying = hostPlaying
            }

            // Correct position drift if greater than 2.5 seconds (2500ms)
            val currentPos = exoPlayer.currentPosition
            if (kotlin.math.abs(currentPos - targetPosMs) > 2500L) {
                exoPlayer.seekTo(targetPosMs)
            }
        }
    }

    // Update stream and subtitle configuration (strictly single active stream URL at a time)
    var lastLoadedSourceKey by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(streamUrl, selectedCookie, subtitleUrl, viewModel.currentEpisode?.episodeId, mediaRebuildTick) {
        val currentSourceKey = "$streamUrl|$selectedCookie|${subtitleUrl.orEmpty()}|${viewModel.currentEpisode?.episodeId.orEmpty()}|$mediaRebuildTick"
        if (streamUrl.isNotEmpty()) {
            if (currentSourceKey == lastLoadedSourceKey && exoPlayer.playbackState != androidx.media3.common.Player.STATE_IDLE) {
                return@LaunchedEffect
            }
            lastLoadedSourceKey = currentSourceKey
            playbackError = null
            isBuffering = true
            val defaultUa = when {
                viewModel.isCastle || streamUrl.contains("fcxmb.com") -> "okhttp/4.9.0"
                viewModel.isAniFam -> "okhttp/4.12.0"
                else -> "MovieBoxPro/16.2.1 (Android 14; com.community.mbox.in)"
            }
            val httpDataSourceFactory = androidx.media3.datasource.DefaultHttpDataSource.Factory()
                .setUserAgent(defaultUa)
                .setConnectTimeoutMs(15000)
                .setReadTimeoutMs(20000)
                .setAllowCrossProtocolRedirects(true)

            val requestHeaders = mutableMapOf<String, String>()
            if (viewModel.isAniFam || streamUrl.contains("dramahot.top") || streamUrl.contains("zokoanime")) {
                requestHeaders["Referer"] = "https://zokoanime.video/"
                requestHeaders["Origin"] = "https://zokoanime.video"
            }
            if (selectedCookie.isNotEmpty()) {
                if (selectedCookie.contains("=") && (selectedCookie.contains("Referer=") || selectedCookie.contains("Origin=") || selectedCookie.contains("User-Agent="))) {
                    selectedCookie.split(";").forEach { pair ->
                        val parts = pair.split("=", limit = 2)
                        if (parts.size == 2) {
                            requestHeaders[parts[0].trim()] = parts[1].trim()
                        }
                    }
                    val customUa = requestHeaders.remove("User-Agent")
                        ?: requestHeaders.entries.firstOrNull { it.key.equals("user-agent", ignoreCase = true) }?.let {
                            requestHeaders.remove(it.key)
                        }
                    if (!customUa.isNullOrBlank()) {
                        httpDataSourceFactory.setUserAgent(customUa)
                    }
                } else {
                    requestHeaders["Cookie"] = selectedCookie
                }
            }
            if (requestHeaders.isNotEmpty()) {
                httpDataSourceFactory.setDefaultRequestProperties(requestHeaders)
            }

            // Segment-aware caching: always fetch adaptive manifests (.m3u8/.mpd) fresh so signed
            // playlists never go stale, while caching video/audio segments (.ts/.m4s/.mp4/etc.)
            // in the 300MB LRU SimpleCache for smooth playback & instant server switching.
            val cachedSegmentDataSourceFactory = androidx.media3.datasource.cache.CacheDataSource.Factory()
                .setCache(VideoCacheManager.getCache(context))
                .setUpstreamDataSourceFactory(httpDataSourceFactory)
                .setCacheKeyFactory { VideoCacheManager.getCacheKey(it.uri) }
                .setFlags(
                    androidx.media3.datasource.cache.CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR or
                        androidx.media3.datasource.cache.CacheDataSource.FLAG_IGNORE_CACHE_FOR_UNSET_LENGTH_REQUESTS
                )

            val baseDataSourceFactory = androidx.media3.datasource.DataSource.Factory {
                var listener: androidx.media3.datasource.TransferListener? = null
                val directSource by lazy {
                    httpDataSourceFactory.createDataSource().also { ds ->
                        listener?.let { ds.addTransferListener(it) }
                    }
                }
                val cachedSource by lazy {
                    cachedSegmentDataSourceFactory.createDataSource().also { ds ->
                        listener?.let { ds.addTransferListener(it) }
                    }
                }
                object : androidx.media3.datasource.DataSource {
                    private var active: androidx.media3.datasource.DataSource? = null

                    override fun addTransferListener(transferListener: androidx.media3.datasource.TransferListener) {
                        listener = transferListener
                    }

                    override fun open(dataSpec: androidx.media3.datasource.DataSpec): Long {
                        val chosen = if (VideoCacheManager.isManifestUri(dataSpec.uri)) {
                            directSource
                        } else {
                            cachedSource
                        }
                        active = chosen
                        return chosen.open(dataSpec)
                    }

                    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                        return active?.read(buffer, offset, length) ?: androidx.media3.common.C.RESULT_END_OF_INPUT
                    }

                    override fun getUri(): android.net.Uri? = active?.uri

                    override fun getResponseHeaders(): Map<String, List<String>> =
                        active?.responseHeaders ?: emptyMap()

                    override fun close() {
                        active?.close()
                        active = null
                    }
                }
            }

            // Option B (RAM DataSource): Intercepts Castle preview .m3u8 requests in RAM without
            // affecting non-Castle streams or child variant playlists.
            val effectiveDataSourceFactory = androidx.media3.datasource.DataSource.Factory {
                val upstream = baseDataSourceFactory.createDataSource()
                object : androidx.media3.datasource.DataSource {
                    private var activeSource: androidx.media3.datasource.DataSource = upstream
                    private var transferListener: androidx.media3.datasource.TransferListener? = null

                    override fun addTransferListener(transferListener: androidx.media3.datasource.TransferListener) {
                        this.transferListener = transferListener
                        upstream.addTransferListener(transferListener)
                    }

                    override fun open(dataSpec: androidx.media3.datasource.DataSpec): Long {
                        val uriStr = dataSpec.uri.toString()
                        val matchedBytes = if (
                            com.ronbox.data.network.CastleNetworkClient.inMemoryPlaylists.isNotEmpty() &&
                            (uriStr == streamUrl || uriStr.contains("index_preview") || uriStr.contains("hls_mps"))
                        ) {
                            com.ronbox.data.network.CastleNetworkClient.getInMemoryPlaylist(uriStr)
                                ?: com.ronbox.data.network.CastleNetworkClient.getInMemoryPlaylist(streamUrl)
                        } else {
                            null
                        }
                        activeSource = if (matchedBytes != null) {
                            androidx.media3.datasource.ByteArrayDataSource(matchedBytes).also { ds ->
                                transferListener?.let { ds.addTransferListener(it) }
                            }
                        } else {
                            upstream
                        }
                        return activeSource.open(dataSpec)
                    }

                    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                        return activeSource.read(buffer, offset, length)
                    }

                    override fun getUri(): android.net.Uri? {
                        return activeSource.uri
                    }

                    override fun getResponseHeaders(): Map<String, List<String>> {
                        return activeSource.responseHeaders
                    }

                    override fun close() {
                        activeSource.close()
                    }
                }
            }

            val mediaItemBuilder = MediaItem.Builder().setUri(Uri.parse(streamUrl))
            val validSubtitleUrl = subtitleUrl?.takeIf {
                it.isNotBlank() &&
                    !it.startsWith("hls_text:") &&
                    (it.startsWith("https://", ignoreCase = true) ||
                        it.startsWith("http://", ignoreCase = true) ||
                        it.startsWith("file://", ignoreCase = true) ||
                        it.startsWith("content://", ignoreCase = true))
            }
            if (validSubtitleUrl != null) {
                val mimeType = if (validSubtitleUrl.substringBefore("?").endsWith(".vtt", ignoreCase = true)) {
                    MimeTypes.TEXT_VTT
                } else {
                    MimeTypes.APPLICATION_SUBRIP
                }
                val subtitleConfig = MediaItem.SubtitleConfiguration.Builder(Uri.parse(validSubtitleUrl))
                    .setMimeType(mimeType)
                    .setLanguage(viewModel.selectedSubtitle?.language ?: "en")
                    .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                    .build()
                mediaItemBuilder.setSubtitleConfigurations(listOf(subtitleConfig))
            }

            val mediaSourceFactory = androidx.media3.exoplayer.source.DefaultMediaSourceFactory(
                effectiveDataSourceFactory,
                androidx.media3.extractor.DefaultExtractorsFactory()
            )
            val builtMediaItem = mediaItemBuilder.build()
            val activeCastleAudio = viewModel.selectedStream?.castleAudio
            val mediaSource = if (activeCastleAudio != null) {
                activeCastleAudio.language?.takeIf { it.isNotBlank() }?.let { prefLang ->
                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                        .buildUpon()
                        .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                        .setPreferredAudioLanguage(prefLang)
                        .build()
                }
                CastleAudioPlayback.createCastleMediaSource(
                    mediaItem = builtMediaItem,
                    baseMediaSourceFactory = mediaSourceFactory,
                    dataSourceFactory = effectiveDataSourceFactory,
                    castleAudio = activeCastleAudio,
                    streamUrl = streamUrl
                )
            } else {
                mediaSourceFactory.createMediaSource(builtMediaItem)
            }
            val startPos = viewModel.playbackProgressMs.coerceAtLeast(0L)

            // Immediately stop and clear any prior URL so two streams never buffer or play simultaneously
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            val currentEpisode = viewModel.currentEpisode
            val episodes = viewModel.episodesList
            if (subject.isTvShow && episodes.isNotEmpty() && currentEpisode != null) {
                val currentIndex = episodes.indexOfFirst { it.episodeId == currentEpisode.episodeId }
                if (currentIndex != -1) {
                    val mediaSources = episodes.map { ep ->
                        if (ep.episodeId == currentEpisode.episodeId) {
                            mediaSource
                        } else {
                            mediaSourceFactory.createMediaSource(
                                MediaItem.Builder()
                                    .setMediaId(ep.episodeId)
                                    .setUri(Uri.parse("http://dummy.mp4"))
                                    .build()
                            )
                        }
                    }
                    exoPlayer.setMediaSources(mediaSources, currentIndex, startPos)
                } else {
                    exoPlayer.setMediaSource(mediaSource, startPos)
                }
            } else {
                exoPlayer.setMediaSource(mediaSource, startPos)
            }
            exoPlayer.playWhenReady = viewModel.isPlaying
            exoPlayer.prepare()
            currentProgressMs = startPos
        } else {
            lastLoadedSourceKey = null
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            if (!viewModel.isPlaybackLoading) {
                isBuffering = false
            }
        }
    }

    // Background Next-Episode preload into VideoCacheManager only once current episode is READY
    LaunchedEffect(viewModel.currentEpisode?.episodeId, viewModel.isPlaying, viewModel.isPlaybackLoading, isBuffering) {
        if (!viewModel.isPlaying || viewModel.isPlaybackLoading || isBuffering || !subject.isTvShow) return@LaunchedEffect
        delay(5000L)
        if (exoPlayer.playbackState != androidx.media3.common.Player.STATE_READY) return@LaunchedEffect
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val (nextUrl, nextCookie) = viewModel.resolveNextEpisodePreload() ?: return@withContext
                val defaultUa = when {
                    viewModel.isCastle || nextUrl.contains("fcxmb.com") -> "okhttp/4.9.0"
                    viewModel.isAniFam -> "okhttp/4.12.0"
                    else -> "MovieBoxPro/16.2.1 (Android 14; com.community.mbox.in)"
                }
                val httpFactory = androidx.media3.datasource.DefaultHttpDataSource.Factory()
                    .setUserAgent(defaultUa)
                    .setConnectTimeoutMs(10000)
                    .setReadTimeoutMs(15000)
                    .setAllowCrossProtocolRedirects(true)
                val headers = mutableMapOf<String, String>()
                if (viewModel.isAniFam || nextUrl.contains("dramahot.top") || nextUrl.contains("zokoanime")) {
                    headers["Referer"] = "https://zokoanime.video/"
                    headers["Origin"] = "https://zokoanime.video"
                }
                if (nextCookie.isNotEmpty()) {
                    if (nextCookie.contains("=") && (nextCookie.contains("Referer=") || nextCookie.contains("Origin=") || nextCookie.contains("User-Agent="))) {
                        nextCookie.split(";").forEach { pair ->
                            val parts = pair.split("=", limit = 2)
                            if (parts.size == 2) headers[parts[0].trim()] = parts[1].trim()
                        }
                        headers["User-Agent"]?.let { httpFactory.setUserAgent(it) }
                    } else {
                        headers["Cookie"] = nextCookie
                    }
                }
                if (headers.isNotEmpty()) httpFactory.setDefaultRequestProperties(headers)

                val cacheFactory = androidx.media3.datasource.cache.CacheDataSource.Factory()
                    .setCache(VideoCacheManager.getCache(context))
                    .setUpstreamDataSourceFactory(httpFactory)
                    .setCacheKeyFactory { VideoCacheManager.getCacheKey(it.uri) }
                    .setFlags(androidx.media3.datasource.cache.CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

                val preloadLen = if (nextUrl.contains(".m3u8", ignoreCase = true)) 256L * 1024L else 1500L * 1024L
                val spec = androidx.media3.datasource.DataSpec.Builder()
                    .setUri(nextUrl)
                    .setPosition(0L)
                    .setLength(preloadLen)
                    .build()
                androidx.media3.datasource.cache.CacheWriter(
                    cacheFactory.createDataSource(),
                    spec,
                    null,
                    null
                ).cache()
            } catch (_: kotlinx.coroutines.CancellationException) {
            } catch (_: Throwable) {}
        }
    }

    // Play/Pause sync
    LaunchedEffect(viewModel.isPlaying) {
        if (viewModel.isPlaying != exoPlayer.playWhenReady) {
            exoPlayer.playWhenReady = viewModel.isPlaying
        }
    }



    fun applyVideoQualitySelection(qualityLabel: String, onlyIfTrackUnselected: Boolean = false) {
        val targetHeight = when {
            qualityLabel.contains("4k", ignoreCase = true) || qualityLabel.contains("2160") -> 2160
            qualityLabel.contains("2k", ignoreCase = true) || qualityLabel.contains("1440") -> 1440
            qualityLabel.contains("1080") -> 1080
            qualityLabel.contains("720") -> 720
            qualityLabel.contains("480") -> 480
            qualityLabel.contains("360") -> 360
            qualityLabel.contains("240") -> 240
            else -> Int.MAX_VALUE
        }
        val (maxWidth, maxHeight) = when (targetHeight) {
            2160 -> Pair(3840, 2160)
            1440 -> Pair(2560, 1440)
            1080 -> Pair(1920, 1080)
            720 -> Pair(1280, 720)
            480 -> Pair(854, 480)
            360 -> Pair(640, 360)
            240 -> Pair(426, 240)
            else -> Pair(Integer.MAX_VALUE, Integer.MAX_VALUE)
        }
        try {
            val builder = exoPlayer.trackSelectionParameters.buildUpon()
            builder.setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_AUDIO, false)
            builder.clearOverridesOfType(androidx.media3.common.C.TRACK_TYPE_VIDEO)
            val resName = viewModel.selectedResource?.name?.lowercase() ?: ""
            val langCode = when {
                resName.contains("hindi") -> "hi"
                resName.contains("english") -> "en"
                resName.contains("tamil") -> "ta"
                resName.contains("telugu") -> "te"
                resName.contains("malayalam") -> "ml"
                resName.contains("kannada") -> "kn"
                resName.contains("marathi") -> "mr"
                resName.contains("punjabi") -> "pa"
                resName.contains("bengali") -> "bn"
                resName.contains("japanese") -> "ja"
                resName.contains("korean") -> "ko"
                resName.contains("chinese") -> "zh"
                resName.contains("dub") -> "en"
                resName.contains("sub") -> "ja"
                else -> null
            }
            if (langCode != null) {
                builder.setPreferredAudioLanguage(langCode)
            }
            if (qualityLabel.equals("Auto", ignoreCase = true) || targetHeight == Int.MAX_VALUE) {
                if (onlyIfTrackUnselected) return
                builder.clearVideoSizeConstraints()
                builder.setForceHighestSupportedBitrate(false)
            } else {
                builder.setMaxVideoSize(maxWidth, maxHeight)
                builder.setForceHighestSupportedBitrate(true)

                val videoGroups = exoPlayer.currentTracks.groups.filter {
                    it.type == androidx.media3.common.C.TRACK_TYPE_VIDEO
                }
                var bestGroup: androidx.media3.common.Tracks.Group? = null
                var bestTrackIdx = -1
                var bestScore = Int.MIN_VALUE
                for (group in videoGroups) {
                    for (i in 0 until group.length) {
                        if (!group.isTrackSupported(i)) continue
                        val fmt = group.getTrackFormat(i)
                        val h = fmt.height.takeIf { it > 0 } ?: continue
                        val w = fmt.width.takeIf { it > 0 } ?: 0
                        val effectiveRes = maxOf(h, (w * 9) / 16)
                        val diff = kotlin.math.abs(effectiveRes - targetHeight)
                        val withinCap = effectiveRes <= targetHeight + 40
                        val score = (if (withinCap) 1_000_000 else 0) - diff * 10 + (fmt.bitrate.coerceAtLeast(0) / 100_000)
                        if (score > bestScore) {
                            bestScore = score
                            bestGroup = group
                            bestTrackIdx = i
                        }
                    }
                }
                if (bestGroup != null && bestTrackIdx >= 0) {
                    if (onlyIfTrackUnselected && bestGroup.isTrackSelected(bestTrackIdx)) {
                        return
                    }
                    builder.setOverrideForType(
                        androidx.media3.common.TrackSelectionOverride(bestGroup.mediaTrackGroup, bestTrackIdx)
                    )
                } else if (onlyIfTrackUnselected) {
                    return
                }
            }
            exoPlayer.trackSelectionParameters = builder.build()
        } catch (_: Exception) {}
    }

    // Buffering listener + adaptive track lock when tracks load
    DisposableEffect(exoPlayer) {
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = (state == androidx.media3.common.Player.STATE_BUFFERING)
                if (state == androidx.media3.common.Player.STATE_READY) {
                    // Recovery succeeded: clear the error banner
                    playbackError = null
                    isRetryingStream = false
                } else if (state == androidx.media3.common.Player.STATE_ENDED) {
                    val isTv = subject.isTvShow || viewModel.episodesList.isNotEmpty()
                    if (isTv && globalPlayerPrefs.playerAutoPlayNext && viewModel.activeW2GRoom == null) {
                        val cur = viewModel.currentEpisode
                        val idx = if (cur != null) viewModel.episodesList.indexOfFirst { it.episodeNumber == cur.episodeNumber } else -1
                        if (idx != -1 && idx < viewModel.episodesList.size - 1) {
                            viewModel.playNextEpisode()
                        }
                    }
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
        }
    }

    // Playback error listener: recover ONCE per source (signed stream URLs expire after ~10-15 min)
    DisposableEffect(exoPlayer, streamRetryKey) {
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                // Ignore errors for the dummy playlist transition item (placeholder media in
                // the episode playlist — never a real failure of the active stream).
                val failedUri = exoPlayer.currentMediaItem?.localConfiguration?.uri?.toString()
                if (failedUri == "http://dummy.mp4") return

                android.util.Log.e(
                    "PlayerScreen",
                    "Player error on ${failedUri ?: "unknown source"}: ${error.errorCodeName}",
                    error
                )

                // Record the failing position so the rebuilt stream resumes there
                val failedPos = exoPlayer.currentPosition.coerceAtLeast(0L)
                viewModel.playbackProgressMs = failedPos

                val retryKey = viewModel.currentEpisode?.episodeId ?: streamUrl
                val allowed = retryKey == streamRetryKey && streamRetryCount < 1
                if (allowed) {
                    streamRetryCount += 1
                    isRetryingStream = true
                    playbackError = "Stream interrupted — refreshing…"
                    viewModel.retryCurrentStream(failedPos) {
                        // Re-resolve succeeded: force the media LaunchedEffect to rebuild the
                        // player source even if the fresh URL is identical to the expired one.
                        mediaRebuildTick += 1
                    }
                } else {
                    isRetryingStream = false
                    playbackError = "Playback failed. Please select another quality or episode."
                }
            }

            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                val q = viewModel.selectedStream?.quality ?: "Auto"
                applyVideoQualitySelection(q, onlyIfTrackUnselected = true)
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
        }
    }

    // Auto-hide controller when playing (respects user-selected auto-hide delay)
    LaunchedEffect(isControllerVisible, viewModel.isPlaying, isSeeking, isScreenLocked, proState.controlsAutoHideSec) {
        if (isControllerVisible && isScreenLocked) {
            delay(3200L)
            isControllerVisible = false
        } else if (isControllerVisible && viewModel.isPlaying && !isSeeking && proState.controlsAutoHideSec > 0) {
            delay(proState.controlsAutoHideSec * 1000L)
            isControllerVisible = false
        }
    }

    // Speed sync (initialized from global player settings)
    var selectedSpeed by remember { mutableStateOf(globalPlayerPrefs.playerDefaultSpeed) }
    LaunchedEffect(selectedSpeed) {
        exoPlayer.setPlaybackSpeed(selectedSpeed)
    }

    val openExternalPlayerAction: () -> Unit = {
        val activeEp = viewModel.currentEpisode
        val activeTitle = if (subject.isTvShow && activeEp != null) {
            "${subject.name} S${activeEp.seasonNumber}E${activeEp.episodeNumber}"
        } else subject.name
        exoPlayer.pause()
        viewModel.isPlaying = false
        com.ronbox.ui.player.ExternalPlayerHelper.openInExternalPlayer(
            context = context,
            streamUrl = streamUrl,
            title = activeTitle,
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
            cookie = selectedCookie.takeIf { it.isNotBlank() },
            subtitleUrl = subtitleUrl?.takeIf { it.startsWith("http") },
            showName = subject.name,
            currentEpisodeId = activeEp?.episodeId.orEmpty(),
            currentSeason = activeEp?.seasonNumber ?: viewModel.selectedSeason,
            currentEpNumber = activeEp?.episodeNumber ?: 1,
            episodes = if (subject.isTvShow) viewModel.getExternalOverlayEpisodes() else emptyList(),
            onNavigateEpisode = { target, cb -> viewModel.resolveEpisodeForExternal(target, cb) },
            onDownloadCurrent = { viewModel.downloadCurrentFromExternalOverlay(context) }
        )
    }
    val openExternalDownloaderAction: () -> Unit = {
        val ext = when {
            streamUrl.contains(".m3u8", ignoreCase = true) -> "m3u8"
            streamUrl.contains(".mpd", ignoreCase = true) -> "mpd"
            else -> "mp4"
        }
        val activeTitle = if (subject.isTvShow && viewModel.currentEpisode != null) {
            "${subject.name}_S${viewModel.selectedSeason}E${viewModel.currentEpisode!!.episodeNumber}.$ext"
        } else "${subject.name}.$ext"
        val hdrs = com.ronbox.download.DownloadHeaders.build(
            selectedCookie,
            com.ronbox.download.DownloadHeaders.defaultUserAgent(streamUrl),
            streamUrl
        )
        com.ronbox.ui.player.ExternalPlayerHelper.openInExternalDownloader(
            context = context,
            url = streamUrl,
            filename = activeTitle,
            cookie = hdrs["Cookie"],
            referer = hdrs["Referer"],
            userAgent = hdrs["User-Agent"]
        )
    }

    com.ronbox.ui.player.MxPlayerProEffectsHost(
        context = context,
        exoPlayer = exoPlayer,
        proState = proState,
        selectedSpeed = selectedSpeed,
        onSpeedChange = { selectedSpeed = it },
        currentResizeMode = currentResizeMode,
        onResizeModeChange = { currentResizeMode = it },
        onNightModeChange = { isNightMode = it },
        onOpenExternalPlayer = openExternalPlayerAction,
        onOpenExternalDownloader = openExternalDownloaderAction,
        getPlayerView = { mainPlayerViewRef }
    )

    // Dynamic resolution constraint selector
    var lastAppliedStreamUrl by remember { mutableStateOf("") }
    var lastAppliedQuality by remember { mutableStateOf("") }
    LaunchedEffect(selectedStream) {
        val q = selectedStream?.quality ?: "Auto"
        applyVideoQualitySelection(q, onlyIfTrackUnselected = false)
        try {
            val currentUrl = selectedStream?.url ?: ""
            val sameUrlQualitySwitch = currentUrl.isNotEmpty() &&
                currentUrl == lastAppliedStreamUrl &&
                q != lastAppliedQuality &&
                exoPlayer.playbackState != androidx.media3.common.Player.STATE_IDLE
            lastAppliedStreamUrl = currentUrl
            lastAppliedQuality = q
            if (sameUrlQualitySwitch) {
                val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                exoPlayer.seekTo(pos)
            }
        } catch (_: Exception) {}
    }

    // Dynamic subtitle track sync (including embedded HLS text tracks for MX Player)
    LaunchedEffect(viewModel.selectedSubtitle) {
        try {
            val sub = viewModel.selectedSubtitle
            val builder = exoPlayer.trackSelectionParameters.buildUpon()
            if (sub == null) {
                builder.setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, true)
            } else if (sub.url.startsWith("hls_text:")) {
                val langCode = sub.url.removePrefix("hls_text:")
                builder.setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, false)
                if (langCode.isNotBlank()) builder.setPreferredTextLanguage(langCode)
            } else {
                builder.setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, false)
            }
            exoPlayer.trackSelectionParameters = builder.build()
        } catch (_: Exception) {}
    }

    // Dynamic audio track preference sync for all providers (AniFam, Castle, MovieBox, MX Player)
    LaunchedEffect(viewModel.selectedResource) {
        try {
            val resName = viewModel.selectedResource?.name?.lowercase() ?: ""
            val langCode = when {
                resName.contains("hindi") -> "hi"
                resName.contains("english") -> "en"
                resName.contains("tamil") -> "ta"
                resName.contains("telugu") -> "te"
                resName.contains("malayalam") -> "ml"
                resName.contains("kannada") -> "kn"
                resName.contains("marathi") -> "mr"
                resName.contains("punjabi") -> "pa"
                resName.contains("bengali") -> "bn"
                resName.contains("japanese") -> "ja"
                resName.contains("korean") -> "ko"
                resName.contains("chinese") -> "zh"
                resName.contains("dub") -> "en"
                resName.contains("sub") -> "ja"
                else -> null
            }
            val builder = exoPlayer.trackSelectionParameters.buildUpon()
            builder.setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_AUDIO, false)
            if (langCode != null) {
                builder.setPreferredAudioLanguage(langCode)
            }
            exoPlayer.trackSelectionParameters = builder.build()
        } catch (_: Exception) {}
    }

    // Listen to player progress ticking
    LaunchedEffect(viewModel.isPlaying, exoPlayer) {
        while (true) {
            if (!isSeeking && !viewModel.isPlaybackLoading && System.currentTimeMillis() - lastSeekFinishedTime > 1200L) {
                val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                val dur = exoPlayer.duration
                if (dur != androidx.media3.common.C.TIME_UNSET && dur > 0L) {
                    currentProgressMs = pos
                    durationMs = dur
                    if (viewModel.isPlaying) {
                        viewModel.updatePlaybackProgress(pos, dur)
                    }
                }
            }
            delay(if (viewModel.isPlaying) 1000L else 1500L)
        }
    }

    // Internal Player Media Notification (Play/Pause, Prev/Rewind 10s, Next/Forward 10s, Stop)
    OnlinePlayerNotificationBridge(
        context = context,
        exoPlayer = exoPlayer,
        viewModel = viewModel,
        subject = subject,
        selectedQuality = selectedStream?.quality
    )

    DisposableEffect(Unit) {
        val activity = context as? android.app.Activity
        if (!subject.isTvShow) {
            activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            com.ronbox.ui.player.setPlayerSystemBarsVisible(activity, false)
        } else {
            activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        onDispose {
            com.ronbox.service.InternalPlayerNotificationHub.detach(context, exoPlayer)
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            exoPlayer.release()
            activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            com.ronbox.ui.player.setPlayerSystemBarsVisible(activity, true)
        }
    }

    var miniTransitionCount by remember { mutableStateOf(0) }
    LaunchedEffect(isMiniMode) {
        val activity = context as? android.app.Activity ?: return@LaunchedEffect
        if (isMiniMode) {
            miniTransitionCount++
            activeSheet = null
            showPlayerDownloadQualitySheet = false
            isDownloadSelectionMode = false
            isScreenLocked = false
            com.ronbox.ui.player.setPlayerSystemBarsVisible(activity, true)
            if (configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE) {
                activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
            kotlinx.coroutines.delay(400L)
            if (viewModel.isMiniPlayer) {
                activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        } else if (miniTransitionCount > 0) {
            isControllerVisible = true
            if (!subject.isTvShow) {
                activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                com.ronbox.ui.player.setPlayerSystemBarsVisible(activity, false)
            } else {
                activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                com.ronbox.ui.player.setPlayerSystemBarsVisible(activity, true)
            }
        }
    }

    val activity = context as? android.app.Activity
    val isInPip = activity?.isInPictureInPictureMode ?: false

    val latestIsMiniMode by rememberUpdatedState(isMiniMode)
    val latestResizeMode by rememberUpdatedState(currentResizeMode)
    val latestControllerVisible by rememberUpdatedState(isControllerVisible)
    val latestFullscreen by rememberUpdatedState(isFullscreen)

    // Keep the exact same TextureView/PlayerView alive when morphing between expanded & mini player
    val videoSurfaceContent = remember(exoPlayer) {
        movableContentOf {
            AndroidView(
                factory = { ctx ->
                    val view = android.view.LayoutInflater.from(ctx).inflate(com.ronbox.R.layout.texture_player_view, null) as androidx.media3.ui.PlayerView
                    view.keepScreenOn = true
                    view.isHapticFeedbackEnabled = false
                    view.isSoundEffectsEnabled = false
                    view.layoutParams = android.view.ViewGroup.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    view.apply {
                        subtitleView?.setViewType(androidx.media3.ui.SubtitleView.VIEW_TYPE_CANVAS)
                        val cleanStyle = androidx.media3.ui.CaptionStyleCompat(
                            android.graphics.Color.WHITE,
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT,
                            androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                            android.graphics.Color.BLACK,
                            null
                        )
                        subtitleView?.setStyle(cleanStyle)
                    }
                },
                update = { view ->
                    mainPlayerViewRef = view
                    if (latestIsMiniMode) {
                        view.resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        view.subtitleView?.visibility = android.view.View.GONE
                    } else {
                        view.subtitleView?.visibility = android.view.View.VISIBLE
                        com.ronbox.ui.player.applyMxSubtitleAndSurfaceStyle(
                            view = view,
                            proState = proState,
                            resizeMode = latestResizeMode,
                            isControllerVisible = latestControllerVisible,
                            isFullscreen = latestFullscreen
                        )
                    }
                    if (view.player != exoPlayer) {
                        view.player = exoPlayer
                    }
                },
                onRelease = { view ->
                    mainPlayerViewRef = null
                    view.player = null
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        if (!latestIsMiniMode) {
                            scaleX = proState.videoZoomScale
                            scaleY = proState.videoZoomScale
                            translationX = proState.videoPanX
                            translationY = proState.videoPanY
                        }
                    }
            )
        }
    }

    if (isMiniMode) {
        val activeEp = viewModel.activePlaybackEpisode ?: viewModel.currentEpisode
        val miniSubtitle = when {
            isBuffering -> "Buffering..."
            subject.isTvShow && activeEp != null -> {
                val epTitle = activeEp.title.takeIf { it.isNotBlank() && !it.equals("Episode ${activeEp.episodeNumber}", ignoreCase = true) }
                if (epTitle != null) "S${activeEp.seasonNumber} · E${activeEp.episodeNumber} · $epTitle"
                else "Season ${activeEp.seasonNumber} · Episode ${activeEp.episodeNumber}"
            }
            !viewModel.isPlaying -> "Paused"
            else -> listOfNotNull("Playing", selectedStream?.quality?.takeIf { it.isNotBlank() }).joinToString(" · ")
        }
        com.ronbox.ui.player.InAppMiniPlayerBar(
            title = subject.name,
            subtitle = miniSubtitle,
            posterUrl = subject.backdrop ?: subject.poster,
            hasVideoStream = streamUrl.isNotEmpty(),
            isPlaying = viewModel.isPlaying,
            isBuffering = isBuffering,
            progressMs = currentProgressMs,
            durationMs = durationMs,
            hasBottomBar = hasBottomBarInMiniMode,
            onExpand = { viewModel.expandMiniPlayer() },
            onTogglePlayPause = {
                if (exoPlayer.isPlaying) {
                    exoPlayer.pause()
                    viewModel.isPlaying = false
                } else {
                    exoPlayer.play()
                    viewModel.isPlaying = true
                }
            },
            onClose = {
                viewModel.closePlayer()
                activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                com.ronbox.ui.player.setPlayerSystemBarsVisible(activity, true)
            },
            videoContent = { videoSurfaceContent() }
        )
    } else {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Invisible MediaRouteButton bridge for native Android Cast dialog triggering
        AndroidView(
            factory = { ctx ->
                val themeCtx = android.view.ContextThemeWrapper(ctx, androidx.appcompat.R.style.Theme_AppCompat)
                androidx.mediarouter.app.MediaRouteButton(themeCtx).apply {
                    com.google.android.gms.cast.framework.CastButtonFactory.setUpMediaRouteButton(themeCtx, this)
                    castButtonRef = this
                    alpha = 0f
                }
            },
            modifier = Modifier.size(1.dp)
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(if (!isFullscreen) Modifier.statusBarsPadding() else Modifier)
        ) {

            // Top Bar in Portrait W2G Mode (matches AniFam official W2G UI)
            if (!isFullscreen && !isInPip && viewModel.isAniFam && viewModel.activeW2GRoom != null) {
                val room = viewModel.activeW2GRoom!!
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            viewModel.leaveActiveW2GRoom()
                            viewModel.selectedSubject = null
                            viewModel.playInfo = null
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Leave Watch Party", tint = Color.White)
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = room.name?.ifEmpty { null } ?: room.host?.name ?: "Watch Party",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val epNumber = room.episode?.episodeNumber ?: viewModel.currentEpisode?.episodeNumber ?: 1
                        val subText = "${room.anime?.title ?: subject.name} - Ep $epNumber"
                        Text(
                            text = subText,
                            color = TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    TextButton(
                        onClick = {
                            viewModel.leaveActiveW2GRoom()
                            viewModel.selectedSubject = null
                            viewModel.playInfo = null
                        }
                    ) {
                        Text(
                            text = if (viewModel.isHostingW2G) "End room" else "Leave room",
                            color = Color(0xFFEF4444),
                            fontWeight = FontWeight.Medium,
                            fontSize = 14.sp
                        )
                    }
                }
            }

            // Player Container (Always present in tree at index 0)
        Box(
            modifier = (if (isFullscreen || isInPip) {
                Modifier.fillMaxSize()
            } else {
                Modifier
                    .fillMaxWidth()
                    .height(playerHeight)
            }).clipToBounds()
        ) {
            if (streamUrl.isNotEmpty()) {
                videoSurfaceContent()
            }

            val effectiveNightAlpha = if (proState.nightDimLevel > 0.01f) proState.nightDimLevel else if (isNightMode) 0.35f else 0f
            if (effectiveNightAlpha > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = effectiveNightAlpha.coerceIn(0f, 0.85f)))
                )
            }



                // Universal Gestures Layer (Single tap UI, Double-tap + chain ±10s, Horizontal seek, Vertical brightness/volume, Long-press 2x + horizontal speed slide)
                val density = androidx.compose.ui.platform.LocalDensity.current
                val speedStepPx = with(density) { 38.dp.toPx() }
                val coroutineScope = rememberCoroutineScope()

                fun performOnlineSeekStep(side: String, resetChain: Boolean) {
                    val isRewind = side == "left"
                    val current = exoPlayer.currentPosition
                    val dur = exoPlayer.duration
                    val stepSec = globalPlayerPrefs.playerDoubleTapSeekSec.coerceIn(5, 60)
                    val stepMs = stepSec * 1000L
                    val target = if (isRewind) {
                        (current - stepMs).coerceAtLeast(0L)
                    } else {
                        if (dur > 0L) (current + stepMs).coerceAtMost(dur) else current + stepMs
                    }
                    exoPlayer.seekTo(target)
                    if (viewModel.isAniFam && viewModel.activeW2GRoom != null && viewModel.isHostingW2G) {
                        val posSec = (target / 1000L).toInt().coerceAtLeast(0)
                        viewModel.syncW2GPlayback("seek", posSec)
                    }
                    val now = System.currentTimeMillis()
                    val shouldContinue = !resetChain &&
                        doubleTapActionSide == side &&
                        (now - lastSeekChainTapMs) <= 1000L
                    doubleTapCumulativeSec = if (shouldContinue) doubleTapCumulativeSec + stepSec else stepSec
                    doubleTapActionSide = side
                    doubleTapActionText = if (isRewind) "-${doubleTapCumulativeSec}s" else "+${doubleTapCumulativeSec}s"
                    lastSeekChainTapMs = now
                    gestureAnimTrigger = now
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .ronBoxPlayerGestures(
                            enabled = !isScreenLocked,
                            stepPxPerHalfSpeed = speedStepPx,
                            horizontalSeekEnabled = globalPlayerPrefs.playerHorizontalSeekEnabled,
                            verticalGesturesEnabled = globalPlayerPrefs.playerVerticalGesturesEnabled,
                            longPressSpeedEnabled = globalPlayerPrefs.playerLongPressSpeedEnabled,
                            longPressBaseSpeed = globalPlayerPrefs.playerLongPressDefaultSpeed,
                            isActiveSeekChain = { side ->
                                doubleTapActionSide == side &&
                                    (System.currentTimeMillis() - lastSeekChainTapMs) <= 1000L
                            },
                            onSingleTap = {
                                isControllerVisible = !isControllerVisible
                            },
                            onDoubleTap = { side ->
                                if (viewModel.isAniFam && viewModel.activeW2GRoom != null && !viewModel.isHostingW2G) {
                                    viewModel.isGuestWatchingOnOwn = true
                                }
                                when (side) {
                                    "left", "right" -> performOnlineSeekStep(side, resetChain = false)
                                    else -> {
                                        if (exoPlayer.isPlaying) {
                                            exoPlayer.pause()
                                            viewModel.isPlaying = false
                                            if (viewModel.isAniFam && viewModel.activeW2GRoom != null && viewModel.isHostingW2G) {
                                                val posSec = (exoPlayer.currentPosition / 1000L).toInt().coerceAtLeast(0)
                                                viewModel.syncW2GPlayback("pause", posSec)
                                            }
                                            doubleTapActionSide = "center"
                                            doubleTapActionText = "PAUSE"
                                        } else {
                                            exoPlayer.play()
                                            viewModel.isPlaying = true
                                            if (viewModel.isAniFam && viewModel.activeW2GRoom != null && viewModel.isHostingW2G) {
                                                val posSec = (exoPlayer.currentPosition / 1000L).toInt().coerceAtLeast(0)
                                                viewModel.syncW2GPlayback("play", posSec)
                                            }
                                            doubleTapActionSide = "center"
                                            doubleTapActionText = "PLAY"
                                        }
                                        doubleTapCumulativeSec = 0
                                        lastSeekChainTapMs = 0L
                                        gestureAnimTrigger = System.currentTimeMillis()
                                    }
                                }
                            },
                            onSeekChainExtend = { side ->
                                if (viewModel.isAniFam && viewModel.activeW2GRoom != null && !viewModel.isHostingW2G) {
                                    viewModel.isGuestWatchingOnOwn = true
                                }
                                performOnlineSeekStep(side, resetChain = false)
                            },
                            onHorizontalSeekStart = {
                                val start = exoPlayer.currentPosition.coerceAtLeast(0L)
                                horizontalScrubStartMs = start
                                horizontalScrubTargetMs = start
                                horizontalScrubDeltaMs = 0L
                                lastHorizontalLiveSeekMs = 0L
                                isHorizontalScrubbing = true
                            },
                            onHorizontalSeekDrag = { totalDxPx, viewWidthPx ->
                                val dur = exoPlayer.duration.coerceAtLeast(0L)
                                val fixedRange = globalPlayerPrefs.playerHorizontalSeekRangeSec
                                val rangeMs = if (fixedRange > 0) {
                                    fixedRange * 1000f
                                } else if (dur > 0L) {
                                    (dur * 0.14f).coerceIn(60_000f, 180_000f)
                                } else {
                                    90_000f
                                }
                                val deltaMs = ((totalDxPx / viewWidthPx) * rangeMs).toLong()
                                val target = if (dur > 0L) {
                                    (horizontalScrubStartMs + deltaMs).coerceIn(0L, dur)
                                } else {
                                    (horizontalScrubStartMs + deltaMs).coerceAtLeast(0L)
                                }
                                horizontalScrubTargetMs = target
                                horizontalScrubDeltaMs = target - horizontalScrubStartMs
                                val now = System.currentTimeMillis()
                                if (now - lastHorizontalLiveSeekMs >= 180L) {
                                    lastHorizontalLiveSeekMs = now
                                    exoPlayer.seekTo(target)
                                }
                            },
                            onHorizontalSeekEnd = {
                                if (viewModel.isAniFam && viewModel.activeW2GRoom != null && !viewModel.isHostingW2G) {
                                    viewModel.isGuestWatchingOnOwn = true
                                }
                                exoPlayer.seekTo(horizontalScrubTargetMs)
                                if (viewModel.isAniFam && viewModel.activeW2GRoom != null && viewModel.isHostingW2G) {
                                    val posSec = (horizontalScrubTargetMs / 1000L).toInt().coerceAtLeast(0)
                                    viewModel.syncW2GPlayback("seek", posSec)
                                }
                                isHorizontalScrubbing = false
                            },
                            onVerticalDragStart = { isLeft ->
                                if (isLeft) {
                                    val activity = context as? android.app.Activity
                                    val cur = activity?.window?.attributes?.screenBrightness?.takeIf { it >= 0f }
                                        ?: try {
                                            android.provider.Settings.System.getInt(
                                                context.contentResolver,
                                                android.provider.Settings.System.SCREEN_BRIGHTNESS
                                            ) / 255f
                                        } catch (_: Exception) { 0.5f }
                                    gestureDragInitialBrightness = cur
                                    gestureIndicatorType = "brightness"
                                    gestureIndicatorValue = (cur * 100).roundToInt()
                                } else {
                                    val curVol = audioManager?.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) ?: 0
                                    val maxVol = audioManager?.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC) ?: 15
                                    val currentGain: Int = try { proState.loudnessEnhancer?.targetGain?.toInt() ?: 0 } catch (_: Exception) { 0 }
                                    val initialPct: Int = if (currentGain > 0) {
                                        100 + (currentGain / 10).coerceIn(1, 100)
                                    } else if (maxVol > 0) {
                                        ((curVol.toFloat() / maxVol.toFloat()) * 100f).roundToInt()
                                    } else {
                                        0
                                    }
                                    gestureDragInitialVolume = initialPct
                                    gestureIndicatorType = "volume"
                                    gestureIndicatorValue = initialPct
                                }
                                gestureIndicatorDismissTrigger = System.currentTimeMillis()
                            },
                            onVerticalDragDelta = { isLeft, dragAmount, heightPx ->
                                if (isLeft) {
                                    val activity = context as? android.app.Activity
                                    val delta = -dragAmount / (heightPx * 0.75f)
                                    gestureDragInitialBrightness = (gestureDragInitialBrightness + delta).coerceIn(0.01f, 1.0f)
                                    val lp = activity?.window?.attributes
                                    if (lp != null) {
                                        lp.screenBrightness = gestureDragInitialBrightness
                                        activity.window.attributes = lp
                                    }
                                    gestureIndicatorValue = (gestureDragInitialBrightness * 100).roundToInt()
                                } else {
                                    val deltaPct = (-dragAmount / (heightPx * 0.75f)) * 200f
                                    gestureDragInitialVolume = (gestureDragInitialVolume + deltaPct.roundToInt()).coerceIn(0, 200)
                                    val maxVol = audioManager?.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC) ?: 15
                                    if (gestureDragInitialVolume <= 100) {
                                        try { proState.loudnessEnhancer?.setTargetGain(0) } catch (_: Exception) {}
                                        val targetSysVol = ((gestureDragInitialVolume / 100f) * maxVol).roundToInt()
                                        audioManager?.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, targetSysVol, 0)
                                    } else {
                                        audioManager?.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, maxVol, 0)
                                        val boostPct = gestureDragInitialVolume - 100
                                        val gainMb = boostPct * 10
                                        try {
                                            proState.loudnessEnhancer?.setTargetGain(gainMb)
                                            proState.loudnessEnhancer?.enabled = true
                                        } catch (_: Exception) {}
                                    }
                                    gestureIndicatorValue = gestureDragInitialVolume
                                }
                                gestureIndicatorDismissTrigger = System.currentTimeMillis()
                            },
                            onVerticalDragEnd = {
                                gestureIndicatorDismissTrigger = System.currentTimeMillis()
                            },
                            onLongPressSpeedStart = {
                                if (gestureIndicatorType == null && !isHorizontalScrubbing && exoPlayer.isPlaying) {
                                    speedBeforeLongPress = exoPlayer.playbackParameters.speed
                                    val holdSpeed = globalPlayerPrefs.playerLongPressDefaultSpeed
                                    longPressSpeed = holdSpeed
                                    exoPlayer.setPlaybackSpeed(holdSpeed)
                                    isLongPressFastForwarding = true
                                    true
                                } else {
                                    false
                                }
                            },
                            onLongPressSpeedChange = { newSpeed ->
                                longPressSpeed = newSpeed
                                exoPlayer.setPlaybackSpeed(newSpeed)
                            },
                            onLongPressSpeedEnd = {
                                exoPlayer.setPlaybackSpeed(speedBeforeLongPress)
                                isLongPressFastForwarding = false
                            },
                            onPinchZoomStart = {
                                isPinchZooming = true
                                isZoomHudVisible = true
                            },
                            onPinchZoomChange = { zoomChange, panChange, viewW, viewH ->
                                applyMxPinchZoomDelta(proState, zoomChange, panChange, viewW, viewH)
                                isZoomHudVisible = true
                            },
                            onPinchZoomEnd = {
                                isPinchZooming = false
                                if (kotlin.math.abs(proState.videoZoomScale - 1.0f) <= 0.06f) {
                                    proState.resetZoom()
                                }
                                zoomHudDismissTrigger = System.currentTimeMillis()
                            }
                        )
                )

                // Double-Tap Animated Feedback Badges
                LaunchedEffect(gestureAnimTrigger) {
                    if (gestureAnimTrigger > 0L) {
                        delay(1050)
                        doubleTapActionSide = null
                        doubleTapActionText = null
                        doubleTapCumulativeSec = 0
                    }
                }

                OnlineDoubleTapFeedbackOverlay(
                    doubleTapActionSide = doubleTapActionSide,
                    doubleTapActionText = doubleTapActionText,
                    doubleTapCumulativeSec = doubleTapCumulativeSec,
                    isPlaying = viewModel.isPlaying
                )

                // Horizontal Scrub-Seek Center HUD Overlay
                com.ronbox.ui.player.HorizontalSeekHud(
                    visible = isHorizontalScrubbing,
                    deltaMs = horizontalScrubDeltaMs,
                    targetPosMs = horizontalScrubTargetMs,
                    durationMs = exoPlayer.duration.coerceAtLeast(0L),
                    modifier = Modifier.align(Alignment.Center)
                )

                // Long-Press Speed HUD Pill Overlay (2.0x + horizontal slide 0.5x..4.0x)
                com.ronbox.ui.player.LongPressSpeedHud(
                    visible = isLongPressFastForwarding,
                    speed = longPressSpeed,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 24.dp)
                )

                // Swipe Gesture HUD Overlay (Compact top pill: Volume 0-200% & Brightness 0-100%)
                GestureIndicatorHud(
                    gestureIndicatorType = gestureIndicatorType,
                    gestureIndicatorValue = gestureIndicatorValue,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 28.dp)
                )

                // Two-Finger Pinch Zoom / Mode HUD Overlay (Fit, Crop, Stretch, Custom)
                com.ronbox.ui.player.PlayerZoomHud(
                    visible = isZoomHudVisible,
                    zoomMode = com.ronbox.ui.player.PlayerZoomMode.fromResizeMode(currentResizeMode, proState.videoZoomScale),
                    zoomScale = proState.videoZoomScale,
                    modifier = Modifier.align(Alignment.Center)
                )

                // Custom Compose Playback Controller Overlay
                androidx.compose.animation.AnimatedVisibility(
                    visible = isControllerVisible && !isInPip,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (isScreenLocked) {
                        // Locked Mode: tiny floating pill inside a guaranteed 48.dp touch target
                        Box(modifier = Modifier.fillMaxSize()) {
                            IconButton(
                                onClick = {
                                    isScreenLocked = false
                                    isControllerVisible = true
                                },
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .padding(start = 14.dp)
                                    .testTag("player_unlock_button")
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.70f))
                                        .border(0.75.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Lock,
                                        contentDescription = "Unlock Screen",
                                        tint = Color.White,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                    } else if (isFullscreen) {
                        // Fullscreen Controls Overlay (Matches Reference Image 3)
                        Box(modifier = Modifier.fillMaxSize()) {
                            // Top Bar: Back, Title + Episode Subtitle, Night Mode, Lock, HW Badge, Settings
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .align(Alignment.TopStart)
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(Color.Black.copy(alpha = 0.8f), Color.Transparent)
                                        )
                                    )
                                    .statusBarsPadding()
                                    .clickable(enabled = false) {}
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f, fill = false)
                                ) {
                                    IconButton(onClick = {
                                        val activity = context as? android.app.Activity
                                        if (!subject.isTvShow) {
                                            viewModel.minimizePlayer()
                                        } else {
                                            activity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                            com.ronbox.ui.player.setPlayerSystemBarsVisible(activity, true)
                                        }
                                    }) {
                                        Icon(
                                            imageVector = if (!subject.isTvShow) Icons.Filled.KeyboardArrowDown else Icons.AutoMirrored.Filled.ArrowBack,
                                            contentDescription = if (!subject.isTvShow) "Minimize Player" else "Exit Fullscreen",
                                            tint = Color.White
                                        )
                                    }
                                    if (viewModel.activeW2GRoom == null && subject.isTvShow) {
                                        IconButton(
                                            onClick = { viewModel.minimizePlayer() },
                                            modifier = Modifier.testTag("player_fullscreen_minimize_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.KeyboardArrowDown,
                                                contentDescription = "Minimize Player",
                                                tint = Color.White
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Column {
                                        Text(
                                            text = subject.name,
                                            color = Color.White,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val epSub = if (subject.isTvShow) {
                                            viewModel.currentEpisode?.let { ep ->
                                                "${ep.episodeNumber}. ${ep.title.ifEmpty { "E${ep.episodeNumber}" }}"
                                            } ?: "Season ${viewModel.selectedSeason}"
                                        } else null
                                        if (epSub != null) {
                                            Text(
                                                text = epSub,
                                                color = Color.White.copy(alpha = 0.7f),
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    // Cast to TV button
                                    IconButton(onClick = {
                                        if (castButtonRef != null) {
                                            castButtonRef?.performClick()
                                        } else {
                                            Toast.makeText(context, "Searching for Cast devices...", Toast.LENGTH_SHORT).show()
                                        }
                                    }) {
                                        Icon(
                                            imageVector = if (isCastConnected) Icons.Filled.CastConnected else Icons.Filled.Cast,
                                            contentDescription = "Cast to TV",
                                            tint = if (isCastConnected) Color(0xFF10B981) else Color.White,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }

                                    // Unified Player Settings (Playback, Speed up to 8x, Subtitles, EQ, Display & Tools)
                                    IconButton(
                                        onClick = { activeSheet = "player_settings" },
                                        modifier = Modifier.testTag("player_fullscreen_settings_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Settings,
                                            contentDescription = "Player Settings",
                                            tint = if (proState.hasActiveTool) AccentAmber else Color.White,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }

                                    // Night mode / Screen Dim
                                    IconButton(onClick = {
                                        if (isNightMode || proState.nightDimLevel > 0.01f) {
                                            isNightMode = false
                                            proState.nightDimLevel = 0f
                                        } else {
                                            isNightMode = true
                                            proState.nightDimLevel = 0.35f
                                        }
                                    }) {
                                        Icon(
                                            imageVector = Icons.Filled.Bedtime,
                                            contentDescription = "Night Mode",
                                            tint = if (isNightMode || proState.nightDimLevel > 0.01f) Color(0xFFFBBF24) else Color.White,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }

                                    // Lock Screen Controls
                                    IconButton(onClick = { isScreenLocked = true }) {
                                        Icon(
                                            imageVector = Icons.Filled.LockOpen,
                                            contentDescription = "Lock Screen",
                                            tint = Color.White,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }

                                    // HW / SW Decoder Badge Toggle
                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = if (isHardwareDecoder) Color.White.copy(alpha = 0.18f) else CinematicRed.copy(alpha = 0.35f),
                                        border = BorderStroke(1.dp, if (isHardwareDecoder) Color.White.copy(alpha = 0.35f) else CinematicRed),
                                        modifier = Modifier
                                            .padding(horizontal = 4.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .clickable {
                                                isHardwareDecoder = !isHardwareDecoder
                                                val modeName = if (isHardwareDecoder) "Hardware Decoder (HW)" else "Software Decoder (SW)"
                                                Toast.makeText(context, modeName, Toast.LENGTH_SHORT).show()
                                            }
                                    ) {
                                        Text(
                                            text = if (isHardwareDecoder) "HW" else "SW",
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }

                            // Center Controls: Rewind 10s, Large Play/Pause, Forward 10s
                            Row(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .clickable(enabled = false) {},
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(48.dp)
                            ) {
                                // -10s
                                Box(
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.45f))
                                        .clickable {
                                            val target = (exoPlayer.currentPosition - 10000L).coerceAtLeast(0L)
                                            exoPlayer.seekTo(target)
                                            currentProgressMs = target
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Replay10,
                                        contentDescription = "Rewind 10s",
                                        tint = Color.White,
                                        modifier = Modifier.size(32.dp)
                                    )
                                }

                                // Center Play / Pause (Large)
                                Box(
                                    modifier = Modifier
                                        .size(68.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.28f))
                                        .clickable {
                                            if (exoPlayer.isPlaying) {
                                                exoPlayer.pause()
                                                viewModel.isPlaying = false
                                            } else {
                                                exoPlayer.play()
                                                viewModel.isPlaying = true
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (viewModel.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                        contentDescription = "Play/Pause",
                                        tint = Color.White,
                                        modifier = Modifier.size(42.dp)
                                    )
                                }

                                // +10s
                                Box(
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.45f))
                                        .clickable {
                                            val target = (exoPlayer.currentPosition + 10000L).coerceAtMost(durationMs)
                                            exoPlayer.seekTo(target)
                                            currentProgressMs = target
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Forward10,
                                        contentDescription = "Forward 10s",
                                        tint = Color.White,
                                        modifier = Modifier.size(32.dp)
                                    )
                                }
                            }

                            // Center Buffering Spinner
                            if (isBuffering || viewModel.isPlaybackLoading) {
                                CircularProgressIndicator(
                                    color = CinematicRed,
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .size(52.dp)
                                )
                            }

                            // Floating "Next Episode" Button based on user timing preference
                            val playerPrefs = remember { com.ronbox.data.preferences.PreferencesManager(context) }
                            val remainingMs = durationMs - currentProgressMs
                            val isTvShow = subject.isTvShow || viewModel.episodesList.isNotEmpty()
                            val currentEp = viewModel.currentEpisode
                            val hasNextEp = remember(currentEp, viewModel.episodesList) {
                                if (currentEp != null) {
                                    val idx = viewModel.episodesList.indexOfFirst { it.episodeNumber == currentEp.episodeNumber }
                                    idx != -1 && idx < viewModel.episodesList.size - 1
                                } else false
                            }
                            val nextEpThresholdMs = when (playerPrefs.nextEpisodeTimingMode) {
                                "from_start" -> Long.MAX_VALUE
                                "custom" -> playerPrefs.nextEpisodeCustomMinutes.coerceIn(1, 30) * 60_000L
                                else -> 300_000L
                            }
                            val shouldShowNextEp = isTvShow && hasNextEp && durationMs > 0 &&
                                (playerPrefs.nextEpisodeTimingMode == "from_start" || remainingMs in 1L..nextEpThresholdMs)

                            if (shouldShowNextEp) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(end = 24.dp, bottom = 96.dp)
                                        .clip(RoundedCornerShape(24.dp))
                                        .background(Color.Black.copy(alpha = 0.85f))
                                        .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(24.dp))
                                        .clickable { viewModel.playNextEpisode() }
                                        .padding(horizontal = 18.dp, vertical = 10.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "Next Episode",
                                            color = Color.White,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Icon(
                                            imageVector = Icons.Filled.SkipNext,
                                            contentDescription = "Next Episode",
                                            tint = CinematicRed,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }

                            // Bottom Controls: Scrub Bar + Quick Actions Bar
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .align(Alignment.BottomStart)
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.9f))
                                        )
                                    )
                                    .navigationBarsPadding()
                                    .clickable(enabled = false) {}
                                    .padding(bottom = 6.dp)
                            ) {
                                // Floating Seek Preview Popup
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = isSeeking,
                                    enter = fadeIn(tween(120)) + scaleIn(tween(120)),
                                    exit = fadeOut(tween(120))
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 24.dp),
                                        verticalAlignment = Alignment.Bottom
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp)
                                        ) {
                                            SeekPreviewPopup(
                                                seekMs = seekPositionMs,
                                                fraction = seekFraction,
                                                previewPlayer = previewPlayer
                                            )
                                        }
                                    }
                                }

                                // Timeline Row: Time Left, Slider, Duration Right
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = formatTime(if (isSeeking) seekPositionMs else currentProgressMs),
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium
                                    )

                                    VideoProgressBar(
                                        currentPositionMs = if (isSeeking) seekPositionMs else currentProgressMs,
                                        durationMs = durationMs,
                                        onSeek = { seekPositionMs = it },
                                        onSeekFinished = { targetMs ->
                                            lastSeekFinishedTime = System.currentTimeMillis()
                                            currentProgressMs = targetMs
                                            exoPlayer.seekTo(targetMs)
                                        },
                                        onSeekingChanged = { seeking, ms, frac ->
                                            isSeeking = seeking
                                            if (seeking) isControllerVisible = true
                                            seekPositionMs = ms
                                            seekFraction = frac
                                        },
                                        enabled = true,
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(horizontal = 12.dp)
                                    )

                                    Text(
                                        text = formatTime(durationMs),
                                        color = Color.White.copy(alpha = 0.8f),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }

                                // Fullscreen Quick Actions Row (Audio, Subtitle, Speed, PIP, Quality, Fit, Episodes)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceEvenly
                                ) {
                                    // 1. Audio
                                    val audioLabel = viewModel.selectedResource?.name?.replace("dub", "", ignoreCase = true)?.trim()?.takeIf { it.isNotEmpty() } ?: "Auto"
                                    FullscreenQuickActionButton(
                                        icon = Icons.Filled.GraphicEq,
                                        label = audioLabel,
                                        onClick = { activeSheet = "language" }
                                    )

                                    // 2. Subtitle
                                    val subLabel = viewModel.selectedSubtitle?.language?.take(6) ?: "None"
                                    FullscreenQuickActionButton(
                                        icon = Icons.Filled.Subtitles,
                                        label = subLabel,
                                        onClick = { activeSheet = "subtitle" }
                                    )

                                    // 3. Playback Speed
                                    val currentSpeed = exoPlayer.playbackParameters.speed
                                    val speedLabel = if (currentSpeed == 1.0f) "1.0x" else "${currentSpeed}x"
                                    FullscreenQuickActionButton(
                                        icon = Icons.Filled.Speed,
                                        label = speedLabel,
                                        onClick = { activeSheet = "speed" }
                                    )

                                    // 4. PIP
                                    FullscreenQuickActionButton(
                                        icon = Icons.Filled.PictureInPictureAlt,
                                        label = "PIP",
                                        onClick = {
                                            val activity = context as? android.app.Activity
                                            if (activity != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                                                activity.enterPictureInPictureMode(
                                                    android.app.PictureInPictureParams.Builder().build()
                                                )
                                            }
                                        }
                                    )

                                    // 5. Video Quality
                                    val qName = viewModel.selectedStream?.quality?.takeIf { it.isNotEmpty() } ?: "Auto"
                                    FullscreenQuickActionButton(
                                        badge = if (qName.contains("1080") || qName.contains("4k", ignoreCase = true)) "HD" else "SD",
                                        label = qName,
                                        onClick = { activeSheet = "quality" }
                                    )

                                    // 6. Fit / Crop / Stretch / Custom Zoom Mode
                                    ZoomModeQuickActionButton(
                                        resizeMode = currentResizeMode,
                                        zoomScale = proState.videoZoomScale
                                    ) { nextMode ->
                                        currentResizeMode = nextMode
                                        proState.resetZoom()
                                        mainPlayerViewRef?.resizeMode = nextMode
                                        zoomHudDismissTrigger = System.currentTimeMillis()
                                    }

                                    // 7. Episodes Button
                                    if (subject.isTvShow || viewModel.episodesList.isNotEmpty()) {
                                        FullscreenQuickActionButton(
                                            icon = Icons.AutoMirrored.Filled.PlaylistPlay,
                                            label = "Episodes",
                                            onClick = { activeSheet = "episodes" }
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        // Portrait Mode Controller (Full parity with Fullscreen settings & tools)
                        val portraitSeekStepSec = globalPlayerPrefs.playerDoubleTapSeekSec.coerceIn(5, 60)
                        Box(modifier = Modifier.fillMaxSize()) {
                            // Top Bar: Back + scrollable tool icons matching Fullscreen
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .align(Alignment.TopStart)
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent)
                                        )
                                    )
                                    .statusBarsPadding()
                                    .clickable(enabled = false) {}
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                if (viewModel.activeW2GRoom == null) {
                                    IconButton(
                                        onClick = { viewModel.minimizePlayer() },
                                        modifier = Modifier.testTag("player_minimize_button")
                                    ) {
                                        Icon(
                                            Icons.Filled.KeyboardArrowDown,
                                            contentDescription = "Minimize Player",
                                            tint = Color.White,
                                            modifier = Modifier.size(26.dp)
                                        )
                                    }
                                } else {
                                    Spacer(modifier = Modifier.size(36.dp))
                                }

                                Row(
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .horizontalScroll(rememberScrollState()),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (viewModel.isAniFam && viewModel.activeW2GRoom != null && !viewModel.isHostingW2G && viewModel.isGuestWatchingOnOwn) {
                                        Surface(
                                            shape = RoundedCornerShape(16.dp),
                                            color = Color(0xFFEF4444),
                                            modifier = Modifier
                                                .padding(end = 6.dp)
                                                .clip(RoundedCornerShape(16.dp))
                                                .clickable {
                                                    viewModel.isGuestWatchingOnOwn = false
                                                    val state = viewModel.activeW2GRoom?.state
                                                    val targetPosMs = (state?.positionSeconds ?: 0) * 1000L
                                                    exoPlayer.seekTo(targetPosMs)
                                                    val hostPlaying = state?.playing == true
                                                    exoPlayer.playWhenReady = hostPlaying
                                                    viewModel.isPlaying = hostPlaying
                                                }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Refresh,
                                                    contentDescription = "Sync with host",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = "Sync",
                                                    color = Color.White,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }

                                    if (viewModel.activeW2GRoom == null) {
                                        IconButton(onClick = {
                                            if (castButtonRef != null) {
                                                castButtonRef?.performClick()
                                            } else {
                                                Toast.makeText(context, "Searching for Cast devices...", Toast.LENGTH_SHORT).show()
                                            }
                                        }) {
                                            Icon(
                                                imageVector = if (isCastConnected) Icons.Filled.CastConnected else Icons.Filled.Cast,
                                                contentDescription = "Cast to TV",
                                                tint = if (isCastConnected) Color(0xFF10B981) else Color.White,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }

                                    }

                                    // Night Mode
                                    IconButton(onClick = {
                                        if (isNightMode || proState.nightDimLevel > 0.01f) {
                                            isNightMode = false
                                            proState.nightDimLevel = 0f
                                        } else {
                                            isNightMode = true
                                            proState.nightDimLevel = 0.35f
                                        }
                                    }) {
                                        Icon(
                                            imageVector = Icons.Filled.Bedtime,
                                            contentDescription = "Night Mode",
                                            tint = if (isNightMode || proState.nightDimLevel > 0.01f) Color(0xFFFBBF24) else Color.White,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }

                                    // Lock Screen
                                    IconButton(onClick = { isScreenLocked = true }) {
                                        Icon(
                                            imageVector = Icons.Filled.LockOpen,
                                            contentDescription = "Lock Screen",
                                            tint = Color.White,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }

                                    // HW / SW Decoder Badge
                                    Surface(
                                        shape = RoundedCornerShape(4.dp),
                                        color = if (isHardwareDecoder) Color.White.copy(alpha = 0.18f) else CinematicRed.copy(alpha = 0.35f),
                                        border = BorderStroke(1.dp, if (isHardwareDecoder) Color.White.copy(alpha = 0.35f) else CinematicRed),
                                        modifier = Modifier
                                            .padding(horizontal = 3.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .clickable {
                                                isHardwareDecoder = !isHardwareDecoder
                                                val modeName = if (isHardwareDecoder) "Hardware Decoder (HW)" else "Software Decoder (SW)"
                                                Toast.makeText(context, modeName, Toast.LENGTH_SHORT).show()
                                            }
                                    ) {
                                        Text(
                                            text = if (isHardwareDecoder) "HW" else "SW",
                                            color = Color.White,
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                        )
                                    }

                                    if (viewModel.activeW2GRoom == null) {
                                        IconButton(onClick = { showPlayerDownloadQualitySheet = true }) {
                                            Icon(
                                                Icons.Filled.Download,
                                                contentDescription = "Download Video",
                                                tint = Color.White,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }

                                        IconButton(onClick = { activeSheet = "player_settings" }) {
                                            Icon(
                                                Icons.Filled.Settings,
                                                contentDescription = "Player Settings",
                                                tint = Color.White,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            // Center Controls: Rewind / Play-Pause / Forward (matching Fullscreen)
                            if (!(streamUrl.isEmpty() || isBuffering || viewModel.isPlaybackLoading)) {
                                Row(
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .padding(bottom = 14.dp)
                                        .clickable(enabled = false) {},
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(26.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.45f))
                                            .clickable {
                                                val target = (exoPlayer.currentPosition - portraitSeekStepSec * 1000L).coerceAtLeast(0L)
                                                exoPlayer.seekTo(target)
                                                currentProgressMs = target
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Replay10,
                                            contentDescription = "Rewind ${portraitSeekStepSec}s",
                                            tint = Color.White,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }

                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .background(Color.White.copy(alpha = 0.28f))
                                            .clickable {
                                                if (viewModel.isAniFam && viewModel.activeW2GRoom != null && !viewModel.isHostingW2G) {
                                                    viewModel.isGuestWatchingOnOwn = true
                                                }
                                                if (exoPlayer.isPlaying) {
                                                    exoPlayer.pause()
                                                    viewModel.isPlaying = false
                                                    if (viewModel.isAniFam && viewModel.activeW2GRoom != null && viewModel.isHostingW2G) {
                                                        val posSec = (exoPlayer.currentPosition / 1000).toInt().coerceAtLeast(0)
                                                        viewModel.syncW2GPlayback("pause", posSec)
                                                    }
                                                } else {
                                                    exoPlayer.play()
                                                    viewModel.isPlaying = true
                                                    if (viewModel.isAniFam && viewModel.activeW2GRoom != null && viewModel.isHostingW2G) {
                                                        val posSec = (exoPlayer.currentPosition / 1000).toInt().coerceAtLeast(0)
                                                        viewModel.syncW2GPlayback("play", posSec)
                                                    }
                                                }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (viewModel.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                            contentDescription = "Play/Pause",
                                            tint = Color.White,
                                            modifier = Modifier.size(30.dp)
                                        )
                                    }

                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.45f))
                                            .clickable {
                                                val dur = exoPlayer.duration.coerceAtLeast(0L)
                                                val target = if (dur > 0L) (exoPlayer.currentPosition + portraitSeekStepSec * 1000L).coerceAtMost(dur) else exoPlayer.currentPosition + portraitSeekStepSec * 1000L
                                                exoPlayer.seekTo(target)
                                                currentProgressMs = target
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Forward10,
                                            contentDescription = "Forward ${portraitSeekStepSec}s",
                                            tint = Color.White,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }
                            } else {
                                CircularProgressIndicator(
                                    color = CinematicRed,
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .size(44.dp)
                                )
                            }

                            // Floating Next Episode button in Portrait Mode too
                            val pRemainingMs = durationMs - currentProgressMs
                            val pIsTvShow = subject.isTvShow || viewModel.episodesList.isNotEmpty()
                            val pCurrentEp = viewModel.currentEpisode
                            val pHasNextEp = remember(pCurrentEp, viewModel.episodesList) {
                                if (pCurrentEp != null) {
                                    val idx = viewModel.episodesList.indexOfFirst { it.episodeNumber == pCurrentEp.episodeNumber }
                                    idx != -1 && idx < viewModel.episodesList.size - 1
                                } else false
                            }
                            val pNextEpThresholdMs = when (globalPlayerPrefs.nextEpisodeTimingMode) {
                                "from_start" -> Long.MAX_VALUE
                                "custom" -> globalPlayerPrefs.nextEpisodeCustomMinutes.coerceIn(1, 30) * 60_000L
                                else -> 300_000L
                            }
                            if (pIsTvShow && pHasNextEp && durationMs > 0 &&
                                (globalPlayerPrefs.nextEpisodeTimingMode == "from_start" || pRemainingMs in 1L..pNextEpThresholdMs)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(end = 10.dp, bottom = 74.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(Color.Black.copy(alpha = 0.82f))
                                        .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(18.dp))
                                        .clickable { viewModel.playNextEpisode() }
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "Next Ep",
                                            color = Color.White,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Spacer(modifier = Modifier.width(3.dp))
                                        Icon(
                                            imageVector = Icons.Filled.SkipNext,
                                            contentDescription = "Next Episode",
                                            tint = CinematicRed,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }

                            // Bottom Controls: Seek Preview + Timeline Row + Full Quick Actions Row
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .align(Alignment.BottomStart)
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                                        )
                                    )
                                    .clickable(enabled = false) {}
                            ) {
                                // Floating Seek Preview Popup
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = isSeeking,
                                    enter = fadeIn(tween(120)) + scaleIn(tween(120)),
                                    exit = fadeOut(tween(120))
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp),
                                        verticalAlignment = Alignment.Bottom
                                    ) {
                                        Spacer(modifier = Modifier.size(16.dp))
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(horizontal = 8.dp)
                                        ) {
                                            SeekPreviewPopup(
                                                seekMs = seekPositionMs,
                                                fraction = seekFraction,
                                                previewPlayer = previewPlayer
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(72.dp))
                                    }
                                }

                                // Timeline Row
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 0.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = formatTime(if (isSeeking) seekPositionMs else currentProgressMs),
                                        color = Color.White,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Medium
                                    )

                                    VideoProgressBar(
                                        currentPositionMs = if (isSeeking) seekPositionMs else currentProgressMs,
                                        durationMs = durationMs,
                                        onSeek = { seekPositionMs = it },
                                        onSeekFinished = { targetMs ->
                                            lastSeekFinishedTime = System.currentTimeMillis()
                                            currentProgressMs = targetMs
                                            if (viewModel.isAniFam && viewModel.activeW2GRoom != null && !viewModel.isHostingW2G) {
                                                viewModel.isGuestWatchingOnOwn = true
                                            }
                                            exoPlayer.seekTo(targetMs)
                                            if (viewModel.isAniFam && viewModel.activeW2GRoom != null && viewModel.isHostingW2G) {
                                                val posSec = (targetMs / 1000).toInt().coerceAtLeast(0)
                                                viewModel.syncW2GPlayback("seek", posSec)
                                            }
                                        },
                                        onSeekingChanged = { seeking, ms, frac ->
                                            isSeeking = seeking
                                            if (seeking) isControllerVisible = true
                                            seekPositionMs = ms
                                            seekFraction = frac
                                        },
                                        enabled = true,
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(horizontal = 6.dp)
                                    )

                                    Text(
                                        text = formatTime(durationMs),
                                        color = Color.White.copy(alpha = 0.8f),
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Medium
                                    )

                                    IconButton(
                                        onClick = {
                                            val activity = context as? android.app.Activity
                                            if (activity != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                                                activity.enterPictureInPictureMode(
                                                    android.app.PictureInPictureParams.Builder().build()
                                                )
                                            }
                                        },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(
                                            Icons.Filled.PictureInPicture,
                                            contentDescription = "PiP Mode",
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            val activity = context as? android.app.Activity
                                            if (activity != null) {
                                                activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                                com.ronbox.ui.player.setPlayerSystemBarsVisible(activity, false)
                                            }
                                        },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Fullscreen,
                                            contentDescription = "Toggle Fullscreen",
                                            tint = Color.White,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }

                                // Scrollable Quick Actions Row (Full parity with Fullscreen!)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    val audioLabel = viewModel.selectedResource?.name?.replace("dub", "", ignoreCase = true)?.trim()?.takeIf { it.isNotEmpty() } ?: "Audio"
                                    FullscreenQuickActionButton(
                                        icon = Icons.Filled.GraphicEq,
                                        label = audioLabel,
                                        onClick = { activeSheet = "language" }
                                    )

                                    val subLabel = viewModel.selectedSubtitle?.language?.take(6) ?: "Sub"
                                    FullscreenQuickActionButton(
                                        icon = Icons.Filled.Subtitles,
                                        label = subLabel,
                                        onClick = { activeSheet = "subtitle" }
                                    )

                                    val currentSpeed = exoPlayer.playbackParameters.speed
                                    val speedLabel = if (currentSpeed == 1.0f) "1.0x" else "${currentSpeed}x"
                                    FullscreenQuickActionButton(
                                        icon = Icons.Filled.Speed,
                                        label = speedLabel,
                                        onClick = { activeSheet = "speed" }
                                    )

                                    val qName = viewModel.selectedStream?.quality?.takeIf { it.isNotEmpty() } ?: "Auto"
                                    FullscreenQuickActionButton(
                                        badge = if (qName.contains("1080") || qName.contains("4k", ignoreCase = true)) "HD" else "SD",
                                        label = qName,
                                        onClick = { activeSheet = "quality" }
                                    )

                                    ZoomModeQuickActionButton(
                                        resizeMode = currentResizeMode,
                                        zoomScale = proState.videoZoomScale
                                    ) { nextMode ->
                                        currentResizeMode = nextMode
                                        proState.resetZoom()
                                        mainPlayerViewRef?.resizeMode = nextMode
                                        zoomHudDismissTrigger = System.currentTimeMillis()
                                    }

                                    if (subject.isTvShow || viewModel.episodesList.isNotEmpty()) {
                                        FullscreenQuickActionButton(
                                            icon = Icons.AutoMirrored.Filled.PlaylistPlay,
                                            label = "Episodes",
                                            onClick = { activeSheet = "episodes" }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // AniFam Floating "Skip Intro" Button (hidden if disabled or if Next Episode button is active to prevent overlap)
                val skipPlayerPrefs = remember { com.ronbox.data.preferences.PreferencesManager(context) }
                val isTvShowForSkip = subject.isTvShow || viewModel.episodesList.isNotEmpty()
                val currentEpForSkip = viewModel.currentEpisode
                val hasNextEpForSkip = remember(currentEpForSkip, viewModel.episodesList) {
                    if (currentEpForSkip != null) {
                        val idx = viewModel.episodesList.indexOfFirst { it.episodeNumber == currentEpForSkip.episodeNumber }
                        idx != -1 && idx < viewModel.episodesList.size - 1
                    } else false
                }
                val remainingMsForSkip = durationMs - currentProgressMs
                val nextEpWindowMs = when (skipPlayerPrefs.nextEpisodeTimingMode) {
                    "from_start" -> Long.MAX_VALUE
                    "custom" -> skipPlayerPrefs.nextEpisodeCustomMinutes.coerceIn(1, 30) * 60_000L
                    else -> 300_000L
                }
                val isNextButtonShowing = isTvShowForSkip && hasNextEpForSkip && durationMs > 0 &&
                    (skipPlayerPrefs.nextEpisodeTimingMode == "from_start" || remainingMsForSkip in 1L..nextEpWindowMs)

                val introStartSec = playInfo.skipIntroStartSec
                val introEndSec = playInfo.skipIntroEndSec
                if (viewModel.isAniFam &&
                    skipPlayerPrefs.skipIntroEnabled &&
                    !isNextButtonShowing &&
                    !isInPip &&
                    !isScreenLocked &&
                    introStartSec != null &&
                    introEndSec != null &&
                    introEndSec > introStartSec &&
                    currentProgressMs in (introStartSec * 1000L) until (introEndSec * 1000L)
                ) {
                    val skipBottomPadding = when {
                        isControllerVisible && isFullscreen -> 96.dp
                        isControllerVisible -> 56.dp
                        else -> 24.dp
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 24.dp, bottom = skipBottomPadding)
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color.Black.copy(alpha = 0.85f))
                            .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(24.dp))
                            .clickable {
                                exoPlayer.seekTo(introEndSec * 1000L)
                                currentProgressMs = introEndSec * 1000L
                            }
                            .padding(horizontal = 18.dp, vertical = 10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "Skip Intro",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.Filled.SkipNext,
                                contentDescription = "Skip Intro",
                                tint = CinematicRed,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                // Transparent click catcher overlay on player view when bottom sheet is active
                if (activeSheet != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable { activeSheet = null }
                    )
                }
                // Center loading spinner when controls are hidden and stream is still fetching/buffering
                if (!isControllerVisible && (isBuffering || viewModel.isPlaybackLoading)) {
                    CircularProgressIndicator(
                        color = CinematicRed,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
                // Playback error / unavailable stream banner (kept above the spinner)
                val displayPlaybackError = playbackError
                    ?: viewModel.streamRefreshError
                    ?: if (!viewModel.isPlaybackLoading && streamUrl.isEmpty()) "Stream unavailable. Please try another quality or server." else null
                if (displayPlaybackError != null) {
                    Text(
                        text = displayPlaybackError,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 24.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = 0.75f))
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
        }

        // Portrait Details panel scroll container at bottom (only in portrait mode)
        if (!isFullscreen && !isInPip) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                if (activeSheet != null) {
                    OnlinePlayerPortraitActiveSheet(
                        activeSheet = activeSheet!!,
                        viewModel = viewModel,
                        subject = subject,
                        playInfo = playInfo,
                        effectiveDetectors = effectiveDetectors,
                        exoPlayer = exoPlayer,
                        context = context,
                        prefs = globalPlayerPrefs,
                        proState = proState,
                        isCastConnected = isCastConnected,
                        castButtonRef = castButtonRef,
                        selectedSpeed = selectedSpeed,
                        onSpeedChange = { selectedSpeed = it },
                        isHardwareDecoder = isHardwareDecoder,
                        onToggleDecoder = {
                            isHardwareDecoder = !isHardwareDecoder
                            val modeName = if (isHardwareDecoder) "Hardware Decoder (HW)" else "Software Decoder (SW)"
                            Toast.makeText(context, modeName, Toast.LENGTH_SHORT).show()
                        },
                        currentResizeMode = currentResizeMode,
                        onResizeModeChange = { currentResizeMode = it },
                        onNightModeChange = { isNightMode = it },
                        onCaptureScreenshot = { com.ronbox.ui.player.captureVideoScreenshot(context, mainPlayerViewRef) },
                        onOpenExternalPlayer = openExternalPlayerAction,
                        onOpenExternalDownloader = openExternalDownloaderAction,
                        onActiveSheetChange = { activeSheet = it }
                    )
                } else if (viewModel.isAniFam && viewModel.activeW2GRoom != null) {
                    // Dedicated W2G Watch Party Screen (matches image 2)
                    W2GPartyPlayerBottomView(
                        room = viewModel.activeW2GRoom!!,
                        viewModel = viewModel,
                        context = context,
                        onSyncWithHost = {
                            viewModel.isGuestWatchingOnOwn = false
                            val state = viewModel.activeW2GRoom?.state
                            val targetPosMs = (state?.positionSeconds ?: 0) * 1000L
                            exoPlayer.seekTo(targetPosMs)
                            val hostPlaying = state?.playing == true
                            exoPlayer.playWhenReady = hostPlaying
                            viewModel.isPlaying = hostPlaying
                        }
                    )
                } else {
                    // Normal Portrait Details & Episodes Section
                    val isFavWatch by viewModel.isFavoriteFlow(subject.id).collectAsState(false)
                    var isDescExpanded by remember(subject.id) { mutableStateOf(false) }
                    var isDescOverflowing by remember(subject.id) { mutableStateOf(false) }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(ObsidianDark)
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 16.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        var showInfoExpanded by remember(subject.id) { mutableStateOf(false) }
                        var showAllEpisodesGrid by remember(subject.id, viewModel.selectedSeason) { mutableStateOf(false) }
                        BackHandler(enabled = showInfoExpanded || showAllEpisodesGrid) {
                            when {
                                showInfoExpanded -> showInfoExpanded = false
                                showAllEpisodesGrid -> showAllEpisodesGrid = false
                            }
                        }

                        if (showInfoExpanded) {
                            // MovieBox-style "More details" panel
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "More details",
                                    color = TextPrimary,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                IconButton(
                                    onClick = { showInfoExpanded = false },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Close details",
                                        tint = TextPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 20.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                coil.compose.AsyncImage(
                                    model = com.ronbox.util.ImageOptimizer.getOptimalUrl(subject.poster, 240),
                                    contentDescription = subject.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .width(78.dp)
                                        .height(110.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(ObsidianCard)
                                )
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = subject.name,
                                        color = TextPrimary,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    val detailMeta = buildList {
                                        if (!subject.year.isNullOrBlank() && subject.year != "Not available") add(subject.year)
                                        subject.genres.take(2).forEach { if (it.isNotBlank()) add(it) }
                                        if (subject.isTvShow && viewModel.seasonsList.isNotEmpty()) {
                                            val sc = viewModel.seasonsList.size
                                            add("$sc ${if (sc == 1) "season" else "seasons"}")
                                        } else if (!subject.duration.isNullOrBlank() && subject.duration != "Not available") {
                                            add(subject.duration)
                                        }
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (!subject.rating.isNullOrBlank() && subject.rating != "Not available" && subject.rating != "0" && subject.rating != "0.0") {
                                            Text(
                                                text = "★ ${subject.rating}",
                                                color = Color(0xFFFACC15),
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                        if (detailMeta.isNotEmpty()) {
                                            Text(
                                                text = detailMeta.joinToString(" | "),
                                                color = TextSecondary,
                                                fontSize = 12.sp,
                                                lineHeight = 17.sp
                                            )
                                        }
                                    }
                                }
                            }

                            if (subject.description.isNotBlank()) {
                                Text(
                                    text = "Info",
                                    color = TextPrimary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(bottom = 8.dp)
                                )
                                Text(
                                    text = subject.description,
                                    color = TextSecondary,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    modifier = Modifier.padding(bottom = 22.dp)
                                )
                            }

                            if (subject.cast.isNotEmpty()) {
                                Text(
                                    text = "Starring (${subject.cast.size})",
                                    color = TextPrimary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(bottom = 12.dp)
                                )
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    subject.cast.chunked(4).forEach { rowCast ->
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            rowCast.forEach { member ->
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .aspectRatio(0.75f)
                                                            .clip(RoundedCornerShape(8.dp))
                                                            .background(Color(0xFF222227))
                                                    ) {
                                                        if (member.avatar.isNotBlank()) {
                                                            coil.compose.AsyncImage(
                                                                model = com.ronbox.util.ImageOptimizer.getOptimalUrl(member.avatar, 240),
                                                                contentDescription = member.name,
                                                                contentScale = ContentScale.Crop,
                                                                modifier = Modifier.fillMaxSize()
                                                            )
                                                        }
                                                    }
                                                    Spacer(modifier = Modifier.height(6.dp))
                                                    Text(
                                                        text = member.name,
                                                        color = TextPrimary,
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    if (member.role.isNotBlank()) {
                                                        Text(
                                                            text = member.role,
                                                            color = TextSecondary,
                                                            fontSize = 11.sp,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                            }
                                            if (rowCast.size < 4) {
                                                Spacer(modifier = Modifier.weight((4 - rowCast.size).toFloat()))
                                            }
                                        }
                                    }
                                }
                            }
                        } else if (showAllEpisodesGrid && subject.isTvShow) {
                            // MovieBox-style dedicated "All Episodes" panel
                            val allEps = viewModel.episodesList
                            val pageSz = 50
                            val needsPaging = allEps.size > pageSz
                            val numPages = if (needsPaging) ((allEps.size + pageSz - 1) / pageSz) else 1
                            var gridPage by remember(subject.id, viewModel.selectedSeason, allEps.size) { mutableIntStateOf(0) }
                            val safeGridPage = gridPage.coerceIn(0, (numPages - 1).coerceAtLeast(0))
                            val gridEpisodes = if (needsPaging) {
                                val start = safeGridPage * pageSz
                                val end = minOf(start + pageSz, allEps.size)
                                allEps.subList(start, end)
                            } else {
                                allEps
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        if (viewModel.seasonsList.size > 1) {
                                            activeSheet = "season"
                                        }
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = Color.Transparent,
                                        contentColor = Color.White
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.height(36.dp)
                                ) {
                                    Text(
                                        text = "Season ${viewModel.selectedSeason.toString().padStart(2, '0')}",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    if (viewModel.seasonsList.size > 1) {
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("⌄", fontSize = 14.sp)
                                    }
                                }

                                IconButton(
                                    onClick = { showAllEpisodesGrid = false },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Close All Episodes",
                                        tint = TextPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            if (needsPaging) {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 12.dp)
                                ) {
                                    items(numPages) { pageIdx ->
                                        val start = pageIdx * pageSz
                                        val end = minOf(start + pageSz, allEps.size)
                                        val firstNum = allEps[start].episodeNumber
                                        val lastNum = allEps[end - 1].episodeNumber
                                        val isSelectedPage = safeGridPage == pageIdx
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (isSelectedPage) Color(0xFF115E59) else Color(0xFF26262A))
                                                .then(
                                                    if (isSelectedPage) Modifier.border(1.dp, Color(0xFF2DD4BF), RoundedCornerShape(8.dp)) else Modifier
                                                )
                                                .clickable { gridPage = pageIdx }
                                                .padding(horizontal = 12.dp, vertical = 6.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "$firstNum–$lastNum",
                                                color = if (isSelectedPage) Color(0xFF2DD4BF) else Color(0xFF9CA3AF),
                                                fontWeight = if (isSelectedPage) FontWeight.Bold else FontWeight.Medium,
                                                fontSize = 12.sp
                                            )
                                        }
                                    }
                                }
                            }

                            val historyEntriesGrid by viewModel.historyList.collectAsState()
                            val cleanSubIdGrid = subject.id.removePrefix("anifam_").removePrefix("moviebox_").removePrefix("castle_").removePrefix("mxplayer_")
                            val epProgressMapGrid = remember(historyEntriesGrid, subject.id) {
                                val map = mutableMapOf<Pair<Int, Int>, Float>()
                                for (h in historyEntriesGrid) {
                                    if (h.isTvShow && (h.subjectId == subject.id || h.subjectId == cleanSubIdGrid || h.id.contains("_${cleanSubIdGrid}_S"))) {
                                        val frac = if (h.totalTime > 0L) (h.seeTime.toFloat() / h.totalTime.toFloat()).coerceIn(0f, 1f) else if (h.seeTime > 5000L) 0.25f else 0f
                                        if (frac > 0f) {
                                            val key = Pair(h.season, h.episode)
                                            val prev = map[key] ?: 0f
                                            if (frac > prev) map[key] = frac
                                        }
                                    }
                                }
                                map
                            }

                            Column(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 24.dp)
                            ) {
                                gridEpisodes.chunked(6).forEach { rowItems ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        rowItems.forEach { ep ->
                                            val isCurrentEp = viewModel.currentEpisode?.episodeId == ep.episodeId
                                            val epProgress = epProgressMapGrid[Pair(ep.seasonNumber, ep.episodeNumber)] ?: 0f
                                            Card(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(44.dp)
                                                    .clickable { viewModel.selectEpisode(ep) },
                                                shape = RoundedCornerShape(8.dp),
                                                colors = CardDefaults.cardColors(
                                                    containerColor = if (isCurrentEp) Color(0xFF115E59) else Color(0xFF222227)
                                                )
                                            ) {
                                                Box(
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = ep.episodeNumber.toString().padStart(2, '0'),
                                                        color = if (isCurrentEp) Color(0xFF2DD4BF) else Color.White,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 14.sp
                                                    )
                                                    if (!isCurrentEp && epProgress > 0f) {
                                                        Box(
                                                            modifier = Modifier
                                                                .align(Alignment.BottomStart)
                                                                .padding(horizontal = 6.dp, vertical = 3.dp)
                                                                .fillMaxWidth(epProgress.coerceIn(0.18f, 1f))
                                                                .height(2.5.dp)
                                                                .clip(RoundedCornerShape(2.dp))
                                                                .background(if (epProgress >= 0.85f) Color(0xFF2DD4BF) else CinematicRed)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        if (rowItems.size < 6) {
                                            Spacer(modifier = Modifier.weight((6 - rowItems.size).toFloat()))
                                        }
                                    }
                                }
                            }
                        } else {
                        // 1. Title + Info > and Metadata Row
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = subject.name,
                                    color = TextPrimary,
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Info ›",
                                    color = TextSecondary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { showInfoExpanded = true }
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            val curEp = viewModel.currentEpisode
                            val epLabel = if (curEp != null) {
                                val sNum = curEp.seasonNumber.takeIf { it > 0 } ?: viewModel.selectedSeason
                                val sStr = sNum.toString().padStart(2, '0')
                                val eStr = curEp.episodeNumber.toString().padStart(2, '0')
                                "S$sStr • E$eStr"
                            } else ""
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (!subject.rating.isNullOrBlank() && subject.rating != "Not available" && subject.rating != "0" && subject.rating != "0.0") {
                                    Text(
                                        text = "★ ${subject.rating}",
                                        color = Color(0xFFFACC15),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                val restMeta = buildList {
                                    if (!subject.year.isNullOrBlank() && subject.year != "Not available") add(subject.year)
                                    if (epLabel.isNotEmpty()) add(epLabel)
                                    if (subject.isTvShow && viewModel.seasonsList.isNotEmpty()) {
                                        val sc = viewModel.seasonsList.size
                                        add("$sc ${if (sc == 1) "season" else "seasons"}")
                                    }
                                }
                                if (restMeta.isNotEmpty()) {
                                    Text(
                                        text = restMeta.joinToString("  |  "),
                                        color = TextSecondary,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        // 2. Action Pills Row: + Add to list, Share, Download
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 16.dp)
                        ) {
                            Button(
                                onClick = { viewModel.toggleFavorite(subject) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isFavWatch) Color(0xFF115E59) else Color(0xFF222227)
                                ),
                                shape = RoundedCornerShape(24.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = if (isFavWatch) Icons.Filled.Check else Icons.Filled.Add,
                                    contentDescription = "Add to list",
                                    tint = if (isFavWatch) Color(0xFF2DD4BF) else Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = if (isFavWatch) "In list" else "Add to list",
                                    color = if (isFavWatch) Color(0xFF2DD4BF) else Color.White,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }

                            Button(
                                onClick = {
                                    val send = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(
                                            Intent.EXTRA_TEXT,
                                            "Watching ${subject.name} on RonBox"
                                        )
                                    }
                                    context.startActivity(Intent.createChooser(send, "Share"))
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF222227)),
                                shape = RoundedCornerShape(24.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Share,
                                    contentDescription = "Share",
                                    tint = Color.White,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text("Share", color = Color.White, fontSize = 12.sp, maxLines = 1)
                            }

                            Button(
                                onClick = {
                                    if (subject.isTvShow && viewModel.episodesList.isNotEmpty()) {
                                        isDownloadSelectionMode = !isDownloadSelectionMode
                                        selectedDownloadEpisodes.clear()
                                    } else {
                                        showPlayerDownloadQualitySheet = true
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (isDownloadSelectionMode) Color(0xFF115E59) else Color(0xFF222227)
                                ),
                                shape = RoundedCornerShape(24.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Download,
                                    contentDescription = "Download",
                                    tint = if (isDownloadSelectionMode) Color(0xFF2DD4BF) else Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "Download",
                                    color = if (isDownloadSelectionMode) Color(0xFF2DD4BF) else Color.White,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        // 2b. Servers Selector directly before Resources (online only, stable names, NO URLs)
                        val onlinePlayerServers = remember(viewModel.availableServers) {
                            viewModel.availableServers.filterNot { it.isReachable == false }
                        }
                        if (onlinePlayerServers.isNotEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 14.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(bottom = 8.dp)
                                ) {
                                    Text(
                                        text = "Servers",
                                        color = TextPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (viewModel.isSwitchingServer) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(12.dp),
                                                color = CinematicRed,
                                                strokeWidth = 1.6.dp
                                            )
                                            Text(
                                                text = "Syncing server...",
                                                color = TextSecondary,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                }
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                ) {
                                    onlinePlayerServers.forEach { ep ->
                                        val isActiveServer = ep.isActive
                                        val dotColor = when {
                                            ep.latencyMs != null && ep.latencyMs < 400 -> Color(0xFF4ADE80)
                                            ep.latencyMs != null && ep.latencyMs < 900 -> Color(0xFFFBBF24)
                                            else -> Color(0xFF4ADE80)
                                        }
                                        val pingText = ep.latencyMs?.let { "${it}ms" } ?: "Online"
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (isActiveServer) CinematicRed.copy(alpha = 0.2f) else Color(0xFF222227),
                                            border = BorderStroke(
                                                width = if (isActiveServer) 1.25.dp else 0.75.dp,
                                                color = if (isActiveServer) CinematicRed else Color.White.copy(alpha = 0.14f)
                                            ),
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable {
                                                    if (!isActiveServer) {
                                                        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                                                        viewModel.selectInbuiltServer(
                                                            ep,
                                                            refreshQualities = true,
                                                            resumePositionMs = pos,
                                                            currentPositionProvider = { exoPlayer.currentPosition.coerceAtLeast(0L) },
                                                            prewarmStream = { stream ->
                                                                VideoCacheManager.prewarmStreamChunk(
                                                                    context = context,
                                                                    streamUrl = stream.url,
                                                                    cookie = stream.cookie,
                                                                    isCastle = viewModel.isCastle,
                                                                    isAniFam = viewModel.isAniFam
                                                                )
                                                            },
                                                            onStreamSwitched = { _, qCount, subCount, langCount ->
                                                                val parts = buildList {
                                                                    add("$qCount ${if (qCount == 1) "quality" else "qualities"}")
                                                                    add("$subCount ${if (subCount == 1) "sub" else "subs"}")
                                                                    if (langCount > 0) add("$langCount ${if (langCount == 1) "lang" else "langs"}")
                                                                }
                                                                Toast.makeText(
                                                                    context,
                                                                    "${ep.displayName} · ${parts.joinToString(" · ")}",
                                                                    Toast.LENGTH_SHORT
                                                                ).show()
                                                            }
                                                        )
                                                    }
                                                }
                                                .testTag("player_server_chip_${ep.displayName.lowercase().replace(" ", "_")}")
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(7.dp)
                                                        .clip(CircleShape)
                                                        .background(dotColor)
                                                )
                                                Text(
                                                    text = ep.displayName,
                                                    color = if (isActiveServer) Color.White else TextPrimary,
                                                    fontSize = 12.5.sp,
                                                    fontWeight = if (isActiveServer) FontWeight.Bold else FontWeight.Medium,
                                                    maxLines = 1
                                                )
                                                Text(
                                                    text = "· $pingText",
                                                    color = if (isActiveServer) Color(0xFFFFD0D0) else TextSecondary,
                                                    fontSize = 11.sp,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // 3. Resources Header (no "Uploaded by" text) + Audio / Season dropdown pills
                        Text(
                            text = "Resources",
                            color = TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(bottom = 10.dp)
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(bottom = 14.dp)
                        ) {
                            // Resource trigger button
                            if (effectiveDetectors.isNotEmpty()) {
                                Button(
                                    onClick = { activeSheet = "language" },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF222227)),
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    val currentDub = viewModel.selectedResource?.name ?: effectiveDetectors.firstOrNull()?.name ?: if (viewModel.isAniFam) "Sub" else "Audio"
                                    Text(
                                        text = "$currentDub ▾",
                                        color = Color.White,
                                        fontSize = 13.sp
                                    )
                                }
                            }

                            // Season trigger button (only for TV Shows, hidden for AniFam)
                            if (subject.isTvShow && viewModel.seasonsList.isNotEmpty() && !viewModel.isAniFam) {
                                Button(
                                    onClick = { activeSheet = "season" },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF222227)),
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = "Season ${viewModel.selectedSeason.toString().padStart(2, '0')} ▾",
                                        color = Color.White,
                                        fontSize = 13.sp
                                    )
                                }
                            }

                            // Live Quality pill (updates in real time when switching servers)
                            if (playInfo.streamList.isNotEmpty() && !subject.id.startsWith("pikashow_")) {
                                val activeQualityLabel = selectedStream?.quality
                                    ?: playInfo.streamList.firstOrNull()?.quality
                                    ?: "Auto"
                                val countSuffix = if (playInfo.streamList.size > 1) " (${playInfo.streamList.size})" else ""
                                Button(
                                    onClick = { activeSheet = "quality" },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF222227)),
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    modifier = Modifier.testTag("player_live_quality_button")
                                ) {
                                    Text(
                                        text = "$activeQualityLabel$countSuffix ▾",
                                        color = if (viewModel.isSwitchingServer) TextSecondary else Color.White,
                                        fontSize = 13.sp
                                    )
                                }
                            }

                            // Audio/Language track button when PikaShow server provides multiple languages
                            if (subject.id.startsWith("pikashow_") && playInfo.streamList.size > 1) {
                                val activeAudioLabel = (selectedStream?.quality ?: playInfo.streamList.firstOrNull()?.quality ?: "Audio")
                                    .substringBefore(" • ")
                                    .removePrefix("Auto (").removeSuffix(")")
                                Button(
                                    onClick = { activeSheet = "quality" },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF222227)),
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = "$activeAudioLabel ▾",
                                        color = Color.White,
                                        fontSize = 13.sp
                                    )
                                }
                            }

                            // Live Subtitles pill (updates in real time when switching servers)
                            if (playInfo.subTitleList.isNotEmpty()) {
                                val activeSubLabel = viewModel.selectedSubtitle?.language
                                    ?.substringBefore(" (")
                                    ?.trim()
                                    ?.takeIf { it.isNotBlank() }
                                    ?: "Off"
                                val subCountSuffix = " (${playInfo.subTitleList.size})"
                                Button(
                                    onClick = { activeSheet = "subtitle" },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF222227)),
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    modifier = Modifier.testTag("player_live_subtitle_button")
                                ) {
                                    Text(
                                        text = "CC: $activeSubLabel$subCountSuffix ▾",
                                        color = if (viewModel.isSwitchingServer) TextSecondary else Color.White,
                                        fontSize = 13.sp,
                                        maxLines = 1
                                    )
                                }
                            }

                            // W2G Watch Party Button (AniFam only)
                            if (viewModel.isAniFam) {
                                var showCreateW2GDialog by remember { mutableStateOf(false) }
                                var showAuthSheet by remember { mutableStateOf(false) }
                                var createdRoomCode by remember { mutableStateOf<String?>(null) }
                                var isCreatingW2G by remember { mutableStateOf(false) }

                                androidx.compose.runtime.LaunchedEffect(viewModel.isLoggedIn) {
                                    if (viewModel.isLoggedIn) {
                                        showAuthSheet = false
                                    }
                                }

                                Button(
                                    onClick = {
                                        if (!viewModel.isLoggedIn) {
                                            showAuthSheet = true
                                            return@Button
                                        }
                                        if (viewModel.activeW2GRoom != null) {
                                            Toast.makeText(context, "Already in Watch Party (${viewModel.activeW2GRoom?.public_id})", Toast.LENGTH_SHORT).show()
                                        } else {
                                            isCreatingW2G = true
                                            viewModel.createW2GRoomForCurrentEpisode(
                                                onSuccess = { code ->
                                                    isCreatingW2G = false
                                                    createdRoomCode = code
                                                    showCreateW2GDialog = true
                                                },
                                                onError = { err ->
                                                    isCreatingW2G = false
                                                    if (err == "AUTH_REQUIRED") {
                                                        showAuthSheet = true
                                                    } else if (err != "ACTIVE_ROOM_EXISTS") {
                                                        Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            )
                                        }
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (viewModel.activeW2GRoom != null) CinematicRed else Color(0xFF2D2D30)
                                    ),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    if (isCreatingW2G) {
                                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(16.dp))
                                    } else {
                                        Icon(
                                            imageVector = Icons.Filled.Groups,
                                            contentDescription = "Watch Together",
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = if (viewModel.activeW2GRoom != null) "In Party" else "W2G",
                                            color = Color.White,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                if (showAuthSheet) {
                                    androidx.compose.ui.window.Dialog(
                                        onDismissRequest = { showAuthSheet = false },
                                        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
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

                                if (showCreateW2GDialog && createdRoomCode != null) {
                                    AlertDialog(
                                        onDismissRequest = { showCreateW2GDialog = false },
                                        containerColor = ObsidianCard,
                                        title = {
                                            Text(
                                                text = "Watch Party Created!",
                                                color = TextPrimary,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 18.sp
                                            )
                                        },
                                        text = {
                                            Column {
                                                Text(
                                                    text = "Share this Room Code with your friends:",
                                                    color = TextSecondary,
                                                    fontSize = 13.sp
                                                )
                                                Spacer(modifier = Modifier.height(12.dp))
                                                Surface(
                                                    color = ObsidianDark,
                                                    shape = RoundedCornerShape(8.dp),
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.SpaceBetween
                                                    ) {
                                                        Text(
                                                            text = createdRoomCode!!,
                                                            color = CinematicRed,
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 18.sp,
                                                            letterSpacing = 2.sp
                                                        )
                                                        IconButton(
                                                            onClick = {
                                                                val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                                                val clip = android.content.ClipData.newPlainText("Room Code", createdRoomCode)
                                                                clipboard?.setPrimaryClip(clip)
                                                                Toast.makeText(context, "Room Code copied!", Toast.LENGTH_SHORT).show()
                                                            }
                                                        ) {
                                                            Icon(Icons.Filled.ContentCopy, contentDescription = "Copy", tint = TextPrimary)
                                                        }
                                                    }
                                                }
                                            }
                                        },
                                        confirmButton = {
                                            Button(
                                                onClick = { showCreateW2GDialog = false },
                                                colors = ButtonDefaults.buttonColors(containerColor = CinematicRed)
                                            ) {
                                                Text("Start Watching", fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    )
                                }

                                if (viewModel.showActiveRoomDialog && viewModel.activeExistingW2GRoom != null) {
                                    val existing = viewModel.activeExistingW2GRoom!!
                                    AlertDialog(
                                        onDismissRequest = { viewModel.showActiveRoomDialog = false },
                                        containerColor = ObsidianCard,
                                        title = {
                                            Text(
                                                text = "Active Watch Party Found",
                                                color = Color.White,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 18.sp
                                            )
                                        },
                                        text = {
                                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Text(
                                                    text = "You already have an active room on the server. AniFam requires ending your previous room before creating a new one.",
                                                    color = Color.White.copy(alpha = 0.8f),
                                                    fontSize = 13.sp
                                                )
                                                Surface(
                                                    color = Color(0xFF1E1E24),
                                                    shape = RoundedCornerShape(8.dp)
                                                ) {
                                                    Column(modifier = Modifier.padding(12.dp)) {
                                                        Text(
                                                            text = existing.anime?.title ?: existing.name ?: "My Room",
                                                            color = CinematicRed,
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 14.sp
                                                        )
                                                        Text(
                                                            text = "Episode ${existing.episode?.episodeNumber ?: 1} • Code: ${existing.public_id}",
                                                            color = Color.White.copy(alpha = 0.6f),
                                                            fontSize = 12.sp
                                                        )
                                                    }
                                                }
                                            }
                                        },
                                        confirmButton = {
                                            Button(
                                                onClick = {
                                                    viewModel.showActiveRoomDialog = false
                                                    isCreatingW2G = true
                                                    viewModel.endExistingAndCreateNewW2GRoom(
                                                        existingRoomId = existing.public_id,
                                                        onSuccess = { code ->
                                                            isCreatingW2G = false
                                                            createdRoomCode = code
                                                            showCreateW2GDialog = true
                                                        },
                                                        onError = { err ->
                                                            isCreatingW2G = false
                                                            Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                                                        }
                                                    )
                                                },
                                                colors = ButtonDefaults.buttonColors(containerColor = CinematicRed)
                                            ) {
                                                Text("End Old & Create New")
                                            }
                                        },
                                        dismissButton = {
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                TextButton(
                                                    onClick = { viewModel.showActiveRoomDialog = false }
                                                ) {
                                                    Text("Cancel", color = Color.White.copy(alpha = 0.6f))
                                                }
                                                Button(
                                                    onClick = {
                                                        viewModel.showActiveRoomDialog = false
                                                        viewModel.rejoinExistingW2GRoom(
                                                            roomId = existing.public_id,
                                                            onSuccess = {
                                                                Toast.makeText(context, "Rejoined party as host!", Toast.LENGTH_SHORT).show()
                                                            },
                                                            onError = { err ->
                                                                Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                                                            }
                                                        )
                                                    },
                                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2D2D30))
                                                ) {
                                                    Text("Rejoin Room", color = Color.White)
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        // Quality Option Selector (Only visible in Download Selection Mode)
                        if (isDownloadSelectionMode && subject.isTvShow) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val activeSeasonInfo = subject.seasonList.find { it.season == viewModel.selectedSeason }
                                val seasonResolutions = activeSeasonInfo?.resolutions?.takeIf { it.isNotEmpty() }?.sorted()?.map { "${it}p" }
                                val downloadQualities = if (viewModel.isAniFam) listOf("360p", "720p", "1080p") else (seasonResolutions ?: listOf("480p", "720p", "1080p"))

                                androidx.compose.runtime.LaunchedEffect(downloadQualities) {
                                    if (downloadQualities.isNotEmpty() && !downloadQualities.any { it.equals(selectedDownloadQuality, ignoreCase = true) }) {
                                        selectedDownloadQuality = downloadQualities.last()
                                    }
                                }

                                downloadQualities.forEach { q ->
                                    val isSelected = selectedDownloadQuality.equals(q, ignoreCase = true)
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (isSelected) Color(0xFF115E59) else Color(0xFF26262A))
                                            .then(
                                                if (isSelected) Modifier.border(1.dp, Color(0xFF2DD4BF), RoundedCornerShape(8.dp)) else Modifier
                                            )
                                            .clickable {
                                                if (!selectedDownloadQuality.equals(q, ignoreCase = true)) {
                                                    selectedDownloadQuality = q
                                                    selectedDownloadEpisodes.clear()
                                                }
                                            }
                                            .padding(horizontal = 16.dp, vertical = 7.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = q.uppercase(),
                                            color = if (isSelected) Color(0xFF2DD4BF) else Color(0xFF9CA3AF),
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            fontSize = 13.sp
                                        )
                                    }
                                }
                            }
                        }

                        if (subject.isTvShow) {
                            if (isDownloadSelectionMode && viewModel.episodesList.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Select Episodes (${selectedDownloadEpisodes.size})",
                                        color = TextPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(0xFF3B1818))
                                            .clickable {
                                                isDownloadSelectionMode = false
                                                selectedDownloadEpisodes.clear()
                                            }
                                            .padding(horizontal = 12.dp, vertical = 5.dp)
                                    ) {
                                        Text(
                                            text = "Cancel",
                                            color = Color(0xFFEF4444),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }

                            if (isDownloadSelectionMode) {
                                val activeSeasonInfo = subject.seasonList.find { it.season == viewModel.selectedSeason }
                                val currentResDigits = selectedDownloadQuality.filter { it.isDigit() }
                                val maxEpForQuality = activeSeasonInfo?.resolutionEpCounts?.get(currentResDigits) ?: activeSeasonInfo?.resolutionEpCounts?.get(selectedDownloadQuality.lowercase())
                                val availableEpisodesForQuality = androidx.compose.runtime.remember(viewModel.episodesList, selectedDownloadQuality, activeSeasonInfo) {
                                    if (maxEpForQuality != null && maxEpForQuality > 0) {
                                        viewModel.episodesList.filter { it.episodeNumber <= maxEpForQuality }
                                    } else {
                                        viewModel.episodesList
                                    }
                                }

                                // Multi-select download list (Filtered by selected video quality)
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)
                                ) {
                                    availableEpisodesForQuality.forEach { ep ->
                                        val isSelected = selectedDownloadEpisodes.any { it.episodeId == ep.episodeId }
                                        Card(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    if (isSelected) {
                                                        selectedDownloadEpisodes.removeAll { it.episodeId == ep.episodeId }
                                                    } else {
                                                        selectedDownloadEpisodes.add(ep)
                                                    }
                                                },
                                            shape = RoundedCornerShape(10.dp),
                                            colors = CardDefaults.cardColors(
                                                containerColor = if (isSelected) Color(0xFF271B1B) else Color(0xFF1E1E22)
                                            ),
                                            border = if (isSelected) androidx.compose.foundation.BorderStroke(1.dp, CinematicRed) else null
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                // Left Side: Episode Name only (Clean, no length, no size)
                                                Text(
                                                    text = "Episode ${ep.episodeNumber.toString().padStart(2, '0')}",
                                                    color = Color.White,
                                                    fontSize = 15.sp,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                                )

                                                // Right Side: Circle indicator (Turns Red when clicked)
                                                Box(
                                                    modifier = Modifier
                                                        .size(24.dp)
                                                        .clip(CircleShape)
                                                        .background(if (isSelected) CinematicRed else Color.Transparent)
                                                        .then(
                                                            if (!isSelected) {
                                                                Modifier.border(2.dp, Color(0xFF6B7280), CircleShape)
                                                            } else {
                                                                Modifier
                                                            }
                                                        ),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    if (isSelected) {
                                                        Icon(
                                                            imageVector = Icons.Filled.Check,
                                                            contentDescription = "Selected",
                                                            tint = Color.White,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                // Normal 4-Column Watch Grid (with range chips for long series > 50 episodes)
                                val allEpisodes = viewModel.episodesList
                                val pageSize = if (allEpisodes.size > 200) 100 else 50
                                val usePaging = allEpisodes.size > 50
                                val totalPages = if (usePaging) (allEpisodes.size + pageSize - 1) / pageSize else 1
                                var selectedEpPage by remember(subject.id, viewModel.selectedSeason, allEpisodes.size) {
                                    val curIdx = allEpisodes.indexOfFirst { it.episodeId == viewModel.currentEpisode?.episodeId }
                                    mutableStateOf(if (curIdx >= 0 && usePaging) curIdx / pageSize else 0)
                                }
                                androidx.compose.runtime.LaunchedEffect(viewModel.currentEpisode?.episodeId, allEpisodes.size) {
                                    if (usePaging) {
                                        val curIdx = allEpisodes.indexOfFirst { it.episodeId == viewModel.currentEpisode?.episodeId }
                                        if (curIdx >= 0) {
                                            selectedEpPage = curIdx / pageSize
                                        }
                                    }
                                }

                                if (usePaging) {
                                    val rangeListState = androidx.compose.foundation.lazy.rememberLazyListState()
                                    androidx.compose.runtime.LaunchedEffect(selectedEpPage) {
                                        if (selectedEpPage in 0 until totalPages) {
                                            rangeListState.animateScrollToItem(selectedEpPage)
                                        }
                                    }
                                    LazyRow(
                                        state = rangeListState,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 12.dp)
                                    ) {
                                        items(totalPages) { pageIdx ->
                                            val start = pageIdx * pageSize
                                            val end = minOf(start + pageSize, allEpisodes.size)
                                            val firstNum = allEpisodes[start].episodeNumber
                                            val lastNum = allEpisodes[end - 1].episodeNumber
                                            val isSelectedPage = selectedEpPage == pageIdx
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(if (isSelectedPage) Color(0xFF115E59) else Color(0xFF26262A))
                                                    .then(
                                                        if (isSelectedPage) Modifier.border(1.dp, Color(0xFF2DD4BF), RoundedCornerShape(8.dp)) else Modifier
                                                    )
                                                    .clickable { selectedEpPage = pageIdx }
                                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "$firstNum–$lastNum",
                                                    color = if (isSelectedPage) Color(0xFF2DD4BF) else Color(0xFF9CA3AF),
                                                    fontWeight = if (isSelectedPage) FontWeight.Bold else FontWeight.Medium,
                                                    fontSize = 12.sp
                                                )
                                            }
                                        }
                                    }
                                }

                                val safePage = selectedEpPage.coerceIn(0, (totalPages - 1).coerceAtLeast(0))
                                val displayedEpisodes = if (usePaging) {
                                    val start = safePage * pageSize
                                    val end = minOf(start + pageSize, allEpisodes.size)
                                    allEpisodes.subList(start, end)
                                } else {
                                    allEpisodes
                                }
                                val historyEntries by viewModel.historyList.collectAsState()
                                val cleanSubIdForHistory = subject.id.removePrefix("anifam_").removePrefix("moviebox_").removePrefix("castle_").removePrefix("mxplayer_")
                                val epProgressMap = remember(historyEntries, subject.id) {
                                    val map = mutableMapOf<Pair<Int, Int>, Float>()
                                    for (h in historyEntries) {
                                        if (h.isTvShow && (h.subjectId == subject.id || h.subjectId == cleanSubIdForHistory || h.id.contains("_${cleanSubIdForHistory}_S"))) {
                                            val frac = if (h.totalTime > 0L) (h.seeTime.toFloat() / h.totalTime.toFloat()).coerceIn(0f, 1f) else if (h.seeTime > 5000L) 0.25f else 0f
                                            if (frac > 0f) {
                                                val key = Pair(h.season, h.episode)
                                                val prev = map[key] ?: 0f
                                                if (frac > prev) map[key] = frac
                                            }
                                        }
                                    }
                                    map
                                }
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 20.dp)
                                ) {
                                    item {
                                        Card(
                                            modifier = Modifier
                                                .width(56.dp)
                                                .height(46.dp)
                                                .clickable { showAllEpisodesGrid = true },
                                            shape = RoundedCornerShape(8.dp),
                                            colors = CardDefaults.cardColors(containerColor = Color(0xFF222227))
                                        ) {
                                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                                Text("All", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                            }
                                        }
                                    }
                                    items(displayedEpisodes, key = { it.episodeId }) { ep ->
                                        val isCurrentEp = viewModel.currentEpisode?.episodeId == ep.episodeId
                                        val epProgress = epProgressMap[Pair(ep.seasonNumber, ep.episodeNumber)] ?: 0f
                                        Card(
                                            modifier = Modifier
                                                .width(56.dp)
                                                .height(46.dp)
                                                .clickable { viewModel.selectEpisode(ep) },
                                            shape = RoundedCornerShape(8.dp),
                                            colors = CardDefaults.cardColors(
                                                containerColor = if (isCurrentEp) Color(0xFF115E59) else Color(0xFF222227)
                                            )
                                        ) {
                                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                                Text(
                                                    text = ep.episodeNumber.toString().padStart(2, '0'),
                                                    color = if (isCurrentEp) Color(0xFF2DD4BF) else Color.White,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 14.sp
                                                )
                                                if (!isCurrentEp && epProgress > 0f) {
                                                    Box(
                                                        modifier = Modifier
                                                            .align(Alignment.BottomStart)
                                                            .padding(horizontal = 6.dp, vertical = 3.dp)
                                                            .fillMaxWidth(epProgress.coerceIn(0.18f, 1f))
                                                            .height(2.5.dp)
                                                            .clip(RoundedCornerShape(2.dp))
                                                            .background(if (epProgress >= 0.85f) Color(0xFF2DD4BF) else CinematicRed)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // 5. More Like This Row (reusing existing recommendations, excluding current show)
                            val filteredRecs = remember(viewModel.detailRecommendations, subject.id) {
                                viewModel.detailRecommendations.filter { rec ->
                                    rec.id != subject.id && !rec.name.equals(subject.name, ignoreCase = true)
                                }
                            }
                            if (filteredRecs.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "More Like This",
                                    color = TextPrimary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(bottom = 10.dp)
                                )
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.padding(bottom = 24.dp)
                                ) {
                                    items(filteredRecs, key = { it.id }) { recMovie ->
                                        MovieGridItem(recMovie, titleMaxLines = 2) {
                                            viewModel.playInfo = null
                                            viewModel.selectSubject(recMovie)
                                        }
                                    }
                                }
                            }
                        }
                        }
                        if (isDownloadSelectionMode && subject.isTvShow) {
                            Spacer(modifier = Modifier.height(92.dp))
                        }
                        Spacer(modifier = Modifier.navigationBarsPadding())
                    }
            }

            // Sticky Bottom Action Bar for Download All / Selected (Always visible on screen, no need to scroll to bottom!)
            if (activeSheet == null && viewModel.activeW2GRoom == null && isDownloadSelectionMode && subject.isTvShow) {
                Card(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(12.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF232328)),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                    elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Select All toggle
                        val activeSeasonInfoBottom = subject.seasonList.find { it.season == viewModel.selectedSeason }
                        val currentResDigitsBottom = selectedDownloadQuality.filter { it.isDigit() }
                        val maxEpForQualityBottom = activeSeasonInfoBottom?.resolutionEpCounts?.get(currentResDigitsBottom) ?: activeSeasonInfoBottom?.resolutionEpCounts?.get(selectedDownloadQuality.lowercase())
                        val availableEpisodesBottom = if (maxEpForQualityBottom != null && maxEpForQualityBottom > 0) {
                            viewModel.episodesList.filter { it.episodeNumber <= maxEpForQualityBottom }
                        } else {
                            viewModel.episodesList
                        }

                        val allSelected = selectedDownloadEpisodes.size == availableEpisodesBottom.size && availableEpisodesBottom.isNotEmpty()
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    if (allSelected) {
                                        selectedDownloadEpisodes.clear()
                                    } else {
                                        selectedDownloadEpisodes.clear()
                                        selectedDownloadEpisodes.addAll(availableEpisodesBottom)
                                    }
                                }
                                .padding(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(if (allSelected) CinematicRed else Color.Transparent)
                                    .then(
                                        if (!allSelected) Modifier.border(2.dp, Color(0xFF9CA3AF), CircleShape) else Modifier
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (allSelected) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = "All Selected",
                                        tint = Color.White,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Select All",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val firstEp = selectedDownloadEpisodes.firstOrNull()
                                    if (firstEp != null) {
                                        if (selectedDownloadEpisodes.size > 1) {
                                            Toast.makeText(
                                                context,
                                                "Opening external downloader for S${firstEp.seasonNumber}E${firstEp.episodeNumber} (${selectedDownloadEpisodes.size} selected)",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                        val choice = com.ronbox.download.DownloadChoice(
                                            episodes = listOf(
                                                com.ronbox.download.DownloadEpisode(
                                                    season = firstEp.seasonNumber,
                                                    number = firstEp.episodeNumber,
                                                    title = firstEp.title
                                                )
                                            ),
                                            quality = selectedDownloadQuality,
                                            resourceId = viewModel.selectedResource?.resourceId,
                                            sourceId = subject.id,
                                            isAniFam = viewModel.isAniFam,
                                            fallback = com.ronbox.download.QualityFallback.LOWER,
                                            subtitleLanguages = emptySet()
                                        )
                                        viewModel.openExternalDownloaderWithChoice(context, subject, choice)
                                        isDownloadSelectionMode = false
                                        selectedDownloadEpisodes.clear()
                                    } else {
                                        Toast.makeText(context, "Please select an episode", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = if (selectedDownloadEpisodes.isNotEmpty()) Color(0xFF2563EB).copy(alpha = 0.2f) else Color.Transparent,
                                    contentColor = if (selectedDownloadEpisodes.isNotEmpty()) Color(0xFF60A5FA) else Color(0xFF71717A)
                                ),
                                border = BorderStroke(
                                    1.dp,
                                    if (selectedDownloadEpisodes.isNotEmpty()) Color(0xFF60A5FA).copy(alpha = 0.7f) else Color(0xFF3F3F46)
                                ),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                modifier = Modifier.testTag("player_external_download_episodes_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Downloading,
                                    contentDescription = "External Download",
                                    tint = if (selectedDownloadEpisodes.isNotEmpty()) Color(0xFF60A5FA) else Color(0xFF71717A),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "External",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            // Prominent Download Button
                            Button(
                                onClick = {
                                    if (selectedDownloadEpisodes.isNotEmpty()) {
                                        val listToDownload = selectedDownloadEpisodes.toList()
                                        viewModel.downloadEpisodesBatch(context, listToDownload, targetQuality = selectedDownloadQuality)
                                        isDownloadSelectionMode = false
                                        selectedDownloadEpisodes.clear()
                                    } else {
                                        Toast.makeText(context, "Please select at least 1 episode", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (selectedDownloadEpisodes.isNotEmpty()) CinematicRed else Color(0xFF3F3F46)
                                ),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                modifier = Modifier.testTag("player_download_episodes_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Download,
                                    contentDescription = "Download",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (selectedDownloadEpisodes.isNotEmpty()) "Download (${selectedDownloadEpisodes.size})" else "Download",
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }

        } // Close screen-wrapping Column


        // Custom Slide-Up 2-Column Grid Bottom Sheet Overlay (Root Level)
        if (activeSheet != null && isFullscreen) {
            OnlinePlayerFullscreenActiveSheet(
                activeSheet = activeSheet!!,
                viewModel = viewModel,
                subject = subject,
                playInfo = playInfo,
                effectiveDetectors = effectiveDetectors,
                exoPlayer = exoPlayer,
                context = context,
                prefs = globalPlayerPrefs,
                proState = proState,
                isCastConnected = isCastConnected,
                castButtonRef = castButtonRef,
                selectedSpeed = selectedSpeed,
                onSpeedChange = { selectedSpeed = it },
                isHardwareDecoder = isHardwareDecoder,
                onToggleDecoder = {
                    isHardwareDecoder = !isHardwareDecoder
                    val modeName = if (isHardwareDecoder) "Hardware Decoder (HW)" else "Software Decoder (SW)"
                    Toast.makeText(context, modeName, Toast.LENGTH_SHORT).show()
                },
                currentResizeMode = currentResizeMode,
                onResizeModeChange = { currentResizeMode = it },
                onNightModeChange = { isNightMode = it },
                onCaptureScreenshot = { com.ronbox.ui.player.captureVideoScreenshot(context, mainPlayerViewRef) },
                onOpenExternalPlayer = openExternalPlayerAction,
                onOpenExternalDownloader = openExternalDownloaderAction,
                onActiveSheetChange = { activeSheet = it }
            )
        }
    }
    } // End expanded player (else branch of isMiniMode)
    if (!isMiniMode && showPlayerDownloadQualitySheet) {
        val playerDownloadQualities = remember(playInfo.streamList) {
            viewModel.filterDownloadableStreams(playInfo.streamList)
        }
        val downloadTitle = if (subject.isTvShow) {
            "${subject.name} S${viewModel.selectedSeason}E${viewModel.currentEpisode?.episodeNumber}"
        } else {
            subject.name
        }
        DownloadQualityPickerSheet(
            title = "Select Download Quality",
            subtitle = downloadTitle,
            qualities = playerDownloadQualities,
            isLoading = viewModel.isSwitchingServer,
            errorMessage = "No downloadable qualities available",
            servers = viewModel.availableServers.filterNot { it.isReachable == false },
            onSelectServer = { ep ->
                viewModel.selectInbuiltServer(
                    ep,
                    refreshQualities = true,
                    resumePositionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
                    currentPositionProvider = { exoPlayer.currentPosition.coerceAtLeast(0L) },
                    prewarmStream = { stream ->
                        VideoCacheManager.prewarmStreamChunk(
                            context = context,
                            streamUrl = stream.url,
                            cookie = stream.cookie,
                            isCastle = viewModel.isCastle,
                            isAniFam = viewModel.isAniFam
                        )
                    }
                )
            },
            onSelectQuality = { selectedItem ->
                showPlayerDownloadQualitySheet = false
                val dlUrl = selectedItem.url.takeIf {
                    it.isNotEmpty() && !it.contains("b164fbfb4347792950bdfbfb563d39d9.mp4")
                } ?: streamUrl
                val cookies = selectedItem.cookie.ifEmpty { viewModel.selectedStream?.cookie ?: "" }
                val useExtDl = com.ronbox.data.preferences.PreferencesManager(context).useExternalDownloader
                if (useExtDl) {
                    val ext = when {
                        dlUrl.contains(".m3u8", ignoreCase = true) -> "m3u8"
                        dlUrl.contains(".mpd", ignoreCase = true) -> "mpd"
                        else -> "mp4"
                    }
                    val hdrs = com.ronbox.download.DownloadHeaders.build(
                        cookies,
                        com.ronbox.download.DownloadHeaders.defaultUserAgent(dlUrl),
                        dlUrl
                    )
                    com.ronbox.ui.player.ExternalPlayerHelper.openInExternalDownloader(
                        context = context,
                        url = dlUrl,
                        filename = "${downloadTitle}.$ext",
                        cookie = hdrs["Cookie"],
                        referer = hdrs["Referer"],
                        userAgent = hdrs["User-Agent"]
                    )
                } else {
                    viewModel.startDownload(
                        context,
                        subject,
                        downloadTitle,
                        dlUrl,
                        cookies,
                        playInfo.subTitleList,
                        targetQuality = selectedItem.quality,
                        audioLanguage = selectedItem.castleAudio?.language.orEmpty().ifBlank { viewModel.selectedResource?.name.orEmpty() },
                        audioUrl = selectedItem.castleAudio?.audioUrl.orEmpty()
                    )
                }
            },
            onDismiss = { showPlayerDownloadQualitySheet = false }
        )
    }
}

@Composable
private fun OnlineDoubleTapFeedbackOverlay(
    doubleTapActionSide: String?,
    doubleTapActionText: String?,
    doubleTapCumulativeSec: Int,
    isPlaying: Boolean
) {
    androidx.compose.animation.AnimatedVisibility(
        visible = doubleTapActionSide != null,
        enter = fadeIn(tween(150)) + scaleIn(tween(150)),
        exit = fadeOut(tween(250)),
        modifier = Modifier.fillMaxSize()
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            when (doubleTapActionSide) {
                "left" -> {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(0.38f)
                            .align(Alignment.CenterStart)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color.White.copy(alpha = 0.22f), Color.Transparent)
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                Icons.Filled.Replay10,
                                contentDescription = "Rewind",
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = doubleTapActionText ?: "-10s",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                "right" -> {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(0.38f)
                            .align(Alignment.CenterEnd)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color.Transparent, Color.White.copy(alpha = 0.16f))
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                Icons.Filled.Forward10,
                                contentDescription = "Forward",
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = doubleTapActionText ?: "+10s",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                "center" -> {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .align(Alignment.Center)
                            .background(Color.Black.copy(alpha = 0.68f), shape = RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (isPlaying) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                            contentDescription = "Play/Pause Toggle",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OnlinePlayerPortraitActiveSheet(
    activeSheet: String,
    viewModel: MovieViewModel,
    subject: com.ronbox.data.model.MovieSubject,
    playInfo: com.ronbox.data.model.PlayInfo,
    effectiveDetectors: List<com.ronbox.data.model.ResourceDetector>,
    exoPlayer: androidx.media3.exoplayer.ExoPlayer,
    context: android.content.Context,
    prefs: com.ronbox.data.preferences.PreferencesManager,
    proState: com.ronbox.ui.player.MxPlayerProState,
    isCastConnected: Boolean,
    castButtonRef: androidx.mediarouter.app.MediaRouteButton?,
    selectedSpeed: Float,
    onSpeedChange: (Float) -> Unit,
    isHardwareDecoder: Boolean,
    onToggleDecoder: () -> Unit,
    currentResizeMode: Int,
    onResizeModeChange: (Int) -> Unit,
    onNightModeChange: (Boolean) -> Unit,
    onCaptureScreenshot: () -> Unit,
    onOpenExternalPlayer: () -> Unit,
    onOpenExternalDownloader: () -> Unit,
    onActiveSheetChange: (String?) -> Unit
) {
    val isSubSettingsPage = activeSheet in listOf("speed", "subtitle_style", "eq", "sleep_timer", "language", "subtitle", "quality")
    BackHandler(enabled = activeSheet != "player_settings" && isSubSettingsPage) {
        onActiveSheetChange("player_settings")
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianDark)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isSubSettingsPage) {
                        IconButton(onClick = { onActiveSheetChange("player_settings") }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Settings", tint = Color(0xFFE2E8F0))
                        }
                    }
                    Text(
                        text = when (activeSheet) {
                            "player_settings" -> "Playback Settings"
                            "language" -> "Select language"
                            "season" -> "${viewModel.seasonsList.size} seasons"
                            "subtitle" -> "Select subtitle"
                            "subtitle_style" -> "Subtitle Style & Size"
                            "quality" -> "Select quality"
                            "speed" -> "Playback speed (up to 8x)"
                            "eq" -> "Equalizer & Boost"
                            "sleep_timer" -> "Sleep Timer"
                            "episodes" -> "All episodes"
                            else -> ""
                        },
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFE2E8F0)
                    )
                }
                IconButton(onClick = { onActiveSheetChange(null) }) {
                    Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color(0xFF94A3B8))
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 10.dp),
                color = Color.Gray.copy(alpha = 0.2f)
            )

            when (activeSheet) {
                "player_settings" -> {
                    val currentDub = viewModel.selectedResource?.name ?: if (viewModel.isAniFam) "Sub" else "Original"
                    val currentSub = viewModel.selectedSubtitle?.language ?: "Off"
                    val currentQuality = viewModel.selectedStream?.quality ?: "Auto"
                    com.ronbox.ui.player.UnifiedPlayerSettingsRows(
                        context = context,
                        prefs = prefs,
                        proState = proState,
                        isCastConnected = isCastConnected,
                        onCastClick = { castButtonRef?.performClick() },
                        currentDubLabel = currentDub,
                        dubRowTitle = if (viewModel.isAniFam) "Audio / Track" else "Audio Dub Language",
                        currentSubtitleLabel = currentSub,
                        currentQualityLabel = currentQuality,
                        selectedSpeed = selectedSpeed,
                        isTvShow = subject.isTvShow,
                        isHardwareDecoder = isHardwareDecoder,
                        onToggleDecoder = onToggleDecoder,
                        currentResizeMode = currentResizeMode,
                        onResizeModeChange = onResizeModeChange,
                        onNightModeChange = onNightModeChange,
                        currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
                        onCaptureScreenshot = onCaptureScreenshot,
                        onOpenExternalPlayer = onOpenExternalPlayer,
                        onOpenExternalDownloader = onOpenExternalDownloader,
                        onNavigateSubSheet = { onActiveSheetChange(it) }
                    )
                }
                "speed" -> com.ronbox.ui.player.UnifiedSpeedSelectorContent(
                    currentSpeed = selectedSpeed,
                    onSpeedChange = { speedVal ->
                        onSpeedChange(speedVal)
                        prefs.playerDefaultSpeed = speedVal
                    }
                )
                "subtitle_style" -> com.ronbox.ui.player.UnifiedSubtitleStyleContent(
                    proState = proState,
                    prefs = prefs
                )
                "eq" -> com.ronbox.ui.player.UnifiedEqAndBoostContent(
                    proState = proState,
                    prefs = prefs
                )
                "sleep_timer" -> com.ronbox.ui.player.UnifiedSleepTimerContent(
                    sleepTimerRemainingSec = proState.sleepTimerRemainingSec,
                    onSelectMinutes = { mins ->
                        proState.sleepTimerRemainingSec = mins * 60
                        android.widget.Toast.makeText(
                            context,
                            if (mins == 0) "Sleep timer off" else "Sleep timer set to ${mins}m",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                        onActiveSheetChange("player_settings")
                    }
                )
                else -> {
                    val itemsList = when (activeSheet) {
                        "language" -> effectiveDetectors.ifEmpty { subject.resourceDetectors }
                        "season" -> viewModel.seasonsList
                        "subtitle" -> listOf("None") + playInfo.subTitleList.map { it.language }
                        "quality" -> playInfo.streamList
                        "episodes" -> viewModel.episodesList
                        else -> emptyList()
                    }
                    val cols = if (activeSheet == "episodes") 4 else 2
                    val chunked = itemsList.chunked(cols)
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        chunked.forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                rowItems.forEach { item ->
                                    val isSelected = when (activeSheet) {
                                        "language" -> viewModel.selectedResource == item
                                        "season" -> viewModel.selectedSeason == item
                                        "subtitle" -> if (item == "None") viewModel.selectedSubtitle == null else viewModel.selectedSubtitle?.language == item
                                        "quality" -> viewModel.selectedStream?.quality == (item as com.ronbox.data.model.StreamItem).quality
                                        "episodes" -> viewModel.currentEpisode?.episodeId == (item as com.ronbox.data.model.Episode).episodeId
                                        else -> false
                                    }

                                    Button(
                                        onClick = {
                                            when (activeSheet) {
                                                "language" -> viewModel.selectLanguageResource(item as com.ronbox.data.model.ResourceDetector)
                                                "season" -> viewModel.loadEpisodesForSeason(item as Int)
                                                "subtitle" -> {
                                                    if (item == "None") {
                                                        viewModel.selectedSubtitle = null
                                                    } else {
                                                        val found = playInfo.subTitleList.find { it.language == item }
                                                        if (found != null) viewModel.selectedSubtitle = found
                                                    }
                                                }
                                                "quality" -> {
                                                    val prevPos = exoPlayer.currentPosition
                                                    if (prevPos > 0) {
                                                        viewModel.playbackProgressMs = prevPos
                                                    }
                                                    val streamItem = item as com.ronbox.data.model.StreamItem
                                                    viewModel.selectedStream = streamItem
                                                    viewModel.setDefaultStreamQualityPref(streamItem.quality)
                                                    android.widget.Toast.makeText(context, "Quality: ${streamItem.quality}", android.widget.Toast.LENGTH_SHORT).show()
                                                }
                                                "episodes" -> {
                                                    viewModel.selectEpisode(item as com.ronbox.data.model.Episode)
                                                }
                                            }
                                            onActiveSheetChange(null)
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (isSelected) Color(0xFF115E59) else Color(0xFF2D2D30)
                                        ),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                    ) {
                                        Text(
                                            text = when (activeSheet) {
                                                "language" -> (item as com.ronbox.data.model.ResourceDetector).name
                                                "season" -> "Season ${(item as Int).toString().padStart(2, '0')}"
                                                "subtitle" -> item as String
                                                "quality" -> (item as com.ronbox.data.model.StreamItem).quality
                                                "episodes" -> (item as com.ronbox.data.model.Episode).episodeNumber.toString().padStart(2, '0')
                                                else -> ""
                                            },
                                            color = if (isSelected) Color(0xFF2DD4BF) else Color.White,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                                if (rowItems.size < cols) {
                                    Spacer(modifier = Modifier.weight((cols - rowItems.size).toFloat()))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OnlinePlayerFullscreenActiveSheet(
    activeSheet: String,
    viewModel: MovieViewModel,
    subject: com.ronbox.data.model.MovieSubject,
    playInfo: com.ronbox.data.model.PlayInfo,
    effectiveDetectors: List<com.ronbox.data.model.ResourceDetector>,
    exoPlayer: androidx.media3.exoplayer.ExoPlayer,
    context: android.content.Context,
    prefs: com.ronbox.data.preferences.PreferencesManager,
    proState: com.ronbox.ui.player.MxPlayerProState,
    isCastConnected: Boolean,
    castButtonRef: androidx.mediarouter.app.MediaRouteButton?,
    selectedSpeed: Float,
    onSpeedChange: (Float) -> Unit,
    isHardwareDecoder: Boolean,
    onToggleDecoder: () -> Unit,
    currentResizeMode: Int,
    onResizeModeChange: (Int) -> Unit,
    onNightModeChange: (Boolean) -> Unit,
    onCaptureScreenshot: () -> Unit,
    onOpenExternalPlayer: () -> Unit,
    onOpenExternalDownloader: () -> Unit,
    onActiveSheetChange: (String?) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.6f))
            .clickable { onActiveSheetChange(null) }
    ) {
        if (activeSheet == "episodes") {
            Card(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(360.dp)
                    .clickable(enabled = false) {},
                colors = CardDefaults.cardColors(containerColor = Color(0xFF141418)),
                shape = RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.PlaylistPlay,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Episodes",
                                color = Color.White,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color.White.copy(alpha = 0.15f)
                            ) {
                                Text(
                                    text = "${viewModel.episodesList.size}",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                        IconButton(onClick = { onActiveSheetChange(null) }) {
                            Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color.White)
                        }
                    }

                    if (viewModel.seasonsList.size > 1) {
                        LazyRow(
                            modifier = Modifier.padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(viewModel.seasonsList) { seasonNum ->
                                val isSel = viewModel.selectedSeason == seasonNum
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = if (isSel) CinematicRed else Color(0xFF222228),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { viewModel.loadEpisodesForSeason(seasonNum) }
                                ) {
                                    Text(
                                        text = "Season $seasonNum",
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    } else {
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    val epListState = androidx.compose.foundation.lazy.rememberLazyListState()
                    LaunchedEffect(viewModel.selectedSeason) {
                        epListState.scrollToItem(0)
                    }
                    LazyColumn(
                        state = epListState,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        items(viewModel.episodesList) { ep ->
                            val isCurrent = viewModel.currentEpisode?.let { cur ->
                                cur.episodeNumber == ep.episodeNumber && cur.seasonNumber == ep.seasonNumber
                            } == true
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isCurrent) Color(0xFF222228) else Color(0xFF19191D),
                                border = if (isCurrent) BorderStroke(1.5.dp, CinematicRed) else null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        viewModel.selectEpisode(ep)
                                        onActiveSheetChange(null)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(width = 76.dp, height = 48.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color(0xFF26262E)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        val thumbModel = ep.stillPath.ifEmpty { subject.poster }
                                        if (thumbModel.isNotEmpty()) {
                                            AsyncImage(
                                                model = thumbModel,
                                                contentDescription = ep.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                        if (isCurrent) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(Color.Black.copy(alpha = 0.45f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.PlayArrow,
                                                    contentDescription = "Playing",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(24.dp)
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Episode ${ep.episodeNumber}",
                                            color = if (isCurrent) CinematicRed else AccentAmber,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        val titleText = if (ep.title.isNotBlank()) ep.title else "Episode ${ep.episodeNumber}"
                                        Text(
                                            text = titleText,
                                            color = Color.White,
                                            fontSize = 13.sp,
                                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (isCurrent) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Icon(
                                            imageVector = Icons.Filled.PlayCircleFilled,
                                            contentDescription = "Playing",
                                            tint = CinematicRed,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            val isSubSettingsPage = activeSheet in listOf("speed", "subtitle_style", "eq", "sleep_timer", "language", "subtitle", "quality")
            val isPlayerSheet = isSubSettingsPage || activeSheet == "season" || activeSheet == "player_settings"
            Card(
                modifier = Modifier
                    .align(if (isPlayerSheet) Alignment.Center else Alignment.BottomCenter)
                    .padding(if (isPlayerSheet) 20.dp else 0.dp)
                    .fillMaxWidth(if (isPlayerSheet) 0.68f else 1f)
                    .fillMaxHeight(if (isPlayerSheet) 0.88f else 0.6f)
                    .clickable(enabled = false) {},
                colors = CardDefaults.cardColors(containerColor = ObsidianDark),
                shape = if (isPlayerSheet) RoundedCornerShape(16.dp) else RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (!isPlayerSheet) Modifier.navigationBarsPadding() else Modifier)
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (isSubSettingsPage) {
                                IconButton(onClick = { onActiveSheetChange("player_settings") }) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Settings", tint = Color(0xFFE2E8F0))
                                }
                            }
                            Text(
                                text = when (activeSheet) {
                                    "player_settings" -> "Playback Settings"
                                    "language" -> "Select language"
                                    "season" -> "${viewModel.seasonsList.size} seasons"
                                    "subtitle" -> "Select subtitle"
                                    "subtitle_style" -> "Subtitle Style & Size"
                                    "quality" -> "Select quality"
                                    "speed" -> "Playback speed (up to 8x)"
                                    "eq" -> "Equalizer & Boost"
                                    "sleep_timer" -> "Sleep Timer"
                                    "episodes" -> "All episodes"
                                    else -> ""
                                },
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFE2E8F0)
                            )
                        }
                        IconButton(onClick = { onActiveSheetChange(null) }) {
                            Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color(0xFF94A3B8))
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 8.dp),
                        color = Color.Gray.copy(alpha = 0.2f)
                    )

                    when (activeSheet) {
                        "player_settings" -> {
                            val currentDub = viewModel.selectedResource?.name ?: if (viewModel.isAniFam) "Sub" else "Original"
                            val currentSub = viewModel.selectedSubtitle?.language ?: "Off"
                            val currentQuality = viewModel.selectedStream?.quality ?: "Auto"
                            com.ronbox.ui.player.UnifiedPlayerSettingsRows(
                                context = context,
                                prefs = prefs,
                                proState = proState,
                                isCastConnected = isCastConnected,
                                onCastClick = { castButtonRef?.performClick() },
                                currentDubLabel = currentDub,
                                dubRowTitle = if (viewModel.isAniFam) "Audio / Track" else "Audio Dub Language",
                                currentSubtitleLabel = currentSub,
                                currentQualityLabel = currentQuality,
                                selectedSpeed = selectedSpeed,
                                isTvShow = subject.isTvShow,
                                isHardwareDecoder = isHardwareDecoder,
                                onToggleDecoder = onToggleDecoder,
                                currentResizeMode = currentResizeMode,
                                onResizeModeChange = onResizeModeChange,
                                onNightModeChange = onNightModeChange,
                                currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
                                onCaptureScreenshot = onCaptureScreenshot,
                                onOpenExternalPlayer = onOpenExternalPlayer,
                                onOpenExternalDownloader = onOpenExternalDownloader,
                                onNavigateSubSheet = { onActiveSheetChange(it) }
                            )
                        }
                        "speed" -> com.ronbox.ui.player.UnifiedSpeedSelectorContent(
                            currentSpeed = selectedSpeed,
                            onSpeedChange = { speedVal ->
                                onSpeedChange(speedVal)
                                prefs.playerDefaultSpeed = speedVal
                            }
                        )
                        "subtitle_style" -> com.ronbox.ui.player.UnifiedSubtitleStyleContent(
                            proState = proState,
                            prefs = prefs
                        )
                        "eq" -> com.ronbox.ui.player.UnifiedEqAndBoostContent(
                            proState = proState,
                            prefs = prefs
                        )
                        "sleep_timer" -> com.ronbox.ui.player.UnifiedSleepTimerContent(
                            sleepTimerRemainingSec = proState.sleepTimerRemainingSec,
                            onSelectMinutes = { mins ->
                                proState.sleepTimerRemainingSec = mins * 60
                                android.widget.Toast.makeText(
                                    context,
                                    if (mins == 0) "Sleep timer off" else "Sleep timer set to ${mins}m",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                                onActiveSheetChange("player_settings")
                            }
                        )
                        else -> {
                            val itemsList = when (activeSheet) {
                                "language" -> effectiveDetectors.ifEmpty { subject.resourceDetectors }
                                "season" -> viewModel.seasonsList
                                "subtitle" -> listOf("None") + playInfo.subTitleList.map { it.language }
                                "quality" -> playInfo.streamList
                                "episodes" -> viewModel.episodesList
                                else -> emptyList()
                            }
                            val cols = if (activeSheet == "episodes") 4 else 2
                            val chunked = itemsList.chunked(cols)
                            Column(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                chunked.forEach { rowItems ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        rowItems.forEach { item ->
                                            val isSelected = when (activeSheet) {
                                                "language" -> viewModel.selectedResource == item
                                                "season" -> viewModel.selectedSeason == item
                                                "subtitle" -> if (item == "None") viewModel.selectedSubtitle == null else viewModel.selectedSubtitle?.language == item
                                                "quality" -> viewModel.selectedStream?.quality == (item as com.ronbox.data.model.StreamItem).quality
                                                "episodes" -> viewModel.currentEpisode?.episodeId == (item as com.ronbox.data.model.Episode).episodeId
                                                else -> false
                                            }

                                            Button(
                                                onClick = {
                                                    when (activeSheet) {
                                                        "language" -> viewModel.selectLanguageResource(item as com.ronbox.data.model.ResourceDetector)
                                                        "season" -> viewModel.loadEpisodesForSeason(item as Int)
                                                        "subtitle" -> {
                                                            if (item == "None") {
                                                                viewModel.selectedSubtitle = null
                                                            } else {
                                                                val found = playInfo.subTitleList.find { it.language == item }
                                                                if (found != null) viewModel.selectedSubtitle = found
                                                            }
                                                        }
                                                        "quality" -> {
                                                            val prevPos = exoPlayer.currentPosition
                                                            if (prevPos > 0) {
                                                                viewModel.playbackProgressMs = prevPos
                                                            }
                                                            val streamItem = item as com.ronbox.data.model.StreamItem
                                                            viewModel.selectedStream = streamItem
                                                            viewModel.setDefaultStreamQualityPref(streamItem.quality)
                                                            android.widget.Toast.makeText(context, "Quality: ${streamItem.quality}", android.widget.Toast.LENGTH_SHORT).show()
                                                        }
                                                        "episodes" -> {
                                                            viewModel.selectEpisode(item as com.ronbox.data.model.Episode)
                                                        }
                                                    }
                                                    onActiveSheetChange(null)
                                                },
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = if (isSelected) Color(0xFF115E59) else Color(0xFF2D2D30)
                                                ),
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp)
                                            ) {
                                                Text(
                                                    text = when (activeSheet) {
                                                        "language" -> (item as com.ronbox.data.model.ResourceDetector).name
                                                        "season" -> "Season ${(item as Int).toString().padStart(2, '0')}"
                                                        "subtitle" -> item as String
                                                        "quality" -> (item as com.ronbox.data.model.StreamItem).quality
                                                        "episodes" -> (item as com.ronbox.data.model.Episode).episodeNumber.toString().padStart(2, '0')
                                                        else -> ""
                                                    },
                                                    color = if (isSelected) Color(0xFF2DD4BF) else Color.White,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Medium
                                                )
                                            }
                                        }
                                        if (rowItems.size < cols) {
                                            Spacer(modifier = Modifier.weight((cols - rowItems.size).toFloat()))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

fun mapLanguageCodeToName(raw: String): String {
    val clean = raw.trim().lowercase()
    val code = clean.substringBefore("-").substringBefore("_").trim()
    return when (code) {
        "en", "eng", "english" -> "English"
        "bn", "ben", "bangla", "bengali" -> "বাংলা"
        "ar", "ara", "arabic" -> "العَرَبِيةُ"
        "ur", "urd", "urdu" -> "اُردُو"
        "hi", "hin", "hindi" -> "हिन्दी"
        "pa", "pan", "punjabi" -> "ਪੰਜਾਬੀ"
        "ta", "tam", "tamil" -> "தமிழ்"
        "te", "tel", "telugu" -> "తెలుగు"
        "kn", "kan", "kannada" -> "ಕನ್ನಡ"
        "ml", "mal", "malayalam" -> "മലയാളം"
        "gu", "guj", "gujarati" -> "ગુજરાતી"
        "fil", "tl", "tgl", "tagalog", "filipino" -> "Filipino"
        "fr", "fra", "fre", "french" -> "Français"
        "id", "ind", "indonesian" -> "Indonesian"
        "ms", "may", "msa", "malay" -> "Malay"
        "pt", "por", "portuguese" -> "Português"
        "ru", "rus", "russian" -> "Русский"
        "th", "tha", "thai" -> "ภาษาไทย"
        "vi", "vie", "vietnamese" -> "tiếng Việt"
        "zh", "zho", "chi", "chinese" -> "中文"
        "ja", "jpn", "japanese" -> "日本語"
        "ko", "kor", "korean" -> "한국어"
        "es", "spa", "spanish" -> "Español"
        "de", "deu", "ger", "german" -> "Deutsch"
        "it", "ita", "italian" -> "Italiano"
        "tr", "tur", "turkish" -> "Türkçe"
        "el", "ell", "greek" -> "Ελληνικά"
        "he", "heb", "hebrew" -> "עברית"
        "pl", "pol", "polish" -> "Polski"
        "nl", "nld", "dut", "dutch" -> "Nederlands"
        "in" -> "Indonesian"
        else -> raw.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
    }
}

fun detectSubtitleLanguage(
    file: java.io.File,
    fallbackIndex: Int,
    playInfoList: List<com.ronbox.data.model.SubtitleItem>? = null
): String {
    try {
        if (!playInfoList.isNullOrEmpty()) {
            val name = file.nameWithoutExtension
            val numMatch = Regex("(?i)sub_?(\\d+)").find(name)
            if (numMatch != null) {
                val idx = numMatch.groupValues[1].toIntOrNull()
                if (idx != null && idx < playInfoList.size) {
                    val lang = playInfoList[idx].language.trim()
                    if (lang.isNotBlank()) return lang
                }
            }
        }

        if (!file.exists() || file.length() == 0L) return "Subtitle ${fallbackIndex + 1}"

        val maxBytes = 24576
        val buffer = ByteArray(maxBytes.coerceAtMost(file.length().toInt()))
        file.inputStream().use { it.read(buffer) }
        val text = String(buffer, Charsets.UTF_8)

        val headerMatch = Regex("(?i)(?:Language|lang):\\s*([a-zA-Z\\-_]+)").find(text)
        if (headerMatch != null) {
            val code = headerMatch.groupValues[1].lowercase().trim()
            val mapped = mapLanguageCodeToName(code)
            if (mapped.isNotBlank() && !mapped.equals(code, ignoreCase = true)) return mapped
        }

        var arabicCount = 0
        var bengaliCount = 0
        var punjabiCount = 0
        var devanagariCount = 0
        var tamilCount = 0
        var teluguCount = 0
        var kannadaCount = 0
        var malayalamCount = 0
        var thaiCount = 0
        var cyrillicCount = 0
        var hangulCount = 0
        var kanaCount = 0
        var cjkCount = 0
        var greekCount = 0
        var hebrewCount = 0

        for (ch in text) {
            when (ch.code) {
                in 0x0600..0x06FF, in 0x0750..0x077F, in 0xFB50..0xFDFF, in 0xFE70..0xFEFF -> arabicCount++
                in 0x0980..0x09FF -> bengaliCount++
                in 0x0A00..0x0A7F -> punjabiCount++
                in 0x0900..0x097F -> devanagariCount++
                in 0x0B80..0x0BFF -> tamilCount++
                in 0x0C00..0x0C7F -> teluguCount++
                in 0x0C80..0x0CFF -> kannadaCount++
                in 0x0D00..0x0D7F -> malayalamCount++
                in 0x0E00..0x0E7F -> thaiCount++
                in 0x0400..0x04FF -> cyrillicCount++
                in 0xAC00..0xD7AF -> hangulCount++
                in 0x3040..0x30FF -> kanaCount++
                in 0x4E00..0x9FFF -> cjkCount++
                in 0x0370..0x03FF -> greekCount++
                in 0x0590..0x05FF -> hebrewCount++
            }
        }

        if (bengaliCount > 10) return "বাংলা"
        if (punjabiCount > 10) return "ਪੰਜਾਬੀ"
        if (devanagariCount > 10) return "हिन्दी"
        if (tamilCount > 10) return "தமிழ்"
        if (teluguCount > 10) return "తెలుగు"
        if (kannadaCount > 10) return "ಕನ್ನಡ"
        if (malayalamCount > 10) return "മലയാളം"
        if (arabicCount > 10) {
            val lower = text.lowercase()
            return if (lower.contains("کو") || lower.contains("کے") || lower.contains("میں") || lower.contains("ہے")) "اُردُو" else "العَرَبِيةُ"
        }
        if (thaiCount > 10) return "ภาษาไทย"
        if (cyrillicCount > 10) return "Русский"
        if (hangulCount > 10) return "한국어"
        if (kanaCount > 10) return "日本語"
        if (cjkCount > 10) return "中文"
        if (greekCount > 10) return "Ελληνικά"
        if (hebrewCount > 10) return "עברית"

        val lower = text.lowercase()
        if (Regex("[àáạảãâầấậẩẫăằắặẳẵèéẹẻẽêềếệểễìíịỉĩòóọỏõôồốộổỗơờớợởỡùúụủũưừứựửữỳýỵỷỹđ]").containsMatchIn(lower)) {
            return "tiếng Việt"
        }
        if (lower.contains("¿") || lower.contains("¡") || (lower.contains(" el ") && lower.contains(" que ") && lower.contains(" por "))) {
            return "Español"
        }
        if (lower.contains("ç") || (lower.contains(" vous ") && lower.contains(" dans ") && lower.contains(" pour "))) {
            return "Français"
        }
        if (lower.contains("ß") || (lower.contains(" nicht ") && lower.contains(" und ") && lower.contains(" ich "))) {
            return "Deutsch"
        }
        if (lower.contains("ã") || lower.contains("õ") || (lower.contains(" você ") && lower.contains(" não "))) {
            return "Português"
        }
        if (lower.contains(" yang ") && (lower.contains(" tidak ") || lower.contains(" dengan ") || lower.contains(" mereka "))) {
            return "Indonesian"
        }
        if (lower.contains(" ang ") && (lower.contains(" mga ") || lower.contains(" hindi ") || lower.contains(" para sa "))) {
            return "Filipino"
        }
        if (lower.contains(" the ") || lower.contains(" you ") || lower.contains(" to ") || lower.contains(" that ") || lower.contains(" is ") || lower.contains(" it ")) {
            return "English"
        }
    } catch (_: Exception) {}
    return "Subtitle ${fallbackIndex + 1}"
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun OfflinePlayerScreen(
    fileToPlay: java.io.File,
    viewModel: com.ronbox.ui.viewmodel.MovieViewModel? = null,
    onDismiss: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var activeFileToPlay by remember(fileToPlay) { mutableStateOf(fileToPlay) }

    val nextOfflineEpisodeFile = remember(activeFileToPlay) {
        val parent = activeFileToPlay.parentFile
        val videoFiles = parent?.listFiles { f ->
            f.isFile && (f.extension.equals("mp4", ignoreCase = true) || f.extension.equals("mkv", ignoreCase = true))
        }?.sortedBy { it.name } ?: emptyList()
        val currentIndex = videoFiles.indexOfFirst { it.absolutePath == activeFileToPlay.absolutePath }
        if (currentIndex != -1 && currentIndex < videoFiles.size - 1) {
            videoFiles[currentIndex + 1]
        } else null
    }

    val epMatch = Regex("_S(\\d+)E(\\d+)").find(activeFileToPlay.nameWithoutExtension)
    val displayTitle = if (epMatch != null) {
        val showPrefix = activeFileToPlay.nameWithoutExtension.substringBefore("_S").replace("_", " ")
        "$showPrefix - S${epMatch.groupValues[1]} E${epMatch.groupValues[2]}"
    } else {
        activeFileToPlay.nameWithoutExtension.replace("_", " ")
    }

    // Discover local subtitle files in this episode's folder
    val localSubtitles = remember(activeFileToPlay) {
        val parent = activeFileToPlay.parentFile
        val found = mutableListOf<Pair<java.io.File, String>>()
        val searchDirs = listOfNotNull(parent, parent?.parentFile).distinct()

        // 1. Try reading subtitles.json from episode or show folder
        for (dir in searchDirs) {
            val jsonFile = java.io.File(dir, "subtitles.json")
            if (jsonFile.exists() && jsonFile.length() > 0) {
                try {
                    val content = jsonFile.readText()
                    val arr = org.json.JSONArray(content)
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        val lang = obj.optString("language", "")
                        val fileName = obj.optString("fileName", "")
                        if (lang.isNotBlank() && fileName.isNotBlank()) {
                            val candidate = java.io.File(dir, fileName)
                            val altCandidate = if (parent != null && parent != dir) java.io.File(parent, fileName) else null
                            val resolvedFile = when {
                                candidate.exists() && candidate.length() > 0 -> candidate
                                altCandidate != null && altCandidate.exists() && altCandidate.length() > 0 -> altCandidate
                                else -> null
                            }
                            if (resolvedFile != null) {
                                found.add(Pair(resolvedFile, lang))
                            }
                        }
                    }
                    if (found.isNotEmpty()) break
                } catch (_: Exception) {}
            }
        }

        // 2. If no subtitles found via subtitles.json, scan subtitle files on disk
        if (found.isEmpty() && parent != null) {
            val files = parent.listFiles { f ->
                f.isFile && (f.extension.equals("vtt", ignoreCase = true) || f.extension.equals("srt", ignoreCase = true))
            }?.sortedBy { it.name } ?: emptyList()

            for ((index, f) in files.withIndex()) {
                val name = f.nameWithoutExtension
                val isLegacyNumeric = name.matches(Regex("(?i)^sub_\\d+$")) || name.matches(Regex("^\\d+$"))

                val display = if (isLegacyNumeric) {
                    detectSubtitleLanguage(f, index, viewModel?.playInfo?.subTitleList)
                } else {
                    val rawLang = if (name.contains("__")) {
                        name.substringAfterLast("__")
                    } else if (name.contains("_") && !name.startsWith("sub_")) {
                        name.substringAfterLast("_")
                    } else {
                        name
                    }
                    mapLanguageCodeToName(rawLang)
                }
                found.add(Pair(f, display))
            }

            // Persist detected subtitles into subtitles.json so future loads are instant
            if (found.isNotEmpty()) {
                try {
                    val arr = org.json.JSONArray()
                    for ((file, lang) in found) {
                        val item = org.json.JSONObject()
                        item.put("language", lang)
                        item.put("fileName", file.name)
                        arr.put(item)
                    }
                    val jsonFile = java.io.File(parent, "subtitles.json")
                    jsonFile.writeText(arr.toString())
                } catch (_: Throwable) {}
            }
        }

        // Make display names unique if duplicates occur, retaining clean names
        val uniqueFound = mutableListOf<Pair<java.io.File, String>>()
        val countMap = mutableMapOf<String, Int>()
        for ((file, lang) in found) {
            val count = countMap.getOrDefault(lang, 0) + 1
            countMap[lang] = count
            val finalName = if (count > 1) "$lang ($count)" else lang
            uniqueFound.add(Pair(file, finalName))
        }
        uniqueFound
    }

    var selectedOfflineSub by remember(activeFileToPlay, localSubtitles) {
        mutableStateOf(
            localSubtitles.find { it.second.contains("eng", ignoreCase = true) } ?: localSubtitles.firstOrNull()
        )
    }
    val latestSelectedOfflineSub by androidx.compose.runtime.rememberUpdatedState(selectedOfflineSub)
    val offlineGlobalPrefs = remember(context) { com.ronbox.data.preferences.PreferencesManager(context) }
    var selectedOfflineSpeed by remember { mutableStateOf(offlineGlobalPrefs.playerDefaultSpeed) }
    var activeOfflineSheet by remember { mutableStateOf<String?>(null) } // "player_settings", "subtitle", "speed"

    var isOfflineControllerVisible by remember { mutableStateOf(true) }
    var isOfflinePlaying by remember { mutableStateOf(true) }
    var currentOfflineProgressMs by remember { mutableStateOf(0L) }
    var offlineDurationMs by remember { mutableStateOf(0L) }
    var isOfflineBuffering by remember { mutableStateOf(false) }
    var isOfflineSeeking by remember { mutableStateOf(false) }
    var offlineSeekPositionMs by remember { mutableStateOf(0L) }
    var offlineSeekFraction by remember { mutableStateOf(0f) }
    var lastOfflineSeekFinishedTime by remember { mutableStateOf(0L) }

    val offlinePosterFile = remember(activeFileToPlay) {
        val candidateDirs = listOfNotNull(activeFileToPlay.parentFile, activeFileToPlay.parentFile?.parentFile)
        for (d in candidateDirs) {
            val p = java.io.File(d, "poster.jpg")
            if (p.exists() && p.length() > 0) return@remember p
        }
        null
    }

    // Double-Tap Gesture Indicator States
    var offlineDoubleTapSide by remember { mutableStateOf<String?>(null) }
    var offlineDoubleTapText by remember { mutableStateOf<String?>(null) }
    var offlineDoubleTapCumulativeSec by remember { mutableStateOf(0) }
    var offlineLastSeekChainTapMs by remember { mutableStateOf(0L) }
    var offlineGestureTrigger by remember { mutableStateOf(0L) }
    var isOfflineLongPressFastForwarding by remember { mutableStateOf(false) }
    var offlineLongPressSpeed by remember { mutableStateOf(2.0f) }
    var offlineSpeedBeforeLongPress by remember { mutableStateOf(1.0f) }
    var isOfflineHorizontalScrubbing by remember { mutableStateOf(false) }
    var offlineHorizontalScrubStartMs by remember { mutableStateOf(0L) }
    var offlineHorizontalScrubTargetMs by remember { mutableStateOf(0L) }
    var offlineHorizontalScrubDeltaMs by remember { mutableStateOf(0L) }
    var offlineLastHorizontalLiveSeekMs by remember { mutableStateOf(0L) }
    var isOfflineScreenLocked by remember { mutableStateOf(false) }
    var isOfflineNightMode by remember { mutableStateOf(false) }
    var isOfflineHardwareDecoder by remember { mutableStateOf(true) }
    var offlineResizeMode by remember {
        mutableStateOf(
            when (offlineGlobalPrefs.playerDefaultResizeMode) {
                "zoom" -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                "fill" -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL
                else -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
            }
        )
    }
    var offlinePlayerViewRef by remember { mutableStateOf<androidx.media3.ui.PlayerView?>(null) }
    var offlineZoomScale by remember { mutableStateOf(1.0f) }
    var offlinePanX by remember { mutableStateOf(0f) }
    var offlinePanY by remember { mutableStateOf(0f) }
    var isOfflinePinchZooming by remember { mutableStateOf(false) }
    var isOfflineZoomHudVisible by remember { mutableStateOf(false) }
    var offlineZoomHudDismissTrigger by remember { mutableStateOf(0L) }

    LaunchedEffect(offlineZoomHudDismissTrigger) {
        if (offlineZoomHudDismissTrigger > 0L) {
            isOfflineZoomHudVisible = true
            delay(1100)
            if (!isOfflinePinchZooming) {
                isOfflineZoomHudVisible = false
            }
        }
    }

    val audioManager = remember(context) {
        context.getSystemService(android.content.Context.AUDIO_SERVICE) as? android.media.AudioManager
    }
    var loudnessEnhancer by remember { mutableStateOf<android.media.audiofx.LoudnessEnhancer?>(null) }

    var gestureIndicatorType by remember { mutableStateOf<String?>(null) }
    var gestureIndicatorValue by remember { mutableStateOf(0) }
    var gestureIndicatorDismissTrigger by remember { mutableStateOf(0L) }
    var gestureDragInitialVolume by remember { mutableStateOf(0) }
    var gestureDragInitialBrightness by remember { mutableStateOf(0.5f) }

    LaunchedEffect(gestureIndicatorDismissTrigger) {
        if (gestureIndicatorDismissTrigger > 0L) {
            delay(1000)
            gestureIndicatorType = null
        }
    }

    val offlineConfiguration = androidx.compose.ui.platform.LocalConfiguration.current
    val isOfflineFullscreen = offlineConfiguration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val offlineActivity = context as? android.app.Activity
    val isOfflineInPip = offlineActivity?.isInPictureInPictureMode ?: false

    BackHandler {
        if (activeOfflineSheet != null) {
            activeOfflineSheet = null
        } else {
            offlineActivity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            com.ronbox.ui.player.setPlayerSystemBarsVisible(offlineActivity, true)
            onDismiss()
        }
    }

    val offlinePrefs = remember(context) { context.getSharedPreferences("offline_playback_prefs", android.content.Context.MODE_PRIVATE) }
    val progressKey = remember(activeFileToPlay) { "resume_pos_${activeFileToPlay.absolutePath}" }
    val savedPositionMs = remember(activeFileToPlay) { offlinePrefs.getLong(progressKey, 0L) }
    var hasRestoredSavedPosition by remember(activeFileToPlay) { mutableStateOf(false) }

    val exoPlayer = remember(activeFileToPlay) {
        val mediaItemBuilder = androidx.media3.common.MediaItem.Builder()
            .setUri(android.net.Uri.fromFile(activeFileToPlay))

        if (localSubtitles.isNotEmpty()) {
            val defaultSub = localSubtitles.find { it.second.contains("eng", ignoreCase = true) } ?: localSubtitles.firstOrNull()
            val subConfigs = localSubtitles.map { (subFile, display) ->
                val isVttContent = try {
                    subFile.bufferedReader().use { reader ->
                        val firstLine = reader.readLine()?.trimStart('\uFEFF', ' ', '\t') ?: ""
                        firstLine.startsWith("WEBVTT", ignoreCase = true)
                    }
                } catch (_: Exception) { false }
                val mimeType = if (subFile.extension.equals("vtt", ignoreCase = true) || isVttContent) {
                    androidx.media3.common.MimeTypes.TEXT_VTT
                } else {
                    androidx.media3.common.MimeTypes.APPLICATION_SUBRIP
                }
                androidx.media3.common.MediaItem.SubtitleConfiguration.Builder(android.net.Uri.fromFile(subFile))
                    .setMimeType(mimeType)
                    .setLanguage(display)
                    .setLabel(display)
                    .setSelectionFlags(if (subFile == defaultSub?.first) androidx.media3.common.C.SELECTION_FLAG_DEFAULT else 0)
                    .build()
            }
            mediaItemBuilder.setSubtitleConfigurations(subConfigs)
        }

        androidx.media3.exoplayer.ExoPlayer.Builder(context).build().apply {
            val startPos = if (savedPositionMs > 5000L) savedPositionMs else 0L
            setMediaItem(mediaItemBuilder.build(), startPos)
            setPlaybackSpeed(offlineGlobalPrefs.playerDefaultSpeed)
            skipSilenceEnabled = offlineGlobalPrefs.playerSkipSilenceDefault
            playWhenReady = true
            prepare()
        }
    }

    DisposableEffect(exoPlayer) {
        try {
            val audioSessionId = exoPlayer.audioSessionId
            if (audioSessionId != androidx.media3.common.C.AUDIO_SESSION_ID_UNSET) {
                val enhancer = android.media.audiofx.LoudnessEnhancer(audioSessionId)
                val initialBoost = offlineGlobalPrefs.playerDefaultAudioBoost
                if (initialBoost > 0) {
                    enhancer.setTargetGain(initialBoost * 10)
                }
                enhancer.enabled = initialBoost > 0
                loudnessEnhancer = enhancer
            }
        } catch (_: Exception) {}
        onDispose {
            try {
                loudnessEnhancer?.release()
            } catch (_: Exception) {}
            loudnessEnhancer = null
        }
    }

    fun applyOfflineSubtitleSelection(
        player: androidx.media3.exoplayer.ExoPlayer,
        target: Pair<java.io.File, String>?
    ) {
        if (target == null) {
            player.trackSelectionParameters = player.trackSelectionParameters
                .buildUpon()
                .clearOverridesOfType(androidx.media3.common.C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, true)
                .build()
            return
        }
        val paramsBuilder = player.trackSelectionParameters
            .buildUpon()
            .clearOverridesOfType(androidx.media3.common.C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, false)
            .setPreferredTextLanguage(target.second)

        val textTracks = player.currentTracks.groups.filter { it.type == androidx.media3.common.C.TRACK_TYPE_TEXT }
        var matched = false
        for (group in textTracks) {
            for (i in 0 until group.length) {
                val format = group.getTrackFormat(i)
                if (format.label.equals(target.second, ignoreCase = true) ||
                    format.language.equals(target.second, ignoreCase = true) ||
                    format.id.equals(target.second, ignoreCase = true)
                ) {
                    paramsBuilder.setOverrideForType(androidx.media3.common.TrackSelectionOverride(group.mediaTrackGroup, i))
                    matched = true
                    break
                }
            }
            if (matched) break
        }
        if (!matched && textTracks.isNotEmpty()) {
            val targetIdx = localSubtitles.indexOfFirst { it.first.absolutePath == target.first.absolutePath }
            if (targetIdx in textTracks.indices) {
                paramsBuilder.setOverrideForType(androidx.media3.common.TrackSelectionOverride(textTracks[targetIdx].mediaTrackGroup, 0))
            }
        }
        player.trackSelectionParameters = paramsBuilder.build()
    }

    // Default subtitles: automatically enable English or first available subtitle if present
    LaunchedEffect(exoPlayer, localSubtitles) {
        applyOfflineSubtitleSelection(exoPlayer, selectedOfflineSub)
    }

    DisposableEffect(fileToPlay) {
        offlineActivity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        com.ronbox.ui.player.setPlayerSystemBarsVisible(offlineActivity, false)
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                isOfflineBuffering = (state == androidx.media3.common.Player.STATE_BUFFERING)
                if (state == androidx.media3.common.Player.STATE_READY) {
                    val dur = exoPlayer.duration
                    if (dur > 0) offlineDurationMs = dur
                }
            }
            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                val dur = exoPlayer.duration
                if (dur > 0) offlineDurationMs = dur
            }
            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                applyOfflineSubtitleSelection(exoPlayer, latestSelectedOfflineSub)
            }
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                isOfflinePlaying = playWhenReady
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            try {
                val lastPos = exoPlayer.currentPosition
                val totalDur = exoPlayer.duration
                if (totalDur > 0 && lastPos > 5000L && lastPos < (totalDur - 10000L)) {
                    offlinePrefs.edit().putLong(progressKey, lastPos).apply()
                } else if (totalDur > 0 && lastPos >= (totalDur - 10000L)) {
                    // Cleared if completed/nearly finished
                    offlinePrefs.edit().remove(progressKey).apply()
                }
            } catch (_: Exception) {}
            com.ronbox.service.InternalPlayerNotificationHub.detach(context, exoPlayer)
            exoPlayer.removeListener(listener)
            exoPlayer.release()
            offlineActivity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            com.ronbox.ui.player.setPlayerSystemBarsVisible(offlineActivity, true)
        }
    }

    // Internal Player Media Notification for Offline Downloads
    LaunchedEffect(exoPlayer, displayTitle, offlinePosterFile, nextOfflineEpisodeFile) {
        com.ronbox.service.InternalPlayerNotificationHub.updateMetadata(
            context = context,
            exoPlayer = exoPlayer,
            title = displayTitle,
            subtitle = "Offline Video • RonBox",
            artworkFile = offlinePosterFile,
            isLive = false,
            onPrev = null,
            onNext = nextOfflineEpisodeFile?.let { nextFile -> ({ activeFileToPlay = nextFile }) },
            onStop = {
                offlineActivity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                com.ronbox.ui.player.setPlayerSystemBarsVisible(offlineActivity, true)
                onDismiss()
            }
        )
    }

    // Keep orientation strictly locked to horizontal landscape & keep system bars hidden
    LaunchedEffect(Unit) {
        if (offlineActivity != null) {
            offlineActivity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            com.ronbox.ui.player.setPlayerSystemBarsVisible(offlineActivity, false)
        }
    }

    // Progress ticker & auto-save playback position
    LaunchedEffect(isOfflinePlaying) {
        if (isOfflinePlaying) {
            var tickerCounter = 0
            while (true) {
                if (!isOfflineSeeking && System.currentTimeMillis() - lastOfflineSeekFinishedTime > 1200L) {
                    val pos = exoPlayer.currentPosition
                    val dur = exoPlayer.duration
                    if (dur > 0) {
                        currentOfflineProgressMs = pos
                        offlineDurationMs = dur
                        // Save progress every 5 seconds
                        tickerCounter++
                        if (tickerCounter % 5 == 0 && pos > 5000L && pos < (dur - 10000L)) {
                            offlinePrefs.edit().putLong(progressKey, pos).apply()
                        }
                    }
                }
                delay(1000)
            }
        }
    }

    // Auto-hide controller (respects global auto-hide timeout)
    LaunchedEffect(isOfflineControllerVisible, isOfflinePlaying, isOfflineSeeking, isOfflineScreenLocked, offlineGlobalPrefs.playerAutoHideSeconds) {
        val hideSec = offlineGlobalPrefs.playerAutoHideSeconds
        if (isOfflineControllerVisible && isOfflineScreenLocked) {
            delay(3200L)
            isOfflineControllerVisible = false
        } else if (isOfflineControllerVisible && isOfflinePlaying && !isOfflineSeeking && hideSec > 0) {
            delay(hideSec * 1000L)
            isOfflineControllerVisible = false
        }
    }

    // Reset gesture animation
    LaunchedEffect(offlineGestureTrigger) {
        if (offlineGestureTrigger > 0L) {
            delay(1050)
            offlineDoubleTapSide = null
            offlineDoubleTapText = null
            offlineDoubleTapCumulativeSec = 0
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black).clipToBounds()) {
        androidx.compose.ui.viewinterop.AndroidView(
            factory = { ctx ->
                val view = android.view.LayoutInflater.from(ctx).inflate(com.ronbox.R.layout.texture_player_view, null) as androidx.media3.ui.PlayerView
                offlinePlayerViewRef = view
                view.keepScreenOn = true
                view.isHapticFeedbackEnabled = false
                view.isSoundEffectsEnabled = false
                view.useController = false
                view.resizeMode = offlineResizeMode
                view.apply {
                    subtitleView?.setViewType(androidx.media3.ui.SubtitleView.VIEW_TYPE_CANVAS)
                    val cleanStyle = androidx.media3.ui.CaptionStyleCompat(
                        android.graphics.Color.WHITE,
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT,
                        androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                        android.graphics.Color.BLACK,
                        null
                    )
                    subtitleView?.setStyle(cleanStyle)
                    player = exoPlayer
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = offlineZoomScale
                    scaleY = offlineZoomScale
                    translationX = offlinePanX
                    translationY = offlinePanY
                }
        )

        if (isOfflineNightMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.35f))
            )
        }

        // Universal Gestures Layer (Single tap UI, Double-tap + chain ±10s, Horizontal seek, Vertical brightness/volume, Long-press 2x + horizontal speed slide)
        val offlineDensity = androidx.compose.ui.platform.LocalDensity.current
        val offlineSpeedStepPx = with(offlineDensity) { 38.dp.toPx() }

        fun performOfflineSeekStep(side: String) {
            val isRewind = side == "left"
            val current = exoPlayer.currentPosition
            val dur = exoPlayer.duration
            val stepSec = offlineGlobalPrefs.playerDoubleTapSeekSec.coerceIn(5, 60)
            val stepMs = stepSec * 1000L
            val target = if (isRewind) {
                (current - stepMs).coerceAtLeast(0L)
            } else {
                if (dur > 0L) (current + stepMs).coerceAtMost(dur) else current + stepMs
            }
            exoPlayer.seekTo(target)
            val now = System.currentTimeMillis()
            val shouldContinue = offlineDoubleTapSide == side &&
                (now - offlineLastSeekChainTapMs) <= 1000L
            offlineDoubleTapCumulativeSec = if (shouldContinue) offlineDoubleTapCumulativeSec + stepSec else stepSec
            offlineDoubleTapSide = side
            offlineDoubleTapText = if (isRewind) "-${offlineDoubleTapCumulativeSec}s" else "+${offlineDoubleTapCumulativeSec}s"
            offlineLastSeekChainTapMs = now
            offlineGestureTrigger = now
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .ronBoxPlayerGestures(
                    enabled = !isOfflineScreenLocked,
                    stepPxPerHalfSpeed = offlineSpeedStepPx,
                    horizontalSeekEnabled = offlineGlobalPrefs.playerHorizontalSeekEnabled,
                    verticalGesturesEnabled = offlineGlobalPrefs.playerVerticalGesturesEnabled,
                    longPressSpeedEnabled = offlineGlobalPrefs.playerLongPressSpeedEnabled,
                    longPressBaseSpeed = offlineGlobalPrefs.playerLongPressDefaultSpeed,
                    isActiveSeekChain = { side ->
                        offlineDoubleTapSide == side &&
                            (System.currentTimeMillis() - offlineLastSeekChainTapMs) <= 1000L
                    },
                    onSingleTap = {
                        isOfflineControllerVisible = !isOfflineControllerVisible
                    },
                    onDoubleTap = { side ->
                        when (side) {
                            "left", "right" -> performOfflineSeekStep(side)
                            else -> {
                                if (exoPlayer.isPlaying) {
                                    exoPlayer.pause()
                                    isOfflinePlaying = false
                                    offlineDoubleTapSide = "center"
                                    offlineDoubleTapText = "PAUSE"
                                } else {
                                    exoPlayer.play()
                                    isOfflinePlaying = true
                                    offlineDoubleTapSide = "center"
                                    offlineDoubleTapText = "PLAY"
                                }
                                offlineDoubleTapCumulativeSec = 0
                                offlineLastSeekChainTapMs = 0L
                                offlineGestureTrigger = System.currentTimeMillis()
                            }
                        }
                    },
                    onSeekChainExtend = { side ->
                        performOfflineSeekStep(side)
                    },
                    onHorizontalSeekStart = {
                        val start = exoPlayer.currentPosition.coerceAtLeast(0L)
                        offlineHorizontalScrubStartMs = start
                        offlineHorizontalScrubTargetMs = start
                        offlineHorizontalScrubDeltaMs = 0L
                        offlineLastHorizontalLiveSeekMs = 0L
                        isOfflineHorizontalScrubbing = true
                    },
                    onHorizontalSeekDrag = { totalDxPx, viewWidthPx ->
                        val dur = exoPlayer.duration.coerceAtLeast(0L)
                        val fixedRange = offlineGlobalPrefs.playerHorizontalSeekRangeSec
                        val rangeMs = if (fixedRange > 0) {
                            fixedRange * 1000f
                        } else if (dur > 0L) {
                            (dur * 0.14f).coerceIn(60_000f, 180_000f)
                        } else {
                            90_000f
                        }
                        val deltaMs = ((totalDxPx / viewWidthPx) * rangeMs).toLong()
                        val target = if (dur > 0L) {
                            (offlineHorizontalScrubStartMs + deltaMs).coerceIn(0L, dur)
                        } else {
                            (offlineHorizontalScrubStartMs + deltaMs).coerceAtLeast(0L)
                        }
                        offlineHorizontalScrubTargetMs = target
                        offlineHorizontalScrubDeltaMs = target - offlineHorizontalScrubStartMs
                        val now = System.currentTimeMillis()
                        if (now - offlineLastHorizontalLiveSeekMs >= 180L) {
                            offlineLastHorizontalLiveSeekMs = now
                            exoPlayer.seekTo(target)
                        }
                    },
                    onHorizontalSeekEnd = {
                        exoPlayer.seekTo(offlineHorizontalScrubTargetMs)
                        isOfflineHorizontalScrubbing = false
                    },
                    onVerticalDragStart = { isLeft ->
                        if (isLeft) {
                            val activity = context as? android.app.Activity
                            val cur = activity?.window?.attributes?.screenBrightness?.takeIf { it >= 0f }
                                ?: try {
                                    android.provider.Settings.System.getInt(
                                        context.contentResolver,
                                        android.provider.Settings.System.SCREEN_BRIGHTNESS
                                    ) / 255f
                                } catch (_: Exception) { 0.5f }
                            gestureDragInitialBrightness = cur
                            gestureIndicatorType = "brightness"
                            gestureIndicatorValue = (cur * 100).roundToInt()
                        } else {
                            val curVol = audioManager?.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) ?: 0
                            val maxVol = audioManager?.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC) ?: 15
                            val currentGain: Int = try { loudnessEnhancer?.targetGain?.toInt() ?: 0 } catch (_: Exception) { 0 }
                            val initialPct: Int = if (currentGain > 0) {
                                100 + (currentGain / 10).coerceIn(1, 100)
                            } else if (maxVol > 0) {
                                ((curVol.toFloat() / maxVol.toFloat()) * 100f).roundToInt()
                            } else {
                                0
                            }
                            gestureDragInitialVolume = initialPct
                            gestureIndicatorType = "volume"
                            gestureIndicatorValue = initialPct
                        }
                        gestureIndicatorDismissTrigger = System.currentTimeMillis()
                    },
                    onVerticalDragDelta = { isLeft, dragAmount, heightPx ->
                        if (isLeft) {
                            val activity = context as? android.app.Activity
                            val delta = -dragAmount / (heightPx * 0.75f)
                            gestureDragInitialBrightness = (gestureDragInitialBrightness + delta).coerceIn(0.01f, 1.0f)
                            val lp = activity?.window?.attributes
                            if (lp != null) {
                                lp.screenBrightness = gestureDragInitialBrightness
                                activity.window.attributes = lp
                            }
                            gestureIndicatorValue = (gestureDragInitialBrightness * 100).roundToInt()
                        } else {
                            val deltaPct = (-dragAmount / (heightPx * 0.75f)) * 200f
                            gestureDragInitialVolume = (gestureDragInitialVolume + deltaPct.roundToInt()).coerceIn(0, 200)
                            val maxVol = audioManager?.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC) ?: 15
                            if (gestureDragInitialVolume <= 100) {
                                try { loudnessEnhancer?.setTargetGain(0) } catch (_: Exception) {}
                                val targetSysVol = ((gestureDragInitialVolume / 100f) * maxVol).roundToInt()
                                audioManager?.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, targetSysVol, 0)
                            } else {
                                audioManager?.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, maxVol, 0)
                                val boostPct = gestureDragInitialVolume - 100
                                val gainMb = boostPct * 10
                                try {
                                    loudnessEnhancer?.setTargetGain(gainMb)
                                    loudnessEnhancer?.enabled = true
                                } catch (_: Exception) {}
                            }
                            gestureIndicatorValue = gestureDragInitialVolume
                        }
                        gestureIndicatorDismissTrigger = System.currentTimeMillis()
                    },
                    onVerticalDragEnd = {
                        gestureIndicatorDismissTrigger = System.currentTimeMillis()
                    },
                    onLongPressSpeedStart = {
                        if (gestureIndicatorType == null && !isOfflineHorizontalScrubbing && exoPlayer.isPlaying) {
                            offlineSpeedBeforeLongPress = exoPlayer.playbackParameters.speed
                            val holdSpeed = offlineGlobalPrefs.playerLongPressDefaultSpeed
                            offlineLongPressSpeed = holdSpeed
                            exoPlayer.setPlaybackSpeed(holdSpeed)
                            isOfflineLongPressFastForwarding = true
                            true
                        } else {
                            false
                        }
                    },
                    onLongPressSpeedChange = { newSpeed ->
                        offlineLongPressSpeed = newSpeed
                        exoPlayer.setPlaybackSpeed(newSpeed)
                    },
                    onLongPressSpeedEnd = {
                        exoPlayer.setPlaybackSpeed(offlineSpeedBeforeLongPress)
                        isOfflineLongPressFastForwarding = false
                    },
                    onPinchZoomStart = {
                        isOfflinePinchZooming = true
                        isOfflineZoomHudVisible = true
                    },
                    onPinchZoomChange = { zoomChange, panChange, viewW, viewH ->
                        val newScale = (offlineZoomScale * zoomChange).coerceIn(0.5f, 3.0f)
                        offlineZoomScale = newScale
                        if (newScale > 1.01f) {
                            val maxPanX = (viewW * (newScale - 1f)) / 2f
                            val maxPanY = (viewH * (newScale - 1f)) / 2f
                            offlinePanX = (offlinePanX + panChange.x).coerceIn(-maxPanX, maxPanX)
                            offlinePanY = (offlinePanY + panChange.y).coerceIn(-maxPanY, maxPanY)
                        } else {
                            offlinePanX = 0f
                            offlinePanY = 0f
                        }
                        isOfflineZoomHudVisible = true
                    },
                    onPinchZoomEnd = {
                        isOfflinePinchZooming = false
                        if (kotlin.math.abs(offlineZoomScale - 1.0f) <= 0.06f) {
                            offlineZoomScale = 1.0f
                            offlinePanX = 0f
                            offlinePanY = 0f
                        }
                        offlineZoomHudDismissTrigger = System.currentTimeMillis()
                    }
                )
        )

        // Double-Tap Animated Feedback Badges
        androidx.compose.animation.AnimatedVisibility(
            visible = offlineDoubleTapSide != null,
            enter = fadeIn(tween(150)) + scaleIn(tween(150)),
            exit = fadeOut(tween(250)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                when (offlineDoubleTapSide) {
                    "left" -> {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(0.38f)
                                .align(Alignment.CenterStart)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color.White.copy(alpha = 0.22f), Color.Transparent)
                                )
                            ),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Filled.Replay10, contentDescription = "Rewind", tint = Color.White, modifier = Modifier.size(24.dp))
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(text = offlineDoubleTapText ?: "-10s", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    "right" -> {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(0.38f)
                                .align(Alignment.CenterEnd)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color.Transparent, Color.White.copy(alpha = 0.16f))
                                )
                            ),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Filled.Forward10, contentDescription = "Forward", tint = Color.White, modifier = Modifier.size(24.dp))
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(text = offlineDoubleTapText ?: "+10s", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    "center" -> {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .align(Alignment.Center)
                                .background(Color.Black.copy(alpha = 0.68f), shape = RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                if (isOfflinePlaying) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                                contentDescription = "Play/Pause",
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }
            }
        }

        // Horizontal Scrub-Seek Center HUD Overlay
        com.ronbox.ui.player.HorizontalSeekHud(
            visible = isOfflineHorizontalScrubbing,
            deltaMs = offlineHorizontalScrubDeltaMs,
            targetPosMs = offlineHorizontalScrubTargetMs,
            durationMs = exoPlayer.duration.coerceAtLeast(0L),
            modifier = Modifier.align(Alignment.Center)
        )

        // Long-Press Speed HUD Pill Overlay (2.0x + horizontal slide 0.5x..4.0x)
        com.ronbox.ui.player.LongPressSpeedHud(
            visible = isOfflineLongPressFastForwarding,
            speed = offlineLongPressSpeed,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 24.dp)
        )

        // Swipe Gesture HUD Overlay (Compact top pill: Volume 0-200% & Brightness 0-100%)
        GestureIndicatorHud(
            gestureIndicatorType = gestureIndicatorType,
            gestureIndicatorValue = gestureIndicatorValue,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 28.dp)
        )

        // Two-Finger Pinch Zoom / Mode HUD Overlay (Fit, Crop, Stretch, Custom)
        com.ronbox.ui.player.PlayerZoomHud(
            visible = isOfflineZoomHudVisible,
            zoomMode = com.ronbox.ui.player.PlayerZoomMode.fromResizeMode(offlineResizeMode, offlineZoomScale),
            zoomScale = offlineZoomScale,
            modifier = Modifier.align(Alignment.Center)
        )

        // Custom Playback Controller Overlay (matching normal player)
        androidx.compose.animation.AnimatedVisibility(
            visible = isOfflineControllerVisible && !isOfflineInPip,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            if (isOfflineScreenLocked) {
                // Locked Fullscreen Mode: tiny pill inside 48.dp touch target
                Box(modifier = Modifier.fillMaxSize()) {
                    IconButton(
                        onClick = {
                            isOfflineScreenLocked = false
                            isOfflineControllerVisible = true
                        },
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 14.dp)
                            .testTag("offline_player_unlock_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.70f))
                                .border(0.75.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = "Unlock Screen",
                                tint = Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            } else {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Top Bar: Back, Title, Night Mode, Screen Lock, HW Decoder, Settings
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopStart)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color.Black.copy(alpha = 0.8f), Color.Transparent)
                                )
                            )
                            .statusBarsPadding()
                            .clickable(enabled = false) {}
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f, fill = false)
                        ) {
                            IconButton(onClick = {
                                offlineActivity?.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                                com.ronbox.ui.player.setPlayerSystemBarsVisible(offlineActivity, true)
                                onDismiss()
                            }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close Player", tint = Color.White)
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = displayTitle,
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // Night Mode Eye Protection Filter
                            IconButton(onClick = { isOfflineNightMode = !isOfflineNightMode }) {
                                Icon(
                                    imageVector = if (isOfflineNightMode) Icons.Filled.Brightness2 else Icons.Outlined.Brightness2,
                                    contentDescription = "Night Mode",
                                    tint = if (isOfflineNightMode) Color(0xFFFBBF24) else Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }

                            // Lock Screen Controls
                            IconButton(onClick = { isOfflineScreenLocked = true }) {
                                Icon(
                                    imageVector = Icons.Filled.LockOpen,
                                    contentDescription = "Lock Screen",
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }

                            // Hardware / Software Decoder Mode Toggle
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = 6.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color.White.copy(alpha = 0.15f))
                                    .clickable { isOfflineHardwareDecoder = !isOfflineHardwareDecoder }
                                    .padding(horizontal = 6.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = if (isOfflineHardwareDecoder) "HW" else "SW",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    // Center Buffering Spinner
                    if (isOfflineBuffering) {
                        CircularProgressIndicator(
                            color = CinematicRed,
                            modifier = Modifier.align(Alignment.Center).size(48.dp)
                        )
                    }

                    // Floating "Next Episode" Button in the last 5 minutes (300,000ms) for downloaded videos
                    val offlineRemainingMs = offlineDurationMs - currentOfflineProgressMs
                    if (nextOfflineEpisodeFile != null && offlineDurationMs > 0 && offlineRemainingMs in 1L..300_000L) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 24.dp, bottom = 96.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(Color.Black.copy(alpha = 0.85f))
                                .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(24.dp))
                                .clickable {
                                    activeFileToPlay = nextOfflineEpisodeFile
                                }
                                .padding(horizontal = 18.dp, vertical = 10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Next Episode",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.Filled.SkipNext,
                                    contentDescription = "Next Episode",
                                    tint = CinematicRed,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    // Bottom Controls: Floating Seek Preview + Timeline + Quick Actions Row
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomStart)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                                )
                            )
                            .navigationBarsPadding()
                            .clickable(enabled = false) {}
                    ) {
                        // Floating Seek Preview Popup
                        androidx.compose.animation.AnimatedVisibility(
                            visible = isOfflineSeeking,
                            enter = fadeIn(tween(120)) + scaleIn(tween(120)),
                            exit = fadeOut(tween(120))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.Bottom
                            ) {
                                Spacer(modifier = Modifier.size(32.dp))
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(horizontal = 8.dp)
                                ) {
                                    SeekPreviewPopup(
                                        seekMs = offlineSeekPositionMs,
                                        fraction = offlineSeekFraction,
                                        previewSource = fileToPlay
                                    )
                                }
                                Spacer(modifier = Modifier.width(120.dp))
                            }
                        }

                        // Play/Pause + Time Progress Row (Matching main PlayerScreen)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = {
                                    if (exoPlayer.isPlaying) {
                                        exoPlayer.pause()
                                        isOfflinePlaying = false
                                    } else {
                                        exoPlayer.play()
                                        isOfflinePlaying = true
                                    }
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = if (isOfflinePlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = "Play/Pause",
                                    tint = Color.White,
                                    modifier = Modifier.size(26.dp)
                                )
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            Text(
                                text = formatTime(if (isOfflineSeeking) offlineSeekPositionMs else currentOfflineProgressMs),
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )

                            VideoProgressBar(
                                currentPositionMs = if (isOfflineSeeking) offlineSeekPositionMs else currentOfflineProgressMs,
                                durationMs = offlineDurationMs,
                                onSeek = { offlineSeekPositionMs = it },
                                onSeekFinished = { targetMs ->
                                    lastOfflineSeekFinishedTime = System.currentTimeMillis()
                                    currentOfflineProgressMs = targetMs
                                    exoPlayer.seekTo(targetMs)
                                },
                                onSeekingChanged = { seeking, ms, frac ->
                                    isOfflineSeeking = seeking
                                    if (seeking) {
                                        isOfflineControllerVisible = true
                                    }
                                    offlineSeekPositionMs = ms
                                    offlineSeekFraction = frac
                                },
                                enabled = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 12.dp)
                            )

                            Text(
                                text = formatTime(offlineDurationMs),
                                color = Color.White.copy(alpha = 0.8f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        // Fullscreen Quick Actions Row (Subtitle, Speed, Aspect Ratio, PIP)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            // 1. Subtitle
                            val subLabel = selectedOfflineSub?.second?.take(8) ?: "Off"
                            FullscreenQuickActionButton(
                                icon = Icons.Filled.Subtitles,
                                label = subLabel,
                                onClick = { activeOfflineSheet = "subtitle" }
                            )

                            // 2. Playback Speed
                            val currentSpeed = exoPlayer.playbackParameters.speed
                            val speedLabel = if (currentSpeed == 1.0f) "1.0x" else "${currentSpeed}x"
                            FullscreenQuickActionButton(
                                icon = Icons.Filled.Speed,
                                label = speedLabel,
                                onClick = { activeOfflineSheet = "speed" }
                            )

                            // 3. Aspect Ratio / Fit / Crop / Stretch / Custom
                            val offlineZoomMode = com.ronbox.ui.player.PlayerZoomMode.fromResizeMode(offlineResizeMode, offlineZoomScale)
                            val fitText = if (offlineZoomMode == com.ronbox.ui.player.PlayerZoomMode.CUSTOM) {
                                "${(offlineZoomScale * 100f).roundToInt()}%"
                            } else {
                                offlineZoomMode.label
                            }
                            FullscreenQuickActionButton(
                                icon = Icons.Filled.AspectRatio,
                                label = fitText,
                                onClick = {
                                    offlineResizeMode = com.ronbox.ui.player.nextPlayerResizeMode(
                                        currentResizeMode = offlineResizeMode,
                                        isCustomZoom = offlineZoomMode == com.ronbox.ui.player.PlayerZoomMode.CUSTOM
                                    )
                                    offlineZoomScale = 1.0f
                                    offlinePanX = 0f
                                    offlinePanY = 0f
                                    offlinePlayerViewRef?.resizeMode = offlineResizeMode
                                    offlineZoomHudDismissTrigger = System.currentTimeMillis()
                                }
                            )

                            // 4. Picture-In-Picture Mode
                            FullscreenQuickActionButton(
                                icon = Icons.Filled.PictureInPictureAlt,
                                label = "PIP",
                                onClick = {
                                    if (offlineActivity != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                                        offlineActivity.enterPictureInPictureMode(
                                            android.app.PictureInPictureParams.Builder().build()
                                        )
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }

        // Offline Playback Settings Sheet (Subtitles & Playback Speed only)
        if (activeOfflineSheet != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.6f))
                    .clickable { activeOfflineSheet = null }
            ) {
                Card(
                    modifier = Modifier
                        .align(if (isOfflineFullscreen) Alignment.Center else Alignment.BottomCenter)
                        .padding(if (isOfflineFullscreen) 24.dp else 0.dp)
                        .fillMaxWidth(if (isOfflineFullscreen) 0.6f else 1f)
                        .fillMaxHeight(if (isOfflineFullscreen) 0.85f else 0.6f)
                        .clickable(enabled = false) {},
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1E20)),
                    shape = if (isOfflineFullscreen) RoundedCornerShape(16.dp) else RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(if (!isOfflineFullscreen) Modifier.navigationBarsPadding() else Modifier)
                            .padding(20.dp)
                    ) {
                        // Header row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = when (activeOfflineSheet) {
                                    "player_settings" -> "Playback Settings"
                                    "subtitle" -> "Select subtitle"
                                    "speed" -> "Playback speed"
                                    else -> ""
                                },
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFE2E8F0)
                            )
                            IconButton(onClick = { activeOfflineSheet = null }) {
                                Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color(0xFF94A3B8))
                            }
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 12.dp),
                            color = Color.Gray.copy(alpha = 0.2f)
                        )

                        if (activeOfflineSheet == "player_settings") {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                // 1. Subtitles
                                val currentSubText = selectedOfflineSub?.second ?: "Off"
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { activeOfflineSheet = "subtitle" }
                                        .padding(vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Filled.ClosedCaption, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                                        Spacer(modifier = Modifier.width(16.dp))
                                        Text("Subtitles", color = Color.White, fontSize = 14.sp)
                                    }
                                    Text(currentSubText, color = CinematicRed, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                }

                                // 2. Playback Speed
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { activeOfflineSheet = "speed" }
                                        .padding(vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Filled.Speed, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                                        Spacer(modifier = Modifier.width(16.dp))
                                        Text("Playback Speed", color = Color.White, fontSize = 14.sp)
                                    }
                                    Text("${selectedOfflineSpeed}x", color = CinematicRed, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        } else if (activeOfflineSheet == "subtitle") {
                            val subtitleOptions = listOf<Pair<java.io.File?, String>>(Pair(null, "None")) + localSubtitles.map { Pair(it.first, it.second) }
                            val chunked = subtitleOptions.chunked(2)
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth().weight(1f, fill = false)
                            ) {
                                items(chunked.size) { index ->
                                    val rowItems = chunked[index]
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        rowItems.forEach { subItem ->
                                            val isSelected = (subItem.first == selectedOfflineSub?.first)
                                            Button(
                                                onClick = {
                                                    selectedOfflineSub = if (subItem.first == null) null else Pair(subItem.first!!, subItem.second)
                                                    applyOfflineSubtitleSelection(exoPlayer, selectedOfflineSub)
                                                    activeOfflineSheet = null
                                                },
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = if (isSelected) Color(0xFF115E59) else Color(0xFF2D2D30)
                                                ),
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp)
                                            ) {
                                                Text(
                                                    text = subItem.second,
                                                    color = if (isSelected) Color(0xFF2DD4BF) else Color.White,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        if (rowItems.size == 1) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        } else if (activeOfflineSheet == "speed") {
                            Box(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                                com.ronbox.ui.player.UnifiedSpeedSelectorContent(
                                    currentSpeed = selectedOfflineSpeed,
                                    onSpeedChange = { speedVal ->
                                        selectedOfflineSpeed = speedVal
                                        exoPlayer.setPlaybackSpeed(speedVal)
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
fun W2GPartyPlayerBottomView(
    room: com.ronbox.data.model.W2GRoomDetail,
    viewModel: MovieViewModel,
    context: android.content.Context,
    onSyncWithHost: () -> Unit = {}
) {
    var chatMessageInput by remember { mutableStateOf("") }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()

    androidx.compose.runtime.LaunchedEffect(viewModel.w2gMessages.size) {
        if (viewModel.w2gMessages.isNotEmpty()) {
            listState.animateScrollToItem(viewModel.w2gMessages.size - 1)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0F0F12))
    ) {
        // 1. Status Bar directly below video player (matches AniFam official W2G UI)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF141418))
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // [LIVE] badge
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xFF22C55E))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "LIVE",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            if (!viewModel.isHostingW2G && viewModel.isGuestWatchingOnOwn) {
                // "Watching on your own" + [Sync with host] button (matches AniFam official app)
                Text(
                    text = "Watching on your own",
                    color = Color.White.copy(alpha = 0.9f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.weight(1f))

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFFEF4444),
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onSyncWithHost() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Sync with host",
                            tint = Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Sync with host",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            } else {
                // [HOST] or [GUEST] badge
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (viewModel.isHostingW2G) Color(0xFFEF4444) else Color(0xFF3B82F6))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = if (viewModel.isHostingW2G) "HOST" else "GUEST",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                // Playback control description
                Text(
                    text = if (viewModel.isHostingW2G) "You control playback for everyone" else "Playback is synced to the host",
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            // Viewers count
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Group,
                    contentDescription = "Members",
                    tint = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "${room.members ?: 1}",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Host Avatar & Room Code strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Host Avatar with live indicator dot
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(34.dp)) {
                    val hostAvatar = room.host?.fullAvatarUrl ?: ""
                    if (hostAvatar.isNotEmpty()) {
                        AsyncImage(
                            model = hostAvatar,
                            contentDescription = room.host?.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFF27272A), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = (room.host?.name ?: "H").take(1).uppercase(),
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    // Red dot indicator
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(Color(0xFFEF4444), CircleShape)
                            .border(1.5.dp, Color(0xFF0F0F12), CircleShape)
                            .align(Alignment.BottomEnd)
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Text(
                    text = room.host?.name ?: "Host",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            // Room Code with Copy
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF1E1F24))
                    .clickable {
                        val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                        val clip = android.content.ClipData.newPlainText("Room Code", room.public_id)
                        clipboard?.setPrimaryClip(clip)
                        Toast.makeText(context, "Code copied: ${room.public_id}", Toast.LENGTH_SHORT).show()
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "Code: ${room.public_id}",
                    color = Color(0xFFF87171),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.5.sp
                )
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.Filled.ContentCopy,
                    contentDescription = "Copy Code",
                    tint = TextSecondary,
                    modifier = Modifier.size(13.dp)
                )
            }
        }

        HorizontalDivider(color = Color.White.copy(alpha = 0.06f), thickness = 0.8.dp)

        // 2. Chat messages area (taking full vertical height weight(1f))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            if (viewModel.w2gMessages.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 40.dp),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Text(
                        text = "No messages yet. Say hi!",
                        color = Color.White.copy(alpha = 0.45f),
                        fontSize = 13.sp
                    )
                }
            } else {
                androidx.compose.foundation.lazy.LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(viewModel.w2gMessages) { msg ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top
                        ) {
                            val avatar = msg.user?.fullAvatarUrl ?: ""
                            if (avatar.isNotEmpty()) {
                                AsyncImage(
                                    model = avatar,
                                    contentDescription = msg.user?.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .background(Color(0xFFEF4444), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = (msg.user?.name ?: "U").take(1).uppercase(),
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = msg.user?.name ?: "Member",
                                    color = Color.White.copy(alpha = 0.8f),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Surface(
                                    color = Color(0xFF1E1F24),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = msg.body,
                                        color = TextPrimary,
                                        fontSize = 13.sp,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Bottom comment bar (pinned right above phone's back / navigation bar)
        Surface(
            color = Color(0xFF0F0F12),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Pill input box
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(Color(0xFF1E1F24), CircleShape)
                        .border(1.dp, Color.White.copy(alpha = 0.1f), CircleShape)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    androidx.compose.foundation.text.BasicTextField(
                        value = chatMessageInput,
                        onValueChange = {
                            if (it.length <= (room.chat?.max_length ?: 200)) {
                                chatMessageInput = it
                            }
                        },
                        textStyle = androidx.compose.ui.text.TextStyle(
                            color = Color.White,
                            fontSize = 14.sp
                        ),
                        singleLine = true,
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(CinematicRed),
                        modifier = Modifier.fillMaxWidth(),
                        decorationBox = { innerTextField ->
                            if (chatMessageInput.isEmpty()) {
                                Text(
                                    text = if (viewModel.w2gSlowModeRemaining > 0) "Slow mode (${viewModel.w2gSlowModeRemaining}s)..." else "Message",
                                    color = Color.White.copy(alpha = 0.4f),
                                    fontSize = 14.sp
                                )
                            }
                            innerTextField()
                        }
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                // Send Button with red paper plane or slow mode countdown
                val isSendEnabled = chatMessageInput.isNotBlank() && viewModel.w2gSlowModeRemaining == 0
                IconButton(
                    onClick = {
                        val toSend = chatMessageInput.trim()
                        if (toSend.isNotEmpty()) {
                            viewModel.sendW2GMessage(
                                text = toSend,
                                onError = { err -> Toast.makeText(context, err, Toast.LENGTH_SHORT).show() }
                            )
                            chatMessageInput = ""
                        }
                    },
                    enabled = isSendEnabled,
                    modifier = Modifier.size(40.dp)
                ) {
                    if (viewModel.w2gSlowModeRemaining > 0) {
                        Text(
                            text = "${viewModel.w2gSlowModeRemaining}s",
                            color = TextSecondary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send",
                            tint = if (chatMessageInput.isNotBlank()) Color(0xFFEF4444) else Color.White.copy(alpha = 0.25f),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}
