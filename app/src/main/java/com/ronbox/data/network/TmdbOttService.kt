package com.ronbox.data.network

import androidx.compose.ui.graphics.Color
import com.ronbox.R
import com.ronbox.data.model.MovieSubject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.InetAddress
import java.util.concurrent.TimeUnit

data class OttPlatform(
    val id: String,
    val name: String,
    val iconRes: Int,
    val brandColor: Color,
    val bgGradientTop: Color,
    val watchProviderId: Int? = null,
    val networkId: Int? = null,
    val companyId: Int? = null,
    val castlePlatformId: Int? = null
)

object TmdbOttService {
    private val plainClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private val dohDns = object : Dns {
        private val fallbackIps = listOf(
            InetAddress.getByName("3.175.86.50"),
            InetAddress.getByName("3.175.86.37"),
            InetAddress.getByName("3.175.86.103"),
            InetAddress.getByName("3.175.86.67")
        )

        override fun lookup(hostname: String): List<InetAddress> {
            try {
                val appDoh = AppDohDns.lookup(hostname)
                if (appDoh.isNotEmpty()) return appDoh
            } catch (_: Exception) {}

            try {
                val sys = Dns.SYSTEM.lookup(hostname)
                if (sys.isNotEmpty()) return sys
            } catch (_: Exception) {}

            if (hostname.contains("themoviedb.org")) {
                try {
                    val req = Request.Builder()
                        .url("https://dns.google/resolve?name=$hostname&type=A")
                        .build()
                    val resp = plainClient.newCall(req).execute().use { r ->
                        if (r.isSuccessful) r.body?.string() else null
                    }
                    if (resp != null) {
                        val obj = JSONObject(resp)
                        val ans = obj.optJSONArray("Answer")
                        val list = mutableListOf<InetAddress>()
                        if (ans != null) {
                            for (i in 0 until ans.length()) {
                                val item = ans.getJSONObject(i)
                                if (item.optInt("type") == 1) {
                                    val ip = item.optString("data")
                                    if (ip.isNotBlank()) {
                                        list.add(InetAddress.getByName(ip))
                                    }
                                }
                            }
                        }
                        if (list.isNotEmpty()) return list
                    }
                } catch (_: Exception) {}

                return fallbackIps
            }

            return Dns.SYSTEM.lookup(hostname)
        }
    }

    private val client = OkHttpClient.Builder()
        .dns(dohDns)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val API_KEYS = listOf(
        "15d2ea6d0dc1d476efbca3eba2b9bbfb",
        "3e20e76d6d210b6cb128d17d233b64dc",
        "203f18d6bdc16a8e9a1fa73a6c6da6bc"
    )

    val movieBoxPlatforms = listOf(
        OttPlatform(
            id = "netflix",
            name = "Netflix",
            iconRes = R.drawable.ic_ott_netflix,
            brandColor = Color(0xFFE50914),
            bgGradientTop = Color(0xFF260608),
            watchProviderId = 8,
            networkId = 213
        ),
        OttPlatform(
            id = "prime",
            name = "Prime Video",
            iconRes = R.drawable.ic_ott_prime,
            brandColor = Color(0xFF00A8E1),
            bgGradientTop = Color(0xFF0C1826),
            watchProviderId = 119,
            networkId = 1024
        ),
        OttPlatform(
            id = "hotstar",
            name = "JioHotstar",
            iconRes = R.drawable.ic_ott_hotstar,
            brandColor = Color(0xFF8338EC),
            bgGradientTop = Color(0xFF1B0E38),
            watchProviderId = 2336,
            networkId = 2739
        ),
        OttPlatform(
            id = "pikashow",
            name = "PikaShow",
            iconRes = R.drawable.ic_ott_pikashow,
            brandColor = Color(0xFFFBBF24),
            bgGradientTop = Color(0xFF261A05)
        ),
        OttPlatform(
            id = "mxplayer",
            name = "MX Player",
            iconRes = R.drawable.ic_ott_mxplayer,
            brandColor = Color(0xFF0088FF),
            bgGradientTop = Color(0xFF061A33),
            watchProviderId = 515
        ),
        OttPlatform(
            id = "appletv",
            name = "Apple TV+",
            iconRes = R.drawable.ic_ott_appletv,
            brandColor = Color(0xFFFFFFFF),
            bgGradientTop = Color(0xFF1A1A1E),
            watchProviderId = 350,
            networkId = 2552
        ),
        OttPlatform(
            id = "hbo",
            name = "HBO",
            iconRes = R.drawable.ic_ott_hbo,
            brandColor = Color(0xFF5822B4),
            bgGradientTop = Color(0xFF140D2E),
            networkId = 49,
            companyId = 174
        ),
        OttPlatform(
            id = "sonyliv",
            name = "Sony LIV",
            iconRes = R.drawable.ic_ott_sonyliv,
            brandColor = Color(0xFFFF9900),
            bgGradientTop = Color(0xFF1E1408),
            watchProviderId = 237
        ),
        OttPlatform(
            id = "zee5",
            name = "ZEE5",
            iconRes = R.drawable.ic_ott_zee5,
            brandColor = Color(0xFFE81C76),
            bgGradientTop = Color(0xFF1F0815),
            watchProviderId = 232
        )
    )

