package com.ronbox.data.network

import com.ronbox.data.model.CategorySection
import com.ronbox.data.model.MangaChapter
import com.ronbox.data.model.MangaItem
import com.ronbox.data.model.MangaPageSet
import com.ronbox.data.model.MangaSource
import com.ronbox.data.model.MovieSubject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * MangaDex official API — catalog, search, multi-language chapter feeds,
 * and @at-home chapter page server resolution (with data-saver fallback).
 * https://api.mangadex.org
 */
object MangaDexNetworkClient {
    private const val BASE = "https://api.mangadex.org"
    const val REFERER = "https://mangadex.org/"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(AppDohDns)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    private fun get(url: String): JSONObject? {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "RonBox/1.17")
            .build()
        return try {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) null else JSONObject(resp.body?.string().orEmpty())
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun coverUrl(mangaId: String, fileName: String?, size: Int = 512): String {
        if (fileName.isNullOrBlank()) return ""
        return "https://uploads.mangadex.org/covers/$mangaId/$fileName.$size.jpg"
    }

    private fun parseMangaItem(o: JSONObject): MangaItem? {
        val id = o.optString("id").ifBlank { return null }
        val attrs = o.optJSONObject("attributes") ?: return null
        val titles = attrs.optJSONObject("title")
        val name = titles?.optString("en")?.takeIf { it.isNotBlank() }
            ?: titles?.keys()?.asSequence()?.firstOrNull()?.let { titles.optString(it) }
            ?: "Manga"
        val descObj = attrs.optJSONObject("description")
        val desc = descObj?.optString("en")?.takeIf { it.isNotBlank() }
            ?: descObj?.keys()?.asSequence()?.firstOrNull()?.let { descObj.optString(it) }.orEmpty()

        var coverFile: String? = null
        var authorName = ""
        val rels = o.optJSONArray("relationships")
        if (rels != null) {
            for (i in 0 until rels.length()) {
                val r = rels.optJSONObject(i) ?: continue
                when (r.optString("type")) {
                    "cover_art" -> {
                        if (coverFile.isNullOrBlank()) {
                            coverFile = r.optJSONObject("attributes")?.optString("fileName")
                        }
                    }
                    "author" -> {
                        if (authorName.isBlank()) {
                            authorName = r.optJSONObject("attributes")?.optString("name").orEmpty()
                        }
                    }
                }
            }
        }

        val tags = mutableListOf<String>()
        attrs.optJSONArray("tags")?.let { arr ->
            for (i in 0 until minOf(arr.length(), 8)) {
                val t = arr.optJSONObject(i)?.optJSONObject("attributes")?.optJSONObject("name")?.optString("en")
                if (!t.isNullOrBlank()) tags.add(t)
            }
        }

        val langs = mutableListOf<String>()
        attrs.optJSONArray("availableTranslatedLanguages")?.let { arr ->
            for (i in 0 until arr.length()) {
                val l = arr.optString(i)
                if (l.isNotBlank()) langs.add(l)
            }
        }

        val status = attrs.optString("status").replaceFirstChar { it.uppercase() }
        val year = attrs.optInt("year").takeIf { it > 0 }?.toString().orEmpty()
        val lastCh = attrs.optString("lastChapter").takeIf { it.isNotBlank() && it != "null" }.orEmpty()

        return MangaItem(
            key = "md_$id",
            title = name,
            coverUrl = coverUrl(id, coverFile, 512),
            bannerUrl = coverUrl(id, coverFile, 512),
            description = desc,
            status = status,
            year = year,
            author = authorName,
            genres = tags,
            primarySource = MangaSource.MANGADEX,
            sourceIds = mapOf(MangaSource.MANGADEX to id),
            availableLanguages = langs,
            latestChapter = lastCh
        )
    }

    private fun MangaItem.toMovieSubject(): MovieSubject = MovieSubject(
        id = "mangadex_${sourceIds[MangaSource.MANGADEX].orEmpty()}",
        name = title,
        poster = coverUrl,
        description = description,
        year = year.takeIf { it.isNotBlank() },
        genres = genres,
        isTvShow = true,
        deepLink = "mangadex://title/${sourceIds[MangaSource.MANGADEX].orEmpty()}",
        itemType = "MANGA"
    )

