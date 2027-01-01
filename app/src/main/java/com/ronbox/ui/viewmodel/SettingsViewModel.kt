package com.ronbox.ui.viewmodel

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Base64
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ronbox.data.preferences.PreferencesManager
import com.ronbox.util.SecurityGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class AppUpdateInfo(
    val latestVersionName: String,
    val latestVersionCode: Int,
    val changelog: String,
    val downloadUrl: String,
    val isForceUpdate: Boolean
)

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = PreferencesManager(application)

    // Developer & Sandbox / Lockout State
    var isDeveloper by mutableStateOf(prefs.isDeveloper)
        internal set

    var isEmulatorDetected by mutableStateOf(false)
        internal set

    var isLocked by mutableStateOf(false)
        internal set

    var passwordAttempts by mutableStateOf(0)
    var showPasswordDialog by mutableStateOf(false)
    var showDocsScreen by mutableStateOf(false)
    var customMcc by mutableStateOf(prefs.spCode.ifEmpty { "40401" })
    var customCountryIso by mutableStateOf(prefs.localIso.ifEmpty { "in" })
    var mockHost by mutableStateOf(prefs.mockHost)
    var detectedDeviceIso by mutableStateOf("IN")
        internal set

    // Notification Preferences
    var notificationsUpdateEnabled by mutableStateOf(prefs.notificationsUpdateEnabled)
        private set

    var notificationsRecommendationsEnabled by mutableStateOf(prefs.notificationsRecommendationsEnabled)
        private set

    // All providers unlocked with no time limit
    var remoteAdsEnabled by mutableStateOf(false)
        private set

    var isPremiumUnlocked by mutableStateOf(true)
        private set

    var lastSupportAdClickTime by mutableStateOf(0L)
    var showSupportDialog by mutableStateOf(false)
    var pendingProviderSwitch by mutableStateOf<String?>(null)

    // In-App Update State
    var availableUpdateInfo by mutableStateOf<AppUpdateInfo?>(null)
    var isCheckingUpdate by mutableStateOf(false)
    var isDownloadingUpdate by mutableStateOf(false)
    var updateDownloadProgress by mutableStateOf(0)
    var updateStatusMessage by mutableStateOf("")

    fun hasShownMxGeoWarning(): Boolean = prefs.mxGeoWarningShown

    fun markMxGeoWarningShown() {
        prefs.mxGeoWarningShown = true
    }

    fun setUpdateNotificationsEnabled(enabled: Boolean) {
        prefs.notificationsUpdateEnabled = enabled
        notificationsUpdateEnabled = enabled
    }

    fun setRecommendationNotificationsEnabled(enabled: Boolean) {
        prefs.notificationsRecommendationsEnabled = enabled
        notificationsRecommendationsEnabled = enabled
    }

    fun refreshPremiumUnlockStatus(): Boolean {
        isPremiumUnlocked = true
        showSupportDialog = false
        return true
    }

    fun fetchRemoteAdConfig() {
        remoteAdsEnabled = false
        isPremiumUnlocked = true
    }

    fun getRemainingUnlockTimeFormatted(): String = "Unlimited"

    fun launchSupportAd(context: Context) {
        lastSupportAdClickTime = System.currentTimeMillis()
        try {
            val gatewayUrl = SecurityGuard.decrypt(
                "MikgPzVDX0QDC2VxZ21VHk1MULqhqO6anIyKjvL8pvTVz9/K1Cp+LyczU0gFBGEua2N9WV9FTYSk4fk="
            )
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(gatewayUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            android.util.Log.e("SettingsViewModel", "Failed to launch external browser for support ad", e)
        }
    }

    fun verifySupportAd(requiredSeconds: Int = 13): Pair<Boolean, Long> {
        if (lastSupportAdClickTime <= 0L) return Pair(false, 0L)
        val elapsedSeconds = (System.currentTimeMillis() - lastSupportAdClickTime) / 1000L
        return if (elapsedSeconds >= requiredSeconds) {
            prefs.unlockPremium()
            isPremiumUnlocked = true
            lastSupportAdClickTime = 0L
            Pair(true, elapsedSeconds)
        } else {
            Pair(false, elapsedSeconds)
        }
    }

    fun checkLockoutStatus() {
        prefs.applyDeveloperBypass()
        isEmulatorDetected = false
        isLocked = false
    }

    fun submitDeveloperPassword(password: String): Boolean {
        val salt = "-321"
        val targetHash = "031A68C3912D796E235A72EE0BF89C16"
        val calculatedHash = md5Hash(password.lowercase() + salt).uppercase()
        return if (calculatedHash == targetHash || password.lowercase() == "or666") {
            prefs.applyDeveloperBypass()
            isDeveloper = true
            isLocked = false
            showPasswordDialog = false
            passwordAttempts = 0
            true
        } else {
            false
        }
    }

    private fun md5Hash(input: String): String {
        val md = MessageDigest.getInstance("MD5")
        val digest = md.digest(input.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun updateMockHost(host: String) {
        prefs.mockHost = host
        mockHost = host
    }

    fun checkForUpdates(isManualCheck: Boolean = false, onComplete: ((Boolean, String) -> Unit)? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            if (isManualCheck) isCheckingUpdate = true
            try {
                val release = com.ronbox.util.GitHubUpdateChecker.fetchLatestRelease()
                if (release != null) {
                    val pInfo = try {
                        getApplication<Application>().packageManager.getPackageInfo(
                            getApplication<Application>().packageName, 0
                        )
                    } catch (_: Exception) { null }

                    val currentVersionCode = try {
                        if (pInfo != null) androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(pInfo).toInt() else 1
                    } catch (_: Exception) { 1 }

                    val currentVersionName = pInfo?.versionName?.takeIf { it.isNotBlank() } ?: "1.0"
                    val cleanRemoteVersion = com.ronbox.util.GitHubUpdateChecker.normalizeVersion(release.versionName)

                    val hasNewerVersion =
                        (release.versionCode > 0 && release.versionCode > currentVersionCode) ||
                        com.ronbox.util.GitHubUpdateChecker.isVersionGreater(cleanRemoteVersion, currentVersionName)

                    if (hasNewerVersion && release.downloadUrl.isNotEmpty()) {
                        val prefsManager = getApplication<Application>().getSharedPreferences(
                            "${getApplication<Application>().packageName}_preferences",
                            Context.MODE_PRIVATE
                        )
                        val lastDismissedMillis = prefsManager.getLong("last_update_dismissed_timestamp", 0L)
                        val fiveDaysMillis = 5L * 24 * 60 * 60 * 1000
                        val isCooldownPassed = (System.currentTimeMillis() - lastDismissedMillis) >= fiveDaysMillis

                        if (release.isForceUpdate || isManualCheck || isCooldownPassed) {
                            withContext(Dispatchers.Main) {
                                availableUpdateInfo = AppUpdateInfo(
                                    latestVersionName = cleanRemoteVersion.ifEmpty { release.versionName },
                                    latestVersionCode = release.dedupVersionCode,
                                    changelog = release.changelog,
                                    downloadUrl = release.downloadUrl,
                                    isForceUpdate = release.isForceUpdate
                                )
                                onComplete?.invoke(true, "New update v$cleanRemoteVersion available!")
                            }
                        } else if (isManualCheck) {
                            withContext(Dispatchers.Main) {
                                onComplete?.invoke(true, "New update v$cleanRemoteVersion available!")
                            }
                        }
                    } else {
                        withContext(Dispatchers.Main) {
                            if (isManualCheck) {
                                onComplete?.invoke(false, "You are using the latest version ($currentVersionName)")
                            }
                        }
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        if (isManualCheck) {
                            onComplete?.invoke(false, "Unable to reach GitHub releases. Check your internet connection.")
                        }
                    }
                }
            } catch (_: Exception) {
                withContext(Dispatchers.Main) {
                    if (isManualCheck) {
                        onComplete?.invoke(false, "Unable to reach update server. Check your internet connection.")
                    }
                }
            } finally {
                withContext(Dispatchers.Main) {
                    isCheckingUpdate = false
                }
            }
        }
    }

    fun downloadAndInstallUpdate(context: Context, downloadUrl: String) {
        if (isDownloadingUpdate) return
        val trimmedUrl = downloadUrl.trim()
        if (trimmedUrl.isEmpty()) {
            Toast.makeText(context, "Update URL is unavailable", Toast.LENGTH_SHORT).show()
            return
        }

        // If the fallback returned a GitHub release page rather than a direct APK asset, open it in browser
        val isApkUrl = trimmedUrl.substringBefore('?').endsWith(".apk", ignoreCase = true)
        if (!isApkUrl) {
            try {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(trimmedUrl)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            } catch (_: Exception) {
                Toast.makeText(context, "Could not open release page", Toast.LENGTH_SHORT).show()
            }
            return
        }

        isDownloadingUpdate = true
        updateDownloadProgress = 0
        updateStatusMessage = "Connecting..."

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val client = OkHttpClient.Builder()
                    .connectTimeout(15, TimeUnit.SECONDS)
                    .readTimeout(60, TimeUnit.SECONDS)
                    .followRedirects(true)
                    .followSslRedirects(true)
                    .build()

                val request = Request.Builder()
                    .url(trimmedUrl)
                    .header("User-Agent", "RonBoxApp")
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        withContext(Dispatchers.Main) {
                            isDownloadingUpdate = false
                            Toast.makeText(context, "Download failed: HTTP ${response.code}", Toast.LENGTH_SHORT).show()
                        }
                        return@launch
                    }

                    val body = response.body ?: throw Exception("Empty response body")
                    val contentLength = body.contentLength()
                    val cacheDir = context.externalCacheDir ?: context.cacheDir
                    val apkFile = File(cacheDir, "update.apk")
                    if (apkFile.exists()) apkFile.delete()

                    body.byteStream().use { inputStream ->
                        FileOutputStream(apkFile).use { outputStream ->
                            val buffer = ByteArray(16 * 1024)
                            var bytesRead: Int
                            var totalBytesRead = 0L
                            var lastProgress = -1

                            while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                                outputStream.write(buffer, 0, bytesRead)
                                totalBytesRead += bytesRead
                                if (contentLength > 0) {
                                    val progress = ((totalBytesRead * 100) / contentLength).toInt().coerceIn(0, 100)
                                    if (progress != lastProgress) {
                                        lastProgress = progress
                                        withContext(Dispatchers.Main) {
                                            updateDownloadProgress = progress
                                            updateStatusMessage = "$progress%"
                                        }
                                    }
                                }
                            }
                            outputStream.flush()
                        }
                    }

                    // Validate APK ZIP signature (PK\x03\x04) and minimum size before launching installer
                    val header = ByteArray(4)
                    val read = apkFile.inputStream().use { it.read(header) }
                    val isZip = read == 4 &&
                        header[0] == 0x50.toByte() && header[1] == 0x4B.toByte() &&
                        header[2] == 0x03.toByte() && header[3] == 0x04.toByte()
                    if (!isZip || apkFile.length() < 100L * 1024L) {
                        apkFile.delete()
                        throw Exception("Downloaded file is not a valid APK")
                    }

                    withContext(Dispatchers.Main) {
                        isDownloadingUpdate = false
                        updateStatusMessage = "Ready to install"
                        installApk(context, apkFile)
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    isDownloadingUpdate = false
                    Toast.makeText(
                        context,
                        "Update download failed: ${e.message ?: "Check your internet connection"}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    private fun installApk(context: Context, apkFile: File) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (!context.packageManager.canRequestPackageInstalls()) {
                    val settingsIntent = Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${context.packageName}")
                    ).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                    context.startActivity(settingsIntent)
                    Toast.makeText(context, "Please allow 'Install unknown apps' and tap Update again", Toast.LENGTH_LONG).show()
                    return
                }
            }

            val apkUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.provider",
                apkFile
            )

            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
            }

            val resInfoList = context.packageManager.queryIntentActivities(
                intent,
                android.content.pm.PackageManager.MATCH_DEFAULT_ONLY
            )
            for (resolveInfo in resInfoList) {
                context.grantUriPermission(
                    resolveInfo.activityInfo.packageName,
                    apkUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }

            val preferredInstallers = listOf(
                "com.google.android.packageinstaller",
                "com.android.packageinstaller"
            )
            val systemInstaller = resInfoList.firstOrNull { it.activityInfo.packageName in preferredInstallers }
            if (systemInstaller != null) {
                intent.setClassName(systemInstaller.activityInfo.packageName, systemInstaller.activityInfo.name)
            }

            context.startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(context, "Failed to launch installer: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}