    val castlePlatforms = listOf(
        OttPlatform(
            id = "castle_netflix",
            name = "Netflix",
            iconRes = R.drawable.ic_ott_netflix,
            brandColor = Color(0xFFE50914),
            bgGradientTop = Color(0xFF260608),
            castlePlatformId = 5
        ),
        OttPlatform(
            id = "castle_disney",
            name = "Disney+ Hotstar",
            iconRes = R.drawable.ic_ott_disney,
            brandColor = Color(0xFF0C2054),
            bgGradientTop = Color(0xFF081232),
            castlePlatformId = 19
        ),
        OttPlatform(
            id = "castle_prime",
            name = "Prime Video",
            iconRes = R.drawable.ic_ott_prime,
            brandColor = Color(0xFF00A8E1),
            bgGradientTop = Color(0xFF0C1826),
            castlePlatformId = 22
        ),
        OttPlatform(
            id = "castle_zee5",
            name = "ZEE5",
            iconRes = R.drawable.ic_ott_zee5,
            brandColor = Color(0xFFE81C76),
            bgGradientTop = Color(0xFF1F0815),
            castlePlatformId = 20
        ),
        OttPlatform(
            id = "castle_mxplayer",
            name = "MX Player",
            iconRes = R.drawable.ic_ott_mxplayer,
            brandColor = Color(0xFF0056FF),
            bgGradientTop = Color(0xFF0A1C40),
            castlePlatformId = 9
        ),
        OttPlatform(
            id = "castle_crunchyroll",
            name = "Crunchyroll",
            iconRes = R.drawable.ic_ott_crunchyroll,
            brandColor = Color(0xFFF47521),
            bgGradientTop = Color(0xFF2E1505),
            castlePlatformId = 26
        )
    )

    val allPlatforms: List<OttPlatform> get() = movieBoxPlatforms

    private fun makeRequest(url: String): String? {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) response.body?.string() else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun queryTmdb(endpoint: String, params: String): List<MovieSubject> {
        var json: String? = null
        for (key in API_KEYS) {
            val url = "https://api.themoviedb.org/3/$endpoint?api_key=$key&$params"
            json = makeRequest(url)
            if (json != null) break
        }
        if (json == null) return emptyList()

        return parseTmdbResults(json, isTv = endpoint.contains("/tv"))
    }

    private fun parseTmdbResults(jsonStr: String, isTv: Boolean): List<MovieSubject> {
        val list = mutableListOf<MovieSubject>()
        try {
            val root = JSONObject(jsonStr)
            val results = root.optJSONArray("results") ?: return emptyList()
            for (i in 0 until results.length()) {
                val item = results.getJSONObject(i)
                val id = item.optLong("id")
                val title = if (isTv) item.optString("name") else item.optString("title")
                val origTitle = if (isTv) item.optString("original_name") else item.optString("original_title")
                val name = if (title.isNotBlank()) title else origTitle
                val posterPath = item.optString("poster_path")
                val backdropPath = item.optString("backdrop_path")
                val overview = item.optString("overview")
                val voteAvg = item.optDouble("vote_average", 0.0)
                val dateStr = if (isTv) item.optString("first_air_date") else item.optString("release_date")
                val year = if (dateStr.length >= 4) dateStr.substring(0, 4) else null

                val posterUrl = if (posterPath.isNotBlank() && posterPath != "null") {
                    "https://image.tmdb.org/t/p/w500$posterPath"
                } else if (backdropPath.isNotBlank() && backdropPath != "null") {
                    "https://image.tmdb.org/t/p/w500$backdropPath"
                } else ""

                val backdropUrl = if (backdropPath.isNotBlank() && backdropPath != "null") {
                    "https://image.tmdb.org/t/p/w1280$backdropPath"
                } else null

                if (name.isNotBlank() && posterUrl.isNotBlank()) {
                    list.add(
                        MovieSubject(
                            id = "tmdb_$id",
                            name = name,
                            poster = posterUrl,
                            description = overview,
                            rating = if (voteAvg > 0.0) String.format("%.1f", voteAvg) else null,
                            year = year,
                            isTvShow = isTv,
                            backdrop = backdropUrl
                        )
                    )
                }
            }
        } catch (_: Exception) {}
        return list
    }

