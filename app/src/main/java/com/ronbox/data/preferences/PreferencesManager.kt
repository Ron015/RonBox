package com.ronbox.data.preferences

import android.content.Context
import android.content.SharedPreferences

class PreferencesManager(context: Context) {
    val context: Context = context.applicationContext
    private val prefs: SharedPreferences = context.getSharedPreferences("moviebox_prefs", Context.MODE_PRIVATE)

    companion object {
        const val PROVIDER_MOVIEBOX = "moviebox"
        const val PROVIDER_ANIFAM = "anifam"
        const val PROVIDER_CASTLE = "castle"
        const val PROVIDER_MXPLAYER = "mxplayer"
        const val PROVIDER_PIKASHOW = "pikashow"
        const val PROVIDER_MUSIC = "music"
        const val PROVIDER_ANILIST = "anilist"
        const val PROVIDER_HIANIME = "hianime"
        const val PROVIDER_CONSUMET = "consumet"
        const val PROVIDER_MANGADEX = "mangadex"
        const val PROVIDER_ARCHIVE = "archive"
        const val PROVIDER_PLUTO = "pluto"
        const val PROVIDER_CINEMETA = "cinemeta"
        const val KEY_ACTIVE_PROVIDER = "active_provider"
        const val KEY_ENABLED_PROVIDERS = "enabled_providers"
        const val KEY_BLOCK_ADULT_CONTENT = "block_adult_content"
        const val KEY_SP_CODE = "sp_code"
        const val KEY_LOCAL_ISO = "custom_local_iso"
        const val KEY_LOCAL_COUNTRY = "custom_local_country"
        const val KEY_COUNTRY_CODE = "custom_country_code"
        const val KEY_IS_DEVELOPER = "is_developer"
        const val KEY_MOCK_HOST = "mock_host_key"
        const val KEY_SESSION_ID_COOKIE = "session_id_cookie"
        const val KEY_USER_MANUALLY_SET_LOCATION = "user_manually_set_location"
        const val KEY_ANIFAM_AUTH_TOKEN = "anifam_auth_token"
        const val KEY_ANIFAM_USER_INFO = "anifam_user_info"
        const val KEY_CASTLE_AUTH_TOKEN = "castle_auth_token"
        const val KEY_CASTLE_USER_ID = "castle_user_id"
        const val KEY_CASTLE_USER_INFO = "castle_user_info"
        const val KEY_NOTIF_UPDATES_ENABLED = "notif_updates_enabled"
        const val KEY_NOTIF_RECS_ENABLED = "notif_recs_enabled"
        const val KEY_LAST_NOTIFIED_UPDATE_CODE = "last_notified_update_code"
        const val KEY_LAST_REC_NOTIF_TIME = "last_rec_notif_time"
        const val KEY_NOTIFIED_REC_IDS = "notified_rec_ids"
        const val KEY_WELCOME_NOTIF_SENT = "welcome_notif_sent"
        const val KEY_MX_GEO_WARNING_SHOWN = "mx_geo_warning_shown"
        const val KEY_DOH_PROVIDER = "doh_provider"
        const val KEY_DOH_CUSTOM_URL = "doh_custom_url"
        const val DOH_OFF = "off"
        const val DOH_CLOUDFLARE = "cloudflare"
        const val DOH_GOOGLE = "google"
        const val DOH_ADGUARD = "adguard"
        const val DOH_QUAD9 = "quad9"
        const val DOH_CUSTOM = "custom"

        const val MODE_MOVIES_SERIES = "movie_series"
        const val MODE_MANGAS = "mangas"
        const val MODE_MUSIC = "music"
        const val KEY_APP_UI_MODE = "app_ui_mode"

        val ALL_UI_MODES = listOf(MODE_MOVIES_SERIES, MODE_MANGAS, MODE_MUSIC)

        fun uiModeDisplayName(mode: String): String = when (mode) {
            MODE_MANGAS -> "Mangas"
            MODE_MUSIC -> "Music"
            else -> "Movie-Series"
        }

        /** All movie, series, and anime backend providers always active for browse/home lists (Internet Archive is search & server fallback only). */
        val ALL_VIDEO_PROVIDERS = listOf(
            PROVIDER_MOVIEBOX,
            PROVIDER_CASTLE,
            PROVIDER_ANIFAM,
            PROVIDER_MXPLAYER,
            PROVIDER_PIKASHOW,
            PROVIDER_PLUTO,
            PROVIDER_CINEMETA,
            PROVIDER_ANILIST,
            PROVIDER_HIANIME,
            PROVIDER_CONSUMET
        )

        /** Content providers that can be combined (Music stays exclusive). */
        val ALL_CONTENT_PROVIDERS = listOf(
            PROVIDER_MOVIEBOX,
            PROVIDER_ANIFAM,
            PROVIDER_ANILIST,
            PROVIDER_HIANIME,
            PROVIDER_CONSUMET,
            PROVIDER_MANGADEX,
            PROVIDER_CASTLE,
            PROVIDER_MXPLAYER,
            PROVIDER_PIKASHOW,
            PROVIDER_ARCHIVE,
            PROVIDER_PLUTO,
            PROVIDER_CINEMETA
        )

        fun providerDisplayName(id: String): String = when (id) {
            PROVIDER_MOVIEBOX -> "MovieBox"
            PROVIDER_ANIFAM -> "AniFam"
            PROVIDER_ANILIST -> "AniList"
            PROVIDER_HIANIME -> "HiAnime"
            PROVIDER_CONSUMET -> "Consumet"
            PROVIDER_MANGADEX -> "Manga (Multi)"
            PROVIDER_CASTLE -> "Castle"
            PROVIDER_MXPLAYER -> "MX Player"
            PROVIDER_PIKASHOW -> "PikaShow"
            PROVIDER_ARCHIVE -> "Internet Archive"
            PROVIDER_PLUTO -> "Pluto TV"
            PROVIDER_CINEMETA -> "Cinemeta"
            PROVIDER_MUSIC -> "Music"
            else -> id
        }
    }

