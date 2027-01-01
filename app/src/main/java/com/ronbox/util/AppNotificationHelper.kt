package com.ronbox.util

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.ronbox.MainActivity
import com.ronbox.R
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

object AppNotificationHelper {

    const val CHANNEL_UPDATES = "anyfilm_updates"
    const val CHANNEL_RECOMMENDATIONS = "anyfilm_recommendations"
    const val CHANNEL_DOWNLOADS = "ronbox_downloads"

    const val EXTRA_OPEN_UPDATE = "extra_open_update"
    const val EXTRA_OPEN_DOWNLOADS = "extra_open_downloads"
    const val EXTRA_SUBJECT_ID = "extra_subject_id"
    const val EXTRA_SUBJECT_NAME = "extra_subject_name"
    const val EXTRA_SUBJECT_POSTER = "extra_subject_poster"
    const val EXTRA_SUBJECT_IS_TV = "extra_subject_is_tv"
    const val EXTRA_SUBJECT_PROVIDER = "extra_subject_provider"

    private const val WELCOME_NOTIFICATION_ID = 9100
    private const val UPDATE_NOTIFICATION_ID = 9101
    private const val RECOMMENDATION_NOTIFICATION_ID = 9102
    private const val DOWNLOAD_NOTIFICATION_BASE_ID = 12000

    private val imageClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val updateChannel = NotificationChannel(
            CHANNEL_UPDATES,
            "App Updates",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Notifications when a new RonBox version is available"
            enableLights(true)
            enableVibration(true)
        }

        val recChannel = NotificationChannel(
            CHANNEL_RECOMMENDATIONS,
            "New Movies, Anime & Shows",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Personalized alerts for new releases matching your watch history"
            enableLights(true)
            enableVibration(true)
        }

        val downloadChannel = NotificationChannel(
            CHANNEL_DOWNLOADS,
            "Downloads",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Shows progress for active video downloads"
            setShowBadge(false)
            enableLights(false)
            enableVibration(false)
        }

        manager.createNotificationChannel(updateChannel)
        manager.createNotificationChannel(recChannel)
        manager.createNotificationChannel(downloadChannel)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun showWelcomeNotification(context: Context) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            WELCOME_NOTIFICATION_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_RECOMMENDATIONS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Welcome to RonBox!")
            .setContentText("Stream movies, anime, series & live TV for free — tap to start watching.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        NotificationManagerCompat.from(context).notify(WELCOME_NOTIFICATION_ID, builder.build())
    }

    fun showAppUpdateNotification(
        context: Context,
        versionName: String,
        changelog: String
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_UPDATE, true)
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            UPDATE_NOTIFICATION_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val summary = changelog
            .lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            ?: "Tap to download and install the latest version."

