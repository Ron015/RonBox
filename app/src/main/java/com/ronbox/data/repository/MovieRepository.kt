package com.ronbox.data.repository

import com.ronbox.data.local.FavoriteEntity
import com.ronbox.data.local.HistoryEntity
import com.ronbox.data.local.MovieDao
import com.ronbox.data.model.*
import com.ronbox.data.network.AniFamApi
import com.ronbox.data.network.AniFamRetrofitClient
import com.ronbox.data.network.CastleNetworkClient
import com.ronbox.data.network.GetListRequest
import com.ronbox.data.network.MovieBoxApi
import com.ronbox.data.network.MxPlayerNetworkClient
import com.ronbox.data.preferences.PreferencesManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

class MovieRepository(
    private val api: MovieBoxApi,
    private val dao: MovieDao,
    private val prefs: PreferencesManager? = null
) {
    // Room Databases operations
    val favorites: Flow<List<FavoriteEntity>> = dao.getAllFavorites()
    val history: Flow<List<HistoryEntity>> = dao.getAllHistory()

    suspend fun insertFavorite(favorite: FavoriteEntity) = withContext(Dispatchers.IO) {
        dao.insertFavorite(favorite)
    }

    suspend fun deleteFavorite(id: String) = withContext(Dispatchers.IO) {
        dao.deleteFavoriteById(id)
    }

    suspend fun syncFavorites(favorites: List<FavoriteEntity>) = withContext(Dispatchers.IO) {
        dao.syncFavorites(favorites)
    }

    fun isFavorite(id: String): Flow<Boolean> = dao.isFavorite(id)
    suspend fun isFavoriteDirect(id: String): Boolean = withContext(Dispatchers.IO) {
        dao.isFavoriteDirect(id)
    }

    suspend fun insertHistory(history: HistoryEntity) = withContext(Dispatchers.IO) {
        dao.insertHistory(history)
    }

    suspend fun deleteHistory(id: String) = withContext(Dispatchers.IO) {
        dao.deleteHistoryById(id)
    }

    suspend fun deleteHistoryBySubject(subjectId: String) = withContext(Dispatchers.IO) {
        val clean = subjectId.removePrefix("anifam_").removePrefix("moviebox_").removePrefix("castle_").removePrefix("mxplayer_")
        if (isMxPlayer) {
            dao.deleteHistoryBySubject(subjectId, "mxplayer_$clean", "mxplayer_$clean")
        } else if (isCastle) {
            dao.deleteHistoryBySubject(subjectId, "castle_$clean", "castle_$clean")
        } else if (isAniFam) {
            dao.deleteHistoryBySubject(subjectId, "anifam_$clean", "anifam_$clean")
        } else {
            dao.deleteHistoryBySubject(subjectId, "moviebox_$clean", clean)
        }
    }

    suspend fun getHistoryById(id: String): HistoryEntity? = withContext(Dispatchers.IO) {
        dao.getHistoryById(id)
    }

    suspend fun getAllHistoryDirect(): List<HistoryEntity> = withContext(Dispatchers.IO) {
        dao.getAllHistoryDirect()
    }

    // AniFam API & Helper
    private val aniFamApi: AniFamApi
        get() = AniFamRetrofitClient.getApi(prefs)

    val isAniFam: Boolean
        get() = prefs?.isAniFam == true

    val isCastle: Boolean
        get() = prefs?.isCastle == true

    val isMxPlayer: Boolean
        get() = prefs?.isMxPlayer == true

    val isPikaShow: Boolean
        get() = prefs?.isPikaShow == true

    val isAniList: Boolean
        get() = prefs?.isAniList == true

    val isHiAnime: Boolean
        get() = prefs?.isHiAnime == true

    val isConsumet: Boolean
        get() = prefs?.isConsumet == true

    val isMangaDex: Boolean
        get() = prefs?.isMangaDex == true

    val isArchive: Boolean
        get() = prefs?.isArchive == true

    val isPluto: Boolean
        get() = prefs?.isPluto == true

    val isCinemeta: Boolean
        get() = prefs?.isCinemeta == true

    private val detailCache = ConcurrentHashMap<String, MovieSubject>()
    private val aniFamDetailCache = ConcurrentHashMap<Int, AniFamAnimeDetail>()
    private val aniFamEpisodeMap = ConcurrentHashMap<String, Int>() // "subjectId_epNumber" -> episodeId
    private val aniFamEpisodeItemMap = ConcurrentHashMap<Int, AniFamEpisodeItem>()
    private val aniFamGenresCache = CopyOnWriteArrayList<AniFamGenreItem>()
    private val memoryTrendingCache = ConcurrentHashMap<String, List<MovieSubject>>()
    private val memoryCategoryCache = ConcurrentHashMap<String, List<MovieSubject>>()
    private val memorySectionsCache = ConcurrentHashMap<String, List<CategorySection>>()

    private val moshi = com.squareup.moshi.Moshi.Builder()
        .add(MovieSubjectAdapter())
        .build()
    private val sectionsListAdapter: com.squareup.moshi.JsonAdapter<List<CategorySection>> = moshi.adapter(
        com.squareup.moshi.Types.newParameterizedType(List::class.java, CategorySection::class.java)
    )
    private val moviesListAdapter: com.squareup.moshi.JsonAdapter<List<MovieSubject>> = moshi.adapter(
        com.squareup.moshi.Types.newParameterizedType(List::class.java, MovieSubject::class.java)
    )

    private fun getCacheFile(filename: String): java.io.File? {
        val dir = prefs?.context?.cacheDir ?: return null
        return java.io.File(dir, filename)
    }

    private fun saveSectionsToDisk(key: String, sections: List<CategorySection>) {
        try {
            val file = getCacheFile("feed_sec_${key}.json") ?: return
            file.writeText(sectionsListAdapter.toJson(sections))
        } catch (_: Exception) {}
    }

    private fun loadSectionsFromDisk(key: String): List<CategorySection>? {
        try {
            val file = getCacheFile("feed_sec_${key}.json") ?: return null
            if (!file.exists()) return null
            val json = file.readText()
            if (json.isBlank()) return null
            return sectionsListAdapter.fromJson(json)
        } catch (_: Exception) {
            return null
        }
    }

    private fun saveMoviesToDisk(key: String, items: List<MovieSubject>) {
        try {
            val file = getCacheFile("feed_mov_${key}.json") ?: return
            file.writeText(moviesListAdapter.toJson(items))
        } catch (_: Exception) {}
    }

    private fun loadMoviesFromDisk(key: String): List<MovieSubject>? {
        try {
            val file = getCacheFile("feed_mov_${key}.json") ?: return null
            if (!file.exists()) return null
            val json = file.readText()
            if (json.isBlank()) return null
            return moviesListAdapter.fromJson(json)
        } catch (_: Exception) {
            return null
        }
    }

    val providerCacheKey: String
        get() {
            if (isPikaShow) return "pikashow"
            if (isMxPlayer) return "mxplayer"
            if (isCastle) return "castle"
            if (isAniFam) return "anifam"
            if (isAniList) return "anilist"
            if (isHiAnime) return "hianime"
            if (isConsumet) return "consumet"
            if (isMangaDex) return "mangadex"
            if (isArchive) return "archive"
            if (isPluto) return "pluto"
            if (isCinemeta) return "cinemeta"
            val iso = prefs?.localIso?.lowercase()?.ifEmpty { "in" } ?: "in"
            return "moviebox_$iso"
        }

    fun clearFeedCache(clearDisk: Boolean = true) {
        memoryCategoryCache.clear()
        memorySectionsCache.clear()
        memoryTrendingCache.clear()
        if (clearDisk) {
            try {
                val dir = prefs?.context?.cacheDir
                dir?.listFiles()?.forEach { file ->
                    if (file.name.startsWith("feed_sec_") || 
                        file.name.startsWith("feed_mov_") || 
                        file.name.startsWith("feed_trending")) {
                        file.delete()
                    }
                }
            } catch (_: Exception) {}
        }
    }

    fun getCachedCategorySections(categoryId: Int): List<CategorySection> {
        val key = "${providerCacheKey}_$categoryId"
        val mem = memorySectionsCache[key]
        if (!mem.isNullOrEmpty() && (!isCastle || mem.size > 1 || categoryId == 0)) {
            return com.ronbox.data.preferences.AdultContentFilter.filterSections(mem, prefs)
        }
        val disk = loadSectionsFromDisk(key)
        if (!disk.isNullOrEmpty() && (!isCastle || disk.size > 1 || categoryId == 0)) {
            memorySectionsCache[key] = disk
            return com.ronbox.data.preferences.AdultContentFilter.filterSections(disk, prefs)
        }
        return emptyList()
    }

    fun getCachedCategoryList(categoryId: Int): List<MovieSubject> {
        val key = "${providerCacheKey}_$categoryId"
        val mem = memoryCategoryCache[key]
        if (!mem.isNullOrEmpty()) return com.ronbox.data.preferences.AdultContentFilter.filterSubjects(mem, prefs)
        val disk = loadMoviesFromDisk(key)
        if (!disk.isNullOrEmpty()) {
            memoryCategoryCache[key] = disk
            return com.ronbox.data.preferences.AdultContentFilter.filterSubjects(disk, prefs)
        }
        return emptyList()
    }

    fun getCachedTrending(): List<MovieSubject> {
        val key = providerCacheKey
        val mem = memoryTrendingCache[key]
        if (!mem.isNullOrEmpty()) return com.ronbox.data.preferences.AdultContentFilter.filterSubjects(mem, prefs)
        val disk = loadMoviesFromDisk("trending_$key")
        if (!disk.isNullOrEmpty()) {
            memoryTrendingCache[key] = disk
            return com.ronbox.data.preferences.AdultContentFilter.filterSubjects(disk, prefs)
        }
        return emptyList()
    }

    private suspend fun <T> retryWithBackoff(
        retries: Int = 2,
        initialDelayMs: Long = 400,
        factor: Double = 2.0,
        block: suspend () -> T
    ): T {
        var currentDelay = initialDelayMs
        var lastException: Exception? = null
        repeat(retries) { attempt ->
            try {
                return block()
            } catch (e: Exception) {
                lastException = e
                if (e is kotlinx.coroutines.CancellationException) throw e
                if (attempt < retries - 1) {
                    kotlinx.coroutines.delay(currentDelay)
                    currentDelay = (currentDelay * factor).toLong()
                }
            }
        }
        throw lastException ?: java.io.IOException("Request failed after retries")
    }

    val defaultAniFamGenres = listOf(
        AniFamGenreItem(1, "action", "Action"),
        AniFamGenreItem(22, "action-adventure", "Action & Adventure"),
        AniFamGenreItem(2, "adventure", "Adventure"),
        AniFamGenreItem(23, "animation", "Animation"),
        AniFamGenreItem(5, "comedy", "Comedy"),
        AniFamGenreItem(12, "drama", "Drama"),
        AniFamGenreItem(3, "fantasy", "Fantasy"),
        AniFamGenreItem(19, "horror", "Horror"),
        AniFamGenreItem(40, "isekai", "Isekai"),
        AniFamGenreItem(15, "romance", "Romance"),
        AniFamGenreItem(8, "sci-fi", "Sci-Fi"),
        AniFamGenreItem(13, "sports", "Sports"),
        AniFamGenreItem(9, "supernatural", "Supernatural"),
        AniFamGenreItem(20, "suspense", "Suspense"),
        AniFamGenreItem(29, "thriller", "Thriller"),
        AniFamGenreItem(17, "slice-of-life", "Slice of Life")
    )

    suspend fun getAniFamGenres(): List<AniFamGenreItem> = withContext(Dispatchers.IO) {
        if (aniFamGenresCache.isNotEmpty()) return@withContext aniFamGenresCache.toList()
        try {
            val list = retryWithBackoff { aniFamApi.getGenres() }
            if (list.isNotEmpty()) {
                aniFamGenresCache.clear()
                aniFamGenresCache.addAll(list)
                return@withContext list
            }
        } catch (_: Exception) {}
        defaultAniFamGenres
    }

    suspend fun getTrending(page: Int = 1, pageSize: Int = 20): List<MovieSubject> = withContext(Dispatchers.IO) {
        val providerKey = providerCacheKey
        val cached = if (page == 1) getCachedTrending() else emptyList()
        if (isPikaShow) {
            try {
                val homeSec = getCategorySections(0, 1)
                val list = homeSec.firstOrNull()?.items ?: emptyList()
                if (list.isNotEmpty()) {
                    memoryTrendingCache[providerKey] = list
                    if (page == 1) saveMoviesToDisk("trending_$providerKey", list)
                }
                if (list.isNotEmpty()) list else cached
            } catch (_: Exception) {
                cached.ifEmpty { memoryTrendingCache[providerKey] ?: emptyList() }
            }
        } else if (isMxPlayer) {
            try {
                val homeSec = getCategorySections(0, 1)
                val list = homeSec.firstOrNull()?.items ?: emptyList()
                if (list.isNotEmpty()) {
                    memoryTrendingCache[providerKey] = list
                    if (page == 1) saveMoviesToDisk("trending_$providerKey", list)
                }
                if (list.isNotEmpty()) list else cached
            } catch (e: Exception) {
                cached.ifEmpty { memoryTrendingCache[providerKey] ?: emptyList() }
            }
        } else if (isCastle) {
            try {
                val homeSec = getCategorySections(0, 1)
                val bannerSec = homeSec.firstOrNull { it.type == "BANNER" }
                val list = bannerSec?.items ?: homeSec.firstOrNull()?.items ?: emptyList()
                if (list.isNotEmpty()) {
                    memoryTrendingCache[providerKey] = list
                    if (page == 1) saveMoviesToDisk("trending_$providerKey", list)
                }
                if (list.isNotEmpty()) list else cached
            } catch (e: Exception) {
                cached.ifEmpty { memoryTrendingCache[providerKey] ?: emptyList() }
            }
        } else if (isAniFam) {
            try {
                val home = retryWithBackoff { aniFamApi.getHome() }
                val list = (if (home.trending.isNotEmpty()) home.trending else home.spotlight).map { it.toMovieSubject() }
                if (list.isNotEmpty()) {
                    memoryTrendingCache[providerKey] = list
                    if (page == 1) saveMoviesToDisk("trending_anifam", list)
                }
                if (list.isNotEmpty()) list else cached
            } catch (e: Exception) {
                cached.ifEmpty { memoryTrendingCache[providerKey] ?: emptyList() }
            }
        } else if (isAniList) {
            try {
                val list = com.ronbox.data.network.AniListNetworkClient.trending(page)
                if (list.isNotEmpty()) {
                    memoryTrendingCache[providerKey] = list
                    if (page == 1) saveMoviesToDisk("trending_anilist", list)
                }
                if (list.isNotEmpty()) list else cached
            } catch (_: Exception) {
                cached.ifEmpty { memoryTrendingCache[providerKey] ?: emptyList() }
            }
        } else if (isHiAnime) {
            try {
                val list = com.ronbox.data.network.HiAnimeNetworkClient.getHomeSections(prefs)
                    .flatMap { it.items }.distinctBy { it.id }
                if (list.isNotEmpty()) {
                    memoryTrendingCache[providerKey] = list
                    if (page == 1) saveMoviesToDisk("trending_hianime", list)
                }
                if (list.isNotEmpty()) list else cached
            } catch (_: Exception) {
                cached.ifEmpty { memoryTrendingCache[providerKey] ?: emptyList() }
            }
        } else if (isConsumet) {
            try {
                val list = com.ronbox.data.network.ConsumetNetworkClient.getHomeSections(prefs)
                    .flatMap { it.items }.distinctBy { it.id }
                if (list.isNotEmpty()) {
                    memoryTrendingCache[providerKey] = list
                    if (page == 1) saveMoviesToDisk("trending_consumet", list)
                }
                if (list.isNotEmpty()) list else cached
            } catch (_: Exception) {
                cached.ifEmpty { memoryTrendingCache[providerKey] ?: emptyList() }
            }
        } else if (isMangaDex) {
            try {
                val list = com.ronbox.data.network.MangaDexNetworkClient.popular()
                if (list.isNotEmpty()) {
                    memoryTrendingCache[providerKey] = list
                    if (page == 1) saveMoviesToDisk("trending_mangadex", list)
                }
                if (list.isNotEmpty()) list else cached
            } catch (_: Exception) {
                cached.ifEmpty { memoryTrendingCache[providerKey] ?: emptyList() }
            }
        } else if (isArchive) {
            try {
                val list = com.ronbox.data.network.InternetArchiveClient.getTrending(page)
                if (list.isNotEmpty()) {
                    memoryTrendingCache[providerKey] = list
                    if (page == 1) saveMoviesToDisk("trending_archive", list)
                }
                if (list.isNotEmpty()) list else cached
            } catch (_: Exception) {
                cached.ifEmpty { memoryTrendingCache[providerKey] ?: emptyList() }
            }
        } else if (isPluto) {
            try {
                val list = com.ronbox.data.network.PlutoTvVodClient.getTrending()
                if (list.isNotEmpty()) {
                    memoryTrendingCache[providerKey] = list
                    if (page == 1) saveMoviesToDisk("trending_pluto", list)
                }
                if (list.isNotEmpty()) list else cached
            } catch (_: Exception) {
                cached.ifEmpty { memoryTrendingCache[providerKey] ?: emptyList() }
            }
        } else if (isCinemeta) {
            try {
                val list = com.ronbox.data.network.CinemetaClient.getTrending()
                if (list.isNotEmpty()) {
                    memoryTrendingCache[providerKey] = list
                    if (page == 1) saveMoviesToDisk("trending_cinemeta", list)
                }
                if (list.isNotEmpty()) list else cached
            } catch (_: Exception) {
                cached.ifEmpty { memoryTrendingCache[providerKey] ?: emptyList() }
            }
        } else {
            try {
                val response = retryWithBackoff { api.getTrending(page, pageSize) }
                val list = response.data?.let { data ->
                    if (data.list.isNotEmpty()) data.list else data.items
                } ?: emptyList()
                if ((response.code == 200 || response.code == 0) && list.isNotEmpty()) {
                    if (page == 1) {
                        memoryTrendingCache[providerKey] = list
                        saveMoviesToDisk("trending_${providerKey}", list)
                    }
                    list
                } else {
                    cached.ifEmpty { memoryTrendingCache[providerKey] ?: emptyList() }
                }
            } catch (e: Exception) {
                cached.ifEmpty { memoryTrendingCache[providerKey] ?: emptyList() }
            }
        }.let { com.ronbox.data.preferences.AdultContentFilter.filterSubjects(it, prefs) }
    }

    suspend fun getPlaylistContent(
        label: String = "",
        category: String = "",
        recType: String = "",
        topIds: String = "",
        tabId: Int = 0,
        page: Int = 1,
        perPage: Int = 50
    ): List<MovieSubject> = withContext(Dispatchers.IO) {
        if (isAniFam) return@withContext emptyList()
        try {
            val resp: HomeListResponse = retryWithBackoff {
                api.getPlaylistContent(
                    page = page,
                    perPage = perPage,
                    label = label,
                    category = category,
                    recType = recType,
                    topIds = topIds,
                    tabId = tabId
                )
            }
            resp.data?.list?.takeIf { it.isNotEmpty() } ?: resp.data?.items ?: emptyList()
        } catch (e: Exception) {
            android.util.Log.e("MovieRepository", "Error fetching playlist content", e)
            emptyList()
        }
    }

    suspend fun getGenreTop(
        type: String,
        page: Int = 1,
        perPage: Int = 50
    ): List<MovieSubject> = withContext(Dispatchers.IO) {
        if (isAniFam || type.isBlank()) return@withContext emptyList()
        try {
            val resp: HomeListResponse = retryWithBackoff {
                api.getGenreTop(type = type, page = page, perPage = perPage)
            }
            resp.data?.list?.takeIf { it.isNotEmpty() } ?: resp.data?.items ?: emptyList()
        } catch (e: Exception) {
            android.util.Log.e("MovieRepository", "Error fetching genre top", e)
            emptyList()
        }
    }

    suspend fun getRankingList(
        tabId: Int = 2,
        categoryType: String = "all",
        rankingListId: String? = null,
        page: Int = 1,
        perPage: Int = 100
    ): List<MovieSubject> = getRankingListWithCategories(
        tabId = tabId,
        categoryType = categoryType,
        rankingListId = rankingListId,
        page = page,
        perPage = perPage
    ).first

    suspend fun getRankingListWithCategories(
        tabId: Int = 2,
        categoryType: String = "all",
        rankingListId: String? = null,
        page: Int = 1,
        perPage: Int = 100
    ): Pair<List<MovieSubject>, List<com.ronbox.data.model.RankingCategory>> = withContext(Dispatchers.IO) {
        if (isAniFam) return@withContext Pair(emptyList(), emptyList())
        try {
            val resp: HomeListResponse = retryWithBackoff {
                api.getRankingList(
                    tabId = tabId,
                    categoryType = categoryType,
                    rankingListId = rankingListId,
                    page = page,
                    perPage = perPage
                )
            }
            val list = resp.data?.list?.takeIf { it.isNotEmpty() } ?: resp.data?.items ?: emptyList()
            val cats = resp.data?.categories ?: emptyList()
            Pair(list, cats)
        } catch (e: Exception) {
            android.util.Log.e("MovieRepository", "Error fetching ranking list", e)
            Pair(emptyList(), emptyList())
        }
    }

    suspend fun getDetailRec(subjectId: String): List<MovieSubject> = withContext(Dispatchers.IO) {
        if (isArchiveSubject(subjectId)) {
            try {
                com.ronbox.data.network.InternetArchiveClient.getRecommendations(subjectId)
            } catch (_: Exception) {
                emptyList()
            }
        } else if (isPlutoSubject(subjectId) || isCinemetaSubject(subjectId)) {
            emptyList()
        } else if (isMxPlayerSubject(subjectId)) {
            try {
                MxPlayerNetworkClient.getRecommendations(subjectId)
            } catch (_: Exception) {
                emptyList()
            }
        } else if (isCastleSubject(subjectId)) {
            try {
                CastleNetworkClient.getRecommendations(subjectId)
            } catch (e: Exception) {
                emptyList()
            }
        } else if (isAniFamSubject(subjectId)) {
            val numId = parseAniFamId(subjectId)
            val cached = if (numId != null) aniFamDetailCache[numId] else null
            if (cached != null && cached.recommended.isNotEmpty()) {
                return@withContext cached.recommended.map { it.toMovieSubject() }
            }
            emptyList()
        } else {
            try {
                val req = mapOf(
                    "subjectId" to subjectId,
                    "page" to 1,
                    "pageSize" to 15
                )
                val response = api.getDetailRec(req)
                val list = response.data?.let { data ->
                    if (data.list.isNotEmpty()) data.list else data.items
                } ?: emptyList()
                if (response.code == 0 || response.code == 200) list else emptyList()
            } catch (e: Exception) {
                emptyList()
            }
        }.let { com.ronbox.data.preferences.AdultContentFilter.filterSubjects(it, prefs) }
    }

    private suspend fun fetchSectionsForProvider(
        provider: String,
        categoryId: Int,
        page: Int,
        pageSize: Int
    ): List<CategorySection> = when (provider) {
        PreferencesManager.PROVIDER_ANILIST -> com.ronbox.data.network.AniListNetworkClient.getHomeSections()
        PreferencesManager.PROVIDER_HIANIME -> com.ronbox.data.network.HiAnimeNetworkClient.getHomeSections(prefs)
        PreferencesManager.PROVIDER_CONSUMET -> com.ronbox.data.network.ConsumetNetworkClient.getHomeSections(prefs)
        PreferencesManager.PROVIDER_MANGADEX -> com.ronbox.data.network.MangaDexNetworkClient.getHomeSections()
        PreferencesManager.PROVIDER_ARCHIVE -> com.ronbox.data.network.InternetArchiveClient.getHomeSections()
        PreferencesManager.PROVIDER_PLUTO -> com.ronbox.data.network.PlutoTvVodClient.getHomeSections()
        PreferencesManager.PROVIDER_CINEMETA -> com.ronbox.data.network.CinemetaClient.getHomeSections()
        PreferencesManager.PROVIDER_PIKASHOW -> when (categoryId) {
            1 -> com.ronbox.data.network.PikaShowNetworkClient.getSeriesCatalog()
                .takeIf { it.isNotEmpty() }
                ?.let { listOf(CategorySection(title = "Web Series", type = "SUBJECTS_MOVIE", items = it)) }
                ?: emptyList()
            2 -> com.ronbox.data.network.PikaShowNetworkClient.getHollywoodCatalog()
                .takeIf { it.isNotEmpty() }
                ?.let { listOf(CategorySection(title = "Hollywood Movies", type = "SUBJECTS_MOVIE", items = it)) }
                ?: emptyList()
            3 -> com.ronbox.data.network.PikaShowNetworkClient.getBollywoodCatalog()
                .takeIf { it.isNotEmpty() }
                ?.let { listOf(CategorySection(title = "Bollywood Movies", type = "SUBJECTS_MOVIE", items = it)) }
                ?: emptyList()
            else -> {
                val series = com.ronbox.data.network.PikaShowNetworkClient.getSeriesCatalog()
                val holly = com.ronbox.data.network.PikaShowNetworkClient.getHollywoodCatalog()
                val bolly = com.ronbox.data.network.PikaShowNetworkClient.getBollywoodCatalog()
                buildList {
                    val featured = (series.take(4) + holly.take(4) + bolly.take(4)).take(10)
                    if (featured.isNotEmpty()) add(CategorySection(title = "Featured", type = "BANNER", items = featured))
                    if (series.isNotEmpty()) add(CategorySection(title = "Trending Web Series", type = "SUBJECTS_MOVIE", items = series.take(30)))
                    if (holly.isNotEmpty()) add(CategorySection(title = "Hollywood Blockbusters", type = "SUBJECTS_MOVIE", items = holly.take(30)))
                    if (bolly.isNotEmpty()) add(CategorySection(title = "Bollywood Hits", type = "SUBJECTS_MOVIE", items = bolly.take(30)))
                }
            }
        }
        PreferencesManager.PROVIDER_MXPLAYER -> MxPlayerNetworkClient.getHomeSections()
        PreferencesManager.PROVIDER_CASTLE -> CastleNetworkClient.getCategorySections(categoryId, page)
        PreferencesManager.PROVIDER_ANIFAM -> {
            val home = retryWithBackoff { aniFamApi.getHome() }
            buildList {
                if (home.spotlight.isNotEmpty()) add(CategorySection("Spotlight", "SPOTLIGHT", home.spotlight.map { it.toMovieSubject() }))
                if (home.trending.isNotEmpty()) add(CategorySection("Trending Anime", "TRENDING", home.trending.map { it.toMovieSubject() }, deepLink = "anifam://browse?sort=popular"))
                if (home.latest.isNotEmpty()) add(CategorySection("Latest Episodes", "LATEST", home.latest.map { it.toMovieSubject() }, deepLink = "anifam://browse"))
                if (home.new_releases.isNotEmpty()) add(CategorySection("New Releases", "NEW", home.new_releases.map { it.toMovieSubject() }, deepLink = "anifam://browse?sort=recent"))
            }
        }
        PreferencesManager.PROVIDER_MOVIEBOX -> {
            val response = retryWithBackoff { api.getList(GetListRequest(categoryId, page, pageSize)) }
            if (response.code == 200 || response.code == 0) response.data?.sections ?: emptyList() else emptyList()
        }
        else -> emptyList()
    }

    suspend fun getCategorySections(categoryId: Int, page: Int = 1, pageSize: Int = 50): List<CategorySection> = withContext(Dispatchers.IO) {
        val providerKey = providerCacheKey
        val cacheKey = "${providerKey}_$categoryId"
        val cached = if (page == 1) getCachedCategorySections(categoryId) else (memorySectionsCache[cacheKey] ?: emptyList())

        // Unified global Movie-Series feed: always merge rails across ALL backends silently
        val allVideoBackends = PreferencesManager.ALL_VIDEO_PROVIDERS
        if (prefs?.appUiMode != PreferencesManager.MODE_MUSIC &&
            prefs?.appUiMode != PreferencesManager.MODE_MANGAS &&
            (categoryId == 0 || categoryId == 2)
        ) {
            try {
                val merged = kotlinx.coroutines.coroutineScope {
                    allVideoBackends.map { provider ->
                        async {
                            try {
                                kotlinx.coroutines.withTimeoutOrNull(10_000L) {
                                    fetchSectionsForProvider(provider, categoryId, page, pageSize)
                                }.orEmpty()
                            } catch (_: Exception) {
                                emptyList()
                            }
                        }
                    }.awaitAll().flatten()
                }
                if (merged.isNotEmpty()) {
                    // Merge banners first, then combine sections with matching titles cleanly
                    val banners = merged.filter {
                        it.type.contains("BANNER", true) || it.type.contains("SPOTLIGHT", true) || it.title.contains("Banner", true)
                    }
                    val bannerItems = banners.flatMap { it.items }.distinctBy { it.id }.take(14)
                    val contentSections = LinkedHashMap<String, MutableList<MovieSubject>>()
                    val sectionMeta = LinkedHashMap<String, CategorySection>()
                    for (sec in merged) {
                        if (sec.items.isEmpty()) continue
                        val isBanner = sec.type.contains("BANNER", true) || sec.type.contains("SPOTLIGHT", true) || sec.title.contains("Banner", true)
                        if (isBanner) continue
                        val cleanTitle = sec.title
                            .replace(Regex("^(?:MovieBox|Castle|AniFam|MX Player|PikaShow|Pluto TV|Internet Archive|Cinemeta|AniList|HiAnime|Consumet)\\s*[·•\\-:]\\s*", RegexOption.IGNORE_CASE), "")
                            .trim()
                            .ifBlank { sec.title }
                        val key = cleanTitle.lowercase()
                        val list = contentSections.getOrPut(key) { mutableListOf() }
                        val existingIds = list.map { it.id }.toHashSet()
                        for (item in sec.items) {
                            if (existingIds.add(item.id)) list.add(item)
                        }
                        sectionMeta.putIfAbsent(key, sec.copy(title = cleanTitle))
                    }
                    val combinedList = buildList {
                        if (bannerItems.isNotEmpty()) {
                            add(CategorySection(title = "Trending Spotlight", type = "BANNER", items = bannerItems))
                        }
                        for ((key, items) in contentSections) {
                            val meta = sectionMeta[key] ?: continue
                            if (items.isNotEmpty()) add(meta.copy(items = items))
                        }
                    }
                    val safeMerged = com.ronbox.data.preferences.AdultContentFilter.filterSections(combinedList, prefs)
                    memorySectionsCache[cacheKey] = safeMerged
                    if (page == 1) saveSectionsToDisk(cacheKey, safeMerged)
                    return@withContext safeMerged
                }
            } catch (_: Exception) {
                // fall through to primary backend path
            }
        }

        if (isAniList || isHiAnime || isConsumet || isMangaDex || isArchive || isPluto || isCinemeta) {
            try {
                val sections = when {
                    isAniList -> com.ronbox.data.network.AniListNetworkClient.getHomeSections()
                    isHiAnime -> com.ronbox.data.network.HiAnimeNetworkClient.getHomeSections(prefs)
                    isConsumet -> com.ronbox.data.network.ConsumetNetworkClient.getHomeSections(prefs)
                    isArchive -> com.ronbox.data.network.InternetArchiveClient.getHomeSections()
                    isPluto -> com.ronbox.data.network.PlutoTvVodClient.getHomeSections()
                    isCinemeta -> com.ronbox.data.network.CinemetaClient.getHomeSections()
                    else -> com.ronbox.data.network.MangaDexNetworkClient.getHomeSections()
                }
                if (sections.isNotEmpty()) {
                    memorySectionsCache[cacheKey] = sections
                    if (page == 1) saveSectionsToDisk(cacheKey, sections)
                    sections
                } else cached
            } catch (_: Exception) {
                cached
            }
        } else if (isPikaShow) {
            try {
                val sections = when (categoryId) {
                    1 -> {
                        val series = com.ronbox.data.network.PikaShowNetworkClient.getSeriesCatalog()
                        if (series.isNotEmpty()) listOf(CategorySection(title = "Web Series", type = "SUBJECTS_MOVIE", items = series)) else emptyList()
                    }
                    2 -> {
                        val holly = com.ronbox.data.network.PikaShowNetworkClient.getHollywoodCatalog()
                        if (holly.isNotEmpty()) listOf(CategorySection(title = "Hollywood Movies", type = "SUBJECTS_MOVIE", items = holly)) else emptyList()
                    }
                    3 -> {
                        val bolly = com.ronbox.data.network.PikaShowNetworkClient.getBollywoodCatalog()
                        if (bolly.isNotEmpty()) listOf(CategorySection(title = "Bollywood Movies", type = "SUBJECTS_MOVIE", items = bolly)) else emptyList()
                    }
                    else -> {
                        val series = com.ronbox.data.network.PikaShowNetworkClient.getSeriesCatalog()
                        val holly = com.ronbox.data.network.PikaShowNetworkClient.getHollywoodCatalog()
                        val bolly = com.ronbox.data.network.PikaShowNetworkClient.getBollywoodCatalog()
                        val built = mutableListOf<CategorySection>()
                        val featured = (series.take(4) + holly.take(4) + bolly.take(4)).take(10)
                        if (featured.isNotEmpty()) built.add(CategorySection(title = "Featured", type = "BANNER", items = featured))
                        if (series.isNotEmpty()) built.add(CategorySection(title = "Trending Web Series", type = "SUBJECTS_MOVIE", items = series.take(30)))
                        if (holly.isNotEmpty()) built.add(CategorySection(title = "Hollywood Blockbusters", type = "SUBJECTS_MOVIE", items = holly.take(30)))
                        if (bolly.isNotEmpty()) built.add(CategorySection(title = "Bollywood Hits", type = "SUBJECTS_MOVIE", items = bolly.take(30)))
                        built
                    }
                }
                if (sections.isNotEmpty()) {
                    memorySectionsCache[cacheKey] = sections
                    if (page == 1) saveSectionsToDisk(cacheKey, sections)
                    sections
                } else cached
            } catch (_: Exception) {
                cached
            }
        } else if (isMxPlayer) {
            try {
                val sections = MxPlayerNetworkClient.getHomeSections()
                if (sections.isNotEmpty()) {
                    memorySectionsCache[cacheKey] = sections
                    if (page == 1) saveSectionsToDisk(cacheKey, sections)
                    sections
                } else cached
            } catch (e: Exception) {
                cached
            }
        } else if (isCastle) {
            try {
                val sections = CastleNetworkClient.getCategorySections(categoryId, page)
                if (sections.isNotEmpty()) {
                    memorySectionsCache[cacheKey] = sections
                    if (page == 1) saveSectionsToDisk(cacheKey, sections)
                    sections
                } else cached
            } catch (e: Exception) {
                cached
            }
        } else if (isAniFam) {
            try {
                if (categoryId == 0 || categoryId == 2) {
                    val home = retryWithBackoff { aniFamApi.getHome() }
                    val sections = mutableListOf<CategorySection>()
                    if (home.spotlight.isNotEmpty()) {
                        sections.add(CategorySection("Spotlight", "SPOTLIGHT", home.spotlight.map { it.toMovieSubject() }))
                    }
                    if (home.trending.isNotEmpty()) {
                        sections.add(CategorySection("Trending Anime", "TRENDING", home.trending.map { it.toMovieSubject() }, deepLink = "anifam://browse?sort=popular"))
                    }
                    if (home.latest.isNotEmpty()) {
                        sections.add(CategorySection("Latest Episodes", "LATEST", home.latest.map { it.toMovieSubject() }, deepLink = "anifam://browse"))
                    }
                    if (home.new_releases.isNotEmpty()) {
                        sections.add(CategorySection("New Releases", "NEW", home.new_releases.map { it.toMovieSubject() }, deepLink = "anifam://browse?sort=recent"))
                    }
                    if (home.top_airing.isNotEmpty()) {
                        sections.add(CategorySection("Top Airing", "AIRING", home.top_airing.map { it.toMovieSubject() }, deepLink = "anifam://browse?status=airing&sort=popular"))
                    }
                    if (home.most_popular.isNotEmpty()) {
                        sections.add(CategorySection("Most Popular", "POPULAR", home.most_popular.map { it.toMovieSubject() }, deepLink = "anifam://browse?sort=popular"))
                    }
                    if (home.completed.isNotEmpty()) {
                        sections.add(CategorySection("Completed Anime", "COMPLETED", home.completed.map { it.toMovieSubject() }, deepLink = "anifam://browse?status=completed&sort=popular"))
                    }
                    if (home.top_movies.isNotEmpty()) {
                        sections.add(CategorySection("Top Anime Movies", "MOVIES", home.top_movies.map { it.toMovieSubject() }, deepLink = "anifam://browse?type=movie&sort=popular"))
                    }
                    if (sections.isNotEmpty()) {
                        memorySectionsCache[cacheKey] = sections
                        if (page == 1) saveSectionsToDisk(cacheKey, sections)
                    }
                    if (sections.isNotEmpty()) sections else cached
                } else {
                    val genreItem = getAniFamGenres().find { it.id == categoryId }
                    val slug = genreItem?.slug
                    val browse = retryWithBackoff { aniFamApi.browse(genre = slug, page = page) }
                    val items = browse.data.map { it.toMovieSubject() }
                    val sec = listOf(CategorySection(genreItem?.name ?: "Anime", "GENRE", items, deepLink = "anifam://browse?genre=${slug ?: ""}"))
                    if (items.isNotEmpty()) {
                        memorySectionsCache[cacheKey] = sec
                        if (page == 1) saveSectionsToDisk(cacheKey, sec)
                    }
                    if (items.isNotEmpty()) sec else cached
                }
            } catch (e: Exception) {
                cached
            }
        } else {
            try {
                val response = retryWithBackoff { api.getList(GetListRequest(categoryId, page, pageSize)) }
                val sections = response.data?.sections ?: emptyList()
                if ((response.code == 200 || response.code == 0) && sections.isNotEmpty()) {
                    if (page == 1) {
                        memorySectionsCache[cacheKey] = sections
                        saveSectionsToDisk(cacheKey, sections)
                    }
                    sections
                } else {
                    cached
                }
            } catch (e: Exception) {
                cached
            }
        }.let { com.ronbox.data.preferences.AdultContentFilter.filterSections(it, prefs) }
    }

    suspend fun getCategoryList(categoryId: Int, page: Int = 1, pageSize: Int = 50): List<MovieSubject> = withContext(Dispatchers.IO) {
        val providerKey = providerCacheKey
        val cacheKey = "${providerKey}_$categoryId"
        val cached = if (page == 1) getCachedCategoryList(categoryId) else (memoryCategoryCache[cacheKey] ?: emptyList())
        if (isCastle || isAniFam || isMxPlayer || isPikaShow) {
            val sections = getCategorySections(categoryId, page, pageSize)
            val allItems = sections.flatMap { it.items }
            if (allItems.isNotEmpty()) {
                memoryCategoryCache[cacheKey] = allItems
                if (page == 1) saveMoviesToDisk(cacheKey, allItems)
                allItems
            } else {
                cached
            }
        } else {
            try {
                val response = retryWithBackoff { api.getList(GetListRequest(categoryId, page, pageSize)) }
                val sections = response.data?.sections ?: emptyList()
                if (sections.isNotEmpty() && page == 1) {
                    memorySectionsCache[cacheKey] = sections
                    saveSectionsToDisk(cacheKey, sections)
                }
                val list = response.data?.let { data ->
                    if (data.list.isNotEmpty()) data.list else data.items
                } ?: emptyList()
                if ((response.code == 200 || response.code == 0) && list.isNotEmpty()) {
                    if (page == 1) {
                        memoryCategoryCache[cacheKey] = list
                        saveMoviesToDisk(cacheKey, list)
                    }
                    list
                } else {
                    cached
                }
            } catch (e: Exception) {
                cached
            }
        }
    }

    suspend fun getAniFamBrowse(
        genre: String? = null,
        type: String? = null,
        sort: String? = null,
        status: String? = null,
        page: Int = 1
    ): List<MovieSubject> = withContext(Dispatchers.IO) {
        try {
            val resp = retryWithBackoff {
                aniFamApi.browse(
                    genre = genre?.ifBlank { null },
                    type = type?.ifBlank { null },
                    sort = sort?.ifBlank { null },
                    status = status?.ifBlank { null },
                    page = page
                )
            }
            resp.data.map { it.toMovieSubject() }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun getCachedDetail(subjectId: String): MovieSubject? {
        return detailCache[subjectId]
    }

    fun getCachedEpisodes(subjectId: String, season: Int): List<Episode> {
        val detail = detailCache[subjectId] ?: return emptyList()
        val seasonInfo = detail.seasonList.find { it.season == season } ?: return emptyList()
        return seasonInfo.episodeList.map { epInfo ->
            Episode(
                episodeId = "${subjectId}_S${season}_E${epInfo.episode}",
                title = epInfo.title.ifEmpty { "Episode ${epInfo.episode}" },
                episodeNumber = epInfo.episode,
                seasonNumber = season,
                stillPath = epInfo.stillPath
            )
        }
    }

    private fun hasKnownOtherPrefix(subjectId: String, vararg excluded: String): Boolean {
        val prefixes = listOf(
            "castle_", "anifam_", "mxplayer_", "pikashow_",
            "moviebox_", "mb_", "tmdb_",
            "archive_", "pluto_", "cinemeta_",
            "hianime_", "consumet_", "anilist_", "mangadex_"
        )
        return prefixes.any { p -> p !in excluded && subjectId.startsWith(p) }
    }

    private fun isArchiveSubject(subjectId: String): Boolean =
        subjectId.startsWith(com.ronbox.data.network.InternetArchiveClient.PREFIX)

    private fun isPlutoSubject(subjectId: String): Boolean =
        subjectId.startsWith(com.ronbox.data.network.PlutoTvVodClient.PREFIX)

    private fun isCinemetaSubject(subjectId: String): Boolean =
        subjectId.startsWith(com.ronbox.data.network.CinemetaClient.PREFIX)

    private fun isPikaShowSubject(subjectId: String): Boolean {
        return subjectId.startsWith("pikashow_")
    }

    private fun isCastleSubject(subjectId: String): Boolean {
        return subjectId.startsWith("castle_") || (isCastle && !hasKnownOtherPrefix(subjectId, "castle_"))
    }

    private fun isAniFamSubject(subjectId: String): Boolean {
        return subjectId.startsWith("anifam_") || (isAniFam && !hasKnownOtherPrefix(subjectId, "anifam_"))
    }

    private fun isMxPlayerSubject(subjectId: String): Boolean {
        return subjectId.startsWith("mxplayer_") || (isMxPlayer && !hasKnownOtherPrefix(subjectId, "mxplayer_"))
    }

    private fun parseAniFamId(subjectId: String): Int? {
        return subjectId.removePrefix("anifam_").toIntOrNull()
    }

    suspend fun getDetail(subjectId: String): MovieSubject? = withContext(Dispatchers.IO) {
        val cached = detailCache[subjectId]
        if (cached != null && !isArchiveSubject(subjectId)) return@withContext cached

        if (isArchiveSubject(subjectId)) {
            val res = com.ronbox.data.network.InternetArchiveClient.getDetail(subjectId)
            if (res != null) {
                detailCache[subjectId] = res
                detailCache[res.id] = res
            }
            res
        } else if (isPlutoSubject(subjectId)) {
            val res = com.ronbox.data.network.PlutoTvVodClient.getDetail(subjectId)
            if (res != null) detailCache[subjectId] = res
            res
        } else if (isCinemetaSubject(subjectId)) {
            val res = com.ronbox.data.network.CinemetaClient.getDetail(subjectId)
            if (res != null) detailCache[subjectId] = res
            res
        } else if (isPikaShowSubject(subjectId)) {
            val res = com.ronbox.data.network.PikaShowNetworkClient.getDetail(subjectId)
            if (res != null) {
                detailCache[subjectId] = res
                detailCache[res.id] = res
            }
            res
        } else if (isMxPlayerSubject(subjectId)) {
            val res = MxPlayerNetworkClient.getDetail(subjectId)
            if (res != null) {
                detailCache[subjectId] = res
                detailCache[res.id] = res
            }
            res
        } else if (isCastleSubject(subjectId)) {
            val res = CastleNetworkClient.getDetail(subjectId)
            if (res != null) {
                detailCache[subjectId] = res
                detailCache[res.id] = res
            }
            res
        } else if (isAniFamSubject(subjectId)) {
            val numId = parseAniFamId(subjectId) ?: return@withContext null
            try {
                val detail = aniFamApi.getAnimeDetail(numId)
                aniFamDetailCache[numId] = detail

                // Pre-fetch episodes so seasonList is properly populated
                val epResponse = try { aniFamApi.getEpisodes(numId) } catch (e: Exception) { null }
                val epList = epResponse?.data ?: emptyList()

                epList.forEach { ep ->
                    aniFamEpisodeMap["${numId}_${ep.episodeNumber}"] = ep.id
                    aniFamEpisodeItemMap[ep.id] = ep
                }

                // Determine sub/dub options from episodes
                val hasAnySub = epList.any { it.isSubAvailable }
                val hasAnyDub = epList.any { it.isDubAvailable }
                val dubOptions = mutableListOf<String>()
                if (hasAnySub) dubOptions.add("Sub")
                if (hasAnyDub) dubOptions.add("Dub")
                if (dubOptions.isEmpty()) dubOptions.add("Sub")

                val resourceDetectors = mutableListOf<ResourceDetector>()
                if (hasAnySub) {
                    resourceDetectors.add(ResourceDetector("sub", "Sub"))
                    resourceDetectors.add(ResourceDetector("sub_server_2", "Sub 1"))
                    resourceDetectors.add(ResourceDetector("sub_server_3", "Sub 2"))
                    resourceDetectors.add(ResourceDetector("sub_server_4", "Sub 3"))
                    resourceDetectors.add(ResourceDetector("sub_server_5", "Sub 4"))
                }
                if (hasAnyDub) {
                    resourceDetectors.add(ResourceDetector("dub", "Dub"))
                    resourceDetectors.add(ResourceDetector("dub_server_2", "Dub 1"))
                    resourceDetectors.add(ResourceDetector("dub_server_3", "Dub 2"))
                    resourceDetectors.add(ResourceDetector("dub_server_4", "Dub 3"))
                    resourceDetectors.add(ResourceDetector("dub_server_5", "Dub 4"))
                }
                if (resourceDetectors.isEmpty()) {
                    resourceDetectors.add(ResourceDetector("sub", "Sub"))
                }

                val episodeInfoList = epList.map { ep ->
                    EpisodeInfo(
                        episode = ep.episodeNumber,
                        title = ep.title ?: "Episode ${ep.episodeNumber}",
                        duration = detail.duration ?: "24 min",
                        stillPath = detail.fullPosterUrl
                    )
                }

                val movieSubject = MovieSubject(
                    id = if (subjectId.startsWith("anifam_")) subjectId else "anifam_$subjectId",
                    name = detail.displayName,
                    poster = detail.fullPosterUrl,
                    backdrop = detail.fullBannerUrl,
                    description = detail.synopsis ?: "",
                    rating = detail.score?.let { String.format("%.1f", it) },
                    year = detail.type ?: "Anime",
                    genres = detail.genres.map { it.name },
                    isTvShow = detail.type?.equals("Movie", ignoreCase = true) != true,
                    totalSeasons = 1,
                    duration = detail.duration,
                    dubs = dubOptions,
                    cast = detail.characters.map { it.toCastMember() },
                    resourceDetectors = resourceDetectors,
                    seasonList = listOf(SeasonInfo(season = 1, episodeList = episodeInfoList))
                )

                detailCache[subjectId] = movieSubject
                detailCache[movieSubject.id] = movieSubject
                movieSubject
            } catch (e: Exception) {
                null
            }
        } else {
            try {
                val response = api.getDetail(subjectId)
                if ((response.code == 200 || response.code == 0) && response.data != null) {
                    detailCache[subjectId] = response.data
                    response.data
                } else {
                    null
                }
            } catch (e: Exception) {
                null
            }
        }
    }

    suspend fun getEpisodes(subjectId: String, season: Int): List<Episode> = withContext(Dispatchers.IO) {
        if (isArchiveSubject(subjectId)) {
            com.ronbox.data.network.InternetArchiveClient.getEpisodes(subjectId)
        } else if (isPlutoSubject(subjectId)) {
            com.ronbox.data.network.PlutoTvVodClient.getEpisodes(subjectId, season)
        } else if (isCinemetaSubject(subjectId)) {
            com.ronbox.data.network.CinemetaClient.getEpisodes(subjectId, season)
        } else if (isPikaShowSubject(subjectId)) {
            com.ronbox.data.network.PikaShowNetworkClient.getEpisodes(subjectId, season)
        } else if (isMxPlayerSubject(subjectId)) {
            MxPlayerNetworkClient.getEpisodes(subjectId, season)
        } else if (isCastleSubject(subjectId)) {
            CastleNetworkClient.getEpisodes(subjectId, season)
        } else if (isAniFamSubject(subjectId)) {
            val numId = parseAniFamId(subjectId) ?: return@withContext emptyList()
            try {
                val epResponse = aniFamApi.getEpisodes(numId)
                val detail = detailCache[subjectId] ?: detailCache["anifam_$numId"] ?: detailCache[numId.toString()]
                val still = detail?.poster ?: ""
                epResponse.data.map { ep ->
                    aniFamEpisodeMap["${numId}_${ep.episodeNumber}"] = ep.id
                    aniFamEpisodeItemMap[ep.id] = ep
                    Episode(
                        episodeId = "anifam_${numId}_${ep.episodeNumber}",
                        title = ep.title ?: "Episode ${ep.episodeNumber}",
                        episodeNumber = ep.episodeNumber,
                        seasonNumber = 1,
                        duration = detail?.duration ?: "24 min",
                        stillPath = still
                    )
                }
            } catch (e: Exception) {
                emptyList()
            }
        } else {
            val detail = getDetail(subjectId)
            if (detail != null && detail.seasonList.isNotEmpty()) {
                val seasonInfo = detail.seasonList.find { it.season == season }
                if (seasonInfo != null) {
                    return@withContext seasonInfo.episodeList.map { epInfo ->
                        Episode(
                            episodeId = "${subjectId}_S${season}_E${epInfo.episode}",
                            title = epInfo.title.ifEmpty { "Episode ${epInfo.episode}" },
                            episodeNumber = epInfo.episode,
                            seasonNumber = season,
                            duration = epInfo.duration.ifEmpty { "45 min" },
                            stillPath = epInfo.stillPath
                        )
                    }
                }
            }
            emptyList()
        }
    }

    suspend fun getPlayInfo(
        subjectId: String,
        season: Int,
        episode: Int,
        quality: String = "1080p",
        resourceId: String? = null
    ): PlayInfo = withContext(Dispatchers.IO) {
        if (isArchiveSubject(subjectId)) {
            com.ronbox.data.network.InternetArchiveClient.getPlayInfo(subjectId, season, episode)
        } else if (isPlutoSubject(subjectId)) {
            com.ronbox.data.network.PlutoTvVodClient.getPlayInfo(subjectId, season, episode)
        } else if (isCinemetaSubject(subjectId)) {
            PlayInfo()
        } else if (isPikaShowSubject(subjectId)) {
            com.ronbox.data.network.PikaShowNetworkClient.getPlayInfo(subjectId, season, episode, resourceId)
        } else if (isMxPlayerSubject(subjectId)) {
            MxPlayerNetworkClient.getPlayInfo(subjectId, episode, season)
        } else if (isCastleSubject(subjectId)) {
            CastleNetworkClient.getPlayInfo(subjectId, episode, season, resourceId)
        } else if (isAniFamSubject(subjectId)) {
            val numId = parseAniFamId(subjectId) ?: return@withContext PlayInfo()
            val epId = aniFamEpisodeMap["${numId}_${episode}"]
                ?: try {
                    val epResponse = aniFamApi.getEpisodes(numId)
                    val found = epResponse.data.find { it.episodeNumber == episode }
                    found?.id
                } catch (e: Exception) { null }

            if (epId == null) return@withContext PlayInfo()

            val track = if (resourceId?.lowercase()?.contains("dub") == true) "dub" else "sub"
            val targetServerId = Regex("_server_(\\d+)").find(resourceId ?: "")?.groupValues?.get(1)?.toIntOrNull()
            try {
                val playResp = aniFamApi.playEpisode(epId, mapOf("track" to track))
                val streams = mutableListOf<StreamItem>()
                val subtitles = mutableListOf<SubtitleItem>()

                var directSource: AniFamPlaySource? = null

                if (targetServerId != null) {
                    try {
                        val resolved = aniFamApi.resolveSource(epId, mapOf("server_id" to targetServerId, "track" to track))
                        if (!resolved.url.isNullOrEmpty()) {
                            directSource = resolved
                        }
                    } catch (e: Exception) {
                        android.util.Log.w("MovieRepository", "Failed to resolve AniFam server $targetServerId: ${e.message}")
                    }
                }

                if (directSource == null || directSource.url.isNullOrEmpty()) {
                    directSource = playResp.sources.find { it.kind == "hls" && !it.url.isNullOrEmpty() }
                }
                if (directSource == null || directSource.url.isNullOrEmpty()) {
                    val sId = playResp.sources.firstOrNull { it.server_id != null }?.server_id ?: 2
                    try {
                        val resolved = aniFamApi.resolveSource(epId, mapOf("server_id" to sId, "track" to track))
                        if (!resolved.url.isNullOrEmpty()) {
                            directSource = resolved
                        }
                    } catch (_: Exception) {}
                }
                if (directSource == null) {
                    directSource = playResp.sources.firstOrNull { !it.url.isNullOrEmpty() }
                }

                if (directSource?.url != null) {
                    val mainUrl = directSource.url
                    val cookies = directSource.media_headers?.entries?.joinToString("; ") { "${it.key}=${it.value}" } ?: ""

                    if (directSource.qualities.isNotEmpty()) {
                        directSource.qualities.forEach { q ->
                            val height = q.height ?: 1080
                            val qLabel = "${height}p"
                            streams.add(StreamItem(quality = qLabel, url = mainUrl, cookie = cookies))
                        }
                    } else {
                        streams.add(StreamItem(quality = "1080p", url = mainUrl, cookie = cookies))
                        streams.add(StreamItem(quality = "720p", url = mainUrl, cookie = cookies))
                    }

                    directSource.subtitles.forEach { sub ->
                        if (!sub.url.isNullOrEmpty()) {
                            val label = sub.label?.trim()
                            val cleanLang = when {
                                !label.isNullOrBlank() -> {
                                    // Remove long uploader tags like "(Subtitled by @Shridhuu)" but keep language name
                                    if (label.contains("English", ignoreCase = true) && label.contains("subtitled by", ignoreCase = true)) {
                                        "English"
                                    } else {
                                        label
                                    }
                                }
                                sub.lang?.equals("en", ignoreCase = true) == true -> "English"
                                !sub.lang.isNullOrBlank() -> sub.lang.uppercase()
                                else -> "English"
                            }
                            subtitles.add(SubtitleItem(language = cleanLang, url = sub.url))
                        }
                    }
                }

                var skipIntro = directSource?.skip?.intro
                if (skipIntro == null && directSource?.server_id != null) {
                    try {
                        val resolvedForSkip = aniFamApi.resolveSource(
                            epId,
                            mapOf("server_id" to directSource.server_id, "track" to track)
                        )
                        skipIntro = resolvedForSkip.skip?.intro
                    } catch (_: Exception) {}
                }
                val introStart = skipIntro?.getOrNull(0)
                val introEnd = skipIntro?.getOrNull(1)
                val validIntro = introStart != null && introEnd != null && introEnd > introStart

                // Also scan the alternate track (sub vs dub) so all language subtitles are available
                val altTrack = if (track == "dub") "sub" else "dub"
                try {
                    val altResp = aniFamApi.playEpisode(epId, mapOf("track" to altTrack))
                    val altSources = mutableListOf<AniFamPlaySource>()
                    altSources.addAll(altResp.sources)
                    if (altResp.sources.none { it.subtitles.isNotEmpty() }) {
                        val altSid = altResp.sources.firstOrNull { it.server_id != null }?.server_id
                        if (altSid != null) {
                            try {
                                altSources.add(aniFamApi.resolveSource(epId, mapOf("server_id" to altSid, "track" to altTrack)))
                            } catch (_: Exception) {}
                        }
                    }
                    altSources.forEach { src ->
                        src.subtitles.forEach { sub ->
                            if (!sub.url.isNullOrEmpty()) {
                                val label = sub.label?.trim()
                                val cleanLang = when {
                                    !label.isNullOrBlank() -> {
                                        if (label.contains("English", ignoreCase = true) && label.contains("subtitled by", ignoreCase = true)) {
                                            "English"
                                        } else {
                                            label
                                        }
                                    }
                                    sub.lang?.equals("en", ignoreCase = true) == true -> "English"
                                    !sub.lang.isNullOrBlank() -> sub.lang.uppercase()
                                    else -> "English"
                                }
                                subtitles.add(SubtitleItem(language = cleanLang, url = sub.url))
                            }
                        }
                    }
                } catch (_: Exception) {}

                PlayInfo(
                    streamList = streams,
                    subTitleList = deduplicateSubtitles(subtitles),
                    skipIntroStartSec = if (validIntro) introStart else null,
                    skipIntroEndSec = if (validIntro) introEnd else null
                )
            } catch (e: Exception) {
                PlayInfo()
            }
        } else {
            try {
                val rawInfo = api.playInfo(subjectId, season, episode, quality, resourceId)
                rawInfo.copy(subTitleList = deduplicateSubtitles(rawInfo.subTitleList))
            } catch (e: Exception) {
                PlayInfo(emptyList(), emptyList())
            }
        }
    }

    private fun deduplicateSubtitles(subtitles: List<SubtitleItem>): List<SubtitleItem> {
        if (subtitles.isEmpty()) return emptyList()
        val seenUrls = mutableSetOf<String>()
        val deduped = mutableListOf<SubtitleItem>()
        for (sub in subtitles) {
            val cleanUrl = sub.url.trim()
            if (cleanUrl.isEmpty()) continue
            if (seenUrls.add(cleanUrl.lowercase())) {
                val mappedLang = com.ronbox.ui.screens.mapLanguageCodeToName(sub.language.trim().ifBlank { "Track" })
                deduped.add(sub.copy(language = mappedLang, url = cleanUrl))
            }
        }
        val langCounts = mutableMapOf<String, Int>()
        return deduped.map { sub ->
            val key = sub.language.lowercase()
            val count = langCounts.getOrDefault(key, 0) + 1
            langCounts[key] = count
            if (count > 1) sub.copy(language = "${sub.language} ($count)") else sub
        }
    }

    suspend fun search(query: String, page: Int = 1): List<MovieSubject> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return@withContext emptyList()
        if (com.ronbox.data.preferences.AdultContentFilter.isBlockedQuery(cleanQuery, prefs)) {
            return@withContext emptyList()
        }

        val providers = when (prefs?.appUiMode) {
            PreferencesManager.MODE_MUSIC -> listOf(PreferencesManager.PROVIDER_MUSIC)
            PreferencesManager.MODE_MANGAS -> listOf(PreferencesManager.PROVIDER_MANGADEX)
            else -> PreferencesManager.ALL_VIDEO_PROVIDERS
        }

        if (providers.size == 1) {
            return@withContext searchSingleProvider(providers.first(), cleanQuery, page)
        }

        // Parallel multi-provider search with per-backend timeout so slow mirrors never block
        val results = kotlinx.coroutines.coroutineScope {
            providers.map { provider ->
                async {
                    try {
                        kotlinx.coroutines.withTimeoutOrNull(8_000L) {
                            searchSingleProvider(provider, cleanQuery, page)
                        }.orEmpty()
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
            }.awaitAll()
        }
        // Merge across all backends preserving distinct ids
        val seenIds = linkedSetOf<String>()
        val merged = ArrayList<MovieSubject>()
        for (list in results) {
            for (item in list) {
                if (item.id in seenIds) continue
                seenIds.add(item.id)
                merged.add(item)
            }
        }
        com.ronbox.data.preferences.AdultContentFilter.filterSubjects(merged, prefs)
    }

    suspend fun searchSingleProvider(provider: String, cleanQuery: String, page: Int = 1): List<MovieSubject> {
        if (com.ronbox.data.preferences.AdultContentFilter.isBlockedQuery(cleanQuery, prefs)) {
            return emptyList()
        }
        val raw = when (provider) {
            PreferencesManager.PROVIDER_PIKASHOW -> {
                try { com.ronbox.data.network.PikaShowNetworkClient.searchSeries(cleanQuery) } catch (_: Exception) { emptyList() }
            }
            PreferencesManager.PROVIDER_MXPLAYER -> {
                try { MxPlayerNetworkClient.search(cleanQuery) } catch (_: Exception) { emptyList() }
            }
            PreferencesManager.PROVIDER_CASTLE -> {
                try { CastleNetworkClient.search(cleanQuery, page) } catch (_: Exception) { emptyList() }
            }
            PreferencesManager.PROVIDER_ANIFAM -> {
                try {
                    val browse = retryWithBackoff { aniFamApi.search(cleanQuery, page) }
                    browse.data.map { it.toMovieSubject() }
                } catch (_: Exception) { emptyList() }
            }
            PreferencesManager.PROVIDER_ANILIST -> {
                try { com.ronbox.data.network.AniListNetworkClient.search(cleanQuery, page) } catch (_: Exception) { emptyList() }
            }
            PreferencesManager.PROVIDER_HIANIME -> {
                try { com.ronbox.data.network.HiAnimeNetworkClient.search(cleanQuery, prefs) } catch (_: Exception) { emptyList() }
            }
            PreferencesManager.PROVIDER_CONSUMET -> {
                try { com.ronbox.data.network.ConsumetNetworkClient.search(cleanQuery, prefs) } catch (_: Exception) { emptyList() }
            }
            PreferencesManager.PROVIDER_MANGADEX -> {
                try { com.ronbox.data.network.MangaDexNetworkClient.search(cleanQuery) } catch (_: Exception) { emptyList() }
            }
            PreferencesManager.PROVIDER_ARCHIVE -> {
                try { com.ronbox.data.network.InternetArchiveClient.search(cleanQuery, page) } catch (_: Exception) { emptyList() }
            }
            PreferencesManager.PROVIDER_PLUTO -> {
                try { com.ronbox.data.network.PlutoTvVodClient.search(cleanQuery) } catch (_: Exception) { emptyList() }
            }
            PreferencesManager.PROVIDER_CINEMETA -> {
                try { com.ronbox.data.network.CinemetaClient.search(cleanQuery) } catch (_: Exception) { emptyList() }
            }
            else -> {
                try {
                    val response = retryWithBackoff { api.search(cleanQuery, page, 30) }
                    val items = response.data?.let { data ->
                        if (data.items.isNotEmpty()) data.items else data.list
                    } ?: emptyList()
                    if ((response.code == 200 || response.code == 0) && items.isNotEmpty()) items else emptyList()
                } catch (_: Exception) { emptyList() }
            }
        }
        return com.ronbox.data.preferences.AdultContentFilter.filterSubjects(raw, prefs)
    }


    suspend fun getAniFamEpisodeId(animeId: Int, episodeNumber: Int): Int? = withContext(Dispatchers.IO) {
        val cached = aniFamEpisodeMap["${animeId}_${episodeNumber}"]
        if (cached != null) return@withContext cached
        try {
            val epResponse = aniFamApi.getEpisodes(animeId)
            val found = epResponse.data.find { it.episodeNumber == episodeNumber }
            if (found != null) {
                aniFamEpisodeMap["${animeId}_${episodeNumber}"] = found.id
                found.id
            } else null
        } catch (e: Exception) {
            null
        }
    }

    suspend fun getSearchSuggestions(query: String? = null): List<String> = withContext(Dispatchers.IO) {
        val cleanQuery = query?.trim()
        if (!cleanQuery.isNullOrEmpty()) {
            val tmdbSuggestions = try {
                com.ronbox.data.network.TmdbOttService.searchSuggestions(cleanQuery, animeOnly = isAniFam)
            } catch (_: Exception) {
                emptyList()
            }
            if (isAniFam) {
                val aniFamExtra = if (tmdbSuggestions.size < 6) {
                    try {
                        aniFamApi.searchSuggest(cleanQuery).map { it.displayName }
                    } catch (_: Exception) {
                        emptyList()
                    }
                } else emptyList()
                return@withContext (tmdbSuggestions + aniFamExtra).distinctBy { it.lowercase() }.take(15)
            }
            if (tmdbSuggestions.isNotEmpty()) {
                return@withContext tmdbSuggestions
            }
            return@withContext try {
                val response = api.getSearchSuggestions(cleanQuery)
                if (response.code == 0 || response.code == 200) response.data else emptyList()
            } catch (_: Exception) {
                emptyList()
            }
        }

        if (isCastle) {
            listOf(
                "Mirzapur",
                "Panchayat",
                "Naruto: Shippuden",
                "Demon Slayer: Kimetsu no Yaiba",
                "Jujutsu Kaisen",
                "Kalki 2898 AD",
                "Jawan",
                "Pushpa: The Rise",
                "Stree 2",
                "Kota Factory",
                "Money Heist",
                "Squid Game",
                "Stranger Things"
            )
        } else if (isAniFam) {
            listOf(
                "Solo Leveling",
                "Demon Slayer: Kimetsu no Yaiba",
                "Jujutsu Kaisen",
                "Attack on Titan",
                "One Piece",
                "Naruto: Shippuden",
                "Bleach: Thousand-Year Blood War",
                "Chainsaw Man",
                "Spy x Family",
                "Death Note"
            )
        } else {
            try {
                val response = api.getSearchSuggestions(null)
                if ((response.code == 0 || response.code == 200) && response.data.isNotEmpty()) {
                    response.data
                } else {
                    listOf(
                        "Deadpool & Wolverine",
                        "Dune: Part Two",
                        "Loki",
                        "Stranger Things",
                        "House of the Dragon",
                        "Oppenheimer",
                        "The Boys",
                        "Avengers: Endgame",
                        "Breaking Bad",
                        "Spider-Man: Across the Spider-Verse"
                    )
                }
            } catch (e: Exception) {
                if (query.isNullOrBlank()) {
                    listOf(
                        "Deadpool & Wolverine",
                        "Dune: Part Two",
                        "Loki",
                        "Stranger Things",
                        "House of the Dragon",
                        "Oppenheimer",
                        "The Boys",
                        "Avengers: Endgame",
                        "Breaking Bad",
                        "Spider-Man: Across the Spider-Verse"
                    )
                } else {
                    emptyList()
                }
            }
        }
    }

    fun clearCaches() {
        detailCache.clear()
        aniFamDetailCache.clear()
        aniFamEpisodeMap.clear()
        aniFamEpisodeItemMap.clear()
        memoryTrendingCache.clear()
        memoryCategoryCache.clear()
        memorySectionsCache.clear()
        CastleNetworkClient.clearCache()
    }

    // ==================== AniFam Continue Watching & Progress ====================

    suspend fun getAniFamContinueWatching(page: Int = 1): List<AniFamContinueWatchingItem> = withContext(Dispatchers.IO) {
        if (!isAniFam) return@withContext emptyList()
        try {
            val res = aniFamApi.getContinueWatching(page)
            res.data.forEach { item ->
                val animeId = item.anime?.id
                val epId = item.episode_id
                val epNum = item.epNumber
                if (animeId != null && epId != null) {
                    aniFamEpisodeMap["${animeId}_${epNum}"] = epId
                }
            }
            res.data
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun syncAniFamWatchProgress(
        episodeId: Int,
        positionSeconds: Int,
        durationSeconds: Int,
        track: String = "sub"
    ): Boolean = withContext(Dispatchers.IO) {
        if (!isAniFam) return@withContext false
        try {
            val isoNow = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }.format(java.util.Date())
            val req = AniFamProgressRequest(
                items = listOf(
                    AniFamProgressItem(
                        episode_id = episodeId,
                        position = positionSeconds,
                        duration = durationSeconds,
                        track = track,
                        client_ts = isoNow
                    )
                )
            )
            aniFamApi.syncProgress(req)
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun syncAniFamWatchProgressBatch(items: List<AniFamProgressItem>): Boolean = withContext(Dispatchers.IO) {
        if (!isAniFam || items.isEmpty()) return@withContext false
        try {
            val req = AniFamProgressRequest(items = items)
            aniFamApi.syncProgress(req)
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun deleteAniFamContinueWatching(id: Int): Boolean = withContext(Dispatchers.IO) {
        if (!isAniFam) return@withContext false
        try {
            val res = aniFamApi.deleteContinueWatching(id)
            res.isSuccessful
        } catch (_: Exception) {
            false
        }
    }

    // ==================== AniFam W2G (Watch Together) ====================

    suspend fun getW2GRooms(tab: String = "on_air", page: Int = 1): List<W2GRoomItem> = withContext(Dispatchers.IO) {
        if (!isAniFam) return@withContext emptyList()
        try {
            val response = aniFamApi.getW2GRooms(tab = tab, page = page)
            response.data
        } catch (e: Exception) {
            emptyList()
        }
    }

    suspend fun getW2GRoomDetail(roomId: String): W2GRoomDetail? = withContext(Dispatchers.IO) {
        if (!isAniFam) return@withContext null
        try {
            aniFamApi.getW2GRoomDetail(roomId.trim())
        } catch (e: Exception) {
            null
        }
    }

    suspend fun joinW2GRoom(roomId: String): W2GRoomDetail? = withContext(Dispatchers.IO) {
        if (!isAniFam) return@withContext null
        try {
            aniFamApi.joinW2GRoom(roomId.trim())
        } catch (e: Exception) {
            null
        }
    }

    suspend fun getMineW2GRoom(): W2GRoomItem? = withContext(Dispatchers.IO) {
        if (!isAniFam) return@withContext null
        try {
            aniFamApi.getMineW2GRoom().room
        } catch (_: Exception) {
            null
        }
    }

    suspend fun createW2GRoom(episodeId: Int, name: String, track: String = "sub"): W2GRoomDetail? = withContext(Dispatchers.IO) {
        if (!isAniFam) return@withContext null
        try {
            val payload = mapOf(
                "episode_id" to episodeId,
                "name" to name,
                "is_private" to false,
                "track" to track
            )
            aniFamApi.createW2GRoom(payload)
        } catch (e: retrofit2.HttpException) {
            val code = e.code()
            val errorBody = e.response()?.errorBody()?.string() ?: ""
            if (code == 409 || errorBody.contains("active_room_exists")) {
                val mineRoom = getMineW2GRoom()
                throw W2GActiveRoomException(
                    serverMessage = "You already have an active room. End it before creating a new one.",
                    activeRoom = mineRoom
                )
            } else if (code == 401) {
                throw W2GUnauthorizedException("AUTH_REQUIRED")
            } else {
                val msg = try {
                    val json = org.json.JSONObject(errorBody)
                    json.optString("message", e.message())
                } catch (_: Exception) {
                    e.message()
                }
                throw Exception(msg)
            }
        }
    }

    suspend fun startW2GRoom(roomId: String): Boolean = withContext(Dispatchers.IO) {
        if (!isAniFam) return@withContext false
        try {
            aniFamApi.startW2GRoom(roomId.trim())
            true
        } catch (e: Exception) {
            false
        }
    }

    suspend fun syncW2GRoom(roomId: String, action: String, position: Int): Boolean = withContext(Dispatchers.IO) {
        if (!isAniFam) return@withContext false
        try {
            aniFamApi.syncW2GRoom(roomId, mapOf("action" to action, "position" to position))
            true
        } catch (e: Exception) {
            false
        }
    }

    suspend fun sendW2GMessage(roomId: String, messageText: String): W2GMessage? = withContext(Dispatchers.IO) {
        if (!isAniFam) return@withContext null
        try {
            aniFamApi.sendW2GMessage(roomId, mapOf("body" to messageText))
        } catch (e: Exception) {
            null
        }
    }

    suspend fun leaveW2GRoom(roomId: String): Boolean = withContext(Dispatchers.IO) {
        if (!isAniFam) return@withContext false
        try {
            aniFamApi.leaveW2GRoom(roomId)
            true
        } catch (e: Exception) {
            false
        }
    }

    suspend fun endW2GRoom(roomId: String): Boolean = withContext(Dispatchers.IO) {
        if (!isAniFam) return@withContext false
        try {
            aniFamApi.endW2GRoom(roomId)
            true
        } catch (e: Exception) {
            false
        }
    }
}
