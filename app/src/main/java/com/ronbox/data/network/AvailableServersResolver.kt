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
import java.util.concurrent.ConcurrentHashMap

data class AvailableServerMatch(
    val providerId: String,
    val providerLabel: String,
    val subject: MovieSubject,
    val score: Int,
    val qualityHint: String = "",
    val isCurrent: Boolean = false
)

/**
 * Discovers all available streaming servers/providers hosting a given movie or show
 * by querying every enabled/compatible backend in parallel and ranking matches.
 */
object AvailableServersResolver {
    private val cache = ConcurrentHashMap<String, List<AvailableServerMatch>>()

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

        // Boost matching year or penalize wildly wrong year when both exist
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

        // Slight boost if media type (movie vs TV show) matches
        if (target.isTvShow == candidate.isTvShow) score += 8

        return score.coerceAtLeast(0)
    }

    private fun qualityHintFor(providerId: String, subject: MovieSubject): String {
        val parts = mutableListOf<String>()
        if (subject.dubs.isNotEmpty()) {
            parts.add(subject.dubs.take(2).joinToString("/"))
        } else if (subject.resourceDetectors.isNotEmpty()) {
            parts.add(subject.resourceDetectors.first().name.take(14))
        } else if (providerId == PreferencesManager.PROVIDER_ARCHIVE) {
            parts.add("MP4 · Free")
        } else if (providerId == PreferencesManager.PROVIDER_PLUTO) {
            parts.add("HLS · Free")
        } else if (providerId == PreferencesManager.PROVIDER_CINEMETA) {
            parts.add("IMDb Info")
        } else if (subject.isTvShow) {
            parts.add("Series")
        } else {
            parts.add("HD")
        }
        return parts.joinToString(" · ")
    }

    private fun cacheKeyFor(subject: MovieSubject): String {
        val norm = normalize(subject.name)
        val yr = subject.year?.take(4).orEmpty()
        return "${norm}_${yr}_${if (subject.isTvShow) "tv" else "mov"}"
    }

    fun getCached(subject: MovieSubject): List<AvailableServerMatch>? {
        val hits = cache[cacheKeyFor(subject)] ?: return null
        return hits.map { it.copy(isCurrent = it.subject.id == subject.id) }
            .sortedWith(compareByDescending<AvailableServerMatch> { it.isCurrent }.thenByDescending { it.score })
    }

    suspend fun findAllServers(
        subject: MovieSubject,
        repository: MovieRepository,
        prefs: PreferencesManager,
        forceRefresh: Boolean = false
    ): List<AvailableServerMatch> = withContext(Dispatchers.IO) {
        val key = cacheKeyFor(subject)
        if (!forceRefresh) {
            getCached(subject)?.takeIf { it.size > 1 }?.let { return@withContext it }
        }

        val currentProvider = detectProviderId(subject.id, prefs.activeProvider)
        val cleanQuery = cleanTitleForSearch(subject.name)

        val candidateProviders = buildList {
            add(PreferencesManager.PROVIDER_MOVIEBOX)
            add(PreferencesManager.PROVIDER_CASTLE)
            add(PreferencesManager.PROVIDER_ANIFAM)
            add(PreferencesManager.PROVIDER_MXPLAYER)
            add(PreferencesManager.PROVIDER_PIKASHOW)
            add(PreferencesManager.PROVIDER_PLUTO)
            add(PreferencesManager.PROVIDER_ARCHIVE)
            if (prefs.hiAnimeBaseUrl.isNotBlank()) add(PreferencesManager.PROVIDER_HIANIME)
            if (prefs.consumetBaseUrl.isNotBlank()) add(PreferencesManager.PROVIDER_CONSUMET)
        }.distinct()

        val discovered = coroutineScope {
            candidateProviders.map { providerId ->
                async {
                    try {
                        val results = withTimeoutOrNull(8_000L) {
                            repository.searchSingleProvider(providerId, cleanQuery, page = 1)
                        }.orEmpty()

                        val best = results
                            .map { cand -> cand to scoreMatch(subject, cand) }
                            .filter { (_, score) -> score >= 45 }
                            .sortedByDescending { it.second }
                            .firstOrNull()

                        if (best != null) {
                            val (matchedSubject, score) = best
                            AvailableServerMatch(
                                providerId = providerId,
                                providerLabel = PreferencesManager.providerDisplayName(providerId),
                                subject = matchedSubject,
                                score = score,
                                qualityHint = qualityHintFor(providerId, matchedSubject),
                                isCurrent = matchedSubject.id == subject.id
                            )
                        } else null
                    } catch (_: Exception) {
                        null
                    }
                }
            }.awaitAll().filterNotNull()
        }

        // Always keep the current subject's origin server present so users never lose it
        val mergedByProvider = LinkedHashMap<String, AvailableServerMatch>()
        mergedByProvider[currentProvider] = AvailableServerMatch(
            providerId = currentProvider,
            providerLabel = PreferencesManager.providerDisplayName(currentProvider),
            subject = subject,
            score = 120,
            qualityHint = qualityHintFor(currentProvider, subject),
            isCurrent = true
        )
        for (match in discovered) {
            val existing = mergedByProvider[match.providerId]
            if (existing == null || (!existing.isCurrent && match.score > existing.score)) {
                mergedByProvider[match.providerId] = match
            }
        }

        val finalList = mergedByProvider.values
            .sortedWith(compareByDescending<AvailableServerMatch> { it.isCurrent }.thenByDescending { it.score })

        if (finalList.size > 1) {
            cache[key] = finalList
        }
        finalList
    }
}
