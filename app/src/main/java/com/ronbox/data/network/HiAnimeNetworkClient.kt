package com.ronbox.data.network

import com.ronbox.data.model.CategorySection
import com.ronbox.data.model.Episode
import com.ronbox.data.model.MovieSubject
import com.ronbox.data.model.PlayInfo
import com.ronbox.data.model.StreamItem
import com.ronbox.data.preferences.PreferencesManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * HiAnime / aniwatch-api client.
 * Base URL is configurable (self-host recommended). Default tries common public mirrors.
 *
 * Expected aniwatch-api v2-style paths:
 *  GET /api/v2/hianime/home
 *  GET /api/v2/hianime/search?q=
 *  GET /api/v2/hianime/anime/{id}
 *  GET /api/v2/hianime/anime/{id}/episodes
 *  GET /api/v2/hianime/episode/sources?animeEpisodeId=...&server=hd-1&category=sub
 */
object HiAnimeNetworkClient {
    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(AppDohDns)
            .connectTimeout(18, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private fun bases(prefs: PreferencesManager?): List<String> {
        val custom = prefs?.hiAnimeBaseUrl?.trim()?.trimEnd('/')
        val defaults = listOf(
            "https://aniwatch-api-gamma-lilac.vercel.app",
            "https://api-anime-rouge.vercel.app"
        )
        return buildList {
            if (!custom.isNullOrBlank()) add(custom)
            // filter broken placeholder
            addAll(defaults.map { it.replace(" ", "") }.filter { it.startsWith("http") })
        }.distinct()
    }

    private fun getJson(url: String): JSONObject? {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "RonBox/1.6 (Android)")
            .build()
        return try {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return null
                JSONObject(body)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun firstWorking(prefs: PreferencesManager?, pathAndQuery: String): JSONObject? {
        for (base in bases(prefs)) {
            val json = getJson("$base$pathAndQuery") ?: continue
            // aniwatch returns { success, data } or direct data
            if (json.has("data") || json.has("animes") || json.has("results") || json.has("episodes") || json.has("sources")) {
                return json
            }
            if (json.optBoolean("success", false)) return json
        }
        return null
    }

    private fun animeObjToSubject(o: JSONObject, idHint: String? = null): MovieSubject {
        val id = o.optString("id").ifBlank { idHint ?: o.optString("animeId") }.ifBlank { o.optString("anime_id") }
        val name = o.optString("name").ifBlank { o.optString("title") }.ifBlank { o.optString("animeTitle") }
        val poster = o.optString("poster").ifBlank {
            o.optString("image")
        }.ifBlank { o.optJSONObject("poster")?.optString("url").orEmpty() }
        val desc = o.optString("description").ifBlank { o.optString("synopsis") }
        val type = o.optString("type").ifBlank { o.optString("format") }
        val rating = o.optString("rating").ifBlank {
            o.optDouble("score", 0.0).takeIf { it > 0 }?.toString()
        }
        return MovieSubject(
            id = "hianime_${id}",
            name = name.ifBlank { "Anime" },
            poster = poster,
            description = desc,
            rating = rating,
            isTvShow = !type.contains("movie", ignoreCase = true),
            deepLink = "hianime://anime/$id",
            itemType = "SUBJECT"
        )
    }

    private fun extractAnimeList(json: JSONObject): List<MovieSubject> {
        val data = json.optJSONObject("data") ?: json
        val arrays = listOf("animes", "results", "trendingAnimes", "latestEpisodeAnimes", "topAiringAnimes", "mostPopularAnimes", "spotlightAnimes")
        val out = linkedMapOf<String, MovieSubject>()
        for (key in arrays) {
            val arr = data.optJSONArray(key) ?: continue
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val s = animeObjToSubject(o)
                if (s.id != "hianime_") out[s.id] = s
            }
        }
        // nested home shape
        val home = data.optJSONObject("home") ?: data
        for (key in arrays) {
            val arr = home.optJSONArray(key) ?: continue
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val s = animeObjToSubject(o)
                if (s.id != "hianime_") out[s.id] = s
            }
        }
        return out.values.toList()
    }

