package com.ronbox.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.os.IBinder
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaStyleNotificationHelper
import coil.Coil
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.ronbox.MainActivity
import com.ronbox.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Shared in-process hub that connects whichever internal video player is active
 * (Online PlayerScreen, OfflinePlayerScreen, or LiveTvScreen) to
 * [VideoPlaybackNotificationService].
 */
object InternalPlayerNotificationHub {

    @Volatile
    var player: ExoPlayer? = null
        private set

    @Volatile
    var title: String = "RonBox"
        private set

    @Volatile
    var subtitle: String = "Playing"
        private set

    @Volatile
    var artworkUrl: String? = null
        private set

    @Volatile
    var artworkFile: File? = null
        private set

    @Volatile
    var isLive: Boolean = false
        private set

    @Volatile
    var onPrev: (() -> Unit)? = null
        private set

    @Volatile
    var onNext: (() -> Unit)? = null
        private set

    @Volatile
    var onStop: (() -> Unit)? = null
        private set

    @Volatile
    private var changeListener: (() -> Unit)? = null

    fun setOnChangeListener(listener: (() -> Unit)?) {
        changeListener = listener
    }

    fun attach(
        context: Context,
        exoPlayer: ExoPlayer,
        title: String,
        subtitle: String = "Playing",
        artworkUrl: String? = null,
        artworkFile: File? = null,
        isLive: Boolean = false,
        onPrev: (() -> Unit)? = null,
        onNext: (() -> Unit)? = null,
        onStop: (() -> Unit)? = null
    ) {
        this.player = exoPlayer
        this.title = title.ifBlank { "RonBox" }
        this.subtitle = subtitle.ifBlank { if (isLive) "Live TV" else "Playing" }
        this.artworkUrl = artworkUrl?.takeIf { it.isNotBlank() }
        this.artworkFile = artworkFile?.takeIf { it.exists() && it.length() > 0L }
        this.isLive = isLive
        this.onPrev = onPrev
        this.onNext = onNext
        this.onStop = onStop

        VideoPlaybackNotificationService.startOrUpdate(context.applicationContext)
        changeListener?.invoke()
    }

    fun updateMetadata(
        context: Context,
        exoPlayer: ExoPlayer,
        title: String,
        subtitle: String = "Playing",
        artworkUrl: String? = null,
        artworkFile: File? = null,
        isLive: Boolean = false,
        onPrev: (() -> Unit)? = null,
        onNext: (() -> Unit)? = null,
        onStop: (() -> Unit)? = null
    ) {
        if (this.player !== exoPlayer) {
            attach(context, exoPlayer, title, subtitle, artworkUrl, artworkFile, isLive, onPrev, onNext, onStop)
            return
        }
        this.title = title.ifBlank { "RonBox" }
        this.subtitle = subtitle.ifBlank { if (isLive) "Live TV" else "Playing" }
        this.artworkUrl = artworkUrl?.takeIf { it.isNotBlank() }
        this.artworkFile = artworkFile?.takeIf { it.exists() && it.length() > 0L }
        this.isLive = isLive
        this.onPrev = onPrev
        this.onNext = onNext
        this.onStop = onStop
        changeListener?.invoke()
        VideoPlaybackNotificationService.refresh(context.applicationContext)
    }

    /**
     * Detaches only if [exoPlayer] is still the active player, so closing a previous
     * screen never tears down a newly opened player's notification.
     */
    fun detach(context: Context, exoPlayer: ExoPlayer) {
        if (this.player !== exoPlayer) return
        clearAndStop(context)
    }

    fun clearAndStop(context: Context) {
        player = null
        title = "RonBox"
        subtitle = "Playing"
        artworkUrl = null
        artworkFile = null
        isLive = false
        onPrev = null
        onNext = null
        onStop = null
        changeListener?.invoke()
        VideoPlaybackNotificationService.stop(context.applicationContext)
    }
}

