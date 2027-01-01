package com.ronbox.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.core.app.NotificationCompat
import com.ronbox.R
import com.ronbox.data.preferences.PreferencesManager
import com.ronbox.ui.player.ExternalPlayerHelper
import kotlin.math.abs

object NextEpisodeSession {
    data class EpisodeItem(
        val episodeId: String,
        val seasonNumber: Int,
        val episodeNumber: Int,
        val label: String
    )

    data class EpisodeResult(
        val streamUrl: String?,
        val title: String,
        val currentEpisodeId: String?,
        val currentSeason: Int,
        val currentEpNumber: Int,
        val nextLabel: String?,
        val hasPrev: Boolean,
        val hasNext: Boolean,
        val cookie: String? = null,
        val referer: String? = null,
        val userAgent: String? = null,
        val subtitleUrl: String? = null
    )

    fun interface Callback {
        fun onResolved(result: EpisodeResult)
    }

    @Volatile
    var showName: String = ""

    @Volatile
    var currentTitle: String = ""

    @Volatile
    var currentLabel: String = "Ep"

    @Volatile
    var currentEpisodeId: String = ""

    @Volatile
    var currentSeason: Int = 1

    @Volatile
    var currentEpNumber: Int = 1

    @Volatile
    var lastPlayerPackage: String = ""

    @Volatile
    var lastPlayerClass: String = ""

    @Volatile
    var episodes: List<EpisodeItem> = emptyList()

    @Volatile
    var onNavigateEpisode: ((EpisodeItem, Callback) -> Unit)? = null

    @Volatile
    var onDownloadCurrent: (() -> Unit)? = null

    fun findRelativeEpisode(delta: Int): EpisodeItem? {
        if (episodes.isEmpty()) return null
        val idx = episodes.indexOfFirst {
            (currentEpisodeId.isNotEmpty() && it.episodeId == currentEpisodeId) ||
                (it.seasonNumber == currentSeason && it.episodeNumber == currentEpNumber)
        }
        if (idx == -1) return null
        val target = idx + delta
        return episodes.getOrNull(target)
    }

    fun hasPrev(): Boolean = findRelativeEpisode(-1) != null
    fun hasNext(): Boolean = findRelativeEpisode(1) != null

    fun clear() {
        showName = ""
        currentTitle = ""
        currentLabel = "Ep"
        currentEpisodeId = ""
        currentSeason = 1
        currentEpNumber = 1
        episodes = emptyList()
        onNavigateEpisode = null
        onDownloadCurrent = null
    }
}

class NextEpisodeOverlayService : Service() {

    private var windowManager: WindowManager? = null
    private var rootContainer: LinearLayout? = null
    private var expandedBar: LinearLayout? = null
    private var collapsedChip: TextView? = null
    private var prevBtnView: ImageView? = null
    private var nextBtnView: ImageView? = null
    private var statusTextView: TextView? = null
    private var windowParams: WindowManager.LayoutParams? = null

    private var isCollapsed = false
    private var isHiddenCompletely = false
    private var isLoading = false
    private var forceChooserOnce = false
    private val mainHandler = Handler(Looper.getMainLooper())

