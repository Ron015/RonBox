package com.ronbox.data.network

import com.ronbox.data.model.CategorySection
import com.ronbox.data.model.Episode
import com.ronbox.data.model.EpisodeInfo
import com.ronbox.data.model.MovieSubject
import com.ronbox.data.model.PlayInfo
import com.ronbox.data.model.SeasonInfo
import com.ronbox.data.model.StreamItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

private const val MOVIE_SERIES_UA =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"

private val sharedMovieSeriesHttp: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .dns(AppDohDns)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
}

private fun encodeParam(value: String): String =
    URLEncoder.encode(value, "UTF-8").replace("+", "%20")

private fun httpGetString(url: String, headers: Map<String, String> = emptyMap()): String? {
    return try {
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", MOVIE_SERIES_UA)
        headers.forEach { (k, v) -> builder.header(k, v) }
        sharedMovieSeriesHttp.newCall(builder.build()).execute().use { resp ->
            if (!resp.isSuccessful) return null
            resp.body?.string()?.takeIf { it.isNotBlank() }
        }
    } catch (_: Exception) {
        null
    }
}

/**
 * Unofficial Pluto TV VOD client (guest boot session + v4/v3 VOD categories,
 * series seasons/episodes, and stitched HLS `.m3u8` movie/episode streams).
 * Strictly movies and TV series.
 */
object PlutoTvVodClient {
    const val PROVIDER_ID = "pluto"
    const val PREFIX = "pluto_"

    private const val BOOT_URL = "https://boot.pluto.tv/v4/start"
    private const val VOD_V4_BASE = "https://service-vod.clusters.pluto.tv/v4/vod"
    private const val VOD_V3_CATEGORIES = "https://api.pluto.tv/v3/vod/categories?includeItems=true&deviceType=web"
    private const val STITCHER_BASE = "https://cfd-v4-service-stitcher-use1-1.prd.pluto.tv"
    private const val LEGACY_STITCHER_BASE = "https://service-stitcher.clusters.pluto.tv"

    private data class PlutoSession(
        val token: String,
        val stitcherUrl: String,
        val stitcherParams: String,
        val clientId: String,
        val sid: String,
        val createdAtMs: Long
    )

    private val sessionMutex = Mutex()
    @Volatile
    private var cachedSession: PlutoSession? = null

    private val detailCache = ConcurrentHashMap<String, MovieSubject>()
    private val catalogCache = ConcurrentHashMap<String, MovieSubject>()
    private val streamUrlCache = ConcurrentHashMap<String, String>()
    private val episodeStreamCache = ConcurrentHashMap<String, String>() // "${seriesId}_${season}_${ep}" -> url

    private suspend fun getSession(forceRefresh: Boolean = false): PlutoSession? = sessionMutex.withLock {
        val existing = cachedSession
        val now = System.currentTimeMillis()
        if (!forceRefresh && existing != null && (now - existing.createdAtMs) < 35 * 60_000L) {
            return@withLock existing
        }
        val clientId = existing?.clientId ?: UUID.randomUUID().toString()
        val sid = UUID.randomUUID().toString()
        val url = "$BOOT_URL?appName=web&appVersion=8.0.0&clientID=$clientId" +
            "&clientModelNumber=1.0.0&deviceMake=Chrome&deviceModel=web&deviceType=web&deviceVersion=128" +
            "&serverSideAds=false&drmCapabilities=widevine:L3"
        val body = httpGetString(url) ?: return@withLock null
        val json = try { JSONObject(body) } catch (_: Exception) { return@withLock null }
        val token = json.optString("sessionToken").trim()
        if (token.isBlank()) return@withLock null
        val servers = json.optJSONObject("servers")
        val stitcher = servers?.optString("stitcher")?.takeIf { it.startsWith("http") } ?: STITCHER_BASE
        val stitcherParams = json.optString("stitcherParams").trim()
        val session = PlutoSession(
            token = token,
            stitcherUrl = stitcher.trimEnd('/'),
            stitcherParams = stitcherParams,
            clientId = clientId,
            sid = sid,
            createdAtMs = now
        )
        cachedSession = session
        session
    }

