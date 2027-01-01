package com.ronbox.ui.player

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import com.ronbox.data.preferences.PreferencesManager
import com.ronbox.service.NextEpisodeOverlayService
import com.ronbox.service.NextEpisodeSession

data class ExternalPlayerApp(
    val packageName: String,
    val className: String,
    val label: String
)

/**
 * Receives the component selected by the user from Android's external player chooser
 * so subsequent Next/Prev/Episode-list launches open directly in that same player.
 */
class ExternalPlayerChoiceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val chosen: ComponentName? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(Intent.EXTRA_CHOSEN_COMPONENT, ComponentName::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(Intent.EXTRA_CHOSEN_COMPONENT)
        }
        chosen ?: return

        val prefs = PreferencesManager(context)
        if (!prefs.rememberExternalPlayer) return

        val appLabel = try {
            val pm = context.packageManager
            val info = pm.getActivityInfo(chosen, 0)
            info.loadLabel(pm).toString()
        } catch (_: Throwable) {
            chosen.packageName.substringAfterLast('.')
        }

        prefs.setPreferredExternalPlayer(
            packageName = chosen.packageName,
            className = chosen.className,
            label = appLabel
        )
        NextEpisodeSession.lastPlayerPackage = chosen.packageName
        NextEpisodeSession.lastPlayerClass = chosen.className
    }
}

object ExternalPlayerHelper {

