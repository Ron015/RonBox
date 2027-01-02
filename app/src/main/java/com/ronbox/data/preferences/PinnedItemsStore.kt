package com.ronbox.data.preferences

import android.content.Context
import android.content.SharedPreferences
import com.ronbox.data.model.MovieSubject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persistent local store allowing users to pin any movie or series
 * to the top of the merged Movie-Series home feed for instant access.
 */
object PinnedItemsStore {
    private const val PREF_NAME = "ronbox_pinned_store"
    private const val KEY_PINNED_JSON = "pinned_subjects_json"
    private const val MAX_PINNED = 40

    private val _pinned = MutableStateFlow<List<MovieSubject>>(emptyList())
    val pinnedFlow: StateFlow<List<MovieSubject>> = _pinned.asStateFlow()

    @Volatile
    private var initialized = false

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun ensureLoaded(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val raw = prefs(context).getString(KEY_PINNED_JSON, null)
            _pinned.value = if (raw.isNullOrBlank()) emptyList() else parseJson(raw)
            initialized = true
        }
    }

    fun isPinned(subjectId: String): Boolean =
        _pinned.value.any { it.id == subjectId }

    fun togglePin(context: Context, subject: MovieSubject): Boolean {
        ensureLoaded(context)
        val current = _pinned.value.toMutableList()
        val existingIdx = current.indexOfFirst { it.id == subject.id }
        val nowPinned: Boolean
        if (existingIdx >= 0) {
            current.removeAt(existingIdx)
            nowPinned = false
        } else {
            current.add(0, subject)
            if (current.size > MAX_PINNED) {
                current.subList(MAX_PINNED, current.size).clear()
            }
            nowPinned = true
        }
        _pinned.value = current
        save(context, current)
        return nowPinned
    }

    fun removePin(context: Context, subjectId: String) {
        ensureLoaded(context)
        val updated = _pinned.value.filterNot { it.id == subjectId }
        _pinned.value = updated
        save(context, updated)
    }

    fun clearAll(context: Context) {
        ensureLoaded(context)
        _pinned.value = emptyList()
        prefs(context).edit().remove(KEY_PINNED_JSON).apply()
    }

    private fun save(context: Context, list: List<MovieSubject>) {
        val arr = JSONArray()
        for (item in list) {
            val genresArr = JSONArray()
            item.genres.forEach { genresArr.put(it) }
            val o = JSONObject().apply {
                put("id", item.id)
                put("name", item.name)
                put("poster", item.poster)
                put("backdrop", item.backdrop ?: "")
                put("description", item.description)
                put("rating", item.rating ?: "")
                put("year", item.year ?: "")
                put("genres", genresArr)
                put("isTvShow", item.isTvShow)
                put("totalSeasons", item.totalSeasons)
                put("duration", item.duration ?: "")
                put("averageHue", item.averageHue ?: "")
            }
            arr.put(o)
        }
        prefs(context).edit().putString(KEY_PINNED_JSON, arr.toString()).apply()
    }

    private fun parseJson(raw: String): List<MovieSubject> {
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id").trim()
                    if (id.isBlank()) continue
                    val genresJson = o.optJSONArray("genres")
                    val genresList = buildList {
                        if (genresJson != null) {
                            for (g in 0 until genresJson.length()) {
                                val gv = genresJson.optString(g).trim()
                                if (gv.isNotEmpty()) add(gv)
                            }
                        }
                    }
                    add(
                        MovieSubject(
                            id = id,
                            name = o.optString("name"),
                            poster = o.optString("poster"),
                            description = o.optString("description", ""),
                            rating = o.optString("rating").takeIf { it.isNotBlank() },
                            year = o.optString("year").takeIf { it.isNotBlank() },
                            genres = genresList,
                            isTvShow = o.optBoolean("isTvShow", false),
                            totalSeasons = o.optInt("totalSeasons", 1),
                            duration = o.optString("duration").takeIf { it.isNotBlank() },
                            averageHue = o.optString("averageHue").takeIf { it.isNotBlank() },
                            backdrop = o.optString("backdrop").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
