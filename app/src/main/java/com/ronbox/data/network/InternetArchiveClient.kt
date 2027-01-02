package com.ronbox.data.network

import com.ronbox.data.model.CategorySection
import com.ronbox.data.model.Episode
import com.ronbox.data.model.MovieSubject
import com.ronbox.data.model.PlayInfo
import com.ronbox.data.model.StreamItem
import com.ronbox.data.model.SubtitleItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.roundToLong

/**
 * Keyless Internet Archive (archive.org) client for public-domain movies,
 * classic TV shows, sci-fi/horror features, documentaries, and cartoons.
 *
 * Uses official Archive.org APIs:
 * - Search: https://archive.org/advancedsearch.php
 * - Metadata: https://archive.org/metadata/{identifier}
 * - Canonical streams: https://archive.org/download/{identifier}/{file}
 * - Posters: https://archive.org/services/img/{identifier}
 */
object InternetArchiveClient {
    const val PROVIDER_ID = "archive"
    const val PREFIX = "archive_"

    private const val SEARCH_URL = "https://archive.org/advancedsearch.php"
    private const val METADATA_URL = "https://archive.org/metadata/"
    private const val DOWNLOAD_URL = "https://archive.org/download/"
    private const val IMAGE_URL = "https://archive.org/services/img/"
    private const val USER_AGENT = "RonBox/1.19 (Android; open-media-client)"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(AppDohDns)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private data class ArchiveFileEntry(
        val name: String,
        val format: String,
        val height: Int,
        val sizeBytes: Long,
        val lengthSec: Double,
        val title: String
    )

    private data class ParsedMetadata(
        val subject: MovieSubject,
        val videoFiles: List<ArchiveFileEntry>,
        val subtitleFiles: List<ArchiveFileEntry>,
        val isMultiEpisode: Boolean
    )

    private val metadataCache = ConcurrentHashMap<String, ParsedMetadata>()
    private val detailCache = ConcurrentHashMap<String, MovieSubject>()

    private fun encodeQuery(value: String): String =
        URLEncoder.encode(value, "UTF-8")

    private fun encodePath(path: String): String =
        path.split('/').joinToString("/") { segment ->
            URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
        }

    private fun fetchJson(url: String): JSONObject? {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", USER_AGENT)
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return null
                JSONObject(body)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun formatSize(bytes: Long): String {
        if (bytes <= 0L) return "Archive"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1024.0) {
            String.format("%.1f GB", mb / 1024.0)
        } else {
            "${mb.roundToLong()} MB"
        }
    }

    private fun formatDuration(seconds: Double): String {
        if (seconds <= 0.0) return ""
        val total = seconds.toInt()
        val h = total / 3600
        val m = (total % 3600) / 60
        return if (h > 0) "${h}h ${m}m" else "${m}m"
    }

    private fun cleanDescription(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw
            .replace(Regex("<[^>]+>"), " ")
            .replace("&quot;", "\"")
            .replace("&amp;", "&")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(1200)
    }

