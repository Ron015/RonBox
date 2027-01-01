package com.ronbox.data.network

import com.ronbox.data.model.CategorySection
import com.ronbox.data.model.MovieSubject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * AniList GraphQL client — metadata, search, trending, airing schedule.
 * Public data needs no API key.
 */
object AniListNetworkClient {
    private const val ENDPOINT = "https://graphql.anilist.co"
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(AppDohDns)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    private fun gql(query: String, variables: JSONObject? = null): JSONObject? {
        val body = JSONObject().apply {
            put("query", query)
            if (variables != null) put("variables", variables)
        }
        val req = Request.Builder()
            .url(ENDPOINT)
            .post(body.toString().toRequestBody(JSON_MEDIA))
            .header("Accept", "application/json")
            .header("Content-Type", "application/json")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val root = JSONObject(resp.body?.string().orEmpty())
            if (root.has("errors")) return null
            return root.optJSONObject("data")
        }
    }

    private fun mediaToSubject(m: JSONObject): MovieSubject {
        val id = m.optInt("id")
        val titleObj = m.optJSONObject("title")
        val name = titleObj?.optString("english")?.takeIf { it.isNotBlank() }
            ?: titleObj?.optString("romaji")?.takeIf { it.isNotBlank() }
            ?: titleObj?.optString("native")?.orEmpty()
            ?: "Anime"
        val cover = m.optJSONObject("coverImage")
        val poster = cover?.optString("extraLarge")?.takeIf { it.isNotBlank() }
            ?: cover?.optString("large").orEmpty()
        val banner = m.optString("bannerImage").takeIf { it.isNotBlank() }
        val genres = mutableListOf<String>()
        m.optJSONArray("genres")?.let { arr ->
            for (i in 0 until arr.length()) genres.add(arr.optString(i))
        }
        val format = m.optString("format")
        val isTv = format !in listOf("MOVIE", "MUSIC", "SPECIAL")
        val score = m.optInt("averageScore").takeIf { it > 0 }?.let { String.format("%.1f", it / 10.0) }
        val year = m.optJSONObject("startDate")?.optInt("year")?.takeIf { it > 0 }?.toString()
        val desc = m.optString("description")
            .replace(Regex("<[^>]+>"), "")
            .replace("&quot;", "\"")
            .replace("&amp;", "&")
            .trim()
        return MovieSubject(
            id = "anilist_$id",
            name = name,
            poster = poster,
            description = desc,
            rating = score,
            year = year,
            genres = genres,
            isTvShow = isTv,
            backdrop = banner,
            deepLink = "anilist://anime/$id",
            itemType = "SUBJECT"
        )
    }

    private fun pageMedia(data: JSONObject?, key: String): List<MovieSubject> {
        val page = data?.optJSONObject(key) ?: return emptyList()
        val media = page.optJSONArray("media") ?: return emptyList()
        val out = ArrayList<MovieSubject>(media.length())
        for (i in 0 until media.length()) {
            val m = media.optJSONObject(i) ?: continue
            out.add(mediaToSubject(m))
        }
        return out
    }

    suspend fun search(query: String, page: Int = 1): List<MovieSubject> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val q = """
            query (${'$'}q: String, ${'$'}page: Int) {
              Page(page: ${'$'}page, perPage: 30) {
                media(search: ${'$'}q, type: ANIME, sort: SEARCH_MATCH) {
                  id title { romaji english native }
                  coverImage { large extraLarge }
                  bannerImage averageScore format
                  startDate { year } genres description(asHtml: false)
                }
              }
            }
        """.trimIndent()
        val data = gql(q, JSONObject().put("q", query).put("page", page))
        pageMedia(data, "Page")
    }

    suspend fun trending(page: Int = 1): List<MovieSubject> = withContext(Dispatchers.IO) {
        val q = """
            query (${'$'}page: Int) {
              Page(page: ${'$'}page, perPage: 30) {
                media(type: ANIME, sort: TRENDING_DESC, isAdult: false) {
                  id title { romaji english native }
                  coverImage { large extraLarge }
                  bannerImage averageScore format
                  startDate { year } genres description(asHtml: false)
                }
              }
            }
        """.trimIndent()
        pageMedia(gql(q, JSONObject().put("page", page)), "Page")
    }

    suspend fun topAiring(page: Int = 1): List<MovieSubject> = withContext(Dispatchers.IO) {
        val q = """
            query (${'$'}page: Int) {
              Page(page: ${'$'}page, perPage: 30) {
                media(type: ANIME, status: RELEASING, sort: POPULARITY_DESC, isAdult: false) {
                  id title { romaji english native }
                  coverImage { large extraLarge }
                  bannerImage averageScore format
                  startDate { year } genres description(asHtml: false)
                }
              }
            }
        """.trimIndent()
        pageMedia(gql(q, JSONObject().put("page", page)), "Page")
    }

    suspend fun popular(page: Int = 1): List<MovieSubject> = withContext(Dispatchers.IO) {
        val q = """
            query (${'$'}page: Int) {
              Page(page: ${'$'}page, perPage: 30) {
                media(type: ANIME, sort: POPULARITY_DESC, isAdult: false) {
                  id title { romaji english native }
                  coverImage { large extraLarge }
                  bannerImage averageScore format
                  startDate { year } genres description(asHtml: false)
                }
              }
            }
        """.trimIndent()
        pageMedia(gql(q, JSONObject().put("page", page)), "Page")
    }

    suspend fun getHomeSections(): List<CategorySection> = withContext(Dispatchers.IO) {
        val sections = mutableListOf<CategorySection>()
        val airing = topAiring(1)
        if (airing.isNotEmpty()) sections.add(CategorySection("Top Airing", "AIRING", airing))
        val trend = trending(1)
        if (trend.isNotEmpty()) sections.add(CategorySection("Trending Anime", "TRENDING", trend))
        val pop = popular(1)
        if (pop.isNotEmpty()) sections.add(CategorySection("Most Popular", "POPULAR", pop))
        sections
    }
}
