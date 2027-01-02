package com.ronbox.data.network

import com.ronbox.data.model.MovieSubject
import com.ronbox.data.preferences.PreferencesManager
import com.ronbox.data.repository.MovieRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Represents a real inbuilt backend URL/host (API mirror, TV BFF, VOD edge, embed host, or CDN)
 * used to fetch or stream a title — distinct from content providers.
 */
data class InbuiltServerEndpoint(
    val id: String,
    val serverUrl: String,
    val hostLabel: String,
    val roleLabel: String,
    val providerId: String,
    val isActive: Boolean = false,
    val isReachable: Boolean? = null,
    val latencyMs: Long? = null,
    val canPinHost: Boolean = false,
    val displayName: String = "Server"
) {
    fun shortLabel(): String = if (latencyMs != null) "$displayName · ${latencyMs}ms" else displayName
}

/**
 * Internal match used only when a metadata-only item (e.g. Cinemeta/IMDb) needs to
 * silently resolve a playable stream behind the scenes across all backends.
 */
data class InternalBackendMatch(
    val providerId: String,
    val subject: MovieSubject,
    val score: Int
)

object AvailableServersResolver {
    private val probeCache = ConcurrentHashMap<String, List<InbuiltServerEndpoint>>()
    private val fallbackCache = ConcurrentHashMap<String, List<InternalBackendMatch>>()