    private fun extractPoster(item: JSONObject): String {
        val covers = item.optJSONArray("covers")
        if (covers != null) {
            // Prefer vertical poster (aspectRatio 347:500 or "poster") then fallback to first
            var fallback = ""
            for (i in 0 until covers.length()) {
                val c = covers.optJSONObject(i) ?: continue
                val url = c.optString("url").trim()
                if (url.isBlank()) continue
                val aspect = c.optString("aspectRatio")
                if (aspect.contains("347") || aspect.contains("2:3") || aspect.contains("694")) return url
                if (fallback.isBlank()) fallback = url
            }
            if (fallback.isNotBlank()) return fallback
        }
        return item.optString("featuredImage")
            .ifBlank { item.optJSONObject("featuredImage")?.optString("path").orEmpty() }
            .ifBlank { item.optString("poster") }
    }

    private fun extractBackdrop(item: JSONObject): String {
        val covers = item.optJSONArray("covers")
        if (covers != null) {
            for (i in 0 until covers.length()) {
                val c = covers.optJSONObject(i) ?: continue
                val url = c.optString("url").trim()
                val aspect = c.optString("aspectRatio")
                if (url.isNotBlank() && (aspect.contains("16:9") || aspect.contains("1600") || aspect.contains("1920"))) {
                    return url
                }
            }
        }
        return extractPoster(item)
    }

    private fun extractStitchedUrl(item: JSONObject, session: PlutoSession?, isEpisode: Boolean = true): String? {
        val stitched = item.optJSONObject("stitched")
        val urls = stitched?.optJSONArray("urls")
        if (urls != null && urls.length() > 0) {
            for (i in 0 until urls.length()) {
                val u = urls.optJSONObject(i)?.optString("url")?.trim().orEmpty()
                if (u.contains(".m3u8", ignoreCase = true) || u.startsWith("http")) {
                    return appendSessionToken(u, session)
                }
            }
        }
        val path = stitched?.optString("path")?.trim().orEmpty()
        if (path.isNotBlank()) {
            val base = session?.stitcherUrl ?: LEGACY_STITCHER_BASE
            val full = if (path.startsWith("http")) path else "$base${if (path.startsWith("/")) "" else "/"}$path"
            return appendSessionToken(full, session)
        }
        val id = item.optString("_id").ifBlank { item.optString("id") }.trim()
        if (id.isNotBlank() && isEpisode) {
            val base = session?.stitcherUrl ?: LEGACY_STITCHER_BASE
            val params = session?.stitcherParams?.takeIf { it.isNotBlank() }
                ?: "appName=web&appVersion=8.0.0&deviceType=web&deviceMake=Chrome&deviceModel=web&deviceId=${session?.clientId ?: UUID.randomUUID()}&sid=${session?.sid ?: UUID.randomUUID()}&serverSideAds=false"
            return appendSessionToken("$base/stitch/hls/episode/$id/master.m3u8?$params", session)
        }
        return null
    }

    private fun appendSessionToken(rawUrl: String, session: PlutoSession?): String {
        val token = session?.token.orEmpty()
        if (token.isBlank() || rawUrl.contains("jwt=")) return rawUrl
        val sep = if (rawUrl.contains("?")) "&" else "?"
        return "$rawUrl${sep}jwt=$token"
    }