@androidx.compose.runtime.Composable
fun InternalVideoNotificationEffect(
    context: Context,
    exoPlayer: ExoPlayer,
    title: String,
    subtitle: String,
    artworkUrl: String? = null,
    artworkFile: File? = null,
    isLive: Boolean = false,
    onPrev: (() -> Unit)? = null,
    onNext: (() -> Unit)? = null,
    onStop: (() -> Unit)? = null
) {
    androidx.compose.runtime.LaunchedEffect(exoPlayer, title, subtitle, artworkUrl, artworkFile, isLive, onPrev != null, onNext != null) {
        InternalPlayerNotificationHub.updateMetadata(
            context = context,
            exoPlayer = exoPlayer,
            title = title,
            subtitle = subtitle,
            artworkUrl = artworkUrl,
            artworkFile = artworkFile,
            isLive = isLive,
            onPrev = onPrev,
            onNext = onNext,
            onStop = onStop
        )
    }
}

/**
 * Foreground media notification service for RonBox's internal video players
 * (Online Movies/Series/Anime, Offline Downloads, and Live TV).
 * Provides system MediaStyle controls: Prev/-10s, Play/Pause, Next/+10s, and Stop/Close.
 */
@OptIn(UnstableApi::class)
class VideoPlaybackNotificationService : Service() {