    suspend fun search(query: String, prefs: PreferencesManager? = null): List<MovieSubject> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val q = java.net.URLEncoder.encode(query, "UTF-8")
        val json = firstWorking(prefs, "/api/v2/hianime/search?q=$q")
            ?: firstWorking(prefs, "/api/v2/hianime/search/suggestion?q=$q")
            ?: return@withContext emptyList()
        extractAnimeList(json)
    }

    suspend fun getHomeSections(prefs: PreferencesManager? = null): List<CategorySection> = withContext(Dispatchers.IO) {
        val json = firstWorking(prefs, "/api/v2/hianime/home")
            ?: firstWorking(prefs, "/api/v2/hianime/home/")
            ?: return@withContext emptyList()
        val data = json.optJSONObject("data") ?: json
        val sections = mutableListOf<CategorySection>()
        fun add(title: String, key: String) {
            val arr = data.optJSONArray(key) ?: return
            val items = (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { animeObjToSubject(it) }
            }.filter { it.id != "hianime_" }
            if (items.isNotEmpty()) sections.add(CategorySection(title, key.uppercase(), items))
        }
        add("Spotlight", "spotlightAnimes")
        add("Trending", "trendingAnimes")
        add("Latest Episodes", "latestEpisodeAnimes")
        add("Top Airing", "topAiringAnimes")
        add("Most Popular", "mostPopularAnimes")
        add("Top 10", "top10Animes")
        if (sections.isEmpty()) {
            val flat = extractAnimeList(json)
            if (flat.isNotEmpty()) sections.add(CategorySection("HiAnime", "HOME", flat))
        }
        sections
    }

    suspend fun getEpisodes(animeId: String, prefs: PreferencesManager? = null): List<Episode> = withContext(Dispatchers.IO) {
        val clean = animeId.removePrefix("hianime_")
        val json = firstWorking(prefs, "/api/v2/hianime/anime/$clean/episodes")
            ?: firstWorking(prefs, "/api/v2/hianime/anime/episodes/$clean")
            ?: return@withContext emptyList()
        val data = json.optJSONObject("data") ?: json
        val arr = data.optJSONArray("episodes") ?: data.optJSONArray("data") ?: return@withContext emptyList()
        val out = ArrayList<Episode>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val epId = o.optString("episodeId").ifBlank { o.optString("id") }
            val num = o.optInt("number", o.optInt("episode", i + 1))
            val title = o.optString("title").ifBlank { "Episode $num" }
            out.add(
                Episode(
                    episodeId = "hianime_${clean}_$epId",
                    title = title,
                    episodeNumber = num,
                    seasonNumber = 1
                )
            )
        }
        out
    }

    suspend fun resolveSources(
        episodeId: String,
        category: String = "sub",
        prefs: PreferencesManager? = null
    ): PlayInfo = withContext(Dispatchers.IO) {
        val clean = episodeId.removePrefix("hianime_")
        // episodeId may be animeId?ep=1 style — pass through encoded
        val encoded = java.net.URLEncoder.encode(clean, "UTF-8")
        val json = firstWorking(prefs, "/api/v2/hianime/episode/sources?animeEpisodeId=$encoded&server=hd-1&category=$category")
            ?: firstWorking(prefs, "/api/v2/hianime/episode/sources?animeEpisodeId=$encoded&category=$category")
            ?: return@withContext PlayInfo()
        val data = json.optJSONObject("data") ?: json
        val sources = data.optJSONArray("sources") ?: return@withContext PlayInfo()
        val streams = mutableListOf<StreamItem>()
        for (i in 0 until sources.length()) {
            val s = sources.optJSONObject(i) ?: continue
            val url = s.optString("url").ifBlank { s.optString("file") }
            if (url.isBlank()) continue
            val quality = s.optString("quality").ifBlank { s.optString("type").ifBlank { "Auto" } }
            streams.add(StreamItem(quality = quality, url = url))
        }
        PlayInfo(streamList = streams)
    }
}