    private fun itemToSubject(item: JSONObject, session: PlutoSession?): MovieSubject? {
        val id = item.optString("_id").ifBlank { item.optString("id") }.trim()
        if (id.isBlank()) return null
        val name = item.optString("name").ifBlank { item.optString("title") }.trim()
        if (name.isBlank()) return null
        val type = item.optString("type").lowercase()
        val isSeries = type == "series" || type == "show" || type == "tv"
        val poster = extractPoster(item)
        val backdrop = extractBackdrop(item)
        val desc = item.optString("description").ifBlank { item.optString("summary") }.trim()
        val genre = item.optString("genre").trim()
        val rating = item.optString("rating").trim().takeIf { it.isNotBlank() }
        val durationMs = item.optLong("duration", 0L)
        val durText = if (durationMs > 60_000L) {
            val mins = (durationMs / 60_000L).toInt()
            val h = mins / 60
            val m = mins % 60
            if (h > 0) "${h}h ${m}m" else "${m}m"
        } else ""
        val year = Regex("\\b(19|20)\\d{2}\\b").find(
            item.optString("releaseDate").ifBlank { item.optString("slug") }
        )?.value

        val subjectId = "$PREFIX$id"
        if (!isSeries) {
            extractStitchedUrl(item, session, isEpisode = true)?.let { streamUrlCache[subjectId] = it }
        }
        val subject = MovieSubject(
            id = subjectId,
            name = name,
            poster = poster,
            backdrop = backdrop,
            description = desc.ifBlank { "Free on-demand ${if (isSeries) "series" else "movie"} on Pluto TV." },
            rating = rating,
            year = year,
            duration = durText,
            genres = buildList {
                if (genre.isNotBlank()) add(genre)
                add("Pluto TV")
            },
            isTvShow = isSeries,
            totalSeasons = 1,
            deepLink = "pluto://vod/$id",
            itemType = "SUBJECT"
        )
        detailCache[subjectId] = subject
        catalogCache[subjectId] = subject
        return subject
    }

    suspend fun getHomeSections(): List<CategorySection> = withContext(Dispatchers.IO) {
        val session = getSession()
        val headers = if (session != null) mapOf("Authorization" to "Bearer ${session.token}") else emptyMap()
        val v4Body = httpGetString("$VOD_V4_BASE/categories?includeItems=true&includeCategoryFields=iconSvg&offset=0&page=1", headers)
        val rawBody = v4Body ?: httpGetString(VOD_V3_CATEGORIES) ?: return@withContext emptyList()

        val categories = try {
            val trimmed = rawBody.trim()
            if (trimmed.startsWith("[")) JSONArray(trimmed)
            else JSONObject(trimmed).optJSONArray("categories") ?: JSONObject(trimmed).optJSONArray("data")
        } catch (_: Exception) {
            null
        } ?: return@withContext emptyList()

        val sections = mutableListOf<CategorySection>()
        for (i in 0 until categories.length().coerceAtMost(14)) {
            val cat = categories.optJSONObject(i) ?: continue
            val catName = cat.optString("name").trim()
            if (catName.isBlank()) continue
            val itemsArr = cat.optJSONArray("items") ?: continue
            val subjects = mutableListOf<MovieSubject>()
            for (j in 0 until itemsArr.length().coerceAtMost(25)) {
                val item = itemsArr.optJSONObject(j) ?: continue
                itemToSubject(item, session)?.let { subjects.add(it) }
            }
            if (subjects.isNotEmpty()) {
                sections.add(
                    CategorySection(
                        title = catName,
                        type = if (sections.isEmpty()) "BANNER" else "SUBJECTS_MOVIE",
                        items = subjects
                    )
                )
            }
        }
        sections
    }