    private var mediaSession: MediaSession? = null
    private var attachedPlayer: ExoPlayer? = null
    private var playerListener: Player.Listener? = null
    private var cachedArtworkKey: String? = null
    private var cachedArtwork: Bitmap? = null
    private var artworkJob: Job? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    companion object {
        private const val CHANNEL_ID = "ronbox_video_playback"
        private const val NOTIFICATION_ID = 4201
        private const val SESSION_ID = "ronbox_internal_video"

        const val ACTION_UPDATE = "com.ronbox.action.VIDEO_NOTIF_UPDATE"
        const val ACTION_TOGGLE_PLAY = "com.ronbox.action.VIDEO_NOTIF_TOGGLE_PLAY"
        const val ACTION_PREV_OR_REWIND = "com.ronbox.action.VIDEO_NOTIF_PREV_OR_REWIND"
        const val ACTION_NEXT_OR_FORWARD = "com.ronbox.action.VIDEO_NOTIF_NEXT_OR_FORWARD"
        const val ACTION_STOP = "com.ronbox.action.VIDEO_NOTIF_STOP"

        private fun canPostNotifications(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        }

        fun startOrUpdate(context: Context) {
            if (!canPostNotifications(context)) return
            val intent = Intent(context, VideoPlaybackNotificationService::class.java).apply {
                action = ACTION_UPDATE
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (_: Throwable) {}
        }

        fun refresh(context: Context) {
            if (!canPostNotifications(context)) return
            val intent = Intent(context, VideoPlaybackNotificationService::class.java).apply {
                action = ACTION_UPDATE
            }
            try {
                context.startService(intent)
            } catch (_: Throwable) {}
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, VideoPlaybackNotificationService::class.java))
            } catch (_: Throwable) {}
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        InternalPlayerNotificationHub.setOnChangeListener {
            serviceScope.launch {
                syncPlayerBinding()
                loadArtworkIfNeeded()
                updateNotification()
            }
        }
        syncPlayerBinding()
        startForegroundCompat(buildNotification())
        loadArtworkIfNeeded()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                val stopCb = InternalPlayerNotificationHub.onStop
                val activePlayer = InternalPlayerNotificationHub.player
                try {
                    activePlayer?.pause()
                } catch (_: Throwable) {}
                stopCb?.invoke()
                InternalPlayerNotificationHub.clearAndStop(this)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_PLAY -> {
                val p = InternalPlayerNotificationHub.player
                if (p != null) {
                    try {
                        if (p.isPlaying || p.playWhenReady) {
                            p.pause()
                        } else {
                            p.play()
                        }
                    } catch (_: Throwable) {}
                    updateNotification()
                }
                return START_NOT_STICKY
            }
            ACTION_PREV_OR_REWIND -> {
                handlePrevOrRewind()
                updateNotification()
                return START_NOT_STICKY
            }
            ACTION_NEXT_OR_FORWARD -> {
                handleNextOrForward()
                updateNotification()
                return START_NOT_STICKY
            }
        }

        if (InternalPlayerNotificationHub.player == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        syncPlayerBinding()
        loadArtworkIfNeeded()
        updateNotification()
        return START_NOT_STICKY
    }

    private fun handlePrevOrRewind() {
        val prevCb = InternalPlayerNotificationHub.onPrev
        if (prevCb != null) {
            prevCb.invoke()
            return
        }
        val p = InternalPlayerNotificationHub.player ?: return
        try {
            val target = (p.currentPosition - 10_000L).coerceAtLeast(0L)
            p.seekTo(target)
        } catch (_: Throwable) {}
    }

    private fun handleNextOrForward() {
        val nextCb = InternalPlayerNotificationHub.onNext
        if (nextCb != null) {
            nextCb.invoke()
            return
        }
        val p = InternalPlayerNotificationHub.player ?: return
        try {
            val dur = p.duration
            val target = if (dur > 0L) {
                (p.currentPosition + 10_000L).coerceAtMost(dur)
            } else {
                p.currentPosition + 10_000L
            }
            p.seekTo(target)
        } catch (_: Throwable) {}
    }

    private fun syncPlayerBinding() {
        val current = InternalPlayerNotificationHub.player
        if (current === attachedPlayer && mediaSession != null) return

        // Tear down old binding cleanly
        playerListener?.let { listener ->
            try {
                attachedPlayer?.removeListener(listener)
            } catch (_: Throwable) {}
        }
        playerListener = null
        try {
            mediaSession?.release()
        } catch (_: Throwable) {}
        mediaSession = null
        attachedPlayer = current

        if (current == null) return

        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updateNotification()
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                updateNotification()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                updateNotification()
            }
        }
        current.addListener(listener)
        playerListener = listener

        val forwardingPlayer = object : ForwardingPlayer(current) {
            override fun getAvailableCommands(): Player.Commands {
                return super.getAvailableCommands().buildUpon()
                    .add(COMMAND_PLAY_PAUSE)
                    .add(COMMAND_SEEK_TO_PREVIOUS)
                    .add(COMMAND_SEEK_TO_NEXT)
                    .add(COMMAND_SEEK_BACK)
                    .add(COMMAND_SEEK_FORWARD)
                    .build()
            }

            override fun isCommandAvailable(command: Int): Boolean {
                return when (command) {
                    COMMAND_PLAY_PAUSE,
                    COMMAND_SEEK_TO_PREVIOUS,
                    COMMAND_SEEK_TO_NEXT,
                    COMMAND_SEEK_BACK,
                    COMMAND_SEEK_FORWARD -> true
                    else -> super.isCommandAvailable(command)
                }
            }

            override fun getMediaMetadata(): MediaMetadata {
                return super.getMediaMetadata().buildUpon()
                    .setTitle(InternalPlayerNotificationHub.title)
                    .setArtist(InternalPlayerNotificationHub.subtitle)
                    .build()
            }

            override fun hasNextMediaItem(): Boolean =
                InternalPlayerNotificationHub.onNext != null || super.hasNextMediaItem()

            override fun hasPreviousMediaItem(): Boolean =
                InternalPlayerNotificationHub.onPrev != null || super.hasPreviousMediaItem()

            override fun seekToPrevious() = handlePrevOrRewind()

            override fun seekToPreviousMediaItem() = handlePrevOrRewind()

            override fun seekToNext() = handleNextOrForward()

            override fun seekToNextMediaItem() = handleNextOrForward()

            override fun seekBack() {
                val target = (currentPosition - 10_000L).coerceAtLeast(0L)
                seekTo(target)
            }

            override fun seekForward() {
                val dur = duration
                val target = if (dur > 0L) (currentPosition + 10_000L).coerceAtMost(dur) else currentPosition + 10_000L
                seekTo(target)
            }
        }

        val openAppIntent = PendingIntent.getActivity(
            this,
            200,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        mediaSession = try {
            MediaSession.Builder(this, forwardingPlayer)
                .setId(SESSION_ID)
                .setSessionActivity(openAppIntent)
                .build()
        } catch (_: Throwable) {
            null
        }
    }

    private fun loadArtworkIfNeeded() {
        val url = InternalPlayerNotificationHub.artworkUrl
        val file = InternalPlayerNotificationHub.artworkFile
        val key = file?.absolutePath ?: url ?: ""
        if (key.isBlank()) {
            cachedArtworkKey = null
            cachedArtwork = null
            return
        }
        if (key == cachedArtworkKey && cachedArtwork != null) return

        artworkJob?.cancel()
        artworkJob = serviceScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                try {
                    when {
                        file != null && file.exists() -> BitmapFactory.decodeFile(file.absolutePath)
                        !url.isNullOrBlank() -> {
                            val req = ImageRequest.Builder(this@VideoPlaybackNotificationService)
                                .data(url)
                                .size(256, 256)
                                .allowHardware(false)
                                .build()
                            val result = Coil.imageLoader(this@VideoPlaybackNotificationService).execute(req)
                            (result as? SuccessResult)?.drawable?.let { (it as? BitmapDrawable)?.bitmap }
                        }
                        else -> null
                    }
                } catch (_: Throwable) {
                    null
                }
            }
            if (bitmap != null) {
                cachedArtworkKey = key
                cachedArtwork = bitmap
                updateNotification()
            }
        }
    }

    private fun actionPendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, VideoPlaybackNotificationService::class.java).apply {
            this.action = action
        }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildNotification(): Notification {
        val p = InternalPlayerNotificationHub.player
        val isPlaying = try {
            p?.isPlaying == true || p?.playWhenReady == true
        } catch (_: Throwable) {
            false
        }
        val hasPrev = InternalPlayerNotificationHub.onPrev != null
        val hasNext = InternalPlayerNotificationHub.onNext != null

        val prevIcon = if (hasPrev) R.drawable.ic_overlay_prev else R.drawable.ic_notif_rewind_10
        val prevLabel = if (hasPrev) "Previous" else "Rewind 10s"
        val nextIcon = if (hasNext) R.drawable.ic_overlay_next else R.drawable.ic_notif_forward_10
        val nextLabel = if (hasNext) "Next" else "Forward 10s"
        val playPauseIcon = if (isPlaying) R.drawable.ic_notif_pause else R.drawable.ic_notif_play
        val playPauseLabel = if (isPlaying) "Pause" else "Play"

        val openAppPi = PendingIntent.getActivity(
            this,
            200,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(InternalPlayerNotificationHub.title)
            .setContentText(InternalPlayerNotificationHub.subtitle)
            .setContentIntent(openAppPi)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setOngoing(isPlaying)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .addAction(prevIcon, prevLabel, actionPendingIntent(ACTION_PREV_OR_REWIND, 201))
            .addAction(playPauseIcon, playPauseLabel, actionPendingIntent(ACTION_TOGGLE_PLAY, 202))
            .addAction(nextIcon, nextLabel, actionPendingIntent(ACTION_NEXT_OR_FORWARD, 203))
            .addAction(R.drawable.ic_overlay_close, "Close", actionPendingIntent(ACTION_STOP, 204))

        cachedArtwork?.let { builder.setLargeIcon(it) }

        val session = mediaSession
        if (session != null) {
            builder.setStyle(
                MediaStyleNotificationHelper.MediaStyle(session)
                    .setShowActionsInCompactView(0, 1, 2)
            )
        }

        return builder.build()
    }

    private fun startForegroundCompat(notification: Notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: Throwable) {}
    }

    private fun updateNotification() {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            nm.notify(NOTIFICATION_ID, buildNotification())
        } catch (_: Throwable) {}
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "Video Playback Controls",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Shows playback controls while watching videos or Live TV in RonBox"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(ch)
            }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        InternalPlayerNotificationHub.clearAndStop(this)
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        InternalPlayerNotificationHub.setOnChangeListener(null)
        artworkJob?.cancel()
        playerListener?.let { listener ->
            try {
                attachedPlayer?.removeListener(listener)
            } catch (_: Throwable) {}
        }
        playerListener = null
        attachedPlayer = null
        try {
            mediaSession?.release()
        } catch (_: Throwable) {}
        mediaSession = null
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: Throwable) {}
        serviceScope.cancel()
        super.onDestroy()
    }
}