    var dohProvider: String
        get() = prefs.getString(KEY_DOH_PROVIDER, DOH_CLOUDFLARE) ?: DOH_CLOUDFLARE
        set(value) = prefs.edit().putString(KEY_DOH_PROVIDER, value).apply()

    var dohCustomUrl: String
        get() = prefs.getString(KEY_DOH_CUSTOM_URL, "") ?: ""
        set(value) = prefs.edit().putString(KEY_DOH_CUSTOM_URL, value.trim()).apply()

    var blockAdultContent: Boolean
        get() = prefs.getBoolean(KEY_BLOCK_ADULT_CONTENT, true)
        set(value) {
            prefs.edit().putBoolean(KEY_BLOCK_ADULT_CONTENT, value).apply()
            AdultContentFilter.syncFromPreferences(this)
        }

    var wifiOnlyDownloads: Boolean
        get() = prefs.getBoolean("wifi_only_downloads", false)
        set(value) = prefs.edit().putBoolean("wifi_only_downloads", value).apply()

    var autoEnableSubtitles: Boolean
        get() = prefs.getBoolean("auto_enable_subtitles", true)
        set(value) = prefs.edit().putBoolean("auto_enable_subtitles", value).apply()

    var preferHardwareDecoder: Boolean
        get() = prefs.getBoolean("prefer_hardware_decoder", true)
        set(value) = prefs.edit().putBoolean("prefer_hardware_decoder", value).apply()

    var mxGeoWarningShown: Boolean
        get() = prefs.getBoolean(KEY_MX_GEO_WARNING_SHOWN, false)
        set(value) = prefs.edit().putBoolean(KEY_MX_GEO_WARNING_SHOWN, value).apply()

    var welcomeNotificationSent: Boolean
        get() = prefs.getBoolean(KEY_WELCOME_NOTIF_SENT, false)
        set(value) = prefs.edit().putBoolean(KEY_WELCOME_NOTIF_SENT, value).apply()

    var notificationsUpdateEnabled: Boolean
        get() = prefs.getBoolean(KEY_NOTIF_UPDATES_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_NOTIF_UPDATES_ENABLED, value).apply()

    var notificationsRecommendationsEnabled: Boolean
        get() = prefs.getBoolean(KEY_NOTIF_RECS_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_NOTIF_RECS_ENABLED, value).apply()

    var lastNotifiedUpdateVersionCode: Int
        get() = prefs.getInt(KEY_LAST_NOTIFIED_UPDATE_CODE, 0)
        set(value) = prefs.edit().putInt(KEY_LAST_NOTIFIED_UPDATE_CODE, value).apply()