    suspend fun search(query: String): List<MovieSubject> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isBlank()) return@withContext emptyList()
        if (catalogCache.isEmpty()) {
            runCatching { getHomeSections() }
        }
        val lower = q.lowercase()
        val localHits = catalogCache.values.filter {
            it.name.lowercase().contains(lower) || it.description.lowercase().contains(lower)
        }
        if (localHits.isNotEmpty()) return@withContext localHits.take(24)

        val session = getSession() ?: return@withContext emptyList()
        val headers = mapOf("Authorization" to "Bearer ${session.token}")
        val searchBody = httpGetString("$VOD_V4_BASE/search?q=${encodeParam(q)}&limit=20", headers)
            ?: return@withContext emptyList()
        val items = try {
            val root = JSONObject(searchBody)
            root.optJSONArray("data") ?: root.optJSONArray("items")
        } catch (_: Exception) {
            null
        } ?: return@withContext emptyList()

        val out = mutableListOf<MovieSubject>()
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            itemToSubject(item, session)?.let { out.add(it) }
        }
        out
    }

    suspend fun getTrending(): List<MovieSubject> =
        getHomeSections().flatMap { it.items }.distinctBy { it.id }.take(25)

    suspend fun getDetail(subjectId: String): MovieSubject? = withContext(Dispatchers.IO) {
        detailCache[subjectId]?.let { return@withContext it }
        val rawId = subjectId.removePrefix(PREFIX).trim()
        if (rawId.isBlank()) return@withContext null
        val session = getSession()
        val headers = if (session != null) mapOf("Authorization" to "Bearer ${session.token}") else emptyMap()
        val body = httpGetString("$VOD_V4_BASE/items?ids=${encodeParam(rawId)}", headers) ?: return@withContext null
        val arr = try {
            val trimmed = body.trim()
            if (trimmed.startsWith("[")) JSONArray(trimmed)
            else JSONObject(trimmed).optJSONArray("data") ?: JSONObject(trimmed).optJSONArray("items")
        } catch (_: Exception) {
            null
        } ?: return@withContext null
        val first = arr.optJSONObject(0) ?: return@withContext null
        itemToSubject(first, session)
    }

    suspend fun getEpisodes(subjectId: String, season: Int): List<Episode> = withContext(Dispatchers.IO) {
        val rawId = subjectId.removePrefix(PREFIX).trim()
        if (rawId.isBlank()) return@withContext emptyList()
        val session = getSession()
        val headers = if (session != null) mapOf("Authorization" to "Bearer ${session.token}") else emptyMap()
        val body = httpGetString("$VOD_V4_BASE/series/${encodeParam(rawId)}/seasons", headers)
            ?: return@withContext emptyList()
        val root = try { JSONObject(body) } catch (_: Exception) { return@withContext emptyList() }
        val seasons = root.optJSONArray("seasons") ?: return@withContext emptyList()
        val out = mutableListOf<Episode>()
        val seasonNumbers = mutableListOf<Int>()

        for (i in 0 until seasons.length()) {
            val sObj = seasons.optJSONObject(i) ?: continue
            val sNum = sObj.optInt("number", i + 1)
            seasonNumbers.add(sNum)
            val eps = sObj.optJSONArray("episodes") ?: continue
            for (j in 0 until eps.length()) {
                val e = eps.optJSONObject(j) ?: continue
                val epId = e.optString("_id").ifBlank { e.optString("id") }
                val epNum = e.optInt("number", j + 1)
                val title = e.optString("name").ifBlank { "Episode $epNum" }
                extractStitchedUrl(e, session, isEpisode = true)?.let { streamUrl ->
                    episodeStreamCache["${subjectId}_${sNum}_${epNum}"] = streamUrl
                }
                if (sNum == season || (season <= 1 && i == 0)) {
                    val durMs = e.optLong("duration", 0L)
                    val dur = if (durMs > 60_000L) "${(durMs / 60_000L).toInt()} min" else "40 min"
                    out.add(
                        Episode(
                            episodeId = "${subjectId}_S${sNum}_E${epNum}_${epId}",
                            title = title,
                            episodeNumber = epNum,
                            seasonNumber = sNum,
                            duration = dur,
                            stillPath = extractPoster(e)
                        )
                    )
                }
            }
        }
        detailCache[subjectId]?.let { existing ->
            val maxSeason = seasonNumbers.maxOrNull() ?: 1
            if (maxSeason != existing.totalSeasons) {
                detailCache[subjectId] = existing.copy(totalSeasons = maxSeason, isTvShow = true)
            }
        }
        out
    }

    suspend fun getPlayInfo(subjectId: String, season: Int = 0, episode: Int = 0): PlayInfo =
        withContext(Dispatchers.IO) {
            val session = getSession()
            val direct = if (episode > 0) {
                episodeStreamCache["${subjectId}_${season.coerceAtLeast(1)}_${episode}"]
                    ?: run {
                        getEpisodes(subjectId, season.coerceAtLeast(1))
                        episodeStreamCache["${subjectId}_${season.coerceAtLeast(1)}_${episode}"]
                    }
            } else {
                streamUrlCache[subjectId] ?: run {
                    val rawId = subjectId.removePrefix(PREFIX).trim()
                    if (rawId.isNotBlank()) {
                        val base = session?.stitcherUrl ?: LEGACY_STITCHER_BASE
                        val params = session?.stitcherParams?.takeIf { it.isNotBlank() }
                            ?: "appName=web&appVersion=8.0.0&deviceType=web&deviceMake=Chrome&deviceModel=web&serverSideAds=false"
                        appendSessionToken("$base/stitch/hls/episode/$rawId/master.m3u8?$params", session)
                    } else null
                }
            }

            if (direct.isNullOrBlank()) return@withContext PlayInfo()
            PlayInfo(
                streamList = listOf(
                    StreamItem(
                        quality = "HLS Auto",
                        url = direct,
                        size = "Pluto TV"
                    )
                )
            )
        }
}