    private val probeClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(AppDohDns)
            .connectTimeout(3500, TimeUnit.MILLISECONDS)
            .readTimeout(3500, TimeUnit.MILLISECONDS)
            .followRedirects(false)
            .build()
    }

    private val stopWords = setOf(
        "the", "a", "an", "of", "and", "in", "on", "to", "for", "with", "at", "by", "from"
    )

    fun detectProviderId(subjectId: String, fallbackProvider: String): String = when {
        subjectId.startsWith(InternetArchiveClient.PREFIX) -> PreferencesManager.PROVIDER_ARCHIVE
        subjectId.startsWith(PlutoTvVodClient.PREFIX) -> PreferencesManager.PROVIDER_PLUTO
        subjectId.startsWith(CinemetaClient.PREFIX) -> PreferencesManager.PROVIDER_CINEMETA
        subjectId.startsWith("pikashow_") -> PreferencesManager.PROVIDER_PIKASHOW
        subjectId.startsWith("mxplayer_") -> PreferencesManager.PROVIDER_MXPLAYER
        subjectId.startsWith("castle_") -> PreferencesManager.PROVIDER_CASTLE
        subjectId.startsWith("anifam_") -> PreferencesManager.PROVIDER_ANIFAM
        subjectId.startsWith("hianime_") -> PreferencesManager.PROVIDER_HIANIME
        subjectId.startsWith("consumet_") -> PreferencesManager.PROVIDER_CONSUMET
        subjectId.startsWith("anilist_") -> PreferencesManager.PROVIDER_ANILIST
        subjectId.startsWith("mangadex_") -> PreferencesManager.PROVIDER_MANGADEX
        subjectId.startsWith("moviebox_") || subjectId.startsWith("mb_") -> PreferencesManager.PROVIDER_MOVIEBOX
        else -> fallbackProvider
    }

    fun cleanTitleForSearch(raw: String): String {
        return raw
            .replace(Regex("\\[[^\\]]*\\]"), " ")
            .replace(Regex("\\([^\\)]*(?:19|20)\\d{2}[^\\)]*\\)"), " ")
            .replace(Regex("\\((?:hindi|english|tamil|telugu|dubbed|subbed|hd|4k|1080p|720p|camrip|web-dl)[^\\)]*\\)", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("\\bS\\d{1,2}(?:E\\d{1,2})?\\b", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { raw.trim() }
    }

    private fun extractHost(url: String): String {
        return try {
            URI(url).host?.removePrefix("www.") ?: url.removePrefix("https://").removePrefix("http://").substringBefore('/')
        } catch (_: Exception) {
            url.removePrefix("https://").removePrefix("http://").substringBefore('/')
        }
    }

    private fun normalize(raw: String): String {
        return cleanTitleForSearch(raw)
            .lowercase()
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun scoreMatch(target: MovieSubject, candidate: MovieSubject): Int {
        val targetNorm = normalize(target.name)
        val candNorm = normalize(candidate.name)
        if (targetNorm.isBlank() || candNorm.isBlank()) return 0

        var score = when {
            candNorm == targetNorm -> 100
            candNorm.startsWith(targetNorm) && candNorm.length <= targetNorm.length + 12 -> 82
            targetNorm.startsWith(candNorm) && targetNorm.length <= candNorm.length + 12 -> 78
            candNorm.contains(targetNorm) && targetNorm.length >= 5 -> 68
            else -> {
                val tTokens = targetNorm.split(' ').filter { it.length >= 2 && it !in stopWords }.toSet()
                val cTokens = candNorm.split(' ').filter { it.length >= 2 && it !in stopWords }.toSet()
                if (tTokens.isEmpty() || cTokens.isEmpty()) return 0
                val overlap = tTokens.intersect(cTokens).size
                val ratio = overlap.toFloat() / tTokens.size.toFloat()
                if (ratio >= 0.99f) 74
                else if (ratio >= 0.75f && tTokens.size >= 2) 55
                else if (ratio >= 0.6f && overlap >= 2) 40
                else return 0
            }
        }

        val ty = target.year?.take(4)?.toIntOrNull()
        val cy = candidate.year?.take(4)?.toIntOrNull()
        if (ty != null && cy != null) {
            val diff = kotlin.math.abs(ty - cy)
            score += when {
                diff == 0 -> 15
                diff == 1 -> 6
                diff >= 4 -> -20
                else -> 0
            }
        }
        if (target.isTvShow == candidate.isTvShow) score += 8
        return score.coerceAtLeast(0)
    }

    private fun renumber(list: List<InbuiltServerEndpoint>): List<InbuiltServerEndpoint> {
        return list.mapIndexed { idx, ep ->
            ep.copy(displayName = "Server ${idx + 1}")
        }
    }

    /**
     * Guarantees strictly ONE endpoint is marked active in any list.
     */
    fun enforceSingleActive(
        list: List<InbuiltServerEndpoint>,
        preferredUrl: String? = null
    ): List<InbuiltServerEndpoint> {
        if (list.isEmpty()) return list
        val normPref = preferredUrl?.trim()?.trimEnd('/')
        val winnerIdx = when {
            !normPref.isNullOrBlank() -> list.indexOfFirst {
                it.serverUrl.trim().trimEnd('/').equals(normPref, ignoreCase = true)
            }.takeIf { it >= 0 }
            else -> null
        } ?: list.indexOfFirst { it.isActive }.takeIf { it >= 0 } ?: 0
        return list.mapIndexed { idx, ep -> ep.copy(isActive = idx == winnerIdx) }
    }

    /**
     * Returns all real inbuilt server endpoints for the given title's fetch backend,
     * labeled cleanly as Server 1, Server 2, etc. (never exposing raw URLs in the UI).
     */
    fun getInbuiltEndpointsForSubject(
        subject: MovieSubject,
        prefs: PreferencesManager
    ): List<InbuiltServerEndpoint> {
        val providerId = detectProviderId(subject.id, PreferencesManager.PROVIDER_MOVIEBOX)
        val raw = mutableListOf<InbuiltServerEndpoint>()

        fun addEndpoint(url: String, role: String, active: Boolean, canPin: Boolean = false) {
            val clean = url.trim().trimEnd('/')
            if (clean.isBlank() || raw.any { it.serverUrl.equals(clean, ignoreCase = true) }) return
            val host = extractHost(clean)
            raw.add(
                InbuiltServerEndpoint(
                    id = "${providerId}_$host",
                    serverUrl = clean,
                    hostLabel = host,
                    roleLabel = role,
                    providerId = providerId,
                    isActive = active,
                    canPinHost = canPin,
                    displayName = "Server ${raw.size + 1}"
                )
            )
        }

        when (providerId) {
            PreferencesManager.PROVIDER_CASTLE -> {
                val active = CastleNetworkClient.getActiveHost()
                CastleNetworkClient.SERVER_HOSTS.forEachIndexed { idx, url ->
                    addEndpoint(
                        url = url,
                        role = if (idx == 0) "Primary" else "Mirror",
                        active = url.equals(active, ignoreCase = true),
                        canPin = true
                    )
                }
            }
            PreferencesManager.PROVIDER_PIKASHOW -> {
                addEndpoint("https://manoda.co", "Primary", true)
                addEndpoint("https://quske451vub.com", "Mirror", false)
                addEndpoint("https://hetka452fer.com", "Mirror", false)
                addEndpoint("https://streamtape.site", "Stream", false)
            }
            PreferencesManager.PROVIDER_MXPLAYER -> {
                addEndpoint("https://api.mxplayer.in", "Primary", true)
                addEndpoint("https://seo.mxplayer.in", "Mirror", false)
                addEndpoint("https://d3sgzbosmwirao.cloudfront.net", "CDN", false)
            }
            PreferencesManager.PROVIDER_PLUTO -> {
                addEndpoint("https://service-vod.clusters.pluto.tv", "Primary", true)
                addEndpoint("https://boot.pluto.tv", "Boot", false)
                addEndpoint("https://api.pluto.tv", "Catalog", false)
                addEndpoint("https://cfd-v4-service-stitcher-use1-1.prd.pluto.tv", "Stream", false)
                addEndpoint("https://service-stitcher.clusters.pluto.tv", "Mirror", false)
            }
            PreferencesManager.PROVIDER_ARCHIVE -> {
                addEndpoint("https://archive.org", "Primary", true)
            }
            PreferencesManager.PROVIDER_CINEMETA -> {
                addEndpoint("https://v3-cinemeta.strem.io", "Metadata", true)
                MovieBoxTokenSigner.API_SERVERS.take(3).forEach { url ->
                    addEndpoint(url, "Mirror", false, canPin = true)
                }
            }
            PreferencesManager.PROVIDER_ANIFAM -> {
                addEndpoint("https://anifam.net", "Primary", true)
            }
            PreferencesManager.PROVIDER_ANILIST -> {
                addEndpoint("https://graphql.anilist.co", "Primary", true)
            }
            PreferencesManager.PROVIDER_HIANIME -> {
                val custom = prefs.hiAnimeBaseUrl.trim()
                if (custom.isNotBlank()) addEndpoint(custom, "Custom", true)
                addEndpoint("https://aniwatch-api-gamma-lilac.vercel.app", "Mirror", custom.isBlank())
                addEndpoint("https://api-anime-rouge.vercel.app", "Mirror", false)
            }
            PreferencesManager.PROVIDER_CONSUMET -> {
                val custom = prefs.consumetBaseUrl.trim()
                if (custom.isNotBlank()) addEndpoint(custom, "Custom", true)
                addEndpoint("https://consumet-api-tau.vercel.app", "Mirror", custom.isBlank())
            }
            else -> {
                val activePreferred = MovieBoxTokenSigner.getLastPinnedHost()
                    ?: MovieBoxTokenSigner.getActiveHost(isTvBff = false)
                MovieBoxTokenSigner.API_SERVERS.forEachIndexed { idx, url ->
                    addEndpoint(
                        url = url,
                        role = if (idx == 0) "Primary" else "Mirror",
                        active = url.trim().trimEnd('/').equals(activePreferred.trim().trimEnd('/'), ignoreCase = true),
                        canPin = true
                    )
                }
                MovieBoxTokenSigner.TV_SERVERS.forEach { url ->
                    if (raw.none { it.serverUrl.equals(url.trimEnd('/'), ignoreCase = true) }) {
                        addEndpoint(
                            url = url,
                            role = "HD Mirror",
                            active = url.trim().trimEnd('/').equals(activePreferred.trim().trimEnd('/'), ignoreCase = true),
                            canPin = true
                        )
                    }
                }
            }
        }

        return renumber(enforceSingleActive(raw))
    }

    fun getCachedEndpoints(subject: MovieSubject, prefs: PreferencesManager): List<InbuiltServerEndpoint> {
        val providerId = detectProviderId(subject.id, PreferencesManager.PROVIDER_MOVIEBOX)
        val cached = probeCache[providerId]
        if (!cached.isNullOrEmpty()) {
            val activeNow = when (providerId) {
                PreferencesManager.PROVIDER_CASTLE -> CastleNetworkClient.getActiveHost()
                PreferencesManager.PROVIDER_MOVIEBOX, PreferencesManager.PROVIDER_CINEMETA ->
                    MovieBoxTokenSigner.getLastPinnedHost() ?: MovieBoxTokenSigner.getActiveHost(isTvBff = false)
                else -> cached.firstOrNull { it.isActive }?.serverUrl
            }
            val online = cached.filterNot { it.isReachable == false }.ifEmpty { cached.take(1) }
            return enforceSingleActive(online, preferredUrl = activeNow)
        }
        return getInbuiltEndpointsForSubject(subject, prefs)
    }

    suspend fun probeInbuiltServers(
        subject: MovieSubject,
        prefs: PreferencesManager,
        forceRefresh: Boolean = false
    ): List<InbuiltServerEndpoint> = withContext(Dispatchers.IO) {
        val providerId = detectProviderId(subject.id, PreferencesManager.PROVIDER_MOVIEBOX)
        if (!forceRefresh) {
            val cached = probeCache[providerId]
            if (!cached.isNullOrEmpty() && cached.any { it.isReachable != null }) {
                return@withContext getCachedEndpoints(subject, prefs)
            }
        }

        val endpoints = getInbuiltEndpointsForSubject(subject, prefs)
        val probed = coroutineScope {
            endpoints.map { ep ->
                async {
                    val start = System.currentTimeMillis()
                    val reachable = try {
                        val req = Request.Builder()
                            .url(ep.serverUrl)
                            .head()
                            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14)")
                            .build()
                        probeClient.newCall(req).execute().use { resp ->
                            resp.code in 200..499
                        }
                    } catch (_: Exception) {
                        false
                    }
                    val ms = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                    ep.copy(isReachable = reachable, latencyMs = if (reachable) ms else null)
                }
            }.awaitAll()
        }

        // Hide offline servers completely while keeping each server's stable name (Server 1, Server 2, etc.)
        val onlineOnly = probed.filter { it.isReachable == true }
        val baseList = if (onlineOnly.isNotEmpty()) onlineOnly else listOfNotNull(probed.firstOrNull { it.isActive } ?: probed.firstOrNull())
        val latestActiveUrl = when (providerId) {
            PreferencesManager.PROVIDER_CASTLE -> CastleNetworkClient.getActiveHost()
            PreferencesManager.PROVIDER_MOVIEBOX, PreferencesManager.PROVIDER_CINEMETA ->
                MovieBoxTokenSigner.getLastPinnedHost() ?: MovieBoxTokenSigner.getActiveHost(isTvBff = false)
            else -> probeCache[providerId]?.firstOrNull { it.isActive }?.serverUrl
        }
        val numberedStable = enforceSingleActive(
            renumber(baseList.sortedBy { it.latencyMs ?: Long.MAX_VALUE }),
            preferredUrl = latestActiveUrl
        )
        probeCache[providerId] = numberedStable
        numberedStable
    }

    fun pinInbuiltServer(endpoint: InbuiltServerEndpoint): Boolean {
        val pinned = when (endpoint.providerId) {
            PreferencesManager.PROVIDER_CASTLE -> CastleNetworkClient.setPreferredHost(endpoint.serverUrl)
            PreferencesManager.PROVIDER_MOVIEBOX, PreferencesManager.PROVIDER_CINEMETA ->
                MovieBoxTokenSigner.setPreferredHost(endpoint.serverUrl)
            else -> true
        }
        if (pinned) {
            probeCache[endpoint.providerId]?.let { existing ->
                // Preserve stable displayName and order so active server never gets renamed to Server 1
                val online = existing.filterNot { it.isReachable == false }.ifEmpty { existing.take(1) }
                probeCache[endpoint.providerId] = enforceSingleActive(online, preferredUrl = endpoint.serverUrl)
            }
        }
        return pinned
    }

    /**
     * Silently finds a playable title across all backends when a metadata-only entry
     * (like Cinemeta/IMDb) is played. Not displayed as "Servers" in the UI.
     */
    suspend fun findFallbackPlayableSubject(
        subject: MovieSubject,
        repository: MovieRepository,
        prefs: PreferencesManager
    ): List<InternalBackendMatch> = withContext(Dispatchers.IO) {
        val key = "${normalize(subject.name)}_${subject.year?.take(4).orEmpty()}_${if (subject.isTvShow) "tv" else "mov"}"
        fallbackCache[key]?.let { if (it.isNotEmpty()) return@withContext it }

        val cleanQuery = cleanTitleForSearch(subject.name)
        val candidateProviders = listOf(
            PreferencesManager.PROVIDER_MOVIEBOX,
            PreferencesManager.PROVIDER_CASTLE,
            PreferencesManager.PROVIDER_ANIFAM,
            PreferencesManager.PROVIDER_MXPLAYER,
            PreferencesManager.PROVIDER_PIKASHOW,
            PreferencesManager.PROVIDER_PLUTO,
            PreferencesManager.PROVIDER_ARCHIVE
        )

        val discovered = coroutineScope {
            candidateProviders.map { providerId ->
                async {
                    try {
                        val results = withTimeoutOrNull(7_000L) {
                            repository.searchSingleProvider(providerId, cleanQuery, page = 1)
                        }.orEmpty()
                        val best = results
                            .map { it to scoreMatch(subject, it) }
                            .filter { (_, score) -> score >= 48 }
                            .maxByOrNull { it.second }
                        if (best != null) InternalBackendMatch(providerId, best.first, best.second) else null
                    } catch (_: Exception) {
                        null
                    }
                }
            }.awaitAll().filterNotNull().sortedByDescending { it.score }
        }

        if (discovered.isNotEmpty()) fallbackCache[key] = discovered
        discovered
    }
}