    private fun docToSubject(doc: JSONObject, forceTv: Boolean = false): MovieSubject? {
        val identifier = doc.optString("identifier").trim()
        if (identifier.isBlank()) return null
        val rawTitle = doc.opt("title")
        val title = (when {
            rawTitle is String -> rawTitle.trim()
            rawTitle is org.json.JSONArray -> rawTitle.optString(0).trim()
            else -> identifier
        }).ifBlank { identifier }

        val rawDesc = doc.opt("description")
        val desc = when {
            rawDesc is String -> cleanDescription(rawDesc)
            rawDesc is org.json.JSONArray -> cleanDescription(rawDesc.optString(0))
            else -> ""
        }

        val year = doc.optString("year").takeIf { it.isNotBlank() && it != "null" }
            ?: doc.optString("publicdate").take(4).takeIf { it.matches(Regex("\\d{4}")) }

        val downloads = doc.optLong("downloads", 0L)
        val genres = mutableListOf<String>()
        val collections = doc.optJSONArray("collection")
        val colText = buildString {
            if (collections != null) {
                for (i in 0 until collections.length()) {
                    append(' ').append(collections.optString(i).lowercase())
                }
            } else {
                append(doc.optString("collection").lowercase())
            }
        }
        if (colText.contains("feature_films")) genres.add("Feature Film")
        if (colText.contains("classic_tv") || colText.contains("television")) genres.add("Classic TV")
        if (colText.contains("sci_fi_horror")) genres.add("Sci-Fi & Horror")
        if (colText.contains("animation") || colText.contains("cartoons")) genres.add("Animation")
        if (colText.contains("documentary") || colText.contains("newsandpublicaffairs")) genres.add("Documentary")
        if (genres.isEmpty()) genres.add("Public Domain")

        val isTv = forceTv || colText.contains("classic_tv") || colText.contains("television")
        val poster = "$IMAGE_URL${encodeQuery(identifier)}"
        val rating = if (downloads > 0) {
            when {
                downloads >= 100_000 -> "8.5"
                downloads >= 50_000 -> "8.1"
                downloads >= 10_000 -> "7.7"
                downloads >= 2_000 -> "7.2"
                else -> "6.8"
            }
        } else null

        val subject = MovieSubject(
            id = "$PREFIX$identifier",
            name = title,
            poster = poster,
            description = desc.ifBlank { "Stream free public-domain video directly from Internet Archive." },
            rating = rating,
            year = year,
            genres = genres.distinct().take(3),
            isTvShow = isTv,
            backdrop = poster,
            deepLink = "archive://item/$identifier",
            itemType = "SUBJECT"
        )
        detailCache[subject.id] = subject
        return subject
    }

    private suspend fun runSearchQuery(
        luceneQuery: String,
        rows: Int = 24,
        page: Int = 1,
        forceTv: Boolean = false
    ): List<MovieSubject> = withContext(Dispatchers.IO) {
        val url = "$SEARCH_URL?q=${encodeQuery(luceneQuery)}" +
            "&fl[]=identifier&fl[]=title&fl[]=description&fl[]=year&fl[]=publicdate&fl[]=downloads&fl[]=collection" +
            "&sort[]=downloads+desc&rows=$rows&page=$page&output=json"
        val root = fetchJson(url) ?: return@withContext emptyList()
        val docs = root.optJSONObject("response")?.optJSONArray("docs") ?: return@withContext emptyList()
        val out = ArrayList<MovieSubject>(docs.length())
        for (i in 0 until docs.length()) {
            val doc = docs.optJSONObject(i) ?: continue
            docToSubject(doc, forceTv = forceTv)?.let { out.add(it) }
        }
        out
    }

    suspend fun getHomeSections(): List<CategorySection> = withContext(Dispatchers.IO) {
        coroutineScope {
            val films = async {
                runSearchQuery("mediatype:movies AND collection:feature_films", rows = 20)
            }
            val classicTv = async {
                runSearchQuery("mediatype:movies AND collection:(classic_tv OR television)", rows = 20, forceTv = true)
            }
            val sciFi = async {
                runSearchQuery("mediatype:movies AND collection:sci_fi_horror", rows = 20)
            }
            val cartoons = async {
                runSearchQuery("mediatype:movies AND collection:animationandcartoons", rows = 20)
            }
            val noir = async {
                runSearchQuery("mediatype:movies AND collection:(film_noir OR classic_films)", rows = 20)
            }
            val resolved = listOf(
                Triple("Feature Films", films.await(), "BANNER"),
                Triple("Classic TV & Shows", classicTv.await(), "SUBJECTS_MOVIE"),
                Triple("Sci-Fi & Horror Movies", sciFi.await(), "SUBJECTS_MOVIE"),
                Triple("Film Noir Classics", noir.await(), "SUBJECTS_MOVIE"),
                Triple("Cartoons & Animation", cartoons.await(), "SUBJECTS_MOVIE")
            )
            buildList {
                resolved.forEach { (title, items, type) ->
                    if (items.isNotEmpty()) {
                        add(CategorySection(title = title, type = type, items = items))
                    }
                }
            }
        }
    }

