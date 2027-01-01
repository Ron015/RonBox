package com.ronbox.util

import android.util.Log
import com.ronbox.data.model.SubtitleItem
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * SubDL subtitle search fallback (https://subdl.com).
 * Used when OpenSubtitles returns nothing. Optional API key via PreferencesManager.
 */
object SubDlHelper {
    private const val TAG = "SubDlHelper"
    private const val BASE = "https://api.subdl.com/api/v1/subtitles"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    /**
     * @param apiKey optional SubDL API key (free tier available)
     */
    fun search(
        title: String,
        language: String = "en",
        season: Int? = null,
        episode: Int? = null,
        isMovie: Boolean = true,
        apiKey: String? = null
    ): SubtitleItem? {
        val cleaned = title.trim()
        if (cleaned.isBlank()) return null
        return try {
            val type = if (isMovie) "movie" else "tv"
            val q = URLEncoder.encode(cleaned, "UTF-8")
            val lang = language.ifBlank { "en" }
            val sb = StringBuilder("$BASE?type=$type&languages=$lang&film_name=$q")
            if (!apiKey.isNullOrBlank()) sb.append("&api_key=").append(URLEncoder.encode(apiKey, "UTF-8"))
            if (!isMovie && season != null) sb.append("&season_number=").append(season)
            if (!isMovie && episode != null) sb.append("&episode_number=").append(episode)

            val req = Request.Builder()
                .url(sb.toString())
                .header("Accept", "application/json")
                .header("User-Agent", "RonBox/1.6")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    Log.w(TAG, "SubDL HTTP ${resp.code}")
                    return null
                }
                val root = JSONObject(resp.body?.string().orEmpty())
                if (!root.optBoolean("status", true) && root.has("status")) {
                    // some responses use status:false
                }
                val subs = root.optJSONArray("subtitles") ?: root.optJSONArray("data") ?: return null
                if (subs.length() == 0) return null
                val first = subs.optJSONObject(0) ?: return null
                val url = first.optString("url").ifBlank {
                    first.optString("download_link")
                }.ifBlank {
                    val zip = first.optString("zip_download_link")
                    zip
                }
                if (url.isBlank()) return null
                SubtitleItem(
                    language = lang,
                    url = url,
                    format = if (url.endsWith(".vtt", true)) "vtt" else "srt"
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "SubDL search failed: ${e.message}")
            null
        }
    }
}
