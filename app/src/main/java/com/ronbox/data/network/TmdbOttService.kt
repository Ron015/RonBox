package com.ronbox.data.network

import androidx.compose.ui.graphics.Color
import com.ronbox.R
import com.ronbox.data.model.MovieSubject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.InetAddress
import java.util.concurrent.TimeUnit

data class OttPlatform(
    val id: String,
    val name: String,
    val iconRes: Int = 0,
    val brandColor: Color,
    val bgGradientTop: Color,
    val watchProviderId: Int? = null,
    val networkId: Int? = null,
    val companyId: Int? = null,
    val castlePlatformId: Int? = null,
    val badgeText: String? = null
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

    val extraGlobalPlatforms = listOf(
        OttPlatform(
            id = "anifam_hub",
            name = "AniFam",
            iconRes = R.drawable.ic_provider_anifam,
            brandColor = Color(0xFFFF5E3A),
            bgGradientTop = Color(0xFF2B120C)
        ),
        OttPlatform(
            id = "hulu",
            name = "Hulu",
            iconRes = 0,
            brandColor = Color(0xFF1CE783),
            bgGradientTop = Color(0xFF072318),
            watchProviderId = 15,
            networkId = 453,
            badgeText = "hulu"
        ),
        OttPlatform(
            id = "paramount",
            name = "Paramount+",
            iconRes = 0,
            brandColor = Color(0xFF0064FF),
            bgGradientTop = Color(0xFF061A3A),
            watchProviderId = 531,
            networkId = 4330,
            badgeText = "P+"
        ),
        OttPlatform(
            id = "peacock",
            name = "Peacock",
            iconRes = 0,
            brandColor = Color(0xFFF5C518),
            bgGradientTop = Color(0xFF241E05),
            watchProviderId = 386,
            networkId = 3353,
            badgeText = "PCK"
        ),
        OttPlatform(
            id = "jiocinema",
            name = "JioCinema",
            iconRes = 0,
            brandColor = Color(0xFFD9008D),
            bgGradientTop = Color(0xFF29061E),
            watchProviderId = 220,
            badgeText = "JIO"
        ),
        OttPlatform(
            id = "lionsgate",
            name = "Lionsgate",
            iconRes = 0,
            brandColor = Color(0xFF3498DB),
            bgGradientTop = Color(0xFF091B29),
            watchProviderId = 561,
            badgeText = "LG+"
        ),
        OttPlatform(
            id = "discoveryplus",
            name = "Discovery+",
            iconRes = 0,
            brandColor = Color(0xFF2175D9),
            bgGradientTop = Color(0xFF071A33),
            watchProviderId = 510,
            badgeText = "d+"
        ),
        OttPlatform(
            id = "mubi",
            name = "MUBI",
            iconRes = 0,
            brandColor = Color(0xFF0047FF),
            bgGradientTop = Color(0xFF050F2B),
            watchProviderId = 11,
            badgeText = "MUBI"
        ),
        OttPlatform(
            id = "pluto_hub",
            name = "Pluto TV",
            iconRes = 0,
            brandColor = Color(0xFFFFF200),
            bgGradientTop = Color(0xFF262304),
            badgeText = "PLUTO"
        ),
        OttPlatform(
            id = "archive_hub",
            name = "Archive",
            iconRes = 0,
            brandColor = Color(0xFF94A3B8),
            bgGradientTop = Color(0xFF14181F),
            badgeText = "IA"
        ),
        OttPlatform(
            id = "castle_hub",
            name = "Castle",
            iconRes = R.drawable.ic_provider_castle,
            brandColor = Color(0xFF8B5CF6),
            bgGradientTop = Color(0xFF1A1033)
        ),
        OttPlatform(
            id = "moviebox_hub",
            name = "MovieBox",
            iconRes = R.drawable.ic_provider_moviebox,
            brandColor = Color(0xFFEF4444),
            bgGradientTop = Color(0xFF260A0A)
        )
    )

    /**
     * Full merged OTT list combining MovieBox, Castle, MX Player, PikaShow, AniFam,
     * Pluto TV, Internet Archive, and major global networks — without hiding Disney+,
     * Crunchyroll, Hulu, Paramount+, Peacock, JioCinema, MUBI, etc.
     */
    val allMergedPlatforms: List<OttPlatform> by lazy {
        val seenIds = linkedSetOf<String>()
        val result = mutableListOf<OttPlatform>()
        fun addIfNew(platform: OttPlatform) {
            if (seenIds.add(platform.id)) {
                result.add(platform)
            }
        }
        // Enrich Castle's Netflix/Prime/ZEE5/MX overlaps into one strong entry each while keeping Disney+ & Crunchyroll distinct
        movieBoxPlatforms.firstOrNull { it.id == "netflix" }?.let { addIfNew(it.copy(castlePlatformId = 5)) }
        movieBoxPlatforms.firstOrNull { it.id == "prime" }?.let { addIfNew(it.copy(castlePlatformId = 22)) }
        castlePlatforms.firstOrNull { it.id == "castle_disney" }?.let { addIfNew(it.copy(watchProviderId = 337, networkId = 2739)) }
        movieBoxPlatforms.firstOrNull { it.id == "hotstar" }?.let { addIfNew(it) }
        castlePlatforms.firstOrNull { it.id == "castle_crunchyroll" }?.let { addIfNew(it.copy(watchProviderId = 283)) }
        extraGlobalPlatforms.firstOrNull { it.id == "anifam_hub" }?.let { addIfNew(it) }
        movieBoxPlatforms.firstOrNull { it.id == "mxplayer" }?.let { addIfNew(it.copy(castlePlatformId = 9)) }
        movieBoxPlatforms.firstOrNull { it.id == "pikashow" }?.let { addIfNew(it) }
        movieBoxPlatforms.firstOrNull { it.id == "appletv" }?.let { addIfNew(it) }
        movieBoxPlatforms.firstOrNull { it.id == "hbo" }?.let { addIfNew(it) }
        movieBoxPlatforms.firstOrNull { it.id == "sonyliv" }?.let { addIfNew(it) }
        movieBoxPlatforms.firstOrNull { it.id == "zee5" }?.let { addIfNew(it.copy(castlePlatformId = 20)) }
        extraGlobalPlatforms.forEach { addIfNew(it) }
        result
    }

    val allPlatforms: List<OttPlatform> get() = allMergedPlatforms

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

    data class DirectTrailerCandidate(
        val url: String,
        val mimeType: String? = null,
        val label: String = "HD",
        val source: String = "IMDb",
        val headers: Map<String, String> = emptyMap()
    )

    data class TrailerInfo(
        val youtubeKey: String = "",
        val name: String,
        val thumbnailUrl: String,
        val directVideoUrl: String? = null,
        val directMimeType: String? = null,
        val directCandidates: List<DirectTrailerCandidate> = emptyList(),
        val imdbId: String? = null,
        val imdbVideoId: String? = null,
        val source: String = "YouTube"
    ) {
        val allDirectCandidates: List<DirectTrailerCandidate>
            get() = if (directCandidates.isNotEmpty()) {
                directCandidates
            } else if (!directVideoUrl.isNullOrBlank()) {
                listOf(
                    DirectTrailerCandidate(
                        url = directVideoUrl,
                        mimeType = directMimeType,
                        label = source,
                        source = source
                    )
                )
            } else {
                emptyList()
            }

        val hasDirectVideo: Boolean get() = allDirectCandidates.isNotEmpty()
        val hasYouTube: Boolean get() = youtubeKey.isNotBlank()
        val watchUrl: String
            get() = when {
                hasYouTube -> "https://www.youtube.com/watch?v=$youtubeKey"
                !imdbVideoId.isNullOrBlank() -> "https://www.imdb.com/video/$imdbVideoId/"
                !imdbId.isNullOrBlank() -> "https://www.imdb.com/title/$imdbId/"
                else -> ""
            }
        val imdbUrl: String?
            get() = when {
                !imdbVideoId.isNullOrBlank() -> "https://www.imdb.com/video/$imdbVideoId/"
                !imdbId.isNullOrBlank() -> "https://www.imdb.com/title/$imdbId/"
                else -> null
            }
        val embedUrl: String
            get() = "https://www.youtube-nocookie.com/embed/$youtubeKey?autoplay=1&playsinline=1&rel=0&modestbranding=1&fs=1&iv_load_policy=3&enablejsapi=1&origin=https://ronbox.app"
    }

    private data class ImdbDirectResult(
        val videoId: String,
        val title: String?,
        val thumbnailUrl: String?,
        val candidates: List<DirectTrailerCandidate>
    )

    private const val TRAILER_BROWSER_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private val trailerCache = java.util.concurrent.ConcurrentHashMap<String, TrailerInfo>()
    private val trailerMissCache = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

    fun clearTrailerCache(keyPrefix: String? = null) {
        if (keyPrefix == null) {
            trailerCache.clear()
            trailerMissCache.clear()
        } else {
            trailerCache.keys.filter { it.contains(keyPrefix, ignoreCase = true) }.forEach { trailerCache.remove(it) }
            trailerMissCache.keys.filter { it.contains(keyPrefix, ignoreCase = true) }.forEach { trailerMissCache.remove(it) }
        }
    }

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
        var imdbId: String? = subjectId?.let { raw ->
            val stripped = raw.removePrefix("imdb_")
            if (stripped.matches(Regex("""tt\d{5,12}"""))) stripped else null
        }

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
        if (tmdbNumericId != null) {
            var videosJson: String? = null
            for (key in API_KEYS) {
                val url = "https://api.themoviedb.org/3/$mediaType/$tmdbNumericId/videos?api_key=$key&language=en-US"
                videosJson = makeRequest(url)
                if (videosJson != null) break
            }
            ytTrailer = pickBestYouTubeTrailer(videosJson)

            if (imdbId == null) {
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
        }

        // 2. Fallback IMDb ID lookup via IMDb public suggestion endpoint
        var imdbThumbFallback: String? = null
        if (imdbId == null && cleaned.isNotEmpty()) {
            val (foundImdbId, foundThumb) = lookupImdbIdAndThumb(cleaned, year)
            imdbId = foundImdbId
            imdbThumbFallback = foundThumb
        }

        // 3. Resolve direct playable IMDb MP4/HLS streams via IMDb GraphQL API first (then embed fallback)
        var imdbDirect: ImdbDirectResult? = null
        if (imdbId != null) {
            imdbDirect = fetchImdbGraphQlTrailers(imdbId) ?: fetchImdbDirectTrailerLegacy(imdbId)
        }

        // 4. Fallback YouTube trailer from Cinemeta or AniList if TMDB had none
        if (ytTrailer == null && imdbId != null) {
            ytTrailer = fetchCinemetaTrailer(imdbId, mediaType == "tv")
        }
        if (ytTrailer == null && cleaned.isNotEmpty()) {
            ytTrailer = fetchAniListTrailer(cleaned)
        }

        // 5. Try resolving direct MP4/HLS stream from YouTube (InnerTube / Piped) so ExoPlayer plays natively!
        val allCandidates = mutableListOf<DirectTrailerCandidate>()
        if (imdbDirect != null) {
            allCandidates.addAll(imdbDirect.candidates)
        }
        val ytKey = ytTrailer?.youtubeKey.orEmpty()
        if (ytKey.isNotBlank() && allCandidates.isEmpty()) {
            allCandidates.addAll(resolveYouTubeDirectCandidates(ytKey))
        }

        val firstCandidate = allCandidates.firstOrNull()
        val combined: TrailerInfo? = when {
            firstCandidate != null -> TrailerInfo(
                youtubeKey = ytKey,
                name = ytTrailer?.name ?: imdbDirect?.title ?: "Official Trailer",
                thumbnailUrl = imdbDirect?.thumbnailUrl?.takeIf { it.isNotBlank() }
                    ?: ytTrailer?.thumbnailUrl?.takeIf { it.isNotBlank() }
                    ?: imdbThumbFallback.orEmpty(),
                directVideoUrl = firstCandidate.url,
                directMimeType = firstCandidate.mimeType,
                directCandidates = allCandidates,
                imdbId = imdbId,
                imdbVideoId = imdbDirect?.videoId,
                source = firstCandidate.source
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

    /**
     * Resolves fresh YouTube direct MP4/HLS candidates on demand (e.g. when IMDb streams fail
     * and the player wants to try native YouTube playback before falling back to WebView).
     */
    suspend fun resolveYouTubeDirectCandidates(youtubeKey: String): List<DirectTrailerCandidate> =
        withContext(Dispatchers.IO) {
            if (youtubeKey.isBlank()) return@withContext emptyList()
            val out = mutableListOf<DirectTrailerCandidate>()
            out.addAll(fetchInnerTubeDirectStreams(youtubeKey))
            if (out.isEmpty()) {
                out.addAll(fetchPipedDirectStreams(youtubeKey))
            }
            out.distinctBy { it.url }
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

    private fun postImdbGraphQl(payload: JSONObject): JSONObject? {
        val hosts = listOf("https://api.graphql.imdb.com/", "https://caching.graphql.imdb.com/")
        val mediaType = "application/json; charset=utf-8".toMediaType()
        val bodyBytes = payload.toString().toByteArray(Charsets.UTF_8)
        for (host in hosts) {
            try {
                val req = Request.Builder()
                    .url(host)
                    .post(bodyBytes.toRequestBody(mediaType))
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .header("Origin", "https://www.imdb.com")
                    .header("Referer", "https://www.imdb.com/")
                    .header("User-Agent", TRAILER_BROWSER_UA)
                    .header("x-imdb-client-name", "imdb-web-next")
                    .header("x-imdb-user-country", "US")
                    .header("x-imdb-user-language", "en-US")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val str = resp.body?.string().orEmpty()
                        if (str.startsWith("{")) {
                            val obj = JSONObject(str)
                            if (obj.optJSONObject("data") != null) return obj
                        }
                    }
                }
            } catch (_: Exception) {}
        }
        return null
    }

    private fun fetchImdbGraphQlTrailers(imdbId: String): ImdbDirectResult? {
        return try {
            val query = """
                query TitleTrailers(${'$'}id: ID!) {
                  title(id: ${'$'}id) {
                    primaryVideos(first: 8) {
                      edges {
                        node {
                          id
                          name { value }
                          contentType { displayName { value } }
                          thumbnail { url }
                          playbackURLs {
                            displayName { value }
                            videoMimeType
                            url
                          }
                        }
                      }
                    }
                  }
                }
            """.trimIndent()
            val payload = JSONObject().apply {
                put("query", query)
                put("variables", JSONObject().apply { put("id", imdbId) })
            }
            val resp = postImdbGraphQl(payload) ?: return null
            val edges = resp.optJSONObject("data")
                ?.optJSONObject("title")
                ?.optJSONObject("primaryVideos")
                ?.optJSONArray("edges") ?: return null

            data class VideoEntry(
                val id: String,
                val name: String,
                val thumb: String?,
                val score: Int,
                val candidates: List<DirectTrailerCandidate>
            )

            val entries = mutableListOf<VideoEntry>()
            val imdbHeaders = mapOf(
                "Referer" to "https://www.imdb.com/",
                "Origin" to "https://www.imdb.com",
                "User-Agent" to TRAILER_BROWSER_UA
            )

            for (i in 0 until edges.length()) {
                val node = edges.optJSONObject(i)?.optJSONObject("node") ?: continue
                val vidId = node.optString("id").ifBlank { continue }
                val vName = node.optJSONObject("name")?.optString("value").orEmpty()
                val typeName = node.optJSONObject("contentType")
                    ?.optJSONObject("displayName")?.optString("value").orEmpty()
                val thumb = node.optJSONObject("thumbnail")?.optString("url")?.takeIf { it.isNotBlank() }

                val urlsArr = node.optJSONArray("playbackURLs")
                val videoCandidates = mutableListOf<Pair<Int, DirectTrailerCandidate>>()
                if (urlsArr != null) {
                    for (j in 0 until urlsArr.length()) {
                        val uObj = urlsArr.optJSONObject(j) ?: continue
                        val rawUrl = uObj.optString("url").trim()
                        if (!rawUrl.startsWith("http")) continue
                        val disp = uObj.optJSONObject("displayName")?.optString("value").orEmpty()
                        val mimeRaw = uObj.optString("videoMimeType").uppercase()
                        val isHls = mimeRaw.contains("M3U8") || rawUrl.contains(".m3u8", ignoreCase = true) || disp.equals("AUTO", ignoreCase = true)
                        val isMp4 = mimeRaw.contains("MP4") || rawUrl.contains(".mp4", ignoreCase = true)
                        if (!isHls && !isMp4) continue
                        val resolvedMime = if (isHls) "application/x-mpegURL" else "video/mp4"
                        // Prefer direct progressive MP4 (1080p > 720p > 480p > SD), then HLS AUTO
                        val qScore = when {
                            isMp4 && (disp.contains("1080") || rawUrl.contains("1080")) -> 100
                            isMp4 && (disp.contains("720") || rawUrl.contains("720")) -> 95
                            isMp4 && (disp.contains("480") || rawUrl.contains("480")) -> 80
                            isHls -> 75
                            isMp4 -> 70
                            else -> 40
                        }
                        val label = when {
                            disp.isNotBlank() && !disp.equals("AUTO", ignoreCase = true) -> "IMDb $disp"
                            isHls -> "IMDb HLS"
                            else -> "IMDb MP4"
                        }
                        videoCandidates.add(
                            qScore to DirectTrailerCandidate(
                                url = rawUrl,
                                mimeType = resolvedMime,
                                label = label,
                                source = "IMDb",
                                headers = imdbHeaders
                            )
                        )
                    }
                }

                // If primaryVideos node omitted playbackURLs, fetch individual video(id:) via GraphQL
                if (videoCandidates.isEmpty()) {
                    val directFromVideo = fetchImdbGraphQlSingleVideo(vidId, imdbHeaders)
                    directFromVideo.forEachIndexed { idx, c -> videoCandidates.add((80 - idx) to c) }
                }

                if (videoCandidates.isNotEmpty()) {
                    val lowerType = typeName.lowercase()
                    val lowerName = vName.lowercase()
                    val typeScore = when {
                        lowerType.contains("trailer") && lowerName.contains("official") -> 120
                        lowerType.contains("trailer") -> 100
                        lowerName.contains("official trailer") -> 95
                        lowerName.contains("trailer") -> 90
                        lowerType.contains("teaser") -> 65
                        else -> 30
                    }
                    entries.add(
                        VideoEntry(
                            id = vidId,
                            name = vName.ifBlank { "Official Trailer (IMDb)" },
                            thumb = thumb,
                            score = typeScore,
                            candidates = videoCandidates.sortedByDescending { it.first }.map { it.second }
                        )
                    )
                }
            }

            if (entries.isEmpty()) return null
            val sorted = entries.sortedByDescending { it.score }
            val best = sorted.first()
            // Keep top candidates from best video plus 1 backup from the next trailer
            val merged = mutableListOf<DirectTrailerCandidate>()
            merged.addAll(best.candidates.take(3))
            sorted.drop(1).take(2).forEach { entry ->
                entry.candidates.firstOrNull()?.let { merged.add(it) }
            }
            ImdbDirectResult(
                videoId = best.id,
                title = best.name,
                thumbnailUrl = best.thumb,
                candidates = merged.distinctBy { it.url }
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchImdbGraphQlSingleVideo(
        videoId: String,
        imdbHeaders: Map<String, String>
    ): List<DirectTrailerCandidate> {
        return try {
            val query = """
                query VideoPlayback(${'$'}id: ID!) {
                  video(id: ${'$'}id) {
                    playbackURLs {
                      displayName { value }
                      videoMimeType
                      url
                    }
                  }
                }
            """.trimIndent()
            val payload = JSONObject().apply {
                put("query", query)
                put("variables", JSONObject().apply { put("id", videoId) })
            }
            val resp = postImdbGraphQl(payload) ?: return emptyList()
            val urls = resp.optJSONObject("data")
                ?.optJSONObject("video")
                ?.optJSONArray("playbackURLs") ?: return emptyList()
            val out = mutableListOf<DirectTrailerCandidate>()
            for (i in 0 until urls.length()) {
                val uObj = urls.optJSONObject(i) ?: continue
                val rawUrl = uObj.optString("url").trim()
                if (!rawUrl.startsWith("http")) continue
                val disp = uObj.optJSONObject("displayName")?.optString("value").orEmpty()
                val mimeRaw = uObj.optString("videoMimeType").uppercase()
                val isHls = mimeRaw.contains("M3U8") || rawUrl.contains(".m3u8", ignoreCase = true)
                val mime = if (isHls) "application/x-mpegURL" else "video/mp4"
                out.add(
                    DirectTrailerCandidate(
                        url = rawUrl,
                        mimeType = mime,
                        label = if (isHls) "IMDb HLS" else "IMDb ${disp.ifBlank { "MP4" }}",
                        source = "IMDb",
                        headers = imdbHeaders
                    )
                )
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun fetchImdbDirectTrailerLegacy(imdbId: String): ImdbDirectResult? {
        return try {
            val titleReq = Request.Builder()
                .url("https://www.imdb.com/title/$imdbId/")
                .header("User-Agent", TRAILER_BROWSER_UA)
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
            val imdbHeaders = mapOf(
                "Referer" to "https://www.imdb.com/",
                "Origin" to "https://www.imdb.com",
                "User-Agent" to TRAILER_BROWSER_UA
            )
            for (viId in viIds) {
                val gqlCandidates = fetchImdbGraphQlSingleVideo(viId, imdbHeaders)
                if (gqlCandidates.isNotEmpty()) {
                    return ImdbDirectResult(viId, "Official Trailer (IMDb)", null, gqlCandidates)
                }
                val embed = resolveImdbEmbedVideo(viId, TRAILER_BROWSER_UA, imdbHeaders)
                if (embed != null) return embed
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun resolveImdbEmbedVideo(
        videoId: String,
        userAgent: String,
        imdbHeaders: Map<String, String>
    ): ImdbDirectResult? {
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

            val hlsUrls = Regex("""https://imdb-video\.media-imdb\.com/[^"'\s\\]+\.m3u8[^"'\s\\]*""")
                .findAll(normalized).map { it.value }.distinct().toList()
            val mp4Urls = Regex("""https://imdb-video\.media-imdb\.com/[^"'\s\\]+\.mp4[^"'\s\\]*""")
                .findAll(normalized).map { it.value }.distinct().toList()

            val candidates = mutableListOf<DirectTrailerCandidate>()
            mp4Urls.reversed().take(2).forEach {
                candidates.add(DirectTrailerCandidate(it, "video/mp4", "IMDb MP4", "IMDb", imdbHeaders))
            }
            hlsUrls.take(2).forEach {
                candidates.add(DirectTrailerCandidate(it, "application/x-mpegURL", "IMDb HLS", "IMDb", imdbHeaders))
            }
            if (candidates.isEmpty()) return null
            val thumb = Regex("""https://m\.media-amazon\.com/images/[^"'\s\\]+\.jpg""")
                .find(normalized)?.value
            ImdbDirectResult(
                videoId = videoId,
                title = "Official Trailer (IMDb)",
                thumbnailUrl = thumb,
                candidates = candidates
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchInnerTubeDirectStreams(videoId: String): List<DirectTrailerCandidate> {
        val mediaType = "application/json; charset=utf-8".toMediaType()
        val clients = listOf(
            Triple("ANDROID", "20.10.38", "com.google.android.youtube/20.10.38 (Linux; U; Android 14)"),
            Triple("IOS", "20.10.4", "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_0 like Mac OS X)")
        )
        for ((clientName, version, ua) in clients) {
            try {
                val payload = JSONObject().apply {
                    put("videoId", videoId)
                    put(
                        "context",
                        JSONObject().apply {
                            put(
                                "client",
                                JSONObject().apply {
                                    put("clientName", clientName)
                                    put("clientVersion", version)
                                    put("hl", "en")
                                    put("gl", "US")
                                }
                            )
                        }
                    )
                }
                val req = Request.Builder()
                    .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
                    .post(payload.toString().toByteArray(Charsets.UTF_8).toRequestBody(mediaType))
                    .header("Content-Type", "application/json")
                    .header("User-Agent", ua)
                    .build()
                val body = client.newCall(req).execute().use { r ->
                    if (r.isSuccessful) r.body?.string() else null
                } ?: continue
                val streamingData = JSONObject(body).optJSONObject("streamingData") ?: continue
                val out = mutableListOf<DirectTrailerCandidate>()
                val hlsManifest = streamingData.optString("hlsManifestUrl")
                if (hlsManifest.startsWith("http")) {
                    out.add(
                        DirectTrailerCandidate(
                            url = hlsManifest,
                            mimeType = "application/x-mpegURL",
                            label = "YT HLS",
                            source = "YouTube",
                            headers = mapOf("User-Agent" to ua)
                        )
                    )
                }
                val formats = streamingData.optJSONArray("formats")
                if (formats != null) {
                    val mp4s = mutableListOf<Pair<Int, DirectTrailerCandidate>>()
                    for (i in 0 until formats.length()) {
                        val f = formats.optJSONObject(i) ?: continue
                        val url = f.optString("url")
                        val mime = f.optString("mimeType")
                        if (url.startsWith("http") && mime.contains("video/mp4")) {
                            val h = f.optInt("height", 0)
                            mp4s.add(
                                h to DirectTrailerCandidate(
                                    url = url,
                                    mimeType = "video/mp4",
                                    label = if (h > 0) "YT ${h}p" else "YT MP4",
                                    source = "YouTube",
                                    headers = mapOf("User-Agent" to ua)
                                )
                            )
                        }
                    }
                    mp4s.sortedByDescending { it.first }.forEach { out.add(0, it.second) }
                }
                if (out.isNotEmpty()) return out
            } catch (_: Exception) {}
        }
        return emptyList()
    }

    private fun fetchPipedDirectStreams(videoId: String): List<DirectTrailerCandidate> {
        val hosts = listOf(
            "https://pipedapi.kavin.rocks",
            "https://api.piped.private.coffee"
        )
        for (host in hosts) {
            try {
                val body = makeRequest("$host/streams/$videoId") ?: continue
                val json = JSONObject(body)
                val out = mutableListOf<DirectTrailerCandidate>()
                val hls = json.optString("hls")
                if (hls.startsWith("http")) {
                    out.add(DirectTrailerCandidate(hls, "application/x-mpegURL", "YT HLS", "YouTube"))
                }
                val streams = json.optJSONArray("videoStreams")
                if (streams != null) {
                    for (i in 0 until streams.length()) {
                        val s = streams.optJSONObject(i) ?: continue
                        val videoOnly = s.optBoolean("videoOnly", true)
                        val url = s.optString("url")
                        if (!videoOnly && url.startsWith("http")) {
                            val q = s.optString("quality").ifBlank { "MP4" }
                            out.add(DirectTrailerCandidate(url, "video/mp4", "YT $q", "YouTube"))
                        }
                    }
                }
                if (out.isNotEmpty()) return out
            } catch (_: Exception) {}
        }
        return emptyList()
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

    private fun fetchAniListTrailer(cleanedTitle: String): TrailerInfo? {
        return try {
            val mediaType = "application/json; charset=utf-8".toMediaType()
            val query = """
                query (${'$'}search: String) {
                  Media(search: ${'$'}search, type: ANIME) {
                    trailer { id site thumbnail }
                    title { english romaji }
                  }
                }
            """.trimIndent()
            val payload = JSONObject().apply {
                put("query", query)
                put("variables", JSONObject().apply { put("search", cleanedTitle) })
            }
            val req = Request.Builder()
                .url("https://graphql.anilist.co")
                .post(payload.toString().toByteArray(Charsets.UTF_8).toRequestBody(mediaType))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .build()
            val body = client.newCall(req).execute().use { r ->
                if (r.isSuccessful) r.body?.string() else null
            } ?: return null
            val media = JSONObject(body).optJSONObject("data")?.optJSONObject("Media") ?: return null
            val trailer = media.optJSONObject("trailer") ?: return null
            if (!trailer.optString("site").equals("youtube", ignoreCase = true)) return null
            val key = trailer.optString("id").trim()
            if (key.isBlank()) return null
            val thumb = trailer.optString("thumbnail").ifBlank { "https://img.youtube.com/vi/$key/hqdefault.jpg" }
            TrailerInfo(
                youtubeKey = key,
                name = "Official Anime Trailer",
                thumbnailUrl = thumb,
                source = "YouTube"
            )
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


