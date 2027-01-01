package com.ronbox.util

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class RemoteReleaseInfo(
    val versionName: String,
    val versionCode: Int,
    val dedupVersionCode: Int,
    val changelog: String,
    val downloadUrl: String,
    val releasePageUrl: String,
    val isDirectApk: Boolean,
    val isForceUpdate: Boolean = false
)

object GitHubUpdateChecker {
    private const val REPO_OWNER = "Ron015"
    private const val REPO_NAME = "RonBox"
    private const val USER_AGENT = "RonBoxApp"

    private const val LATEST_RELEASE_API = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"
    private const val RELEASES_LIST_API = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases?per_page=10"
    private const val LATEST_RELEASE_WEB = "https://github.com/$REPO_OWNER/$REPO_NAME/releases/latest"
    private val VERSION_JSON_ENDPOINTS = listOf(
        "https://raw.githubusercontent.com/$REPO_OWNER/$REPO_NAME/main/version.json",
        "https://cdn.jsdelivr.net/gh/$REPO_OWNER/$REPO_NAME@main/version.json"
    )

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    /**
     * Fetches the latest published release from GitHub Releases for Ron015/RonBox,
     * falling back to the releases list, web redirect, or optional version.json.
     */
    fun fetchLatestRelease(): RemoteReleaseInfo? {
        // 1. Primary: GitHub Releases /latest API
        fetchFromLatestApi()?.let { return it }

        // 2. Fallback: GitHub Releases list API (first non-draft, non-prerelease)
        fetchFromReleasesListApi()?.let { return it }

        // 3. Fallback: Web redirect on /releases/latest (avoids GitHub API rate limits)
        fetchFromWebRedirect()?.let { return it }

        // 4. Optional fallback: version.json if added to repo later
        fetchFromVersionJson()?.let { return it }

        return null
    }

    fun normalizeVersion(raw: String): String =
        raw.trim().removePrefix("v").removePrefix("V").trim()

    fun isVersionGreater(remote: String, local: String): Boolean {
        val cleanRemote = normalizeVersion(remote)
        val cleanLocal = normalizeVersion(local)
        if (cleanRemote.isEmpty() || cleanLocal.isEmpty()) return false

        val rParts = cleanRemote.split(".").mapNotNull { part ->
            part.takeWhile { it.isDigit() }.toIntOrNull()
        }
        val lParts = cleanLocal.split(".").mapNotNull { part ->
            part.takeWhile { it.isDigit() }.toIntOrNull()
        }
        if (rParts.isEmpty() || lParts.isEmpty()) return false

        val maxLen = maxOf(rParts.size, lParts.size)
        for (i in 0 until maxLen) {
            val rVal = rParts.getOrElse(i) { 0 }
            val lVal = lParts.getOrElse(i) { 0 }
            if (rVal > lVal) return true
            if (rVal < lVal) return false
        }
        return false
    }

    fun syntheticVersionCode(versionName: String): Int {
        val parts = normalizeVersion(versionName)
            .split(".")
            .mapNotNull { part -> part.takeWhile { it.isDigit() }.toIntOrNull() }
        val major = parts.getOrElse(0) { 0 }.coerceIn(0, 999)
        val minor = parts.getOrElse(1) { 0 }.coerceIn(0, 99)
        val patch = parts.getOrElse(2) { 0 }.coerceIn(0, 99)
        return major * 10000 + minor * 100 + patch
    }