    var lastRecommendationNotificationTime: Long
        get() = prefs.getLong(KEY_LAST_REC_NOTIF_TIME, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_REC_NOTIF_TIME, value).apply()

    fun getNotifiedRecommendationIds(): Set<String> {
        return prefs.getStringSet(KEY_NOTIFIED_REC_IDS, emptySet()) ?: emptySet()
    }

    fun addNotifiedRecommendationId(id: String) {
        val updated = getNotifiedRecommendationIds().toMutableSet()
        updated.add(id)
        if (updated.size > 200) {
            val trimmed = updated.drop(updated.size - 200).toSet()
            prefs.edit().putStringSet(KEY_NOTIFIED_REC_IDS, trimmed).apply()
        } else {
            prefs.edit().putStringSet(KEY_NOTIFIED_REC_IDS, updated).apply()
        }
    }

    private fun normalizeProvider(id: String?): String {
        return when (id) {
            PROVIDER_MOVIEBOX, PROVIDER_ANIFAM, PROVIDER_CASTLE, PROVIDER_MXPLAYER, PROVIDER_PIKASHOW, PROVIDER_MUSIC,
            PROVIDER_ANILIST, PROVIDER_HIANIME, PROVIDER_CONSUMET, PROVIDER_MANGADEX,
            PROVIDER_ARCHIVE, PROVIDER_PLUTO, PROVIDER_CINEMETA -> id
            else -> PROVIDER_MOVIEBOX
        }
    }

    /**
     * UI-only hub mode: Movie-Series, Mangas, or Music.
     * The backend always uses all providers, services, and URLs for the chosen mode.
     */
    var appUiMode: String
        get() {
            val saved = prefs.getString(KEY_APP_UI_MODE, null)
            if (saved in ALL_UI_MODES) return saved!!
            return when (normalizeProvider(prefs.getString(KEY_ACTIVE_PROVIDER, PROVIDER_MOVIEBOX))) {
                PROVIDER_MUSIC -> MODE_MUSIC
                PROVIDER_MANGADEX -> MODE_MANGAS
                else -> MODE_MOVIES_SERIES
            }
        }
        set(value) {
            val mode = if (value in ALL_UI_MODES) value else MODE_MOVIES_SERIES
            prefs.edit().putString(KEY_APP_UI_MODE, mode).apply()
            val mappedProvider = when (mode) {
                MODE_MUSIC -> PROVIDER_MUSIC
                MODE_MANGAS -> PROVIDER_MANGADEX
                else -> PROVIDER_MOVIEBOX
            }
            prefs.edit().putString(KEY_ACTIVE_PROVIDER, mappedProvider).apply()
            prefs.edit().putString(KEY_ENABLED_PROVIDERS, ALL_VIDEO_PROVIDERS.joinToString(",")).apply()
        }

    /**
     * Internal primary provider used by shell routing and detail/auth helpers.
     * Movie-Series mode always aggregates all video providers in the backend.
     */
    var activeProvider: String
        get() = when (appUiMode) {
            MODE_MUSIC -> PROVIDER_MUSIC
            MODE_MANGAS -> PROVIDER_MANGADEX
            else -> PROVIDER_MOVIEBOX
        }
        set(value) {
            val v = normalizeProvider(value)
            val mode = when (v) {
                PROVIDER_MUSIC -> MODE_MUSIC
                PROVIDER_MANGADEX -> MODE_MANGAS
                else -> MODE_MOVIES_SERIES
            }
            appUiMode = mode
        }

    /**
     * In v2.0, the Movie-Series backend always uses ALL providers, services, and URLs.
     */
    var enabledProviders: Set<String>
        get() = ALL_VIDEO_PROVIDERS.toSet()
        set(_) {
            prefs.edit().putString(KEY_ENABLED_PROVIDERS, ALL_VIDEO_PROVIDERS.joinToString(",")).apply()
        }

    fun isProviderEnabled(id: String): Boolean {
        if (id == PROVIDER_MUSIC) return appUiMode == MODE_MUSIC
        if (id == PROVIDER_MANGADEX) return appUiMode == MODE_MANGAS
        return appUiMode == MODE_MOVIES_SERIES && id in ALL_VIDEO_PROVIDERS
    }