/**
 * Unofficial Stremio Cinemeta catalog client (`v3-cinemeta.strem.io`).
 * Strictly Movies and TV Series with IMDb IDs, posters, ratings, genres, cast,
 * and full seasons/episodes. Playback auto-resolves across RonBox's playable servers.
 */
object CinemetaClient {
    const val PROVIDER_ID = "cinemeta"
    const val PREFIX = "cinemeta_"

    private const val BASE = "https://v3-cinemeta.strem.io"
    private val detailCache = ConcurrentHashMap<String, MovieSubject>()

    private fun parseMetaToSubject(o: JSONObject, fallbackType: String = "movie"): MovieSubject? {
        val rawId = o.optString("id").trim()
        if (rawId.isBlank()) return null
        val type = o.optString("type").ifBlank { fallbackType }.lowercase()
        val isTv = type == "series" || type == "tv"
        val name = o.optString("name").trim().ifBlank { return null }
        val poster = o.optString("poster").trim()
        val backdrop = o.optString("background").ifBlank { poster }.trim()
        val desc = o.optString("description").trim()
        val rating = o.optString("imdbRating").takeIf { it.isNotBlank() && it != "0" && it != "null" }
        val releaseInfo = o.optString("releaseInfo")
        val year = Regex("\\b(19|20)\\d{2}\\b").find(releaseInfo)?.value
            ?: o.optString("year").take(4).takeIf { it.matches(Regex("\\d{4}")) }
        val genres = mutableListOf<String>()
        o.optJSONArray("genres")?.let { arr ->
            for (i in 0 until arr.length().coerceAtMost(4)) {
                val g = arr.optString(i).trim()
                if (g.isNotBlank()) genres.add(g)
            }
        }
        val seasonMap = linkedMapOf<Int, MutableList<EpisodeInfo>>()
        o.optJSONArray("videos")?.let { videos ->
            for (i in 0 until videos.length()) {
                val v = videos.optJSONObject(i) ?: continue
                val s = v.optInt("season", 0)
                val e = v.optInt("episode", v.optInt("number", 0))
                if (s <= 0 || e <= 0) continue
                val epTitle = v.optString("name").ifBlank { v.optString("title") }.ifBlank { "Episode $e" }
                val epStill = v.optString("thumbnail").trim()
                seasonMap.getOrPut(s) { mutableListOf() }.add(
                    EpisodeInfo(
                        episode = e,
                        title = epTitle,
                        duration = "45 min",
                        stillPath = epStill
                    )
                )
            }
        }
        val seasonsList = seasonMap.keys.sorted().map { s ->
            SeasonInfo(season = s, episodeList = seasonMap[s].orEmpty().sortedBy { it.episode })
        }

        val id = "${PREFIX}${if (isTv) "series" else "movie"}_$rawId"
        val subject = MovieSubject(
            id = id,
            name = name,
            poster = poster,
            backdrop = backdrop,
            description = desc.ifBlank { "Browse IMDb metadata & switch to any playable server above." },
            rating = rating,
            year = year,
            genres = genres.ifEmpty { listOf(if (isTv) "Series" else "Movie") },
            isTvShow = isTv,
            totalSeasons = seasonsList.size.coerceAtLeast(1),
            seasonList = seasonsList,
            deepLink = "imdb://title/$rawId",
            itemType = "SUBJECT"
        )
        detailCache[id] = subject
        return subject
    }

