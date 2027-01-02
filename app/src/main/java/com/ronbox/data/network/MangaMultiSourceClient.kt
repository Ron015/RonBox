package com.ronbox.data.network

import android.content.Context
import com.ronbox.data.model.MangaChapter
import com.ronbox.data.model.MangaItem
import com.ronbox.data.model.MangaPageSet
import com.ronbox.data.model.MangaReaderMode
import com.ronbox.data.model.MangaReadingProgress
import com.ronbox.data.model.MangaSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Multi-source, multi-language Manga aggregator combining:
 *  1. MangaDex (https://api.mangadex.org) — rich multi-language catalog & @at-home reader
 *  2. ComicK   (https://api.comick.io / fallback api.comick.fun) — fast chapters & multi-lang scans
 *  3. Jikan/MAL (https://api.jikan.moe/v4) — metadata & discovery fallback
 *
 * Titles are deduplicated across sources by normalized name while preserving all
 * per-source IDs so users can switch source or language live in Detail & Reader.
 */
object MangaMultiSourceClient {
    private val comickHosts = listOf("https://api.comick.io", "https://api.comick.fun")
    private const val COMICK_REFERER = "https://comick.io/"
    private const val JIKAN_BASE = "https://api.jikan.moe/v4"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(AppDohDns)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(18, TimeUnit.SECONDS)
            .build()
    }

    private fun getString(url: String, referer: String = ""): String? {
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "Mozilla/5.0 (Android 14; Mobile) RonBox/1.17")
        if (referer.isNotBlank()) builder.header("Referer", referer)
        return try {
            client.newCall(builder.build()).execute().use { resp ->
                if (!resp.isSuccessful) null else resp.body?.string()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun getJsonArray(url: String, referer: String = ""): JSONArray? {
        val body = getString(url, referer)?.trim() ?: return null
        return try {
            when {
                body.startsWith("[") -> JSONArray(body)
                body.startsWith("{") -> JSONObject(body).optJSONArray("data")
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun getJsonObject(url: String, referer: String = ""): JSONObject? {
        val body = getString(url, referer)?.trim() ?: return null
        return try {
            JSONObject(body)
        } catch (_: Exception) {
            null
        }
    }

    private fun normalizeTitle(title: String): String =
        title.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()

    private fun comickCoverUrl(b2Key: String?): String =
        if (b2Key.isNullOrBlank()) "" else "https://meo.comick.pictures/$b2Key"

    private fun comickGetArray(pathAndQuery: String): JSONArray? {
        for (host in comickHosts) {
            val arr = getJsonArray("$host$pathAndQuery", COMICK_REFERER)
            if (arr != null && arr.length() > 0) return arr
        }
        return null
    }

    private fun comickGetObject(pathAndQuery: String): JSONObject? {
        for (host in comickHosts) {
            val obj = getJsonObject("$host$pathAndQuery", COMICK_REFERER)
            if (obj != null) return obj
        }
        return null
    }

    private fun parseComickItem(o: JSONObject): MangaItem? {
        val hid = o.optString("hid").ifBlank { o.optString("slug") }.ifBlank { return null }
        val title = o.optString("title").ifBlank { o.optString("slug") }.ifBlank { return null }
        val covers = o.optJSONArray("md_covers")
        val b2Key = covers?.optJSONObject(0)?.optString("b2key")
        val year = o.optInt("year").takeIf { it > 0 }?.toString().orEmpty()
        val rating = o.optString("bayesian_rating").takeIf { it.isNotBlank() && it != "null" }.orEmpty()
        val lastCh = o.optString("last_chapter").takeIf { it.isNotBlank() && it != "null" }.orEmpty()
        val desc = o.optString("desc").takeIf { it.isNotBlank() && it != "null" }.orEmpty()
        val status = when (o.optInt("status", 0)) {
            1 -> "Ongoing"
            2 -> "Completed"
            3 -> "Cancelled"
            4 -> "Hiatus"
            else -> ""
        }
        return MangaItem(
            key = "ck_$hid",
            title = title,
            coverUrl = comickCoverUrl(b2Key),
            bannerUrl = comickCoverUrl(b2Key),
            description = desc,
            status = status,
            year = year,
            rating = rating,
            primarySource = MangaSource.COMICK,
            sourceIds = mapOf(MangaSource.COMICK to hid),
            latestChapter = lastCh
        )
    }

    private fun parseJikanItem(o: JSONObject): MangaItem? {
        val malId = o.optInt("mal_id", 0)
        if (malId <= 0) return null
        val title = o.optString("title_english").takeIf { it.isNotBlank() && it != "null" }
            ?: o.optString("title").ifBlank { return null }
        val cover = o.optJSONObject("images")?.optJSONObject("jpg")?.optString("large_image_url")
            ?.takeIf { it.isNotBlank() }
            ?: o.optJSONObject("images")?.optJSONObject("jpg")?.optString("image_url").orEmpty()
        val genres = mutableListOf<String>()
        o.optJSONArray("genres")?.let { arr ->
            for (i in 0 until minOf(arr.length(), 6)) {
                val n = arr.optJSONObject(i)?.optString("name")
                if (!n.isNullOrBlank()) genres.add(n)
            }
        }
        val author = o.optJSONArray("authors")?.optJSONObject(0)?.optString("name").orEmpty()
        val score = o.optDouble("score", 0.0).takeIf { it > 0 }?.let { String.format(java.util.Locale.US, "%.1f", it) }.orEmpty()
        val chapters = o.optInt("chapters", 0).takeIf { it > 0 }?.toString().orEmpty()
        val year = o.optJSONObject("published")?.optJSONObject("prop")?.optJSONObject("from")?.optInt("year", 0)
            ?.takeIf { it > 0 }?.toString().orEmpty()
        return MangaItem(
            key = "mal_$malId",
            title = title,
            coverUrl = cover,
            bannerUrl = cover,
            description = o.optString("synopsis").takeIf { it.isNotBlank() && it != "null" }.orEmpty(),
            status = o.optString("status").takeIf { it.isNotBlank() && it != "null" }.orEmpty(),
            year = year,
            author = author,
            rating = score,
            genres = genres,
            primarySource = MangaSource.JIKAN,
            sourceIds = mapOf(MangaSource.JIKAN to malId.toString()),
            latestChapter = chapters
        )
    }

    private suspend fun comickTrending(limit: Int = 20): List<MangaItem> = withContext(Dispatchers.IO) {
        val arr = comickGetArray("/v1.0/search?tachiyomi=true&sort=follow&limit=$limit") ?: return@withContext emptyList()
        (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { parseComickItem(it) } }
    }

    private suspend fun comickLatest(language: String, limit: Int = 20): List<MangaItem> = withContext(Dispatchers.IO) {
        val lang = language.ifBlank { "en" }
        val arr = comickGetArray("/v1.0/search?tachiyomi=true&sort=uploaded&lang=${URLEncoder.encode(lang, "UTF-8")}&limit=$limit")
            ?: return@withContext emptyList()
        (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { parseComickItem(it) } }
    }

    private suspend fun comickSearch(query: String, limit: Int = 20): List<MangaItem> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val q = URLEncoder.encode(query, "UTF-8")
        val arr = comickGetArray("/v1.0/search?q=$q&tachiyomi=true&limit=$limit") ?: return@withContext emptyList()
        (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { parseComickItem(it) } }
    }

    private suspend fun jikanTop(limit: Int = 18): List<MangaItem> = withContext(Dispatchers.IO) {
        val arr = getJsonArray("$JIKAN_BASE/top/manga?limit=$limit&filter=bypopularity") ?: return@withContext emptyList()
        (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { parseJikanItem(it) } }
    }

    private suspend fun jikanSearch(query: String, limit: Int = 16): List<MangaItem> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val q = URLEncoder.encode(query, "UTF-8")
        val arr = getJsonArray("$JIKAN_BASE/manga?q=$q&limit=$limit&order_by=popularity") ?: return@withContext emptyList()
        (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { parseJikanItem(it) } }
    }

    /**
     * Merges items from multiple sources, deduplicating by normalized title and preserving
     * all source IDs so readers can seamlessly switch sources per title.
     */
    private fun mergeItems(groups: List<List<MangaItem>>): List<MangaItem> {
        val merged = LinkedHashMap<String, MangaItem>()
        for (list in groups) {
            for (item in list) {
                val norm = normalizeTitle(item.title)
                if (norm.isBlank()) continue
                val existing = merged[norm]
                if (existing == null) {
                    merged[norm] = item
                } else {
                    merged[norm] = existing.copy(
                        coverUrl = existing.coverUrl.ifBlank { item.coverUrl },
                        bannerUrl = existing.bannerUrl.ifBlank { item.bannerUrl },
                        description = existing.description.ifBlank { item.description },
                        status = existing.status.ifBlank { item.status },
                        year = existing.year.ifBlank { item.year },
                        author = existing.author.ifBlank { item.author },
                        rating = existing.rating.ifBlank { item.rating },
                        genres = if (existing.genres.isNotEmpty()) existing.genres else item.genres,
                        sourceIds = existing.sourceIds + item.sourceIds,
                        availableLanguages = (existing.availableLanguages + item.availableLanguages).distinct(),
                        latestChapter = existing.latestChapter.ifBlank { item.latestChapter }
                    )
                }
            }
        }
        return com.ronbox.data.preferences.AdultContentFilter.filterManga(merged.values.toList())
    }

    suspend fun fetchHomeCatalog(
        language: String = "en",
        sourceFilter: MangaSource = MangaSource.ALL
    ): Pair<List<MangaItem>, List<MangaItem>> = coroutineScope {
        val mdPop = if (sourceFilter == MangaSource.ALL || sourceFilter == MangaSource.MANGADEX) {
            async { MangaDexNetworkClient.popularItems(language, 24) }
        } else null
        val mdLatest = if (sourceFilter == MangaSource.ALL || sourceFilter == MangaSource.MANGADEX) {
            async { MangaDexNetworkClient.latestItems(language, 20) }
        } else null
        val ckPop = if (sourceFilter == MangaSource.ALL || sourceFilter == MangaSource.COMICK) {
            async { comickTrending(20) }
        } else null
        val ckLatest = if (sourceFilter == MangaSource.ALL || sourceFilter == MangaSource.COMICK) {
            async { comickLatest(language, 18) }
        } else null
        val malPop = if (sourceFilter == MangaSource.ALL || sourceFilter == MangaSource.JIKAN) {
            async { jikanTop(18) }
        } else null

        val trending = mergeItems(
            listOfNotNull(
                mdPop?.await(),
                ckPop?.await(),
                malPop?.await()
            )
        )
        val latest = mergeItems(
            listOfNotNull(
                mdLatest?.await(),
                ckLatest?.await()
            )
        ).ifEmpty { trending }

        trending to latest
    }

    suspend fun searchMultiSource(
        query: String,
        language: String = "en",
        sourceFilter: MangaSource = MangaSource.ALL
    ): List<MangaItem> = coroutineScope {
        if (query.isBlank() || com.ronbox.data.preferences.AdultContentFilter.isBlockedQuery(query)) {
            return@coroutineScope emptyList()
        }
        val md = if (sourceFilter == MangaSource.ALL || sourceFilter == MangaSource.MANGADEX) {
            async { MangaDexNetworkClient.searchItems(query, language, 20) }
        } else null
        val ck = if (sourceFilter == MangaSource.ALL || sourceFilter == MangaSource.COMICK) {
            async { comickSearch(query, 20) }
        } else null
        val mal = if (sourceFilter == MangaSource.ALL || sourceFilter == MangaSource.JIKAN) {
            async { jikanSearch(query, 15) }
        } else null
        mergeItems(listOfNotNull(md?.await(), ck?.await(), mal?.await()))
    }

    /**
     * Resolves chapters for a given MangaItem, preferring `preferredSource`, and automatically
     * falling back to searching MangaDex/ComicK by title if the selected source is missing an ID
     * or returns no chapters for the chosen language.
     */
    suspend fun fetchChapters(
        manga: MangaItem,
        language: String = "en",
        preferredSource: MangaSource = manga.primarySource
    ): Pair<MangaSource, List<MangaChapter>> = withContext(Dispatchers.IO) {
        val candidateOrder = buildList {
            if (preferredSource == MangaSource.MANGADEX || preferredSource == MangaSource.COMICK) {
                add(preferredSource)
            }
            if (!contains(MangaSource.MANGADEX)) add(MangaSource.MANGADEX)
            if (!contains(MangaSource.COMICK)) add(MangaSource.COMICK)
        }

        for (src in candidateOrder) {
            val resolvedId = manga.sourceIds[src] ?: resolveSourceIdByTitle(manga.title, src)
            if (resolvedId.isNullOrBlank()) continue
            val chapters = when (src) {
                MangaSource.MANGADEX -> MangaDexNetworkClient.getChapters(resolvedId, language, limit = 100)
                MangaSource.COMICK -> getComickChapters(resolvedId, language)
                else -> emptyList()
            }
            if (chapters.isNotEmpty()) {
                return@withContext src to chapters
            }
        }
        preferredSource to emptyList()
    }

    private suspend fun resolveSourceIdByTitle(title: String, source: MangaSource): String? {
        val target = normalizeTitle(title)
        return when (source) {
            MangaSource.MANGADEX -> {
                val hits = MangaDexNetworkClient.searchItems(title, language = "", limit = 6)
                val best = hits.firstOrNull { normalizeTitle(it.title) == target }
                    ?: hits.firstOrNull { normalizeTitle(it.title).contains(target) || target.contains(normalizeTitle(it.title)) }
                    ?: hits.firstOrNull()
                best?.sourceIds?.get(MangaSource.MANGADEX)
            }
            MangaSource.COMICK -> {
                val hits = comickSearch(title, limit = 6)
                val best = hits.firstOrNull { normalizeTitle(it.title) == target }
                    ?: hits.firstOrNull { normalizeTitle(it.title).contains(target) || target.contains(normalizeTitle(it.title)) }
                    ?: hits.firstOrNull()
                best?.sourceIds?.get(MangaSource.COMICK)
            }
            else -> null
        }
    }

    private fun getComickChapters(hid: String, language: String): List<MangaChapter> {
        val lang = language.ifBlank { "en" }
        val obj = comickGetObject("/comic/$hid/chapters?lang=${URLEncoder.encode(lang, "UTF-8")}&limit=100&chap-order=0")
            ?: return emptyList()
        val arr = obj.optJSONArray("chapters") ?: return emptyList()
        val result = mutableListOf<MangaChapter>()
        val seen = mutableSetOf<String>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val chHid = o.optString("hid").ifBlank { continue }
            val num = o.optString("chap").takeIf { it.isNotBlank() && it != "null" }.orEmpty()
            val dedupKey = "${lang}_${num.ifBlank { chHid }}"
            if (!seen.add(dedupKey)) continue
            val groups = o.optJSONArray("group_name")
            val groupName = if (groups != null && groups.length() > 0) groups.optString(0) else ""
            result.add(
                MangaChapter(
                    id = chHid,
                    source = MangaSource.COMICK,
                    mangaId = hid,
                    number = num,
                    numericOrder = num.toFloatOrNull() ?: (-i.toFloat()),
                    title = o.optString("title").takeIf { it.isNotBlank() && it != "null" }.orEmpty(),
                    language = o.optString("lang").ifBlank { lang },
                    groupName = groupName,
                    pagesCount = 0,
                    publishedAt = o.optString("created_at").take(10)
                )
            )
        }
        return result
    }

    suspend fun fetchChapterPages(
        chapter: MangaChapter,
        dataSaver: Boolean = false
    ): MangaPageSet = withContext(Dispatchers.IO) {
        when (chapter.source) {
            MangaSource.MANGADEX -> MangaDexNetworkClient.getChapterPages(chapter.id, dataSaver)
            MangaSource.COMICK -> getComickChapterPages(chapter.id)
            else -> MangaPageSet(emptyList())
        }
    }

    private fun getComickChapterPages(chapterHid: String): MangaPageSet {
        val obj = comickGetObject("/chapter/$chapterHid?tachiyomi=true") ?: return MangaPageSet(emptyList(), COMICK_REFERER)
        val chapterObj = obj.optJSONObject("chapter") ?: return MangaPageSet(emptyList(), COMICK_REFERER)
        val images = chapterObj.optJSONArray("md_images") ?: return MangaPageSet(emptyList(), COMICK_REFERER)
        val pages = mutableListOf<String>()
        for (i in 0 until images.length()) {
            val img = images.optJSONObject(i) ?: continue
            val b2Key = img.optString("b2key")
            if (b2Key.isNotBlank()) {
                pages.add(comickCoverUrl(b2Key))
            }
        }
        return MangaPageSet(pages = pages, referer = COMICK_REFERER, isDataSaver = false)
    }
}

/**
 * Lightweight local persistence for Manga reading progress, preferred language,
 * and preferred reader mode (Vertical Webtoon vs Horizontal Paged).
 */
object MangaProgressStore {
    private const val PREF_NAME = "ronbox_manga_store"
    private const val KEY_LANGUAGE = "preferred_language"
    private const val KEY_READER_MODE = "preferred_reader_mode"
    private const val KEY_DATA_SAVER = "data_saver"
    private const val KEY_PROGRESS_JSON = "reading_progress_json"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun getLanguage(context: Context): String =
        prefs(context).getString(KEY_LANGUAGE, "en") ?: "en"

    fun setLanguage(context: Context, code: String) {
        prefs(context).edit().putString(KEY_LANGUAGE, code).apply()
    }

    fun getReaderMode(context: Context): MangaReaderMode {
        val raw = prefs(context).getString(KEY_READER_MODE, MangaReaderMode.WEBTOON.name)
        return MangaReaderMode.entries.firstOrNull { it.name == raw } ?: MangaReaderMode.WEBTOON
    }

    fun setReaderMode(context: Context, mode: MangaReaderMode) {
        prefs(context).edit().putString(KEY_READER_MODE, mode.name).apply()
    }

    fun isDataSaver(context: Context): Boolean =
        prefs(context).getBoolean(KEY_DATA_SAVER, false)

    fun setDataSaver(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_DATA_SAVER, enabled).apply()
    }

    fun loadAllProgress(context: Context): List<MangaReadingProgress> {
        val raw = prefs(context).getString(KEY_PROGRESS_JSON, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                MangaReadingProgress(
                    mangaKey = o.optString("mangaKey"),
                    title = o.optString("title"),
                    coverUrl = o.optString("coverUrl"),
                    sourceId = o.optString("sourceId"),
                    sourceMangaId = o.optString("sourceMangaId"),
                    chapterId = o.optString("chapterId"),
                    chapterNumber = o.optString("chapterNumber"),
                    chapterTitle = o.optString("chapterTitle"),
                    language = o.optString("language", "en"),
                    pageIndex = o.optInt("pageIndex", 0),
                    totalPages = o.optInt("totalPages", 1),
                    updatedAt = o.optLong("updatedAt", 0L)
                )
            }.sortedByDescending { it.updatedAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun progressFor(context: Context, mangaKey: String): MangaReadingProgress? =
        loadAllProgress(context).firstOrNull { it.mangaKey == mangaKey }

    fun saveProgress(context: Context, progress: MangaReadingProgress) {
        val existing = loadAllProgress(context).filterNot { it.mangaKey == progress.mangaKey }
        val updated = (listOf(progress) + existing).take(30)
        val arr = JSONArray()
        for (p in updated) {
            arr.put(
                JSONObject().apply {
                    put("mangaKey", p.mangaKey)
                    put("title", p.title)
                    put("coverUrl", p.coverUrl)
                    put("sourceId", p.sourceId)
                    put("sourceMangaId", p.sourceMangaId)
                    put("chapterId", p.chapterId)
                    put("chapterNumber", p.chapterNumber)
                    put("chapterTitle", p.chapterTitle)
                    put("language", p.language)
                    put("pageIndex", p.pageIndex)
                    put("totalPages", p.totalPages)
                    put("updatedAt", p.updatedAt)
                }
            )
        }
        prefs(context).edit().putString(KEY_PROGRESS_JSON, arr.toString()).apply()
    }
}