    suspend fun getTopMovies(platform: OttPlatform): List<MovieSubject> = withContext(Dispatchers.IO) {
        val paramBuilder = StringBuilder("sort_by=popularity.desc&page=1")
        if (platform.watchProviderId != null) {
            paramBuilder.append("&watch_region=IN&with_watch_providers=${platform.watchProviderId}")
        } else if (platform.companyId != null) {
            paramBuilder.append("&with_companies=${platform.companyId}")
        }
        queryTmdb("discover/movie", paramBuilder.toString()).take(10)
    }

    suspend fun getTopShows(platform: OttPlatform): List<MovieSubject> = withContext(Dispatchers.IO) {
        val paramBuilder = StringBuilder("sort_by=popularity.desc&page=1")
        if (platform.networkId != null) {
            paramBuilder.append("&with_networks=${platform.networkId}")
        } else if (platform.watchProviderId != null) {
            paramBuilder.append("&watch_region=IN&with_watch_providers=${platform.watchProviderId}")
        }
        queryTmdb("discover/tv", paramBuilder.toString()).take(10)
    }

    suspend fun getRecentlyAdded(platform: OttPlatform, page: Int = 1): List<MovieSubject> = withContext(Dispatchers.IO) {
        val paramBuilder = StringBuilder("sort_by=popularity.desc&page=$page")
        if (platform.watchProviderId != null) {
            paramBuilder.append("&watch_region=IN&with_watch_providers=${platform.watchProviderId}")
        } else if (platform.networkId != null) {
            paramBuilder.append("&with_networks=${platform.networkId}")
        } else if (platform.companyId != null) {
            paramBuilder.append("&with_companies=${platform.companyId}")
        }
        queryTmdb("discover/movie", paramBuilder.toString())
    }

    suspend fun getPopularShows(platform: OttPlatform): List<MovieSubject> = withContext(Dispatchers.IO) {
        val paramBuilder = StringBuilder("sort_by=popularity.desc&page=2")
        if (platform.networkId != null) {
            paramBuilder.append("&with_networks=${platform.networkId}")
        } else if (platform.watchProviderId != null) {
            paramBuilder.append("&watch_region=IN&with_watch_providers=${platform.watchProviderId}")
        }
        queryTmdb("discover/tv", paramBuilder.toString())
    }

    suspend fun getGenreContent(platform: OttPlatform, genreId: Int, isTv: Boolean = false): List<MovieSubject> = withContext(Dispatchers.IO) {
        val endpoint = if (isTv) "discover/tv" else "discover/movie"
        val paramBuilder = StringBuilder("sort_by=popularity.desc&with_genres=$genreId&page=1")
        if (platform.watchProviderId != null) {
            paramBuilder.append("&watch_region=IN&with_watch_providers=${platform.watchProviderId}")
        } else if (platform.networkId != null && isTv) {
            paramBuilder.append("&with_networks=${platform.networkId}")
        } else if (platform.companyId != null) {
            paramBuilder.append("&with_companies=${platform.companyId}")
        }
        queryTmdb(endpoint, paramBuilder.toString())
    }

