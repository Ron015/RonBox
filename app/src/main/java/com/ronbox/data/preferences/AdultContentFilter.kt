package com.ronbox.data.preferences

import com.ronbox.data.model.CategorySection
import com.ronbox.data.model.MangaItem
import com.ronbox.data.model.MovieSubject

/**
 * Centralized Safe Mode filter that blocks sexually explicit, adult (18+),
 * erotica, hentai, and softcore/uncut web-series content across ALL providers
 * (MovieBox, AniFam, Castle, MX Player, PikaShow, AniList, HiAnime, Consumet,
 * Internet Archive, Pluto TV, Cinemeta, and Manga multi-source).
 *
 * Uses strict word-boundary matching so ordinary words (e.g. "Essex", "Sussex",
 * "Classic", "Cocktail", "Analysis") are never falsely filtered.
 */
object AdultContentFilter {
    @Volatile
    private var globalEnabled: Boolean = true

    fun syncFromPreferences(prefs: PreferencesManager?) {
        if (prefs != null) {
            globalEnabled = prefs.blockAdultContent
        }
    }

    fun isEnabled(prefs: PreferencesManager? = null): Boolean =
        prefs?.blockAdultContent ?: globalEnabled

    private val blockedGenres = setOf(
        "adult", "adults", "adult only", "adult animation", "adult video",
        "erotic", "erotica", "hentai", "ecchi", "smut", "porn", "pornography",
        "porno", "xxx", "nsfw", "18+", "r18", "r-18", "nc-17", "nc17", "x-rated",
        "softcore", "hardcore", "fetish", "bdsm", "nudity", "sex", "sexual",
        "sexploitation", "pink film", "blue film", "uncut", "bold", "hot web series"
    )

    private val blockedRatings = setOf(
        "r18", "r-18", "18+", "nc-17", "nc17", "x", "x-rated", "xxx",
        "adult", "erotica", "pornographic", "tv-ma-sex"
    )

    private val explicitWordRegex = Regex(
        pattern = "\\b(" + listOf(
            "xxx", "porn", "porno", "pornography", "pornographic", "hentai", "ecchi",
            "erotic", "erotica", "nsfw", "r-?18", "nc-?17", "x-?rated", "softcore",
            "hardcore", "smut", "fetish", "bdsm", "onlyfans", "brazzers", "playboy",
            "penthouse", "hustler", "sex", "sexy", "sexual", "sexually", "sexuality",
            "sextape", "intercourse", "blowjob", "handjob", "orgasm", "milf", "incest",
            "nude", "nudity", "naked", "stripper", "striptease", "brothel", "escort",
            "prostitute", "kamasutra", "kama\\s+sutra", "ullu", "kooku", "hotshots",
            "fliz", "voovi", "primeshots", "desiflix", "moodx", "rabbitt", "besharams",
            "altbalaji", "uncut\\s+(?:web\\s*)?series", "hot\\s+web\\s*series",
            "bold\\s+(?:web\\s*)?series", "18\\+\\s*(?:web\\s*)?series", "blue\\s+film",
            "pink\\s+film", "sex\\s+tape", "sex\\s+comedy", "bhabhi", "kamwali",
            "savita\\s+bhabhi", "jav\\s+idol", "av\\s+idol"
        ).joinToString("|") + ")\\b|(?<!\\d)18\\+|\\b18\\s*\\+",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val blockedSectionTitleRegex = Regex(
        pattern = "\\b(18\\+|adult|adults|nsfw|xxx|porn|erotic|erotica|hentai|ecchi|uncut|hot\\s*&?\\s*bold|bold\\s+shows?|steamy|desire\\s+zone|late\\s+night\\s+18)\\b|(?<!\\d)18\\+",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    fun isBlockedQuery(query: String, prefs: PreferencesManager? = null): Boolean {
        if (!isEnabled(prefs)) return false
        val q = query.trim()
        if (q.isBlank()) return false
        return explicitWordRegex.containsMatchIn(q)
    }

    fun isBlockedSectionTitle(title: String, prefs: PreferencesManager? = null): Boolean {
        if (!isEnabled(prefs)) return false
        return blockedSectionTitleRegex.containsMatchIn(title)
    }

    fun isBlockedSubject(subject: MovieSubject, prefs: PreferencesManager? = null): Boolean {
        if (!isEnabled(prefs)) return false
        if (explicitWordRegex.containsMatchIn(subject.name)) return true
        val ratingNorm = subject.rating?.trim()?.lowercase().orEmpty()
        if (ratingNorm in blockedRatings) return true
        if (subject.genres.any { g ->
                val norm = g.trim().lowercase()
                norm in blockedGenres || explicitWordRegex.containsMatchIn(norm)
            }
        ) return true
        if (subject.description.isNotBlank() && explicitWordRegex.containsMatchIn(subject.description)) {
            return true
        }
        return false
    }

    fun filterSubjects(list: List<MovieSubject>, prefs: PreferencesManager? = null): List<MovieSubject> {
        if (!isEnabled(prefs) || list.isEmpty()) return list
        return list.filterNot { isBlockedSubject(it, prefs) }
    }

    fun filterSections(sections: List<CategorySection>, prefs: PreferencesManager? = null): List<CategorySection> {
        if (!isEnabled(prefs) || sections.isEmpty()) return sections
        return sections.mapNotNull { sec ->
            if (isBlockedSectionTitle(sec.title, prefs)) return@mapNotNull null
            val cleanItems = filterSubjects(sec.items, prefs)
            if (cleanItems.isEmpty()) null else sec.copy(items = cleanItems)
        }
    }

    fun isBlockedManga(item: MangaItem, prefs: PreferencesManager? = null): Boolean {
        if (!isEnabled(prefs)) return false
        if (explicitWordRegex.containsMatchIn(item.title)) return true
        if (item.description.isNotBlank() && explicitWordRegex.containsMatchIn(item.description)) return true
        if (item.genres.any { g ->
                val norm = g.trim().lowercase()
                norm in blockedGenres || explicitWordRegex.containsMatchIn(norm)
            }
        ) return true
        return false
    }

    fun filterManga(list: List<MangaItem>, prefs: PreferencesManager? = null): List<MangaItem> {
        if (!isEnabled(prefs) || list.isEmpty()) return list
        return list.filterNot { isBlockedManga(it, prefs) }
    }
}