        val builder = NotificationCompat.Builder(context, CHANNEL_UPDATES)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("RonBox v$versionName Update Available")
            .setContentText(summary)
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(changelog.ifBlank { summary })
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        NotificationManagerCompat.from(context).notify(UPDATE_NOTIFICATION_ID, builder.build())
    }

    fun showNewReleaseNotification(
        context: Context,
        subjectId: String,
        title: String,
        subtitle: String,
        posterUrl: String,
        isTvShow: Boolean,
        provider: String
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_SUBJECT_ID, subjectId)
            putExtra(EXTRA_SUBJECT_NAME, title)
            putExtra(EXTRA_SUBJECT_POSTER, posterUrl)
            putExtra(EXTRA_SUBJECT_IS_TV, isTvShow)
            putExtra(EXTRA_SUBJECT_PROVIDER, provider)
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            RECOMMENDATION_NOTIFICATION_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val posterBitmap = fetchPosterBitmap(posterUrl)
        val typeLabel = if (isTvShow) "Series / Anime" else "Movie"

        val builder = NotificationCompat.Builder(context, CHANNEL_RECOMMENDATIONS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Now Available: $title")
            .setContentText(subtitle.ifBlank { "New $typeLabel matching your taste — tap to watch" })
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        if (posterBitmap != null) {
            builder
                .setLargeIcon(posterBitmap)
                .setStyle(
                    NotificationCompat.BigPictureStyle()
                        .bigPicture(posterBitmap)
                        .bigLargeIcon(null as Bitmap?)
                        .setSummaryText(subtitle.ifBlank { "Available now • Tap to watch" })
                )
        } else {
            builder.setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(subtitle.ifBlank { "New $typeLabel matching your taste is now available to stream." })
            )
        }

        NotificationManagerCompat.from(context).notify(RECOMMENDATION_NOTIFICATION_ID, builder.build())
    }

    private fun downloadNotificationId(downloadId: Long): Int {
        val positive = (downloadId xor (downloadId ushr 32)).toInt() and 0x7FFFFFFF
        return DOWNLOAD_NOTIFICATION_BASE_ID + (positive % 50000)
    }

    private fun formatNotificationBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1024.0) {
            String.format(java.util.Locale.US, "%.2f GB", mb / 1024.0)
        } else {
            String.format(java.util.Locale.US, "%.1f MB", mb)
        }
    }

    private fun downloadsPendingIntent(context: Context, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_DOWNLOADS, true)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun showDownloadProgressNotification(
        context: Context,
        downloadId: Long,
        title: String,
        progress: Int,
        downloadedBytes: Long,
        totalBytes: Long,
        isPaused: Boolean = false
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)
        val notifId = downloadNotificationId(downloadId)
        val clamped = progress.coerceIn(0, 100)
        val indeterminate = !isPaused && totalBytes <= 0L && clamped == 0
        val text = when {
            isPaused -> "Paused • ${formatNotificationBytes(downloadedBytes)}"
            totalBytes > 0L -> "$clamped% • ${formatNotificationBytes(downloadedBytes)} / ${formatNotificationBytes(totalBytes)}"
            downloadedBytes > 0L -> "Downloading • ${formatNotificationBytes(downloadedBytes)}"
            else -> "Preparing download..."
        }
        val builder = NotificationCompat.Builder(context, CHANNEL_DOWNLOADS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setOngoing(!isPaused)
            .setAutoCancel(false)
            .setProgress(100, clamped, indeterminate)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(downloadsPendingIntent(context, notifId))
        try {
            NotificationManagerCompat.from(context).notify(notifId, builder.build())
        } catch (_: SecurityException) {
        }
    }

    fun showDownloadCompleteNotification(
        context: Context,
        downloadId: Long,
        title: String
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)
        val notifId = downloadNotificationId(downloadId)
        val builder = NotificationCompat.Builder(context, CHANNEL_DOWNLOADS)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText("Download complete • Tap to view")
            .setOngoing(false)
            .setAutoCancel(true)
            .setProgress(0, 0, false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(downloadsPendingIntent(context, notifId))
        try {
            NotificationManagerCompat.from(context).notify(notifId, builder.build())
        } catch (_: SecurityException) {
        }
    }

    fun showDownloadFailedNotification(
        context: Context,
        downloadId: Long,
        title: String,
        reason: String
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)
        val notifId = downloadNotificationId(downloadId)
        val builder = NotificationCompat.Builder(context, CHANNEL_DOWNLOADS)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle("Download failed: $title")
            .setContentText(reason.ifBlank { "Tap to retry in Downloads" })
            .setOngoing(false)
            .setAutoCancel(true)
            .setProgress(0, 0, false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(downloadsPendingIntent(context, notifId))
        try {
            NotificationManagerCompat.from(context).notify(notifId, builder.build())
        } catch (_: SecurityException) {
        }
    }

    fun cancelDownloadNotification(context: Context, downloadId: Long) {
        try {
            NotificationManagerCompat.from(context).cancel(downloadNotificationId(downloadId))
        } catch (_: Exception) {
        }
    }

    private fun fetchPosterBitmap(url: String): Bitmap? {
        if (url.isBlank()) return null
        return try {
            val req = Request.Builder().url(url).build()
            imageClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.byteStream()?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            }
        } catch (_: Exception) {
            null
        }
    }
}
