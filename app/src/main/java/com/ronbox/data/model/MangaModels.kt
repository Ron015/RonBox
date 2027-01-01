package com.ronbox.data.model

enum class MangaSource(val id: String, val displayName: String, val shortTag: String) {
    ALL("all", "All Sources", "ALL"),
    MANGADEX("mangadex", "MangaDex", "MD"),
    COMICK("comick", "ComicK", "CK"),
    JIKAN("jikan", "MAL / Jikan", "MAL");

    companion object {
        fun fromId(id: String?): MangaSource =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: ALL
    }
}

data class MangaLanguage(
    val code: String,
    val label: String,
    val shortCode: String,
    val comickCode: String = code
)

val SUPPORTED_MANGA_LANGUAGES: List<MangaLanguage> = listOf(
    MangaLanguage("en", "English", "EN", "en"),
    MangaLanguage("hi", "Hindi", "HI", "hi"),
    MangaLanguage("ja", "Japanese", "JP", "ja"),
    MangaLanguage("es", "Spanish", "ES", "es"),
    MangaLanguage("es-la", "Spanish (LA)", "LA", "es-la"),
    MangaLanguage("fr", "French", "FR", "fr"),
    MangaLanguage("ko", "Korean", "KR", "ko"),
    MangaLanguage("zh", "Chinese", "ZH", "zh"),
    MangaLanguage("pt-br", "Portuguese", "PT", "pt-br"),
    MangaLanguage("de", "German", "DE", "de"),
    MangaLanguage("id", "Indonesian", "ID", "id"),
    MangaLanguage("ru", "Russian", "RU", "ru"),
    MangaLanguage("ar", "Arabic", "AR", "ar")
)

fun mangaLanguageByCode(code: String?): MangaLanguage =
    SUPPORTED_MANGA_LANGUAGES.firstOrNull { it.code.equals(code, ignoreCase = true) }
        ?: SUPPORTED_MANGA_LANGUAGES.first()

data class MangaItem(
    val key: String,
    val title: String,
    val coverUrl: String,
    val bannerUrl: String = "",
    val description: String = "",
    val status: String = "",
    val year: String = "",
    val author: String = "",
    val rating: String = "",
    val genres: List<String> = emptyList(),
    val primarySource: MangaSource,
    val sourceIds: Map<MangaSource, String> = mapOf(primarySource to key),
    val availableLanguages: List<String> = emptyList(),
    val latestChapter: String = ""
) {
    fun idFor(source: MangaSource): String? = sourceIds[source]
}

data class MangaChapter(
    val id: String,
    val source: MangaSource,
    val mangaId: String,
    val number: String,
    val numericOrder: Float,
    val title: String,
    val language: String,
    val groupName: String = "",
    val pagesCount: Int = 0,
    val publishedAt: String = ""
) {
    val displayTitle: String
        get() = buildString {
            append(if (number.isNotBlank()) "Ch. $number" else "Chapter")
            if (title.isNotBlank() && !title.equals("Chapter $number", ignoreCase = true)) {
                append(" — ")
                append(title)
            }
        }
}

data class MangaPageSet(
    val pages: List<String>,
    val referer: String = "",
    val isDataSaver: Boolean = false
)

enum class MangaReaderMode(val label: String) {
    WEBTOON("Webtoon"),
    PAGED_LTR("Paged LTR"),
    PAGED_RTL("Manga RTL");

    fun next(): MangaReaderMode = when (this) {
        WEBTOON -> PAGED_LTR
        PAGED_LTR -> PAGED_RTL
        PAGED_RTL -> WEBTOON
    }
}

data class MangaReadingProgress(
    val mangaKey: String,
    val title: String,
    val coverUrl: String,
    val sourceId: String,
    val sourceMangaId: String,
    val chapterId: String,
    val chapterNumber: String,
    val chapterTitle: String,
    val language: String,
    val pageIndex: Int,
    val totalPages: Int,
    val updatedAt: Long
)