    companion object {
        private const val CHANNEL_ID = "ronbox_external_player_overlay"
        private const val NOTIFICATION_ID = 4108
        const val EXTRA_LABEL = "extra_next_ep_label"
        const val ACTION_PREV = "com.ronbox.action.OVERLAY_PREV_EP"
        const val ACTION_NEXT = "com.ronbox.action.OVERLAY_NEXT_EP"
        const val ACTION_TOGGLE_HIDE = "com.ronbox.action.OVERLAY_TOGGLE_HIDE"
        const val ACTION_STOP = "com.ronbox.action.STOP_NEXT_EP_OVERLAY"

        fun start(context: Context, label: String) {
            val intent = Intent(context, NextEpisodeOverlayService::class.java).apply {
                putExtra(EXTRA_LABEL, label)
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (_: Throwable) {}
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, NextEpisodeOverlayService::class.java))
            } catch (_: Throwable) {}
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForegroundCompat()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PREV -> {
                navigateRelative(-1)
                return START_NOT_STICKY
            }
            ACTION_NEXT -> {
                navigateRelative(1)
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_HIDE -> {
                isHiddenCompletely = !isHiddenCompletely
                if (isHiddenCompletely) {
                    rootContainer?.visibility = View.GONE
                } else {
                    isCollapsed = false
                    rootContainer?.visibility = View.VISIBLE
                    syncVisualState()
                }
                updateNotification()
                return START_NOT_STICKY
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        val label = intent?.getStringExtra(EXTRA_LABEL)
        if (!label.isNullOrBlank()) {
            NextEpisodeSession.currentLabel = label
        }

        isHiddenCompletely = false
        if (rootContainer == null) {
            showOverlay()
        } else {
            rootContainer?.visibility = View.VISIBLE
            syncVisualState()
        }
        updateNotification()
        return START_NOT_STICKY
    }

    private fun buildNotification(): Notification {
        val prevPi = PendingIntent.getService(
            this, 101,
            Intent(this, NextEpisodeOverlayService::class.java).apply { action = ACTION_PREV },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val nextPi = PendingIntent.getService(
            this, 102,
            Intent(this, NextEpisodeOverlayService::class.java).apply { action = ACTION_NEXT },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val togglePi = PendingIntent.getService(
            this, 103,
            Intent(this, NextEpisodeOverlayService::class.java).apply { action = ACTION_TOGGLE_HIDE },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val prefs = PreferencesManager(this)
        val playerLabel = prefs.preferredExternalPlayerLabel
        val title = NextEpisodeSession.currentTitle.ifBlank { "RonBox External Player" }
        val status = if (isHiddenCompletely) {
            "Tools hidden • Tap to show"
        } else {
            buildString {
                append("S${NextEpisodeSession.currentSeason} • E${NextEpisodeSession.currentEpNumber}")
                if (NextEpisodeSession.episodes.size > 1) append(" (${NextEpisodeSession.episodes.size} eps)")
                if (prefs.rememberExternalPlayer && playerLabel.isNotBlank()) append(" • $playerLabel")
            }
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(status)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(togglePi)
            .addAction(R.drawable.ic_overlay_prev, "Prev", prevPi)
            .addAction(R.drawable.ic_overlay_next, "Next", nextPi)
            .build()
    }

    private fun startForegroundCompat() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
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
                    "External Player Tools",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Floating episode tools & notification controls over external players"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(ch)
            }
        }
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }

    private fun makeIconButton(
        @DrawableRes iconRes: Int,
        contentDescriptionText: String,
        iconTint: String = "#FFFFFF",
        bgColor: String = "#26FFFFFF",
        strokeColor: String? = null,
        sizeDp: Int = 34,
        paddingDp: Int = 7,
        onClick: () -> Unit
    ): ImageView {
        return ImageView(this).apply {
            setImageResource(iconRes)
            imageTintList = ColorStateList.valueOf(Color.parseColor(iconTint))
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = contentDescriptionText
            val pad = dp(paddingDp)
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor(bgColor))
                if (strokeColor != null) {
                    setStroke(dp(1), Color.parseColor(strokeColor))
                }
            }
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)).apply {
                marginStart = dp(2)
                marginEnd = dp(2)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun clampWindowParams(root: View, params: WindowManager.LayoutParams) {
        val dm = resources.displayMetrics
        val viewW = root.width.takeIf { it > 0 } ?: dp(200)
        val viewH = root.height.takeIf { it > 0 } ?: dp(52)
        val maxX = (dm.widthPixels - viewW - dp(4)).coerceAtLeast(0)
        val maxY = (dm.heightPixels - viewH - dp(24)).coerceAtLeast(0)
        params.x = params.x.coerceIn(0, maxX)
        params.y = params.y.coerceIn(0, maxY)
    }

    private fun attachDragListener(
        targetView: View,
        wm: WindowManager,
        root: View,
        params: WindowManager.LayoutParams,
        onTap: (() -> Unit)? = null
    ) {
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var moved = false

        targetView.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (initialTouchX - event.rawX).toInt()
                    val dy = (initialTouchY - event.rawY).toInt()
                    if (abs(dx) > touchSlop || abs(dy) > touchSlop) moved = true
                    if (moved) {
                        params.x = initialX + dx
                        params.y = initialY + dy
                        clampWindowParams(root, params)
                        try {
                            wm.updateViewLayout(root, params)
                        } catch (_: Throwable) {}
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) onTap?.invoke()
                    true
                }
                else -> false
            }
        }
    }

    private fun showOverlay() {
        val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        windowManager = wm

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.END
            x = dp(12)
            y = dp(86)
        }
        windowParams = params

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }
        rootContainer = root

        // Compact Floating Toolbar: [Ep Badge (drag)] [Prev] [Next] [Min] [Close]
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(24).toFloat()
                setColor(Color.parseColor("#EA0B1220"))
                setStroke(dp(1), Color.parseColor("#CC2DD4BF"))
            }
            setPadding(dp(8), dp(6), dp(6), dp(6))
            elevation = dp(10).toFloat()
        }

        val statusTv = TextView(this).apply {
            text = "E${NextEpisodeSession.currentEpNumber}"
            setTextColor(Color.parseColor("#2DD4BF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(6), dp(6), dp(8), dp(6))
        }
        statusTextView = statusTv
        attachDragListener(statusTv, wm, root, params)

        val prevBtn = makeIconButton(
            iconRes = R.drawable.ic_overlay_prev,
            contentDescriptionText = "Previous episode",
            sizeDp = 34,
            paddingDp = 7
        ) { navigateRelative(-1) }

        val nextBtn = makeIconButton(
            iconRes = R.drawable.ic_overlay_next,
            contentDescriptionText = "Next episode",
            sizeDp = 34,
            paddingDp = 7
        ) { navigateRelative(1) }

        val hideBtn = makeIconButton(
            iconRes = R.drawable.ic_overlay_minimize,
            contentDescriptionText = "Minimize toolbar",
            iconTint = "#CBD5E1",
            bgColor = "#1FFFFFFF",
            sizeDp = 28,
            paddingDp = 6
        ) {
            isCollapsed = true
            syncVisualState()
        }

        val closeBtn = makeIconButton(
            iconRes = R.drawable.ic_overlay_close,
            contentDescriptionText = "Close floating toolbar",
            iconTint = "#FCA5A5",
            bgColor = "#2BEF4444",
            sizeDp = 28,
            paddingDp = 6
        ) { stopSelf() }

        prevBtnView = prevBtn
        nextBtnView = nextBtn

        bar.addView(statusTv)
        bar.addView(prevBtn)
        bar.addView(nextBtn)
        bar.addView(hideBtn)
        bar.addView(closeBtn)
        expandedBar = bar

        // Compact collapsed edge pill (tap to expand, drag to move)
        val miniChip = TextView(this).apply {
            text = "E${NextEpisodeSession.currentEpNumber}"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            visibility = View.GONE
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(18).toFloat()
                setColor(Color.parseColor("#CC0B1220"))
                setStroke(dp(1), Color.parseColor("#CC2DD4BF"))
            }
            setPadding(dp(12), dp(8), dp(12), dp(8))
            elevation = dp(8).toFloat()
        }
        attachDragListener(miniChip, wm, root, params) {
            isCollapsed = false
            syncVisualState()
        }
        collapsedChip = miniChip

        root.addView(bar)
        root.addView(miniChip)

        syncVisualState()

        try {
            wm.addView(root, params)
        } catch (_: Throwable) {
            stopSelf()
        }
    }

    private fun syncVisualState() {
        val hasPrev = NextEpisodeSession.hasPrev()
        val hasNext = NextEpisodeSession.hasNext()

        prevBtnView?.alpha = if (hasPrev && !isLoading) 1.0f else 0.32f
        prevBtnView?.isEnabled = hasPrev && !isLoading
        nextBtnView?.alpha = if (hasNext && !isLoading) 1.0f else 0.32f
        nextBtnView?.isEnabled = hasNext && !isLoading

        val epBadge = if (isLoading) "..." else "E${NextEpisodeSession.currentEpNumber}"
        statusTextView?.text = epBadge
        collapsedChip?.text = epBadge

        if (isCollapsed) {
            expandedBar?.visibility = View.GONE
            collapsedChip?.visibility = View.VISIBLE
        } else {
            expandedBar?.visibility = View.VISIBLE
            collapsedChip?.visibility = View.GONE
        }

        // Keep window safely within screen bounds
        val wm = windowManager
        val root = rootContainer
        val params = windowParams
        if (wm != null && root != null && params != null) {
            root.post {
                clampWindowParams(root, params)
                try {
                    wm.updateViewLayout(root, params)
                } catch (_: Throwable) {}
            }
        }
    }

    private fun navigateRelative(delta: Int) {
        val target = NextEpisodeSession.findRelativeEpisode(delta)
        if (target == null) {
            Toast.makeText(
                this,
                if (delta > 0) "No next episode" else "No previous episode",
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        launchEpisode(target)
    }

    private fun launchEpisode(target: NextEpisodeSession.EpisodeItem) {
        if (isLoading) return
        val handler = NextEpisodeSession.onNavigateEpisode
        if (handler == null) {
            Toast.makeText(this, "No active episode session", Toast.LENGTH_SHORT).show()
            return
        }

        isLoading = true
        mainHandler.post {
            syncVisualState()
            Toast.makeText(this, "Loading ${target.label}…", Toast.LENGTH_SHORT).show()
        }

        handler.invoke(target) { result ->
            mainHandler.post {
                isLoading = false
                if (!result.streamUrl.isNullOrBlank()) {
                    NextEpisodeSession.currentTitle = result.title
                    NextEpisodeSession.currentEpisodeId = result.currentEpisodeId ?: target.episodeId
                    NextEpisodeSession.currentSeason = result.currentSeason
                    NextEpisodeSession.currentEpNumber = result.currentEpNumber
                    NextEpisodeSession.currentLabel = result.nextLabel ?: "E${result.currentEpNumber}"

                    val intent = ExternalPlayerHelper.buildExternalPlayerIntent(
                        streamUrl = result.streamUrl,
                        title = result.title,
                        positionMs = 0L,
                        cookie = result.cookie,
                        referer = result.referer,
                        userAgent = result.userAgent,
                        subtitleUrl = result.subtitleUrl
                    )

                    val useChooser = forceChooserOnce
                    forceChooserOnce = false
                    ExternalPlayerHelper.launchRememberedOrChooser(
                        context = this,
                        playerIntent = intent,
                        chooserTitle = "Play ${target.label}",
                        forceChooser = useChooser
                    )
                    syncVisualState()
                    updateNotification()
                } else {
                    syncVisualState()
                    Toast.makeText(this, "Stream unavailable for ${target.label}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            rootContainer?.let { windowManager?.removeView(it) }
        } catch (_: Throwable) {}
        rootContainer = null
        expandedBar = null
        collapsedChip = null
        prevBtnView = null
        nextBtnView = null
        NextEpisodeSession.clear()
    }
}