    private fun ratingQuery(includeEroticaWhenAllowed: Boolean = false): String {
        return if (com.ronbox.data.preferences.AdultContentFilter.isEnabled()) {
            "&contentRating[]=safe"
        } else if (includeEroticaWhenAllowed) {
            "&contentRating[]=safe&contentRating[]=suggestive&contentRating[]=erotica"
        } else {
            "&contentRating[]=safe&contentRating[]=suggestive"
        }
    }

    private fun parseItemList(json: JSONObject?): List<MangaItem> {
        val data = json?.optJSONArray("data") ?: return emptyList()
        val items = (0 until data.length()).mapNotNull { i -> data.optJSONObject(i)?.let { parseMangaItem(it) } }
        return com.ronbox.data.preferences.AdultContentFilter.filterManga(items)
    }

    suspend fun searchItems(query: String, language: String = "en", limit: Int = 24): List<MangaItem> =
        withContext(Dispatchers.IO) {
            if (query.isBlank() || com.ronbox.data.preferences.AdultContentFilter.isBlockedQuery(query)) {
                return@withContext emptyList()
            }
            val q = URLEncoder.encode(query, "UTF-8")
            val rating = ratingQuery()
            val langParam = if (language.isNotBlank()) "&availableTranslatedLanguage[]=${URLEncoder.encode(language, "UTF-8")}" else ""
            val primary = parseItemList(
                get("$BASE/manga?title=$q&limit=$limit&includes[]=cover_art&includes[]=author&order[relevance]=desc$rating$langParam")
            )
            if (primary.isNotEmpty() || language.isBlank()) primary
            else parseItemList(
                get("$BASE/manga?title=$q&limit=$limit&includes[]=cover_art&includes[]=author&order[relevance]=desc$rating")
            )
        }

    suspend fun popularItems(language: String = "en", limit: Int = 24): List<MangaItem> =
        withContext(Dispatchers.IO) {
            val rating = ratingQuery()
            val langParam = if (language.isNotBlank()) "&availableTranslatedLanguage[]=${URLEncoder.encode(language, "UTF-8")}" else ""
            val primary = parseItemList(
                get("$BASE/manga?limit=$limit&includes[]=cover_art&includes[]=author&order[followedCount]=desc$rating$langParam")
            )
            if (primary.isNotEmpty() || language.isBlank()) primary
            else parseItemList(
                get("$BASE/manga?limit=$limit&includes[]=cover_art&includes[]=author&order[followedCount]=desc$rating")
            )
        }

    suspend fun latestItems(language: String = "en", limit: Int = 24): List<MangaItem> =
        withContext(Dispatchers.IO) {
            val rating = ratingQuery()
            val langParam = if (language.isNotBlank()) "&availableTranslatedLanguage[]=${URLEncoder.encode(language, "UTF-8")}" else ""
            parseItemList(
                get("$BASE/manga?limit=$limit&includes[]=cover_art&includes[]=author&order[latestUploadedChapter]=desc$rating$langParam")
            )
        }