    fun toggleProvider(id: String, enabled: Boolean) {
        if (id == PROVIDER_MUSIC && enabled) {
            appUiMode = MODE_MUSIC
        } else if (id == PROVIDER_MANGADEX && enabled) {
            appUiMode = MODE_MANGAS
        } else if (enabled) {
            appUiMode = MODE_MOVIES_SERIES
        }
    }

    val isMultiProviderMode: Boolean
        get() = appUiMode == MODE_MOVIES_SERIES


    val isAniFam: Boolean
        get() = activeProvider == PROVIDER_ANIFAM

    val isCastle: Boolean
        get() = activeProvider == PROVIDER_CASTLE

    val isMxPlayer: Boolean
        get() = activeProvider == PROVIDER_MXPLAYER

    val isPikaShow: Boolean
        get() = activeProvider == PROVIDER_PIKASHOW

    val isMusic: Boolean
        get() = activeProvider == PROVIDER_MUSIC

    val isAniList: Boolean
        get() = activeProvider == PROVIDER_ANILIST

    val isHiAnime: Boolean
        get() = activeProvider == PROVIDER_HIANIME

    val isConsumet: Boolean
        get() = activeProvider == PROVIDER_CONSUMET

    val isMangaDex: Boolean
        get() = activeProvider == PROVIDER_MANGADEX

    val isArchive: Boolean
        get() = activeProvider == PROVIDER_ARCHIVE

    val isPluto: Boolean
        get() = activeProvider == PROVIDER_PLUTO

    val isCinemeta: Boolean
        get() = activeProvider == PROVIDER_CINEMETA

    /** Self-hosted aniwatch-api base, e.g. https://your-host */
    var hiAnimeBaseUrl: String
        get() = prefs.getString("hianime_base_url", "") ?: ""
        set(value) = prefs.edit().putString("hianime_base_url", value).apply()

    /** Self-hosted Consumet API base */
    var consumetBaseUrl: String
        get() = prefs.getString("consumet_base_url", "") ?: ""
        set(value) = prefs.edit().putString("consumet_base_url", value).apply()

    var subDlApiKey: String
        get() = prefs.getString("subdl_api_key", "") ?: ""
        set(value) = prefs.edit().putString("subdl_api_key", value).apply()

    fun getActiveCategories(provider: String = activeProvider): String? {
        val key = "active_categories_$provider"
        return prefs.getString(key, null) ?: if (provider == PROVIDER_MOVIEBOX) prefs.getString("active_categories", null) else null
    }

    fun setActiveCategories(categories: String?, provider: String = activeProvider) {
        val key = "active_categories_$provider"
        prefs.edit().putString(key, categories).apply()
        if (provider == PROVIDER_MOVIEBOX) {
            prefs.edit().putString("active_categories", categories).apply()
        }
    }

    var anifamAuthToken: String?
        get() = prefs.getString(KEY_ANIFAM_AUTH_TOKEN, null)
        set(value) = prefs.edit().putString(KEY_ANIFAM_AUTH_TOKEN, value).apply()

    var anifamUserInfoJson: String?
        get() = prefs.getString(KEY_ANIFAM_USER_INFO, null)
        set(value) = prefs.edit().putString(KEY_ANIFAM_USER_INFO, value).apply()

    var castleAuthToken: String?
        get() = prefs.getString(KEY_CASTLE_AUTH_TOKEN, null)
        set(value) = prefs.edit().putString(KEY_CASTLE_AUTH_TOKEN, value).apply()

    var castleUserId: String?
        get() = prefs.getString(KEY_CASTLE_USER_ID, null)
        set(value) = prefs.edit().putString(KEY_CASTLE_USER_ID, value).apply()

    var castleUserInfoJson: String?
        get() = prefs.getString(KEY_CASTLE_USER_INFO, null)
        set(value) = prefs.edit().putString(KEY_CASTLE_USER_INFO, value).apply()

    var spCode: String
        get() = prefs.getString(KEY_SP_CODE, "40401") ?: "40401"
        set(value) = prefs.edit().putString(KEY_SP_CODE, value).apply()

    var localIso: String
        get() = prefs.getString(KEY_LOCAL_ISO, "in") ?: "in"
        set(value) = prefs.edit().putString(KEY_LOCAL_ISO, value).apply()

