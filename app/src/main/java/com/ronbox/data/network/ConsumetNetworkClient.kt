package com.ronbox.data.network

import com.ronbox.data.model.CategorySection
import com.ronbox.data.model.MovieSubject
import com.ronbox.data.model.PlayInfo
import com.ronbox.data.model.StreamItem
import com.ronbox.data.preferences.PreferencesManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Consumet multi-provider client (self-host required; public api.consumet.org is dead).
 * Supports anime providers (gogoanime, zoro/hianime, animepahe) and movies (flixhq).
 */
object ConsumetNetworkClient {
    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(AppDohDns)
            .connectTimeout(18, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    private fun bases(prefs: PreferencesManager?): List<String> {
        val custom = prefs?.consumetBaseUrl?.trim()?.trimEnd('/')
        return buildList {
            if (!custom.isNullOrBlank()) add(custom)
            // Optional community mirrors — may go offline; custom URL preferred
            add("https://consumet-api-tau.vercel.app")
        }.distinct()
    }

    private fun get(url: String): String? {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "RonBox/1.6")
            .build()
        return try {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) null else resp.body?.string()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun getJson(prefs: PreferencesManager?, path: String): JSONObject? {
        for (base in bases(prefs)) {
            val body = get("$base$path") ?: continue
            return try {
                when {
                    body.trimStart().startsWith("[") -> JSONObject().put("results", JSONArray(body))
                    else -> JSONObject(body)
                }
            } catch (_: Exception) {
                null
            }
        }
        return null
    }

    private fun resultToSubject(o: JSONObject, prefix: String): MovieSubject {
        val id = o.optString("id").ifBlank { o.optString("animeId") }
        val title = o.optString("title").ifBlank { o.optString("name") }
        val image = o.optString("image").ifBlank { o.optString("poster") }.ifBlank { o.optString("cover") }
        val type = o.optString("type")
        return MovieSubject(
            id = "${prefix}_$id",
            name = title.ifBlank { "Title" },
            poster = image,
            description = o.optString("description"),
            rating = o.optString("rating").ifBlank { o.optString("score").takeIf { it.isNotBlank() } },
            isTvShow = !type.contains("movie", true) && !type.contains("Movie", false),
            deepLink = "consumet://$prefix/$id",
            itemType = "SUBJECT"
        )
    }

    private fun parseResults(json: JSONObject?, prefix: String): List<MovieSubject> {
        if (json == null) return emptyList()
        val arr = json.optJSONArray("results")
            ?: json.optJSONArray("data")
            ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            arr.optJSONObject(i)?.let { resultToSubject(it, prefix) }
        }
    }

    suspend fun searchAnime(query: String, provider: String = "gogoanime", prefs: PreferencesManager? = null): List<MovieSubject> =
        withContext(Dispatchers.IO) {
            val q = java.net.URLEncoder.encode(query, "UTF-8")
            parseResults(getJson(prefs, "/anime/$provider/$q"), "consumet_$provider")
        }

    suspend fun searchMovie(query: String, prefs: PreferencesManager? = null): List<MovieSubject> =
        withContext(Dispatchers.IO) {
            val q = java.net.URLEncoder.encode(query, "UTF-8")
            parseResults(getJson(prefs, "/movies/flixhq/$q"), "consumet_flixhq")
        }

    suspend fun search(query: String, prefs: PreferencesManager? = null): List<MovieSubject> = withContext(Dispatchers.IO) {
        val anime = searchAnime(query, "gogoanime", prefs)
        if (anime.isNotEmpty()) return@withContext anime
        searchAnime(query, "animepahe", prefs).ifEmpty { searchMovie(query, prefs) }
    }

    suspend fun getAnimeInfo(id: String, provider: String = "gogoanime", prefs: PreferencesManager? = null): MovieSubject? =
        withContext(Dispatchers.IO) {
            val clean = id.substringAfterLast('_')
            val json = getJson(prefs, "/anime/$provider/info/$clean") ?: return@withContext null
            resultToSubject(json, "consumet_$provider")
        }

    suspend fun watchEpisode(
        episodeId: String,
        provider: String = "gogoanime",
        prefs: PreferencesManager? = null
    ): PlayInfo = withContext(Dispatchers.IO) {
        val clean = episodeId.substringAfterLast('_')
        val json = getJson(prefs, "/anime/$provider/watch/$clean") ?: return@withContext PlayInfo()
        val sources = json.optJSONArray("sources") ?: return@withContext PlayInfo()
        val streams = mutableListOf<StreamItem>()
        for (i in 0 until sources.length()) {
            val s = sources.optJSONObject(i) ?: continue
            val url = s.optString("url").ifBlank { s.optString("file") }
            if (url.isBlank()) continue
            streams.add(StreamItem(quality = s.optString("quality").ifBlank { "Auto" }, url = url))
        }
        PlayInfo(streamList = streams)
    }

    suspend fun getHomeSections(prefs: PreferencesManager? = null): List<CategorySection> = withContext(Dispatchers.IO) {
        // Consumet has no universal home; use recent popular searches via provider top endpoints when available
        val recent = getJson(prefs, "/anime/gogoanime/recent-episodes")
        val items = parseResults(recent, "consumet_gogoanime")
        if (items.isEmpty()) emptyList()
        else listOf(CategorySection("Recent Episodes", "RECENT", items))
    }
}