    suspend fun getChapters(
        mangaId: String,
        language: String = "en",
        limit: Int = 100,
        offset: Int = 0
    ): List<MangaChapter> = withContext(Dispatchers.IO) {
        if (mangaId.isBlank()) return@withContext emptyList()
        val cleanId = mangaId.removePrefix("mangadex_").removePrefix("md_")
        val langQuery = if (language.isNotBlank()) {
            "&translatedLanguage[]=${URLEncoder.encode(language, "UTF-8")}"
        } else ""
        val url = "$BASE/manga/$cleanId/feed?limit=$limit&offset=$offset" +
            "$langQuery&includes[]=scanlation_group" +
            "&order[chapter]=desc&order[volume]=desc" +
            ratingQuery(includeEroticaWhenAllowed = true)
        val data = get(url)?.optJSONArray("data") ?: return@withContext emptyList()
        val chapters = mutableListOf<MangaChapter>()
        val seenNumbers = mutableSetOf<String>()
        for (i in 0 until data.length()) {
            val o = data.optJSONObject(i) ?: continue
            val chId = o.optString("id").ifBlank { continue }
            val attrs = o.optJSONObject("attributes") ?: continue
            val externalUrl = attrs.optString("externalUrl")
            val pageCount = attrs.optInt("pages", 0)
            // Skip external-only chapters that MangaDex cannot serve images for
            if (externalUrl.isNotBlank() && externalUrl != "null" && pageCount == 0) continue

            val chNum = attrs.optString("chapter").takeIf { it.isNotBlank() && it != "null" }.orEmpty()
            val lang = attrs.optString("translatedLanguage").ifBlank { language }
            val dedupKey = "${lang}_${chNum.ifBlank { chId }}"
            if (!seenNumbers.add(dedupKey)) continue

            var groupName = ""
            o.optJSONArray("relationships")?.let { rels ->
                for (rIdx in 0 until rels.length()) {
                    val r = rels.optJSONObject(rIdx) ?: continue
                    if (r.optString("type") == "scanlation_group") {
                        groupName = r.optJSONObject("attributes")?.optString("name").orEmpty()
                        break
                    }
                }
            }

            chapters.add(
                MangaChapter(
                    id = chId,
                    source = MangaSource.MANGADEX,
                    mangaId = cleanId,
                    number = chNum,
                    numericOrder = chNum.toFloatOrNull() ?: (-(i + offset).toFloat()),
                    title = attrs.optString("title").takeIf { it.isNotBlank() && it != "null" }.orEmpty(),
                    language = lang,
                    groupName = groupName,
                    pagesCount = pageCount,
                    publishedAt = attrs.optString("publishAt").take(10)
                )
            )
        }
        chapters
    }

    suspend fun getChapterPages(chapterId: String, dataSaver: Boolean = false): MangaPageSet =
        withContext(Dispatchers.IO) {
            if (chapterId.isBlank()) return@withContext MangaPageSet(emptyList(), REFERER, dataSaver)
            val json = get("$BASE/at-home/server/$chapterId")
                ?: return@withContext MangaPageSet(emptyList(), REFERER, dataSaver)
            val baseUrl = json.optString("baseUrl").ifBlank {
                return@withContext MangaPageSet(emptyList(), REFERER, dataSaver)
            }
            val ch = json.optJSONObject("chapter")
                ?: return@withContext MangaPageSet(emptyList(), REFERER, dataSaver)
            val hash = ch.optString("hash").ifBlank {
                return@withContext MangaPageSet(emptyList(), REFERER, dataSaver)
            }
            val useSaver = dataSaver
            val primaryArr: JSONArray? = if (useSaver) ch.optJSONArray("dataSaver") else ch.optJSONArray("data")
            val fallbackArr: JSONArray? = if (useSaver) ch.optJSONArray("data") else ch.optJSONArray("dataSaver")
            val chosenArr = if (primaryArr != null && primaryArr.length() > 0) primaryArr else fallbackArr
            val chosenSaver = (chosenArr === ch.optJSONArray("dataSaver"))
            val folder = if (chosenSaver) "data-saver" else "data"

            val pages = mutableListOf<String>()
            if (chosenArr != null) {
                for (i in 0 until chosenArr.length()) {
                    val file = chosenArr.optString(i)
                    if (file.isNotBlank()) {
                        pages.add("$baseUrl/$folder/$hash/$file")
                    }
                }
            }
            MangaPageSet(pages = pages, referer = REFERER, isDataSaver = chosenSaver)
        }

    // Backward-compatible MovieSubject helpers used by existing MovieRepository
    suspend fun search(query: String, limit: Int = 30): List<MovieSubject> =
        searchItems(query, language = "", limit = limit).map { it.toMovieSubject() }

    suspend fun popular(): List<MovieSubject> =
        popularItems(language = "", limit = 30).map { it.toMovieSubject() }

    suspend fun getHomeSections(): List<CategorySection> = withContext(Dispatchers.IO) {
        val items = popular()
        if (items.isEmpty()) emptyList()
        else listOf(CategorySection("Popular Manga", "MANGA", items))
    }
}