    private fun fetchCatalog(path: String, type: String): List<MovieSubject> {
        val body = httpGetString("$BASE$path") ?: return emptyList()
        val metas = try {
            JSONObject(body).optJSONArray("metas")
        } catch (_: Exception) {
            null
        } ?: return emptyList()
        val out = ArrayList<MovieSubject>(metas.length().coerceAtMost(30))
        for (i in 0 until metas.length().coerceAtMost(30)) {
            val m = metas.optJSONObject(i) ?: continue
            parseMetaToSubject(m, type)?.let { out.add(it) }
        }
        return out
    }

    suspend fun getHomeSections(): List<CategorySection> = withContext(Dispatchers.IO) {
        coroutineScope {
            val topMovies = async { fetchCatalog("/catalog/movie/top.json", "movie") }
            val topSeries = async { fetchCatalog("/catalog/series/top.json", "series") }
            val action = async { fetchCatalog("/catalog/movie/top/genre=Action.json", "movie") }
            val scifi = async { fetchCatalog("/catalog/series/top/genre=Sci-Fi.json", "series") }
            val horror = async { fetchCatalog("/catalog/movie/top/genre=Horror.json", "movie") }
            val comedy = async { fetchCatalog("/catalog/movie/top/genre=Comedy.json", "movie") }
            buildList {
                val tm = topMovies.await()
                val ts = topSeries.await()
                val ac = action.await()
                val sf = scifi.await()
                val hr = horror.await()
                val co = comedy.await()
                if (tm.isNotEmpty()) add(CategorySection("Top Movies", "BANNER", tm))
                if (ts.isNotEmpty()) add(CategorySection("Popular TV Series", "SUBJECTS_MOVIE", ts))
                if (ac.isNotEmpty()) add(CategorySection("Action Movies", "SUBJECTS_MOVIE", ac))
                if (sf.isNotEmpty()) add(CategorySection("Sci-Fi Series", "SUBJECTS_MOVIE", sf))
                if (hr.isNotEmpty()) add(CategorySection("Horror Movies", "SUBJECTS_MOVIE", hr))
                if (co.isNotEmpty()) add(CategorySection("Comedy Movies", "SUBJECTS_MOVIE", co))
            }
        }
    }

    suspend fun search(query: String): List<MovieSubject> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isBlank()) return@withContext emptyList()
        val encoded = encodeParam(q)
        coroutineScope {
            val movies = async { fetchCatalog("/catalog/movie/top/search=$encoded.json", "movie") }
            val series = async { fetchCatalog("/catalog/series/top/search=$encoded.json", "series") }
            (movies.await().take(15) + series.await().take(15)).distinctBy { it.id }
        }
    }

    suspend fun getTrending(): List<MovieSubject> =
        fetchCatalog("/catalog/movie/top.json", "movie").take(25)

    suspend fun getDetail(subjectId: String): MovieSubject? = withContext(Dispatchers.IO) {
        val rest = subjectId.removePrefix(PREFIX)
        val type = if (rest.startsWith("series_")) "series" else "movie"
        val imdbId = rest.removePrefix("series_").removePrefix("movie_")
        val body = httpGetString("$BASE/meta/$type/${encodeParam(imdbId)}.json")
            ?: return@withContext detailCache[subjectId]
        val meta = try {
            JSONObject(body).optJSONObject("meta")
        } catch (_: Exception) {
            null
        } ?: return@withContext detailCache[subjectId]
        parseMetaToSubject(meta, type)
    }

    suspend fun getEpisodes(subjectId: String, season: Int): List<Episode> = withContext(Dispatchers.IO) {
        val detail = detailCache[subjectId]?.takeIf { it.seasonList.isNotEmpty() }
            ?: getDetail(subjectId)
            ?: return@withContext emptyList()
        val sInfo = detail.seasonList.find { it.season == season } ?: detail.seasonList.firstOrNull()
        sInfo?.episodeList?.map { ep ->
            Episode(
                episodeId = "${subjectId}_S${sInfo.season}_E${ep.episode}",
                title = ep.title,
                episodeNumber = ep.episode,
                seasonNumber = sInfo.season,
                duration = ep.duration,
                stillPath = ep.stillPath
            )
        }.orEmpty()
    }
}