    private fun fetchFromLatestApi(): RemoteReleaseInfo? {
        return try {
            val req = Request.Builder()
                .url(LATEST_RELEASE_API)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", USER_AGENT)
                .header("Cache-Control", "no-cache")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string()?.takeIf { it.isNotBlank() } ?: return null
                parseReleaseJson(JSONObject(body))
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchFromReleasesListApi(): RemoteReleaseInfo? {
        return try {
            val req = Request.Builder()
                .url(RELEASES_LIST_API)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", USER_AGENT)
                .header("Cache-Control", "no-cache")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string()?.takeIf { it.isNotBlank() } ?: return null
                val arr = JSONArray(body)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    if (obj.optBoolean("draft", false)) continue
                    if (obj.optBoolean("prerelease", false)) continue
                    parseReleaseJson(obj)?.let { return it }
                }
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchFromWebRedirect(): RemoteReleaseInfo? {
        return try {
            val noRedirectClient = client.newBuilder()
                .followRedirects(false)
                .followSslRedirects(false)
                .build()
            val req = Request.Builder()
                .url(LATEST_RELEASE_WEB)
                .header("User-Agent", USER_AGENT)
                .build()
            noRedirectClient.newCall(req).execute().use { resp ->
                val location = resp.header("Location")?.trim().orEmpty()
                if (!location.contains("/releases/tag/")) return null
                val tag = location.substringAfter("/releases/tag/").substringBefore('?').substringBefore('#').trim()
                val version = normalizeVersion(tag)
                if (version.isEmpty()) return null
                val releasePage = if (location.startsWith("http")) location else "https://github.com$location"
                RemoteReleaseInfo(
                    versionName = version,
                    versionCode = 0,
                    dedupVersionCode = syntheticVersionCode(version),
                    changelog = "New release v$version is available on GitHub.",
                    downloadUrl = releasePage,
                    releasePageUrl = releasePage,
                    isDirectApk = false
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchFromVersionJson(): RemoteReleaseInfo? {
        for (url in VERSION_JSON_ENDPOINTS) {
            try {
                val finalUrl = if (url.contains("jsdelivr")) "$url?t=${System.currentTimeMillis()}" else url
                val req = Request.Builder()
                    .url(finalUrl)
                    .header("User-Agent", USER_AGENT)
                    .header("Cache-Control", "no-cache")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val body = resp.body?.string()?.takeIf { it.isNotBlank() } ?: return@use
                    val json = JSONObject(body)
                    val versionName = normalizeVersion(json.optString("versionName", ""))
                    val versionCode = json.optInt("versionCode", 0)
                    val downloadUrl = json.optString("downloadUrl", "").trim()
                    if (downloadUrl.isEmpty() || (versionName.isEmpty() && versionCode <= 0)) return@use
                    return RemoteReleaseInfo(
                        versionName = versionName.ifEmpty { versionCode.toString() },
                        versionCode = versionCode,
                        dedupVersionCode = if (versionCode > 0) versionCode else syntheticVersionCode(versionName),
                        changelog = json.optString("changelog", "").trim(),
                        downloadUrl = downloadUrl,
                        releasePageUrl = LATEST_RELEASE_WEB,
                        isDirectApk = downloadUrl.lowercase().endsWith(".apk"),
                        isForceUpdate = json.optBoolean("forceUpdate", false)
                    )
                }
            } catch (_: Exception) {}
        }
        return null
    }

    private fun parseReleaseJson(obj: JSONObject): RemoteReleaseInfo? {
        if (obj.optBoolean("draft", false)) return null
        val tagName = obj.optString("tag_name", "").trim()
        val versionName = normalizeVersion(tagName)
        if (versionName.isEmpty()) return null

        val htmlUrl = obj.optString("html_url", LATEST_RELEASE_WEB).trim().ifEmpty { LATEST_RELEASE_WEB }
        val rawBody = obj.optString("body", "").trim()
        val cleanChangelog = rawBody
            .replace(Regex("\\*\\*([^*]+)\\*\\*"), "$1")
            .trim()
            .ifEmpty { "New release v$versionName is available on GitHub." }

        val assets = obj.optJSONArray("assets")
        var preferredApkUrl: String? = null
        var fallbackApkUrl: String? = null
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "").trim()
                val url = asset.optString("browser_download_url", "").trim()
                val contentType = asset.optString("content_type", "").lowercase()
                val isApk = name.endsWith(".apk", ignoreCase = true) ||
                    contentType == "application/vnd.android.package-archive"
                if (isApk && url.isNotEmpty()) {
                    if (name.contains("universal", ignoreCase = true)) {
                        preferredApkUrl = url
                        break
                    }
                    if (fallbackApkUrl == null) {
                        fallbackApkUrl = url
                    }
                }
            }
        }

        val apkUrl = preferredApkUrl ?: fallbackApkUrl
        val finalUrl = apkUrl ?: htmlUrl
        return RemoteReleaseInfo(
            versionName = versionName,
            versionCode = 0,
            dedupVersionCode = syntheticVersionCode(versionName),
            changelog = cleanChangelog,
            downloadUrl = finalUrl,
            releasePageUrl = htmlUrl,
            isDirectApk = apkUrl != null
        )
    }
}