    var localCountry: String
        get() = prefs.getString(KEY_LOCAL_COUNTRY, "India") ?: "India"
        set(value) = prefs.edit().putString(KEY_LOCAL_COUNTRY, value).apply()
        
    var activeCategories: String?
        get() = getActiveCategories()
        set(value) = setActiveCategories(value)

    var countryCode: String
        get() = prefs.getString(KEY_COUNTRY_CODE, "91") ?: "91"
        set(value) = prefs.edit().putString(KEY_COUNTRY_CODE, value).apply()

    var isDeveloper: Boolean
        get() = prefs.getBoolean(KEY_IS_DEVELOPER, true)
        set(value) = prefs.edit().putBoolean(KEY_IS_DEVELOPER, value).apply()

    var hasUserManuallySetLocation: Boolean
        get() = prefs.getBoolean(KEY_USER_MANUALLY_SET_LOCATION, false)
        set(value) = prefs.edit().putBoolean(KEY_USER_MANUALLY_SET_LOCATION, value).apply()

    var mockHost: String
        get() {
            val saved = prefs.getString(KEY_MOCK_HOST, "http://127.0.0.1:3000") ?: "http://127.0.0.1:3000"
            return if (saved.contains("asia-southeast1.run.app") || saved.contains("ais-dev-") || saved.isEmpty()) {
                "http://127.0.0.1:3000"
            } else {
                saved
            }
        }
        set(value) = prefs.edit().putString(KEY_MOCK_HOST, value).apply()

    var sessionIdCookie: String
        get() = prefs.getString(KEY_SESSION_ID_COOKIE, "") ?: ""
        set(value) = prefs.edit().putString(KEY_SESSION_ID_COOKIE, value).apply()

    var defaultStreamQuality: String
        get() = prefs.getString("default_stream_quality", "1080p") ?: "1080p"
        set(value) = prefs.edit().putString("default_stream_quality", value).apply()

    var defaultDownloadQuality: String
        get() = prefs.getString("default_download_quality", "Highest") ?: "Highest"
        set(value) = prefs.edit().putString("default_download_quality", value).apply()

    var maxParallelDownloads: Int
        get() = prefs.getInt("max_parallel_downloads", 3)
        set(value) = prefs.edit().putInt("max_parallel_downloads", value).apply()

    var maxConcurrentConnections: Int
        get() = prefs.getInt("max_concurrent_connections", 10)
        set(value) = prefs.edit().putInt("max_concurrent_connections", value).apply()

    var downloadStorageMode: String
        get() = prefs.getString("download_storage_mode", "internal") ?: "internal"
        set(value) = prefs.edit().putString("download_storage_mode", value).apply()

    var downloadStorageAccessAsked: Boolean
        get() = prefs.getBoolean("download_storage_access_asked", false)
        set(value) = prefs.edit().putBoolean("download_storage_access_asked", value).apply()

    var skipIntroEnabled: Boolean
        get() = prefs.getBoolean("player_skip_intro_enabled", true)
        set(value) = prefs.edit().putBoolean("player_skip_intro_enabled", value).apply()

    var nextEpisodeTimingMode: String
        get() = prefs.getString("player_next_ep_timing_mode", "ending_5m") ?: "ending_5m"
        set(value) = prefs.edit().putString("player_next_ep_timing_mode", value).apply()

    var nextEpisodeCustomMinutes: Int
        get() = prefs.getInt("player_next_ep_custom_minutes", 5)
        set(value) = prefs.edit().putInt("player_next_ep_custom_minutes", value).apply()

    var externalNextEpisodePopupEnabled: Boolean
        get() = prefs.getBoolean("external_next_ep_popup_enabled", false)
        set(value) = prefs.edit().putBoolean("external_next_ep_popup_enabled", value).apply()

    var rememberExternalPlayer: Boolean
        get() = prefs.getBoolean("remember_external_player", true)
        set(value) = prefs.edit().putBoolean("remember_external_player", value).apply()

    var preferredExternalPlayerPackage: String
        get() = prefs.getString("preferred_external_player_pkg", "") ?: ""
        set(value) = prefs.edit().putString("preferred_external_player_pkg", value).apply()

    var preferredExternalPlayerClass: String
        get() = prefs.getString("preferred_external_player_cls", "") ?: ""
        set(value) = prefs.edit().putString("preferred_external_player_cls", value).apply()