    private val searchNoiseRegex = Regex(
        """(?i)\b(?:1080p|720p|480p|360p|4k|uhd|hdr|web[\s._-]?dl|webrip|bluray|blu[\s._-]?ray|bdrip|dvdrip|hdrip|brrip|camrip|hdcam|x264|x265|hevc|aac|dts|full\s+movie|hindi\s+dubbed|dual\s+audio|english\s+sub(?:title)?s?|esub|subbed|dubbed|unrated|extended\s+cut|director'?s\s+cut|download|watch\s+online)\b"""
    )
    private val searchYearRegex = Regex("""\b(19\d{2}|20\d{2})\b""")
    private val junkTitleRegex = Regex(
        """(?i)(?:^|[\s(\[\-_/,:])(?:trailer|teaser|promo|preview|commercial|advert|ad\s+spot|reaction|review|explained|ending\s+explained|interview|behind\s+the\s+scenes|making\s+of|bloopers?|gag\s+reel|soundtrack|ost|theme\s+song|karaoke|podcast|webinar|lecture|sermon|tutorial|how\s+to|gameplay|walkthrough|speedrun|tiktok|compilation|meme|short\s+clip|sample\s+video|test\s+upload|home\s+video)(?:$|[\s)\]\-_/,:!?.])"""
    )
    private val luceneSpecialRegex = Regex("""([+\-&|!(){}\[\]^"~*?:\\/])""")
    private val stopWords = setOf("the", "a", "an", "of", "and", "in", "on", "to", "for", "with", "at", "by", "from")

