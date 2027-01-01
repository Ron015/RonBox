package com.ronbox.data.network

import com.ronbox.data.model.CategorySection
import com.ronbox.data.model.MovieSubject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * MangaDex official API — catalog/search only (chapters resolved on demand).
 * https://api.mangadex.org
 */
object MangaDexNetworkClient {
    private const val BASE = "https://api.mangadex.org"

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
            .header("User-Agent", "RonBox/1.6")
            .build()
        return try {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) null else JSONObject(resp.body?.string().orEmpty())
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun coverUrl(mangaId: String, fileName: String?): String {
        if (fileName.isNullOrBlank()) return ""
        return "https://uploads.mangadex.org/covers/$mangaId/$fileName.256.jpg"
    }

    private fun mangaToSubject(o: JSONObject): MovieSubject? {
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
        val rels = o.optJSONArray("relationships")
        if (rels != null) {
            for (i in 0 until rels.length()) {
                val r = rels.optJSONObject(i) ?: continue
                if (r.optString("type") == "cover_art") {
                    coverFile = r.optJSONObject("attributes")?.optString("fileName")
                    break
                }
            }
        }
        val tags = mutableListOf<String>()
        attrs.optJSONArray("tags")?.let { arr ->
            for (i in 0 until minOf(arr.length(), 6)) {
                val t = arr.optJSONObject(i)?.optJSONObject("attributes")?.optJSONObject("name")?.optString("en")
                if (!t.isNullOrBlank()) tags.add(t)
            }
        }
        val year = attrs.optInt("year").takeIf { it > 0 }?.toString()
        return MovieSubject(
            id = "mangadex_$id",
            name = name,
            poster = coverUrl(id, coverFile),
            description = desc,
            year = year,
            genres = tags,
            isTvShow = true,
            deepLink = "mangadex://title/$id",
            itemType = "MANGA"
        )
    }

    suspend fun search(query: String, limit: Int = 30): List<MovieSubject> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val q = java.net.URLEncoder.encode(query, "UTF-8")
        val json = get("$BASE/manga?title=$q&limit=$limit&includes[]=cover_art&order[relevance]=desc&contentRating[]=safe&contentRating[]=suggestive")
            ?: return@withContext emptyList()
        val data = json.optJSONArray("data") ?: return@withContext emptyList()
        (0 until data.length()).mapNotNull { i -> data.optJSONObject(i)?.let { mangaToSubject(it) } }
    }

    suspend fun popular(): List<MovieSubject> = withContext(Dispatchers.IO) {
        val json = get("$BASE/manga?limit=30&includes[]=cover_art&order[followedCount]=desc&contentRating[]=safe&contentRating[]=suggestive")
            ?: return@withContext emptyList()
        val data = json.optJSONArray("data") ?: return@withContext emptyList()
        (0 until data.length()).mapNotNull { i -> data.optJSONObject(i)?.let { mangaToSubject(it) } }
    }

    suspend fun getHomeSections(): List<CategorySection> = withContext(Dispatchers.IO) {
        val items = popular()
        if (items.isEmpty()) emptyList()
        else listOf(CategorySection("Popular Manga", "MANGA", items))
    }
}