    var preferredExternalPlayerLabel: String
        get() = prefs.getString("preferred_external_player_label", "") ?: ""
        set(value) = prefs.edit().putString("preferred_external_player_label", value).apply()

    fun setPreferredExternalPlayer(packageName: String, className: String, label: String) {
        prefs.edit()
            .putString("preferred_external_player_pkg", packageName)
            .putString("preferred_external_player_cls", className)
            .putString("preferred_external_player_label", label)
            .apply()
    }

    fun clearPreferredExternalPlayer() {
        prefs.edit()
            .remove("preferred_external_player_pkg")
            .remove("preferred_external_player_cls")
            .remove("preferred_external_player_label")
            .apply()
    }

    // Advanced In-App Player Defaults & Gestures
    var playerDoubleTapSeekSec: Int
        get() = prefs.getInt("player_double_tap_seek_sec", 10).coerceIn(5, 60)
        set(value) = prefs.edit().putInt("player_double_tap_seek_sec", value.coerceIn(5, 60)).apply()

    var playerHorizontalSeekEnabled: Boolean
        get() = prefs.getBoolean("player_horizontal_seek_enabled", true)
        set(value) = prefs.edit().putBoolean("player_horizontal_seek_enabled", value).apply()

    /** 0 = Dynamic (scales with video duration), >0 = fixed seconds per full screen width swipe */
    var playerHorizontalSeekRangeSec: Int
        get() = prefs.getInt("player_horizontal_seek_range_sec", 0)
        set(value) = prefs.edit().putInt("player_horizontal_seek_range_sec", value).apply()

    var playerLongPressSpeedEnabled: Boolean
        get() = prefs.getBoolean("player_long_press_speed_enabled", true)
        set(value) = prefs.edit().putBoolean("player_long_press_speed_enabled", value).apply()

    var playerLongPressDefaultSpeed: Float
        get() = prefs.getFloat("player_long_press_default_speed", 2.0f).coerceIn(1.25f, 4.0f)
        set(value) = prefs.edit().putFloat("player_long_press_default_speed", value.coerceIn(1.25f, 4.0f)).apply()

    var playerVerticalGesturesEnabled: Boolean
        get() = prefs.getBoolean("player_vertical_gestures_enabled", true)
        set(value) = prefs.edit().putBoolean("player_vertical_gestures_enabled", value).apply()

    /** 0 = Never auto-hide */
    var playerAutoHideSeconds: Int
        get() = prefs.getInt("player_auto_hide_seconds", 4).coerceIn(0, 30)
        set(value) = prefs.edit().putInt("player_auto_hide_seconds", value.coerceIn(0, 30)).apply()

    var playerDefaultSpeed: Float
        get() = prefs.getFloat("player_default_speed", 1.0f).coerceIn(0.25f, 8.0f)
        set(value) = prefs.edit().putFloat("player_default_speed", value.coerceIn(0.25f, 8.0f)).apply()

    /** "fit", "zoom", or "fill" */
    var playerDefaultResizeMode: String
        get() = prefs.getString("player_default_resize_mode", "fit") ?: "fit"
        set(value) = prefs.edit().putString("player_default_resize_mode", value).apply()

    var playerDefaultSubtitleScale: Float
        get() = prefs.getFloat("player_default_subtitle_scale", 1.0f).coerceIn(0.6f, 2.2f)
        set(value) = prefs.edit().putFloat("player_default_subtitle_scale", value.coerceIn(0.6f, 2.2f)).apply()

    /** "white", "yellow", "cyan", "green", or "orange" */
    var playerDefaultSubtitleColor: String
        get() = prefs.getString("player_default_subtitle_color", "white") ?: "white"
        set(value) = prefs.edit().putString("player_default_subtitle_color", value).apply()

    /** "outline", "box", "shadow", or "none" */
    var playerDefaultSubtitleStyle: String
        get() = prefs.getString("player_default_subtitle_style", "outline") ?: "outline"
        set(value) = prefs.edit().putString("player_default_subtitle_style", value).apply()

    /** "bottom", "middle", or "top" */
    var playerDefaultSubtitlePosition: String
        get() = prefs.getString("player_default_subtitle_position", "bottom") ?: "bottom"
        set(value) = prefs.edit().putString("player_default_subtitle_position", value).apply()