    private fun normalizeForMatch(raw: String): String {
        return raw.lowercase()
            .replace(Regex("""\[[^\]]*\]"""), " ")
            .replace(Regex("""\([^)]*\)"""), " ")
            .replace(searchNoiseRegex, " ")
            .replace(Regex("""[^a-z0-9\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun escapeLuceneToken(token: String): String =
        luceneSpecialRegex.replace(token) { "\\${it.value}" }

    private fun scoreArchiveResult(targetNorm: String, targetTokens: Set<String>, targetYear: String?, item: MovieSubject): Int {
        val titleNorm = normalizeForMatch(item.name)
        if (titleNorm.isBlank()) return -100
        if (junkTitleRegex.containsMatchIn(item.name) && !junkTitleRegex.containsMatchIn(targetNorm)) {
            return -50
        }

        var score = when {
            titleNorm == targetNorm -> 120
            Regex("""^${Regex.escape(targetNorm)}(?:\s|$)""").containsMatchIn(titleNorm) -> 95
            Regex("""(?:^|\s)${Regex.escape(targetNorm)}(?:\s|$)""").containsMatchIn(titleNorm) -> 80
            titleNorm.contains(targetNorm) && targetNorm.length >= 4 -> 62
            else -> {
                val candTokens = titleNorm.split(' ').filter { it.length >= 2 && it !in stopWords }.toSet()
                if (targetTokens.isEmpty() || candTokens.isEmpty()) 0
                else {
                    val overlap = targetTokens.intersect(candTokens).size
                    val ratio = overlap.toFloat() / targetTokens.size.toFloat()
                    when {
                        ratio >= 0.99f -> 75
                        ratio >= 0.75f -> 56
                        ratio >= 0.5f && overlap >= 1 -> 34
                        else -> 0
                    }
                }
            }
        }

        if (targetYear != null && item.year?.startsWith(targetYear) == true) {
            score += 20
        }
        if (item.genres.any { it.contains("Feature", true) || it.contains("Classic TV", true) || it.contains("Sci-Fi", true) }) {
            score += 6
        }
        return score
    }

    suspend fun search(query: String, page: Int = 1, rows: Int = 24): List<MovieSubject> =
        withContext(Dispatchers.IO) {
            val rawTrim = query.trim()
            if (rawTrim.isBlank()) return@withContext emptyList()

            val targetYear = searchYearRegex.find(rawTrim)?.groupValues?.getOrNull(1)
            val cleanedBase = rawTrim
                .replace(searchYearRegex, " ")
                .replace(Regex("""\[[^\]]*\]"""), " ")
                .replace(searchNoiseRegex, " ")
                .replace(Regex("""[^a-zA-Z0-9\s']"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
            if (cleanedBase.isBlank()) return@withContext emptyList()

            val targetNorm = normalizeForMatch(cleanedBase)
            val rawTokens = cleanedBase.split(' ').map { it.trim('\'').lowercase() }.filter { it.length >= 2 }
            val significantTokens = rawTokens.filter { it !in stopWords }.ifEmpty { rawTokens }.take(6)
            val escapedTokens = significantTokens.map { escapeLuceneToken(it) }
            val escapedPhrase = escapeLuceneToken(cleanedBase)

            val videoFilter = "mediatype:movies AND -title:(trailer OR teaser OR reaction OR podcast OR webinar OR sermon OR tutorial OR karaoke OR gameplay)"
            val yearClause = if (targetYear != null) " AND year:$targetYear" else ""
            val fetchRows = (rows * 2).coerceAtMost(50)

            val candidates = LinkedHashMap<String, MovieSubject>()
            fun collect(items: List<MovieSubject>) {
                for (it in items) candidates.putIfAbsent(it.id, it)
            }

            // Tier 1: Exact phrase match on title
            collect(runSearchQuery("$videoFilter AND title:\"$escapedPhrase\"$yearClause", rows = fetchRows, page = page))

            // Tier 2: Strict all-tokens AND match on title
            if (candidates.size < rows && escapedTokens.isNotEmpty()) {
                val andClause = escapedTokens.joinToString(" AND ")
                collect(runSearchQuery("$videoFilter AND title:($andClause)$yearClause", rows = fetchRows, page = page))
            }

            // Tier 3: Retry without year constraint or across broader metadata
            if (candidates.size < 8 && escapedTokens.isNotEmpty()) {
                val andClause = escapedTokens.joinToString(" AND ")
                collect(runSearchQuery("$videoFilter AND ($andClause)", rows = fetchRows, page = page))
            }

            // Tier 4: Fallback OR-match only if still empty
            if (candidates.isEmpty() && escapedTokens.size > 1) {
                val orClause = escapedTokens.joinToString(" OR ")
                collect(runSearchQuery("$videoFilter AND title:($orClause)", rows = fetchRows, page = page))
            }

            val tokenSet = significantTokens.toSet()
            candidates.values
                .map { it to scoreArchiveResult(targetNorm, tokenSet, targetYear, it) }
                .filter { (_, score) -> score >= 28 }
                .sortedByDescending { it.second }
                .map { it.first }
                .take(rows)
        }

    suspend fun getTrending(page: Int = 1): List<MovieSubject> =
        runSearchQuery("mediatype:movies AND collection:(feature_films OR classic_tv OR sci_fi_horror)", rows = 25, page = page)

    private suspend fun fetchMetadata(subjectId: String): ParsedMetadata? = withContext(Dispatchers.IO) {
        val identifier = subjectId.removePrefix(PREFIX).trim()
        if (identifier.isBlank()) return@withContext null
        metadataCache[identifier]?.let { return@withContext it }

        val json = fetchJson("$METADATA_URL${encodeQuery(identifier)}") ?: return@withContext null
        val meta = json.optJSONObject("metadata")
        val files = json.optJSONArray("files")

        val videoFiles = mutableListOf<ArchiveFileEntry>()
        val subFiles = mutableListOf<ArchiveFileEntry>()

        if (files != null) {
            for (i in 0 until files.length()) {
                val f = files.optJSONObject(i) ?: continue
                val name = f.optString("name").trim()
                if (name.isBlank() || name.startsWith("__") || name.contains(".thumbs/", ignoreCase = true)) continue
                val lower = name.lowercase()
                val format = f.optString("format").trim()
                val formatLower = format.lowercase()
                val sizeBytes = f.optString("size").toLongOrNull() ?: f.optLong("size", 0L)
                val height = f.optString("height").toIntOrNull() ?: f.optInt("height", 0)
                val lengthSec = parseLengthSeconds(f.optString("length"))
                val fileTitle = f.optString("title").trim()

                when {
                    lower.endsWith(".srt") || lower.endsWith(".vtt") -> {
                        subFiles.add(ArchiveFileEntry(name, format, 0, sizeBytes, 0.0, fileTitle))
                    }
                    lower.endsWith(".mp4") || lower.endsWith(".m4v") || lower.endsWith(".webm") ||
                        lower.endsWith(".mkv") || formatLower.contains("mpeg4") || formatLower == "h.264" -> {
                        // Skip tiny preview clips if obviously thumbnails
                        if (lower.endsWith("_thumb.mp4") || (sizeBytes in 1L..50_000L)) continue
                        videoFiles.add(ArchiveFileEntry(name, format, height, sizeBytes, lengthSec, fileTitle))
                    }
                }
            }
        }

        // Prefer .mp4 over .webm/.mkv, deduplicate same-resolution duplicates carefully
        val mp4Files = videoFiles.filter {
            val l = it.name.lowercase()
            l.endsWith(".mp4") || l.endsWith(".m4v")
        }
        val chosenPool = if (mp4Files.isNotEmpty()) mp4Files else videoFiles

        // Determine if this item holds multiple distinct episodes vs. encodings of one film
        val distinctStems = chosenPool
            .map { file ->
                file.name.substringAfterLast('/')
                    .substringBeforeLast('.')
                    .replace(Regex("_(512kb|ia|h264|mp4|hd|sd|720p|1080p|480p|360p)$", RegexOption.IGNORE_CASE), "")
                    .lowercase()
                    .trim()
            }
            .filter { it.isNotBlank() }
            .distinct()

        val isMultiEpisode = distinctStems.size >= 2 && chosenPool.size >= 2

        val rawMetaTitle = meta?.opt("title")
        val title = (when {
            rawMetaTitle is String -> rawMetaTitle.trim()
            rawMetaTitle is org.json.JSONArray -> rawMetaTitle.optString(0).trim()
            else -> detailCache[subjectId]?.name ?: identifier
        }).ifBlank { identifier }

        val rawMetaDesc = meta?.opt("description")
        val desc = when {
            rawMetaDesc is String -> cleanDescription(rawMetaDesc)
            rawMetaDesc is org.json.JSONArray -> cleanDescription(rawMetaDesc.optString(0))
            else -> detailCache[subjectId]?.description.orEmpty()
        }

        val year = meta?.optString("year")?.takeIf { it.isNotBlank() }
            ?: meta?.optString("date")?.take(4)?.takeIf { it.matches(Regex("\\d{4}")) }
            ?: detailCache[subjectId]?.year

        val longestSec = chosenPool.maxOfOrNull { it.lengthSec } ?: 0.0
        val poster = "$IMAGE_URL${encodeQuery(identifier)}"

        val existing = detailCache[subjectId]
        val subject = (existing ?: MovieSubject(id = "$PREFIX$identifier", name = title, poster = poster)).copy(
            id = "$PREFIX$identifier",
            name = title,
            poster = poster,
            backdrop = poster,
            description = desc.ifBlank { "Stream free public-domain video directly from Internet Archive." },
            year = year,
            duration = formatDuration(longestSec).ifBlank { existing?.duration ?: "" },
            genres = (existing?.genres ?: listOf("Internet Archive", "Public Domain")).ifEmpty { listOf("Internet Archive") },
            isTvShow = isMultiEpisode,
            totalSeasons = 1,
            deepLink = "archive://item/$identifier",
            itemType = "SUBJECT"
        )

        val parsed = ParsedMetadata(
            subject = subject,
            videoFiles = chosenPool,
            subtitleFiles = subFiles,
            isMultiEpisode = isMultiEpisode
        )
        metadataCache[identifier] = parsed
        detailCache[subject.id] = subject
        parsed
    }

    private fun parseLengthSeconds(raw: String?): Double {
        if (raw.isNullOrBlank()) return 0.0
        raw.toDoubleOrNull()?.let { return it }
        val parts = raw.split(":").mapNotNull { it.trim().toDoubleOrNull() }
        return when (parts.size) {
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            2 -> parts[0] * 60 + parts[1]
            1 -> parts[0]
            else -> 0.0
        }
    }

    private fun qualityLabelFor(file: ArchiveFileEntry): String {
        val nameLower = file.name.lowercase()
        val base = when {
            file.height >= 2000 -> "4K"
            file.height >= 1000 -> "1080p"
            file.height >= 700 -> "720p"
            file.height >= 450 -> "480p"
            file.height >= 320 -> "360p"
            nameLower.contains("1080") -> "1080p"
            nameLower.contains("720") -> "720p"
            nameLower.contains("512kb") -> "480p"
            nameLower.contains("480") -> "480p"
            nameLower.endsWith(".webm") -> "WebM"
            else -> "Archive MP4"
        }
        return if (file.format.equals("h.264", ignoreCase = true) || nameLower.endsWith(".mp4")) base else "$base (${file.format.ifBlank { "Video" }})"
    }

    suspend fun getDetail(subjectId: String): MovieSubject? = fetchMetadata(subjectId)?.subject ?: detailCache[subjectId]

    suspend fun getEpisodes(subjectId: String): List<Episode> = withContext(Dispatchers.IO) {
        val parsed = fetchMetadata(subjectId) ?: return@withContext emptyList()
        if (!parsed.isMultiEpisode) return@withContext emptyList()
        val identifier = subjectId.removePrefix(PREFIX)
        val sorted = parsed.videoFiles.sortedBy { it.name.lowercase() }
        sorted.mapIndexed { idx, file ->
            val rawName = file.title.ifBlank {
                file.name.substringAfterLast('/').substringBeforeLast('.')
                    .replace('_', ' ')
                    .replace('.', ' ')
                    .trim()
            }
            Episode(
                episodeId = "$PREFIX${identifier}__ep__${idx + 1}",
                title = rawName.ifBlank { "Episode ${idx + 1}" },
                episodeNumber = idx + 1,
                seasonNumber = 1,
                duration = formatDuration(file.lengthSec).ifBlank { "Archive" },
                stillPath = parsed.subject.poster
            )
        }
    }

    suspend fun getPlayInfo(subjectId: String, season: Int = 0, episode: Int = 0): PlayInfo =
        withContext(Dispatchers.IO) {
            val cleanId = subjectId.substringBefore("__ep__")
            val parsed = fetchMetadata(cleanId) ?: return@withContext PlayInfo()
            val identifier = cleanId.removePrefix(PREFIX).trim()

            val targetFiles = if (parsed.isMultiEpisode && episode >= 1) {
                val sorted = parsed.videoFiles.sortedBy { it.name.lowercase() }
                val picked = sorted.getOrNull(episode - 1) ?: sorted.firstOrNull()
                if (picked != null) listOf(picked) else emptyList()
            } else {
                parsed.videoFiles.sortedWith(
                    compareByDescending<ArchiveFileEntry> {
                        val l = it.name.lowercase()
                        when {
                            l.endsWith(".mp4") -> 2
                            l.endsWith(".m4v") -> 1
                            else -> 0
                        }
                    }.thenByDescending { it.height }.thenByDescending { it.sizeBytes }
                )
            }

            val streams = targetFiles.map { file ->
                StreamItem(
                    quality = qualityLabelFor(file),
                    url = "$DOWNLOAD_URL${encodeQuery(identifier)}/${encodePath(file.name)}",
                    size = formatSize(file.sizeBytes)
                )
            }.distinctBy { it.url }

            val subtitles = parsed.subtitleFiles.map { sub ->
                val ext = if (sub.name.lowercase().endsWith(".vtt")) "vtt" else "srt"
                val lang = sub.title.ifBlank {
                    sub.name.substringAfterLast('/').substringBeforeLast('.').take(24)
                }
                SubtitleItem(
                    language = lang.ifBlank { "Subtitles" },
                    url = "$DOWNLOAD_URL${encodeQuery(identifier)}/${encodePath(sub.name)}",
                    format = ext
                )
            }

            PlayInfo(streamList = streams, subTitleList = subtitles)
        }

    suspend fun getRecommendations(subjectId: String): List<MovieSubject> = withContext(Dispatchers.IO) {
        val current = getDetail(subjectId) ?: return@withContext emptyList()
        val firstWord = current.name.split(Regex("\\s+")).firstOrNull { it.length >= 4 }.orEmpty()
        val results = if (firstWord.isNotBlank()) {
            search(firstWord, page = 1, rows = 12)
        } else {
            getTrending(1).take(12)
        }
        results.filter { it.id != subjectId }.take(10)
    }
}
