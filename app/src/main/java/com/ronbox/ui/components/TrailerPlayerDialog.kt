package com.ronbox.ui.components

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.ronbox.data.network.TmdbOttService
import com.ronbox.ui.theme.AccentAmber
import com.ronbox.ui.theme.CinematicRed
import com.ronbox.ui.theme.ObsidianCard
import com.ronbox.ui.theme.TextPrimary
import com.ronbox.ui.theme.TextSecondary

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun TrailerPlayerDialog(
    title: String,
    trailer: TmdbOttService.TrailerInfo,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current

    var candidates by remember(trailer) { mutableStateOf(trailer.allDirectCandidates) }
    var candidateIndex by remember(trailer) { mutableIntStateOf(0) }
    var triedYtDirect by remember(trailer) { mutableStateOf(false) }
    var resolvingYtDirect by remember(trailer) { mutableStateOf(false) }
    var forceWebView by remember(trailer) { mutableStateOf(!trailer.hasDirectVideo) }

    val activeCandidate = if (!forceWebView) candidates.getOrNull(candidateIndex) else null

    // If initial direct list is empty (or exhausted) and we have a YouTube key, try InnerTube/Piped native streams once
    LaunchedEffect(forceWebView, candidateIndex, candidates.size, trailer.youtubeKey) {
        if (!forceWebView && activeCandidate == null && trailer.hasYouTube && !triedYtDirect) {
            triedYtDirect = true
            resolvingYtDirect = true
            val ytDirect = runCatching {
                TmdbOttService.resolveYouTubeDirectCandidates(trailer.youtubeKey)
            }.getOrDefault(emptyList())
            resolvingYtDirect = false
            if (ytDirect.isNotEmpty()) {
                candidates = candidates + ytDirect
            } else {
                forceWebView = true
            }
        }
    }

    val sourceBadge = when {
        activeCandidate != null -> activeCandidate.label
        resolvingYtDirect -> "Loading..."
        trailer.hasYouTube -> "YouTube Embed"
        else -> "Unavailable"
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val dialogView = LocalView.current
        SideEffect {
            val window = (dialogView.parent as? DialogWindowProvider)?.window
            window?.addFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED)
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .background(ObsidianCard, RoundedCornerShape(16.dp))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(if (activeCandidate != null) AccentAmber else CinematicRed),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = if (activeCandidate != null) Color.Black else Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${trailer.name} • $sourceBadge",
                        color = TextSecondary,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (candidates.isNotEmpty() && trailer.hasYouTube) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.White.copy(alpha = 0.1f))
                            .clickable {
                                if (forceWebView) {
                                    forceWebView = false
                                    candidateIndex = 0
                                } else {
                                    forceWebView = true
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (forceWebView) "HD" else "YT",
                            color = TextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                val externalUrl = trailer.watchUrl.ifBlank { trailer.imdbUrl.orEmpty() }
                if (externalUrl.isNotBlank()) {
                    IconButton(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(externalUrl))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }.onFailure {
                                Toast.makeText(context, "Unable to open link", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.testTag("trailer_open_youtube_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = "Open trailer externally",
                            tint = Color.White
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("trailer_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close trailer",
                        tint = Color.White
                    )
                }
            }

            // Unclipped 16:9 video container so hardware video surfaces never render black
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                when {
                    activeCandidate != null -> {
                        NativeTrailerExoPlayer(
                            candidate = activeCandidate,
                            onError = {
                                if (candidateIndex + 1 < candidates.size) {
                                    candidateIndex += 1
                                } else if (trailer.hasYouTube && !triedYtDirect) {
                                    candidateIndex = candidates.size // triggers LaunchedEffect InnerTube lookup
                                } else if (trailer.hasYouTube) {
                                    forceWebView = true
                                }
                            }
                        )
                    }
                    resolvingYtDirect -> {
                        CircularProgressIndicator(
                            color = AccentAmber,
                            modifier = Modifier.size(28.dp),
                            strokeWidth = 2.5.dp
                        )
                    }
                    trailer.hasYouTube -> {
                        YouTubeHardwareWebViewPlayer(
                            embedUrl = trailer.embedUrl,
                            onOpenExternal = { url ->
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            }
                        )
                    }
                    else -> {
                        Text(
                            text = "Unable to play trailer in-app.",
                            color = TextSecondary,
                            fontSize = 13.sp
                        )
                    }
                }
            }

            // Footer
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when {
                        activeCandidate != null -> "Playing ${activeCandidate.label} (${candidateIndex + 1}/${candidates.size})."
                        else -> "Using YouTube embed fallback."
                    },
                    color = TextSecondary,
                    fontSize = 10.5.sp,
                    modifier = Modifier.weight(1f)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    trailer.imdbUrl?.let { imdbLink ->
                        TextButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(imdbLink))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }.onFailure {
                                    Toast.makeText(context, "Unable to open IMDb", Toast.LENGTH_SHORT).show()
                                }
                            }
                        ) {
                            Text("IMDb", color = AccentAmber, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                    if (trailer.hasYouTube) {
                        TextButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(trailer.watchUrl))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }.onFailure {
                                    Toast.makeText(context, "Unable to open YouTube", Toast.LENGTH_SHORT).show()
                                }
                            }
                        ) {
                            Text("YouTube", color = CinematicRed, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun NativeTrailerExoPlayer(
    candidate: TmdbOttService.DirectTrailerCandidate,
    onError: () -> Unit
) {
    val context = LocalContext.current
    var isBuffering by remember(candidate.url) { mutableStateOf(true) }

    val exoPlayer = remember(candidate.url) {
        val ua = candidate.headers["User-Agent"]
            ?: "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        val extraHeaders = candidate.headers.filterKeys { !it.equals("User-Agent", ignoreCase = true) }
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(ua)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
            .apply {
                if (extraHeaders.isNotEmpty()) {
                    setDefaultRequestProperties(extraHeaders)
                }
            }

        val mediaSourceFactory = DefaultMediaSourceFactory(httpFactory)
        val itemBuilder = MediaItem.Builder().setUri(candidate.url)
        val mime = when {
            candidate.mimeType?.contains("mpegurl", ignoreCase = true) == true ||
                candidate.url.contains(".m3u8", ignoreCase = true) -> MimeTypes.APPLICATION_M3U8
            candidate.mimeType?.contains("mp4", ignoreCase = true) == true ||
                candidate.url.contains(".mp4", ignoreCase = true) -> MimeTypes.VIDEO_MP4
            else -> candidate.mimeType
        }
        if (!mime.isNullOrBlank()) {
            itemBuilder.setMimeType(mime)
        }

        ExoPlayer.Builder(context)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()
            .apply {
                setMediaItem(itemBuilder.build())
                playWhenReady = true
                prepare()
            }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING || playbackState == Player.STATE_IDLE
            }

            override fun onPlayerError(error: PlaybackException) {
                onError()
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = true
                    keepScreenOn = true
                    setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            modifier = Modifier.fillMaxSize()
        )
        if (isBuffering) {
            CircularProgressIndicator(
                color = AccentAmber,
                modifier = Modifier.align(Alignment.Center)
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun YouTubeHardwareWebViewPlayer(
    embedUrl: String,
    onOpenExternal: (String) -> Unit
) {
    val context = LocalContext.current
    var customView by remember { mutableStateOf<View?>(null) }
    var customViewCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }

    val webView = remember(embedUrl) {
        WebView(context).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            runCatching {
                val cm = CookieManager.getInstance()
                cm.setAcceptCookie(true)
                cm.setAcceptThirdPartyCookies(this, true)
            }
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                mediaPlaybackRequiresUserGesture = false
                loadWithOverviewMode = true
                useWideViewPort = true
                mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                javaScriptCanOpenWindowsAutomatically = true
                allowContentAccess = true
                cacheMode = WebSettings.LOAD_DEFAULT
                userAgentString = "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
            }
            webChromeClient = object : WebChromeClient() {
                override fun getDefaultVideoPoster(): Bitmap =
                    Bitmap.createBitmap(1, 1, Bitmap.Config.RGB_565)

                override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                    customView = view
                    customViewCallback = callback
                }

                override fun onHideCustomView() {
                    customViewCallback?.onCustomViewHidden()
                    customView = null
                    customViewCallback = null
                }
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val uri = request?.url ?: return false
                    val host = uri.host?.lowercase().orEmpty()
                    if (
                        host.contains("youtube.com") ||
                        host.contains("youtube-nocookie.com") ||
                        host.contains("googlevideo.com") ||
                        host.contains("ytimg.com") ||
                        host.contains("gstatic.com") ||
                        host.contains("ronbox.app")
                    ) {
                        return false
                    }
                    onOpenExternal(uri.toString())
                    return true
                }
            }
            val html = """
                <!DOCTYPE html>
                <html>
                <head>
                    <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
                    <meta name="referrer" content="strict-origin-when-cross-origin">
                    <style>
                        * { margin:0; padding:0; box-sizing:border-box; }
                        html, body { width:100%; height:100%; background:#000; overflow:hidden; }
                        iframe { width:100%; height:100%; border:0; display:block; background:#000; }
                    </style>
                </head>
                <body>
                    <iframe
                        src="$embedUrl"
                        referrerpolicy="strict-origin-when-cross-origin"
                        allow="autoplay; encrypted-media; picture-in-picture; fullscreen; accelerometer; gyroscope"
                        allowfullscreen>
                    </iframe>
                </body>
                </html>
            """.trimIndent()
            // Use app domain as baseUrl (NOT youtube.com) to avoid YouTube Error 153 embed rejection
            loadDataWithBaseURL("https://ronbox.app/", html, "text/html", "UTF-8", null)
        }
    }

    DisposableEffect(webView) {
        onDispose {
            runCatching {
                customViewCallback?.onCustomViewHidden()
                webView.loadUrl("about:blank")
                webView.stopLoading()
                webView.onPause()
                webView.destroy()
            }
        }
    }

    if (customView != null) {
        AndroidView(
            factory = { customView!! },
            modifier = Modifier.fillMaxSize()
        )
    } else {
        AndroidView(
            factory = { webView },
            modifier = Modifier.fillMaxSize()
        )
    }
}