    var playerDefaultAudioBoost: Int
        get() = prefs.getInt("player_default_audio_boost", 0).coerceIn(0, 200)
        set(value) = prefs.edit().putInt("player_default_audio_boost", value.coerceIn(0, 200)).apply()

    var playerSkipSilenceDefault: Boolean
        get() = prefs.getBoolean("player_skip_silence_default", false)
        set(value) = prefs.edit().putBoolean("player_skip_silence_default", value).apply()

    var playerAutoPlayNext: Boolean
        get() = prefs.getBoolean("player_auto_play_next", true)
        set(value) = prefs.edit().putBoolean("player_auto_play_next", value).apply()

    var useExternalDownloader: Boolean
        get() = prefs.getBoolean("use_external_downloader", false)
        set(value) = prefs.edit().putBoolean("use_external_downloader", value).apply()

    var premiumUnlockTimestamp: Long
        get() = prefs.getLong("premium_unlock_timestamp", 0L)
        set(value) = prefs.edit().putLong("premium_unlock_timestamp", value).apply()

    fun isPremiumUnlocked(durationHours: Int = 12): Boolean = true

    fun unlockPremium() {
        premiumUnlockTimestamp = System.currentTimeMillis()
    }

    fun getRemainingUnlockTimeFormatted(durationHours: Int = 12): String = "Unlimited"

    fun getDeletedAniFamAnimeIds(): MutableSet<String> {
        return prefs.getStringSet("anifam_deleted_history_anime_ids", emptySet())?.toMutableSet() ?: mutableSetOf()
    }

    fun addDeletedAniFamAnimeId(animeId: String) {
        val current = getDeletedAniFamAnimeIds()
        current.add(animeId)
        prefs.edit().putStringSet("anifam_deleted_history_anime_ids", current).apply()
    }

    fun removeDeletedAniFamAnimeId(animeId: String) {
        val current = getDeletedAniFamAnimeIds()
        if (current.remove(animeId)) {
            prefs.edit().putStringSet("anifam_deleted_history_anime_ids", current).apply()
        }
    }

    fun getSearchHistory(): List<String> {
        val raw = prefs.getString("search_history_json", null) ?: return emptyList()
        return try {
            val arr = org.json.JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optString(i).trim()
                    if (item.isNotEmpty()) add(item)
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun addSearchHistory(query: String, maxItems: Int = 15): List<String> {
        val clean = query.trim()
        if (clean.isEmpty()) return getSearchHistory()
        val updated = mutableListOf(clean)
        getSearchHistory().forEach { existing ->
            if (!existing.equals(clean, ignoreCase = true) && updated.size < maxItems) {
                updated.add(existing)
            }
        }
        val arr = org.json.JSONArray()
        updated.forEach { arr.put(it) }
        prefs.edit().putString("search_history_json", arr.toString()).apply()
        return updated
    }

    fun removeSearchHistoryItem(query: String): List<String> {
        val updated = getSearchHistory().filterNot { it.equals(query.trim(), ignoreCase = true) }
        val arr = org.json.JSONArray()
        updated.forEach { arr.put(it) }
        prefs.edit().putString("search_history_json", arr.toString()).apply()
        return updated
    }

    fun clearSearchHistory(): List<String> {
        prefs.edit().remove("search_history_json").apply()
        return emptyList()
    }

    fun clearDeveloperBypass() {
        prefs.edit()
            .remove(KEY_SP_CODE)
            .remove(KEY_LOCAL_ISO)
            .remove(KEY_LOCAL_COUNTRY)
            .remove(KEY_COUNTRY_CODE)
            .putBoolean(KEY_IS_DEVELOPER, false)
            .apply()
    }

    fun applyDeveloperBypass() {
        val editor = prefs.edit().putBoolean(KEY_IS_DEVELOPER, true)
        if (!prefs.contains(KEY_SP_CODE)) {
            editor.putString(KEY_SP_CODE, "40401")
        }
        if (!prefs.contains(KEY_LOCAL_ISO)) {
            editor.putString(KEY_LOCAL_ISO, "in")
        }
        if (!prefs.contains(KEY_LOCAL_COUNTRY)) {
            editor.putString(KEY_LOCAL_COUNTRY, "India")
        }
        if (!prefs.contains(KEY_COUNTRY_CODE)) {
            editor.putString(KEY_COUNTRY_CODE, "91")
        }
        editor.apply()
    }
}