    /**
     * Checks whether the app currently holds the Draw Over Other Apps permission.
     */
    fun hasOverlayPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(context)
        } else {
            true
        }
    }

    /**
     * Opens the system "Display over other apps" settings screen for this app.
     */
    fun openOverlayPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:${context.packageName}")
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            } catch (_: Throwable) {
                try {
                    val fallback = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(fallback)
                } catch (_: Throwable) {
                    Toast.makeText(context, "Open Settings → Display over other apps", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    /**
     * Queries installed apps capable of handling video playback intents.
     */
    fun getInstalledVideoPlayers(context: Context): List<ExternalPlayerApp> {
        val probe = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse("https://example.com/video.mp4"), "video/*")
        }
        val pm = context.packageManager
        val resolves = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(probe, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(probe, 0)
            }
        } catch (_: Throwable) {
            emptyList()
        }
        return resolves
            .filter { it.activityInfo.packageName != context.packageName }
            .map { info ->
                ExternalPlayerApp(
                    packageName = info.activityInfo.packageName,
                    className = info.activityInfo.name,
                    label = info.loadLabel(pm).toString()
                )
            }
            .distinctBy { it.packageName + "/" + it.className }
            .sortedBy { it.label.lowercase() }
    }

    /**
     * Builds a network-stream ACTION_VIEW intent compatible with MX Player, VLC, MPV, Nova, etc.
     */
    fun buildExternalPlayerIntent(
        streamUrl: String,
        title: String,
        positionMs: Long = 0L,
        cookie: String? = null,
        referer: String? = null,
        userAgent: String? = null,
        subtitleUrl: String? = null
    ): Intent {
        val uri = Uri.parse(streamUrl)
        val headerList = mutableListOf<String>()
        if (!userAgent.isNullOrBlank()) {
            headerList.add("User-Agent")
            headerList.add(userAgent)
        }
        if (!referer.isNullOrBlank()) {
            headerList.add("Referer")
            headerList.add(referer)
        }
        if (!cookie.isNullOrBlank()) {
            headerList.add("Cookie")
            headerList.add(cookie)
        }
        val headersArray = headerList.toTypedArray()

        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "video/*")
            putExtra("title", title)
            putExtra(Intent.EXTRA_TITLE, title)
            if (positionMs > 0L) {
                putExtra("position", positionMs.toInt())
                putExtra("from_start", false)
            }
            if (headersArray.isNotEmpty()) {
                // Supported by MX Player, MX Player Pro, Nova, Just Player
                putExtra("headers", headersArray)
                // Supported by some VLC / IPTV players
                putExtra("extra_headers", headersArray)
            }
            if (!subtitleUrl.isNullOrBlank()) {
                val subUri = Uri.parse(subtitleUrl)
                putExtra("subs", arrayOf(subUri))
                putExtra("subs.enable", arrayOf(subUri))
                putExtra("subtitles_location", subtitleUrl)
            }
            putExtra("return_result", false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    /**
     * Launches the stream directly in the remembered external player if enabled and installed.
     * Otherwise opens the system chooser wired with [ExternalPlayerChoiceReceiver] so the user's
     * choice is saved automatically for subsequent Next/Prev/Episode-list switches.
     */
    fun launchRememberedOrChooser(
        context: Context,
        playerIntent: Intent,
        chooserTitle: String = "Play with external player",
        forceChooser: Boolean = false
    ): Boolean {
        val prefs = PreferencesManager(context)
        val useRemembered = !forceChooser && prefs.rememberExternalPlayer

        if (useRemembered) {
            val savedPkg = NextEpisodeSession.lastPlayerPackage.ifBlank { prefs.preferredExternalPlayerPackage }
            val savedCls = NextEpisodeSession.lastPlayerClass.ifBlank { prefs.preferredExternalPlayerClass }

            if (savedPkg.isNotBlank()) {
                // 1) Try exact component first
                if (savedCls.isNotBlank()) {
                    try {
                        val directIntent = Intent(playerIntent).apply {
                            component = ComponentName(savedPkg, savedCls)
                            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        }
                        context.startActivity(directIntent)
                        NextEpisodeSession.lastPlayerPackage = savedPkg
                        NextEpisodeSession.lastPlayerClass = savedCls
                        return true
                    } catch (_: Throwable) {
                        // Fall through to package-only launch
                    }
                }
                // 2) Try package-only launch
                try {
                    val pkgIntent = Intent(playerIntent).apply {
                        setPackage(savedPkg)
                        addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                    context.startActivity(pkgIntent)
                    NextEpisodeSession.lastPlayerPackage = savedPkg
                    return true
                } catch (_: Throwable) {
                    // Saved player may have been uninstalled; clear stale pref and show chooser
                    if (savedPkg == prefs.preferredExternalPlayerPackage) {
                        prefs.clearPreferredExternalPlayer()
                    }
                    NextEpisodeSession.lastPlayerPackage = ""
                    NextEpisodeSession.lastPlayerClass = ""
                }
            }
        }

        val callbackIntent = Intent(context, ExternalPlayerChoiceReceiver::class.java)
        val piFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pi = PendingIntent.getBroadcast(context, 4110, callbackIntent, piFlags)

        val chooser = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1) {
            Intent.createChooser(playerIntent, chooserTitle, pi.intentSender)
        } else {
            Intent.createChooser(playerIntent, chooserTitle)
        }.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return try {
            context.startActivity(chooser)
            true
        } catch (_: Throwable) {
            Toast.makeText(
                context,
                "No external video player found. Install MX Player or VLC.",
                Toast.LENGTH_LONG
            ).show()
            false
        }
    }

    /**
     * Launches an external video player (reusing the remembered player when available)
     * and starts the floating Prev/Next episode overlay if enabled.
     */
    fun openInExternalPlayer(
        context: Context,
        streamUrl: String,
        title: String,
        positionMs: Long = 0L,
        cookie: String? = null,
        referer: String? = null,
        userAgent: String? = null,
        subtitleUrl: String? = null,
        showName: String = "",
        currentEpisodeId: String = "",
        currentSeason: Int = 1,
        currentEpNumber: Int = 1,
        episodes: List<NextEpisodeSession.EpisodeItem> = emptyList(),
        onNavigateEpisode: ((NextEpisodeSession.EpisodeItem, NextEpisodeSession.Callback) -> Unit)? = null,
        onDownloadCurrent: (() -> Unit)? = null,
        forceChooser: Boolean = false
    ): Boolean {
        if (streamUrl.isBlank()) {
            Toast.makeText(context, "Stream URL not ready yet", Toast.LENGTH_SHORT).show()
            return false
        }

        val playerIntent = buildExternalPlayerIntent(
            streamUrl = streamUrl,
            title = title,
            positionMs = positionMs,
            cookie = cookie,
            referer = referer,
            userAgent = userAgent,
            subtitleUrl = subtitleUrl
        )

        val launched = launchRememberedOrChooser(
            context = context,
            playerIntent = playerIntent,
            chooserTitle = "Play with external player",
            forceChooser = forceChooser
        )

        if (launched) {
            val prefs = PreferencesManager(context)
            if (prefs.externalNextEpisodePopupEnabled && onNavigateEpisode != null) {
                if (hasOverlayPermission(context)) {
                    NextEpisodeSession.showName = showName
                    NextEpisodeSession.currentTitle = title
                    NextEpisodeSession.currentEpisodeId = currentEpisodeId
                    NextEpisodeSession.currentSeason = currentSeason
                    NextEpisodeSession.currentEpNumber = currentEpNumber
                    NextEpisodeSession.currentLabel = "E$currentEpNumber"
                    NextEpisodeSession.episodes = episodes
                    NextEpisodeSession.onNavigateEpisode = onNavigateEpisode
                    NextEpisodeSession.onDownloadCurrent = onDownloadCurrent
                    NextEpisodeOverlayService.start(context, NextEpisodeSession.currentLabel)
                } else {
                    Toast.makeText(
                        context,
                        "Enable 'Display over other apps' in Settings to show floating player tools",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
        return launched
    }

    private data class ExternalDownloadTarget(
        val packageName: String,
        val className: String,
        val label: String,
        val icon: android.graphics.drawable.Drawable?,
        val category: String,
        val priority: Int,
        val intent: Intent
    )

    private tailrec fun findActivity(context: Context): android.app.Activity? = when (context) {
        is android.app.Activity -> context
        is android.content.ContextWrapper -> findActivity(context.baseContext)
        else -> null
    }

    private fun isKnownDownloader(pkg: String, label: String): Boolean {
        val hay = "$pkg $label".lowercase()
        return listOf(
            "idm", "1dm", "adm", "dvget", "fdm", "seal", "ytdlnis",
            "download", "downloader", "aria", "torrent", "snaptube",
            "vidmate", "newpipe", "libretube", "jdownloader", "turbodl",
            "navidl", "gopeed", "abdownload"
        ).any { hay.contains(it) }
    }

    private fun isKnownBrowser(pkg: String, label: String): Boolean {
        val hay = "$pkg $label".lowercase()
        return listOf(
            "chrome", "firefox", "mozilla", "opera", "brave", "edge",
            "emmx", "vivaldi", "kiwi", "ucbrowser", "samsung.android.app.sbrowser",
            "duckduckgo", "browser", "via", "soul", "yandex"
        ).any { hay.contains(it) }
    }

    private fun queryDownloadActivities(pm: PackageManager, intent: Intent): List<android.content.pm.ResolveInfo> {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun decorateDownloadIntent(
        base: Intent,
        safeName: String,
        url: String,
        cookie: String?,
        referer: String?,
        userAgent: String?
    ): Intent {
        val headerList = mutableListOf<String>()
        if (!userAgent.isNullOrBlank()) {
            headerList.add("User-Agent")
            headerList.add(userAgent)
        }
        if (!referer.isNullOrBlank()) {
            headerList.add("Referer")
            headerList.add(referer)
        }
        if (!cookie.isNullOrBlank()) {
            headerList.add("Cookie")
            headerList.add(cookie)
        }
        return base.apply {
            putExtra("title", safeName)
            putExtra("filename", safeName)
            putExtra("file_name", safeName)
            putExtra(Intent.EXTRA_TITLE, safeName)
            if (headerList.isNotEmpty()) {
                val arr = headerList.toTypedArray()
                putExtra("headers", arr)
                putExtra("extra_headers", arr)
            }
            if (!referer.isNullOrBlank()) putExtra("extra_referer", referer)
            if (!userAgent.isNullOrBlank()) putExtra("extra_useragent", userAgent)
            if (!cookie.isNullOrBlank()) putExtra("extra_cookie", cookie)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun collectExternalDownloadTargets(
        context: Context,
        url: String,
        safeName: String,
        cookie: String?,
        referer: String?,
        userAgent: String?
    ): List<ExternalDownloadTarget> {
        val pm = context.packageManager
        val uri = Uri.parse(url)
        val isM3u8 = url.contains(".m3u8", ignoreCase = true)
        val isMpd = url.contains(".mpd", ignoreCase = true)

        val streamMime = when {
            isM3u8 -> "application/vnd.apple.mpegurl"
            isMpd -> "application/dash+xml"
            else -> "video/*"
        }

        val candidates = mutableListOf<Pair<Intent, String>>()
        // 1. Specific stream MIME (HLS/DASH/video)
        candidates += decorateDownloadIntent(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, streamMime),
            safeName, url, cookie, referer, userAgent
        ) to "Video"
        // 2. Generic video/* (if streamMime was HLS/DASH, also check video/*)
        if (streamMime != "video/*") {
            candidates += decorateDownloadIntent(
                Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/*"),
                safeName, url, cookie, referer, userAgent
            ) to "Video"
        }
        // 3. Generic binary download managers (ADM, 1DM, FDM, etc.)
        candidates += decorateDownloadIntent(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/octet-stream"),
            safeName, url, cookie, referer, userAgent
        ) to "Download"
        // 4. Direct HTTP/HTTPS URL handlers (downloaders + browsers)
        candidates += decorateDownloadIntent(
            Intent(Intent.ACTION_VIEW, uri),
            safeName, url, cookie, referer, userAgent
        ) to "Open URL"
        // 5. Share-to-download apps (Seal, YTDLnis, 1DM, ADM, Termux, etc.)
        candidates += Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, url)
            putExtra(Intent.EXTRA_SUBJECT, safeName)
            putExtra(Intent.EXTRA_TITLE, safeName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } to "Share"

        val byComponent = linkedMapOf<String, ExternalDownloadTarget>()
        for ((intent, kind) in candidates) {
            val resolved = queryDownloadActivities(pm, intent)
            for (info in resolved) {
                val ai = info.activityInfo ?: continue
                if (!ai.exported || ai.packageName == context.packageName) continue
                val key = "${ai.packageName}/${ai.name}"
                val label = try {
                    info.loadLabel(pm).toString().ifBlank { ai.packageName.substringAfterLast('.') }
                } catch (_: Throwable) {
                    ai.packageName.substringAfterLast('.')
                }
                val downloader = isKnownDownloader(ai.packageName, label)
                val browser = isKnownBrowser(ai.packageName, label)
                val category = when {
                    downloader -> "Downloader"
                    kind == "Video" && !browser -> "Video app"
                    kind == "Download" && !browser -> "Download"
                    browser -> "Browser"
                    kind == "Share" -> "Share / Open"
                    else -> "App"
                }
                val priority = when {
                    downloader && kind != "Share" -> 0
                    downloader -> 1
                    category == "Video app" -> 2
                    category == "Download" -> 3
                    category == "Browser" -> 4
                    category == "App" -> 5
                    else -> 6
                }
                val existing = byComponent[key]
                // Keep the higher-priority (richer intent) match per component
                if (existing == null || priority < existing.priority) {
                    val launchedIntent = Intent(intent).apply {
                        component = ComponentName(ai.packageName, ai.name)
                    }
                    val icon = try { info.loadIcon(pm) } catch (_: Throwable) { null }
                    byComponent[key] = ExternalDownloadTarget(
                        packageName = ai.packageName,
                        className = ai.name,
                        label = label,
                        icon = icon,
                        category = category,
                        priority = priority,
                        intent = launchedIntent
                    )
                }
            }
        }

        // Deduplicate multiple identical entries from the same package keeping the best category/priority
        return byComponent.values
            .groupBy { "${it.packageName}|${it.label.lowercase()}" }
            .values
            .map { group -> group.minBy { it.priority } }
            .sortedWith(compareBy<ExternalDownloadTarget> { it.priority }.thenBy { it.label.lowercase() })
    }

    private fun copyDownloadUrl(context: Context, url: String, message: String) {
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("RonBox Download URL", url))
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        } catch (_: Throwable) {
            Toast.makeText(context, "Could not copy link", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showExternalDownloadAppPicker(
        activity: android.app.Activity,
        url: String,
        filename: String,
        targets: List<ExternalDownloadTarget>
    ) {
        val density = activity.resources.displayMetrics.density
        fun dp(value: Int): Int = (value * density).toInt()

        val root = android.widget.LinearLayout(activity).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(android.graphics.Color.parseColor("#16161C"))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), android.graphics.Color.parseColor("#2A2A34"))
            }
            setPadding(dp(18), dp(18), dp(18), dp(12))
        }

        val titleView = android.widget.TextView(activity).apply {
            text = "Open download link with"
            setTextColor(android.graphics.Color.WHITE)
            textSize = 18f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        val subtitleView = android.widget.TextView(activity).apply {
            text = filename
            setTextColor(android.graphics.Color.parseColor("#A1A1AA"))
            textSize = 12f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, dp(2), 0, dp(12))
        }
        root.addView(titleView)
        root.addView(subtitleView)

        val dialog = android.app.Dialog(activity)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))

        val listView = android.widget.ListView(activity).apply {
            divider = android.graphics.drawable.ColorDrawable(android.graphics.Color.parseColor("#22FFFFFF"))
            dividerHeight = dp(1)
            isVerticalScrollBarEnabled = true
            adapter = object : android.widget.BaseAdapter() {
                override fun getCount(): Int = targets.size
                override fun getItem(position: Int): Any = targets[position]
                override fun getItemId(position: Int): Long = position.toLong()
                override fun getView(
                    position: Int,
                    convertView: android.view.View?,
                    parent: android.view.ViewGroup?
                ): android.view.View {
                    val item = targets[position]
                    val row = android.widget.LinearLayout(activity).apply {
                        orientation = android.widget.LinearLayout.HORIZONTAL
                        gravity = android.view.Gravity.CENTER_VERTICAL
                        setPadding(dp(6), dp(11), dp(6), dp(11))
                        val outVal = android.util.TypedValue()
                        activity.theme.resolveAttribute(android.R.attr.selectableItemBackground, outVal, true)
                        setBackgroundResource(outVal.resourceId)
                    }
                    val iconView = android.widget.ImageView(activity).apply {
                        layoutParams = android.widget.LinearLayout.LayoutParams(dp(40), dp(40))
                        scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                        if (item.icon != null) setImageDrawable(item.icon)
                        else setImageResource(android.R.drawable.sym_def_app_icon)
                    }
                    val textCol = android.widget.LinearLayout(activity).apply {
                        orientation = android.widget.LinearLayout.VERTICAL
                        layoutParams = android.widget.LinearLayout.LayoutParams(0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                            marginStart = dp(12)
                            marginEnd = dp(8)
                        }
                    }
                    val nameView = android.widget.TextView(activity).apply {
                        text = item.label
                        setTextColor(android.graphics.Color.WHITE)
                        textSize = 15f
                        setTypeface(typeface, android.graphics.Typeface.BOLD)
                        maxLines = 1
                        ellipsize = android.text.TextUtils.TruncateAt.END
                    }
                    val pkgView = android.widget.TextView(activity).apply {
                        text = item.packageName
                        setTextColor(android.graphics.Color.parseColor("#8A8A96"))
                        textSize = 11f
                        maxLines = 1
                        ellipsize = android.text.TextUtils.TruncateAt.END
                    }
                    textCol.addView(nameView)
                    textCol.addView(pkgView)

                    val badge = android.widget.TextView(activity).apply {
                        text = item.category
                        textSize = 10f
                        setTypeface(typeface, android.graphics.Typeface.BOLD)
                        setPadding(dp(8), dp(3), dp(8), dp(3))
                        val (bgColor, fgColor) = when (item.category) {
                            "Downloader" -> android.graphics.Color.parseColor("#25E50914") to android.graphics.Color.parseColor("#FF5C67")
                            "Video app" -> android.graphics.Color.parseColor("#250D9488") to android.graphics.Color.parseColor("#2DD4BF")
                            "Browser" -> android.graphics.Color.parseColor("#253B82F6") to android.graphics.Color.parseColor("#60A5FA")
                            else -> android.graphics.Color.parseColor("#22FFFFFF") to android.graphics.Color.parseColor("#C4C4CC")
                        }
                        setTextColor(fgColor)
                        background = android.graphics.drawable.GradientDrawable().apply {
                            setColor(bgColor)
                            cornerRadius = dp(6).toFloat()
                        }
                    }

                    row.addView(iconView)
                    row.addView(textCol)
                    row.addView(badge)
                    return row
                }
            }
            setOnItemClickListener { _, _, position, _ ->
                val target = targets[position]
                dialog.dismiss()
                try {
                    activity.startActivity(target.intent)
                } catch (e: Throwable) {
                    copyDownloadUrl(activity, url, "Could not launch ${target.label} — link copied to clipboard")
                }
            }
        }

        val maxListHeight = (activity.resources.displayMetrics.heightPixels * 0.52f).toInt()
        root.addView(
            listView,
            android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                if (targets.size > 6) maxListHeight else android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        val footer = android.widget.LinearLayout(activity).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.END
            setPadding(0, dp(10), 0, 0)
        }
        val copyBtn = android.widget.TextView(activity).apply {
            text = "Copy link"
            setTextColor(android.graphics.Color.parseColor("#60A5FA"))
            textSize = 14f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setOnClickListener {
                dialog.dismiss()
                copyDownloadUrl(activity, url, "Download link copied to clipboard")
            }
        }
        val cancelBtn = android.widget.TextView(activity).apply {
            text = "Cancel"
            setTextColor(android.graphics.Color.parseColor("#A1A1AA"))
            textSize = 14f
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setOnClickListener { dialog.dismiss() }
        }
        footer.addView(copyBtn)
        footer.addView(cancelBtn)
        root.addView(footer)

        dialog.setContentView(root)
        val width = (activity.resources.displayMetrics.widthPixels * 0.92f).toInt()
        dialog.window?.setLayout(width, android.view.WindowManager.LayoutParams.WRAP_CONTENT)
        try {
            dialog.show()
        } catch (_: Throwable) {
            copyDownloadUrl(activity, url, "Download link copied to clipboard")
        }
    }

    /**
     * Shows ALL installed apps capable of opening, downloading, or sharing the media URL
     * (1DM, ADM, Seal, VLC, MX Player, browsers, etc.) instead of auto-opening in the browser.
     */
    fun openInExternalDownloader(
        context: Context,
        url: String,
        filename: String,
        cookie: String? = null,
        referer: String? = null,
        userAgent: String? = null
    ): Boolean {
        if (url.isBlank()) {
            Toast.makeText(context, "Download link not available yet", Toast.LENGTH_SHORT).show()
            return false
        }

        val safeName = filename.replace(Regex("[^a-zA-Z0-9._ -]"), "_").take(80).ifBlank { "RonBox_Video.mp4" }
        val targets = collectExternalDownloadTargets(context, url, safeName, cookie, referer, userAgent)

        if (targets.isEmpty()) {
            copyDownloadUrl(context, url, "No supported app found — link copied to clipboard")
            return false
        }

        val activity = findActivity(context)
        if (activity != null && !activity.isFinishing && !activity.isDestroyed) {
            activity.runOnUiThread {
                showExternalDownloadAppPicker(activity, url, safeName, targets)
            }
            return true
        }

        // Fallback when called from a non-Activity context (e.g. overlay service):
        // pass all explicit targets via EXTRA_INITIAL_INTENTS so the chooser never auto-opens the browser.
        val firstIntent = targets.first().intent
        val extraIntents = targets.drop(1).map { it.intent }.toTypedArray()
        val chooser = Intent.createChooser(firstIntent, "Open download link with").apply {
            if (extraIntents.isNotEmpty()) {
                putExtra(Intent.EXTRA_INITIAL_INTENTS, extraIntents)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(chooser)
            true
        } catch (_: Throwable) {
            copyDownloadUrl(context, url, "No external app found — link copied to clipboard")
            false
        }
    }
}