    suspend fun searchPlatform(platform: OttPlatform, query: String): List<MovieSubject> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val encoded = java.net.URLEncoder.encode(query, "UTF-8")
        val movies = queryTmdb("search/movie", "query=$encoded&page=1")
        val shows = queryTmdb("search/tv", "query=$encoded&page=1")
        (movies + shows).sortedByDescending { it.rating?.toDoubleOrNull() ?: 0.0 }
    }

    private val starRatingCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    suspend fun fetchStarRating(title: String, isTv: Boolean): String? = withContext(Dispatchers.IO) {
        val cleanTitle = title.replace(Regex("\\[.*?\\]|\\(.*?\\)"), "").trim()
        if (cleanTitle.isBlank()) return@withContext null
        val cacheKey = "${if (isTv) "tv" else "mv"}_${cleanTitle.lowercase()}"
        starRatingCache[cacheKey]?.let { return@withContext it.ifEmpty { null } }

        val encoded = java.net.URLEncoder.encode(cleanTitle, "UTF-8")
        val endpoint = if (isTv) "search/tv" else "search/movie"
        var json: String? = null
        for (key in API_KEYS) {
            val url = "https://api.themoviedb.org/3/$endpoint?api_key=$key&query=$encoded&language=en-US&page=1"
            json = makeRequest(url)
            if (json != null) break
        }
        if (json == null) return@withContext null
        try {
            val results = JSONObject(json).optJSONArray("results") ?: return@withContext null
            val first = results.optJSONObject(0) ?: return@withContext null
            val voteAvg = first.optDouble("vote_average", 0.0)
            val formatted = if (voteAvg > 0.0) String.format(java.util.Locale.US, "%.1f", voteAvg) else ""
            starRatingCache[cacheKey] = formatted
            formatted.ifEmpty { null }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun fetchTitleMetadata(title: String, isTv: Boolean): Pair<List<Int>, String?> = withContext(Dispatchers.IO) {
        val cleanTitle = title.replace(Regex("\\[.*?\\]|\\(.*?\\)"), "").trim()
        if (cleanTitle.isBlank()) return@withContext Pair(emptyList(), null)
        val encoded = java.net.URLEncoder.encode(cleanTitle, "UTF-8")
        val endpoint = if (isTv) "search/tv" else "search/movie"
        var json: String? = null
        for (key in API_KEYS) {
            val url = "https://api.themoviedb.org/3/$endpoint?api_key=$key&query=$encoded&language=en-US&page=1"
            json = makeRequest(url)
            if (json != null) break
        }
        if (json == null) return@withContext Pair(emptyList(), null)
        try {
            val results = JSONObject(json).optJSONArray("results") ?: return@withContext Pair(emptyList(), null)
            val first = results.optJSONObject(0) ?: return@withContext Pair(emptyList(), null)
            val genreArr = first.optJSONArray("genre_ids")
            val genres = mutableListOf<Int>()
            if (genreArr != null) {
                for (i in 0 until genreArr.length()) {
                    genres.add(genreArr.optInt(i))
                }
            }
            val origLang = first.optString("original_language").takeIf { it.isNotBlank() }
            Pair(genres, origLang)
        } catch (_: Exception) {
            Pair(emptyList(), null)
        }
    }

    suspend fun discoverRecentReleases(
        isTv: Boolean,
        genreIds: List<Int>,
        language: String?,
        isAnime: Boolean
    ): List<MovieSubject> = withContext(Dispatchers.IO) {
        val cal = java.util.Calendar.getInstance()
        cal.add(java.util.Calendar.DAY_OF_YEAR, -30)
        val dateFormat = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        val minDate = dateFormat.format(cal.time)
        val today = dateFormat.format(java.util.Date())

        val endpoint = if (isTv) "discover/tv" else "discover/movie"
        val dateParam = if (isTv) "first_air_date" else "primary_release_date"

        val params = StringBuilder("language=en-US&sort_by=popularity.desc&page=1&vote_count.gte=5")
        params.append("&$dateParam.gte=$minDate&$dateParam.lte=$today")

        if (isAnime) {
            params.append("&with_genres=16&with_original_language=ja")
        } else {
            if (genreIds.isNotEmpty()) {
                params.append("&with_genres=${genreIds.take(2).joinToString("|")}")
            }
            if (!language.isNullOrBlank()) {
                params.append("&with_original_language=$language")
            }
        }
        val strictResults = queryTmdb(endpoint, params.toString())
        if (strictResults.size >= 8) return@withContext strictResults

        // Broaden window (180 days) & drop strict language filter if recent niche results are sparse
        val calBroad = java.util.Calendar.getInstance()
        calBroad.add(java.util.Calendar.DAY_OF_YEAR, -180)
        val broadMinDate = dateFormat.format(calBroad.time)
        val broadParams = StringBuilder("language=en-US&sort_by=popularity.desc&page=1&vote_count.gte=20")
        broadParams.append("&$dateParam.gte=$broadMinDate&$dateParam.lte=$today")
        if (isAnime) {
            broadParams.append("&with_genres=16&with_original_language=ja")
        } else if (genreIds.isNotEmpty()) {
            broadParams.append("&with_genres=${genreIds.take(2).joinToString("|")}")
        }
        val broadResults = queryTmdb(endpoint, broadParams.toString())
        val combined = (strictResults + broadResults).distinctBy { it.id }
        if (combined.size >= 5) return@withContext combined

        val trendingEndpoint = if (isTv) "trending/tv/week" else "trending/movie/week"
        val trendingResults = queryTmdb(trendingEndpoint, "language=en-US")
        (combined + trendingResults).distinctBy { it.id }
    }

    private val posterFallbackCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    suspend fun searchPosterUrl(rawTitle: String, isTvShow: Boolean): String? = withContext(Dispatchers.IO) {
        val cleaned = rawTitle
            .replace(Regex("\\[.*?\\]|\\(.*?\\)"), " ")
            .replace(Regex("(?i)\\b(hindi|english|tamil|telugu|dual|dubbed|dub|sub|season\\s*\\d+|s\\d+)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.isEmpty()) return@withContext null

        val cacheKey = "${isTvShow}_${cleaned.lowercase()}"
        posterFallbackCache[cacheKey]?.let { return@withContext it.ifEmpty { null } }

        val encoded = java.net.URLEncoder.encode(cleaned, "UTF-8")
        val endpoint = if (isTvShow) "search/tv" else "search/movie"
        var json: String? = null
        for (key in API_KEYS) {
            val url = "https://api.themoviedb.org/3/$endpoint?api_key=$key&query=$encoded&language=en-US&include_adult=false&page=1"
            json = makeRequest(url)
            if (json != null) break
        }
        if (json == null) {
            // Fallback to multi search if tv/movie specific returned null
            for (key in API_KEYS) {
                val url = "https://api.themoviedb.org/3/search/multi?api_key=$key&query=$encoded&language=en-US&include_adult=false&page=1"
                json = makeRequest(url)
                if (json != null) break
            }
        }
        if (json == null) return@withContext null

        try {
            val root = JSONObject(json)
            val results = root.optJSONArray("results") ?: return@withContext null
            for (i in 0 until results.length()) {
                val item = results.optJSONObject(i) ?: continue
                val posterPath = item.optString("poster_path")
                if (posterPath.isNotBlank() && posterPath != "null") {
                    val fullUrl = "https://image.tmdb.org/t/p/w500$posterPath"
                    posterFallbackCache[cacheKey] = fullUrl
                    return@withContext fullUrl
                }
            }
        } catch (_: Exception) {}
        posterFallbackCache[cacheKey] = ""
        null
    }

    suspend fun searchSuggestions(query: String, animeOnly: Boolean = false): List<String> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext emptyList()
        val encoded = java.net.URLEncoder.encode(clean, "UTF-8")
        var json: String? = null
        for (key in API_KEYS) {
            val url = "https://api.themoviedb.org/3/search/multi?api_key=$key&query=$encoded&language=en-US&include_adult=false&page=1"
            json = makeRequest(url)
            if (json != null) break
        }
        if (json == null) return@withContext emptyList()

        val titles = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        try {
            val root = JSONObject(json)
            val results = root.optJSONArray("results") ?: return@withContext emptyList()
            for (i in 0 until results.length()) {
                val item = results.optJSONObject(i) ?: continue
                val mediaType = item.optString("media_type")
                if (mediaType != "movie" && mediaType != "tv") continue
                if (item.optBoolean("adult", false)) continue

                if (animeOnly) {
                    val genreIds = item.optJSONArray("genre_ids")
                    var hasAnimation = false
                    if (genreIds != null) {
                        for (g in 0 until genreIds.length()) {
                            if (genreIds.optInt(g) == 16) {
                                hasAnimation = true
                                break
                            }
                        }
                    }
                    if (!hasAnimation) continue

                    val origLang = item.optString("original_language")
                    val originCountries = item.optJSONArray("origin_country")
                    var isJapan = origLang.equals("ja", ignoreCase = true)
                    if (!isJapan && originCountries != null) {
                        for (c in 0 until originCountries.length()) {
                            if (originCountries.optString(c).equals("JP", ignoreCase = true)) {
                                isJapan = true
                                break
                            }
                        }
                    }
                    if (!isJapan) continue
                }

                val title = (if (mediaType == "tv") item.optString("name") else item.optString("title"))
                    .ifBlank { if (mediaType == "tv") item.optString("original_name") else item.optString("original_title") }
                    .trim()
                if (title.isNotEmpty() && seen.add(title.lowercase())) {
                    titles.add(title)
                    if (titles.size >= 15) break
                }
            }
        } catch (_: Exception) {}
        titles
    }

    data class TrailerInfo(
        val youtubeKey: String = "",
        val name: String,
        val thumbnailUrl: String,
        val directVideoUrl: String? = null,
        val directMimeType: String? = null,
        val imdbId: String? = null,
        val imdbVideoId: String? = null,
        val source: String = "YouTube"
    ) {
        val hasDirectVideo: Boolean get() = !directVideoUrl.isNullOrBlank()
        val hasYouTube: Boolean get() = youtubeKey.isNotBlank()
        val watchUrl: String get() = when {
            hasYouTube -> "https://www.youtube.com/watch?v=$youtubeKey"
            !imdbVideoId.isNullOrBlank() -> "https://www.imdb.com/video/$imdbVideoId/"
            !imdbId.isNullOrBlank() -> "https://www.imdb.com/title/$imdbId/"
            else -> ""
        }
        val imdbUrl: String? get() = when {
            !imdbVideoId.isNullOrBlank() -> "https://www.imdb.com/video/$imdbVideoId/"
            !imdbId.isNullOrBlank() -> "https://www.imdb.com/title/$imdbId/"
            else -> null
        }
        val embedUrl: String get() =
            "https://www.youtube.com/embed/$youtubeKey?autoplay=1&playsinline=1&rel=0&modestbranding=1&fs=1&iv_load_policy=3"
    }

    private data class ImdbDirectVideo(
        val videoId: String,
        val url: String,
        val mimeType: String,
        val title: String?,
        val thumbnailUrl: String?
    )

    private val trailerCache = java.util.concurrent.ConcurrentHashMap<String, TrailerInfo>()
    private val trailerMissCache = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

    suspend fun fetchTrailer(
        title: String,
        isTvShow: Boolean,
        year: String? = null,
        subjectId: String? = null
    ): TrailerInfo? = withContext(Dispatchers.IO) {
        val cleaned = title
            .replace(Regex("\\[.*?\\]|\\(.*?\\)"), " ")
            .replace(Regex("(?i)\\b(hindi|english|tamil|telugu|dual|dubbed|dub|sub|season\\s*\\d+|s\\d+)\\b"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val cacheKey = "${subjectId.orEmpty()}_${isTvShow}_${cleaned.lowercase()}_${year.orEmpty()}"
        trailerCache[cacheKey]?.let { return@withContext it }
        if (trailerMissCache.containsKey(cacheKey)) return@withContext null

        var tmdbNumericId: String? = subjectId?.takeIf { it.startsWith("tmdb_") }?.removePrefix("tmdb_")
            ?.takeIf { it.all(Char::isDigit) && it.isNotEmpty() }
        var mediaType = if (isTvShow) "tv" else "movie"

        if (tmdbNumericId == null && cleaned.isNotEmpty()) {
            val encoded = java.net.URLEncoder.encode(cleaned, "UTF-8")
            val endpoint = if (isTvShow) "search/tv" else "search/movie"
            val yearParam = year?.filter(Char::isDigit)?.take(4)?.takeIf { it.length == 4 }?.let {
                if (isTvShow) "&first_air_date_year=$it" else "&year=$it"
            }.orEmpty()

            var searchJson: String? = null
            for (key in API_KEYS) {
                val url = "https://api.themoviedb.org/3/$endpoint?api_key=$key&query=$encoded&language=en-US&include_adult=false&page=1$yearParam"
                searchJson = makeRequest(url)
                if (searchJson != null) break
            }
            var foundId = extractFirstResultId(searchJson)
            if (foundId == null && yearParam.isNotEmpty()) {
                for (key in API_KEYS) {
                    val url = "https://api.themoviedb.org/3/$endpoint?api_key=$key&query=$encoded&language=en-US&include_adult=false&page=1"
                    searchJson = makeRequest(url)
                    if (searchJson != null) break
                }
                foundId = extractFirstResultId(searchJson)
            }
            if (foundId == null) {
                for (key in API_KEYS) {
                    val url = "https://api.themoviedb.org/3/search/multi?api_key=$key&query=$encoded&language=en-US&include_adult=false&page=1"
                    searchJson = makeRequest(url)
                    if (searchJson != null) break
                }
                try {
                    val arr = searchJson?.let { JSONObject(it).optJSONArray("results") }
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            val mt = obj.optString("media_type")
                            if (mt == "movie" || mt == "tv") {
                                foundId = obj.optInt("id").takeIf { it > 0 }?.toString()
                                mediaType = mt
                                break
                            }
                        }
                    }
                } catch (_: Exception) {}
            }
            tmdbNumericId = foundId
        }

        // 1. Fetch TMDB YouTube trailer + IMDb external ID
        var ytTrailer: TrailerInfo? = null
        var imdbId: String? = null
        if (tmdbNumericId != null) {
            var videosJson: String? = null
            for (key in API_KEYS) {
                val url = "https://api.themoviedb.org/3/$mediaType/$tmdbNumericId/videos?api_key=$key&language=en-US"
                videosJson = makeRequest(url)
                if (videosJson != null) break
            }
            ytTrailer = pickBestYouTubeTrailer(videosJson)

            for (key in API_KEYS) {
                val extUrl = "https://api.themoviedb.org/3/$mediaType/$tmdbNumericId/external_ids?api_key=$key"
                val extJson = makeRequest(extUrl)
                if (extJson != null) {
                    imdbId = runCatching {
                        JSONObject(extJson).optString("imdb_id").takeIf { it.startsWith("tt") }
                    }.getOrNull()
                    if (imdbId != null) break
                }
            }
        }

        // 2. Fallback IMDb ID lookup via IMDb public suggestion endpoint
        var imdbThumbFallback: String? = null
        if (imdbId == null && cleaned.isNotEmpty()) {
            val (foundImdbId, foundThumb) = lookupImdbIdAndThumb(cleaned, year)
            imdbId = foundImdbId
            imdbThumbFallback = foundThumb
        }

        // 3. Try resolving a direct playable IMDb HLS/MP4 stream (native ExoPlayer — zero WebView video bugs!)
        var imdbDirect: ImdbDirectVideo? = null
        if (imdbId != null) {
            imdbDirect = fetchImdbDirectTrailer(imdbId)
        }

        // 4. Fallback YouTube trailer from Cinemeta using IMDb ID if TMDB had no YouTube trailer
        if (ytTrailer == null && imdbId != null) {
            ytTrailer = fetchCinemetaTrailer(imdbId, mediaType == "tv")
        }

        val combined: TrailerInfo? = when {
            imdbDirect != null -> TrailerInfo(
                youtubeKey = ytTrailer?.youtubeKey.orEmpty(),
                name = ytTrailer?.name ?: imdbDirect.title ?: "Official Trailer",
                thumbnailUrl = imdbDirect.thumbnailUrl ?: ytTrailer?.thumbnailUrl ?: imdbThumbFallback.orEmpty(),
                directVideoUrl = imdbDirect.url,
                directMimeType = imdbDirect.mimeType,
                imdbId = imdbId,
                imdbVideoId = imdbDirect.videoId,
                source = "IMDb"
            )
            ytTrailer != null -> ytTrailer.copy(
                imdbId = imdbId,
                thumbnailUrl = ytTrailer.thumbnailUrl.ifBlank { imdbThumbFallback.orEmpty() },
                source = "YouTube"
            )
            else -> null
        }

        if (combined != null) {
            trailerCache[cacheKey] = combined
        } else {
            trailerMissCache[cacheKey] = true
        }
        combined
    }

    private fun lookupImdbIdAndThumb(cleanedTitle: String, year: String?): Pair<String?, String?> {
        return try {
            val firstChar = cleanedTitle.lowercase().firstOrNull { it.isLetterOrDigit() } ?: 'x'
            val encoded = java.net.URLEncoder.encode(cleanedTitle.lowercase(), "UTF-8").replace("+", "%20")
            val json = makeRequest("https://v3.sg.media-imdb.com/suggestion/$firstChar/$encoded.json")
                ?: return null to null
            val arr = JSONObject(json).optJSONArray("d") ?: return null to null
            val targetYear = year?.filter(Char::isDigit)?.take(4)?.toIntOrNull()
            var bestId: String? = null
            var bestThumb: String? = null
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id")
                if (!id.startsWith("tt")) continue
                val itemYear = obj.optInt("y", 0)
                val thumb = obj.optJSONObject("i")?.optString("imageUrl")?.takeIf { it.isNotBlank() }
                if (bestId == null) {
                    bestId = id
                    bestThumb = thumb
                }
                if (targetYear != null && itemYear == targetYear) {
                    return id to thumb
                }
            }
            bestId to bestThumb
        } catch (_: Exception) {
            null to null
        }
    }

    private fun fetchImdbDirectTrailer(imdbId: String): ImdbDirectVideo? {
        val browserUa = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
        return try {
            val titleReq = Request.Builder()
                .url("https://www.imdb.com/title/$imdbId/")
                .header("User-Agent", browserUa)
                .header("Accept-Language", "en-US,en;q=0.9")
                .build()
            val titleHtml = client.newCall(titleReq).execute().use { r ->
                if (r.isSuccessful) r.body?.string() else null
            } ?: return null
            if (titleHtml.length < 500) return null

            val viIds = Regex("""vi\d{6,12}""")
                .findAll(titleHtml)
                .map { it.value }
                .distinct()
                .take(4)
                .toList()
            for (viId in viIds) {
                val direct = resolveImdbEmbedVideo(viId, browserUa)
                if (direct != null) return direct
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun resolveImdbEmbedVideo(videoId: String, userAgent: String): ImdbDirectVideo? {
        return try {
            val embedReq = Request.Builder()
                .url("https://www.imdb.com/video/imdb/$videoId/imdb/embed")
                .header("User-Agent", userAgent)
                .header("Accept-Language", "en-US,en;q=0.9")
                .build()
            val html = client.newCall(embedReq).execute().use { r ->
                if (r.isSuccessful) r.body?.string() else null
            } ?: return null

            val normalized = html
                .replace("\\u0026", "&")
                .replace("&amp;", "&")

            // Prefer HLS AUTO master playlist, then MP4 signed URLs
            val hlsRegex = Regex("""https://imdb-video\.media-imdb\.com/[^"'\s\\]+\.m3u8[^"'\s\\]*""")
            val mp4Regex = Regex("""https://imdb-video\.media-imdb\.com/[^"'\s\\]+\.mp4[^"'\s\\]*""")
            val hlsUrl = hlsRegex.find(normalized)?.value
            val mp4Url = mp4Regex.findAll(normalized).map { it.value }.lastOrNull()
            val chosenUrl = hlsUrl ?: mp4Url ?: return null
            val mime = if (chosenUrl.contains(".m3u8", ignoreCase = true)) {
                "application/x-mpegURL"
            } else {
                "video/mp4"
            }
            val thumb = Regex("""https://m\.media-amazon\.com/images/[^"'\s\\]+\.jpg""")
                .find(normalized)?.value
            ImdbDirectVideo(
                videoId = videoId,
                url = chosenUrl,
                mimeType = mime,
                title = "Official Trailer (IMDb)",
                thumbnailUrl = thumb
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchCinemetaTrailer(imdbId: String, isTv: Boolean): TrailerInfo? {
        return try {
            val type = if (isTv) "series" else "movie"
            val json = makeRequest("https://v3-cinemeta.strem.io/meta/$type/$imdbId.json") ?: return null
            val meta = JSONObject(json).optJSONObject("meta") ?: return null
            val trailers = meta.optJSONArray("trailers") ?: return null
            for (i in 0 until trailers.length()) {
                val obj = trailers.optJSONObject(i) ?: continue
                val key = obj.optString("source").trim()
                if (key.isNotEmpty()) {
                    return TrailerInfo(
                        youtubeKey = key,
                        name = obj.optString("type").ifBlank { "Official Trailer" },
                        thumbnailUrl = "https://img.youtube.com/vi/$key/hqdefault.jpg",
                        imdbId = imdbId,
                        source = "YouTube"
                    )
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun extractFirstResultId(json: String?): String? {
        if (json.isNullOrBlank()) return null
        return try {
            val results = JSONObject(json).optJSONArray("results") ?: return null
            if (results.length() == 0) return null
            results.optJSONObject(0)?.optInt("id")?.takeIf { it > 0 }?.toString()
        } catch (_: Exception) {
            null
        }
    }

    private fun pickBestYouTubeTrailer(json: String?): TrailerInfo? {
        if (json.isNullOrBlank()) return null
        return try {
            val results = JSONObject(json).optJSONArray("results") ?: return null
            data class Candidate(val key: String, val name: String, val score: Int)
            var best: Candidate? = null
            for (i in 0 until results.length()) {
                val obj = results.optJSONObject(i) ?: continue
                if (!obj.optString("site").equals("YouTube", ignoreCase = true)) continue
                val key = obj.optString("key").trim()
                if (key.isEmpty()) continue
                val type = obj.optString("type").lowercase()
                val official = obj.optBoolean("official", false)
                val name = obj.optString("name").ifBlank { "Official Trailer" }
                val score = when (type) {
                    "trailer" -> 100
                    "teaser" -> 60
                    "clip" -> 30
                    else -> 10
                } + (if (official) 20 else 0) + (if (name.contains("official", ignoreCase = true)) 10 else 0)
                if (best == null || score > best.score) {
                    best = Candidate(key, name, score)
                }
            }
            best?.let {
                TrailerInfo(
                    youtubeKey = it.key,
                    name = it.name,
                    thumbnailUrl = "https://img.youtube.com/vi/${it.key}/hqdefault.jpg",
                    source = "YouTube"
                )
            }
        } catch (_: Exception) {
            null
        }
    }
}

