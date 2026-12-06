package com.tatsoft.adsdnsfilter.filter

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Blocklist sources: built-in lists plus custom URLs added by the user. */
object SourceStore {
    data class Source(val url: String, val name: String, val enabled: Boolean, val builtin: Boolean)

    private const val PREFS = "filter"
    private const val KEY_SOURCES = "sources_v1"
    private const val KEY_SOURCES_VERSION = "sources_v3"

    // Safe mode: no remote lists by default. Only the small built-in list is
    // active; the broad StevenBlack lists are opt-in and can break apps that
    // share domains with ads.
    private val defaults = emptyList<Source>()

    fun load(context: Context): List<Source> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_SOURCES, null) ?: return defaults
        val parsed = try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        Source(
                            url = o.getString("url"),
                            name = o.optString("name", o.getString("url")),
                            enabled = o.optBoolean("enabled", true),
                            builtin = o.optBoolean("builtin", false)
                        )
                    )
                }
            }
        } catch (t: Throwable) {
            defaults
        }
        if (prefs.getInt(KEY_SOURCES_VERSION, 1) < 3) {
            // Safe mode: disable built-in remote lists; keep custom sources.
            val migrated = parsed.map { s ->
                if (s.builtin) s.copy(enabled = false) else s
            }
            if (migrated != parsed) save(context, migrated)
            prefs.edit().putInt(KEY_SOURCES_VERSION, 3).apply()
            return migrated
        }
        return parsed
    }

    fun save(context: Context, sources: List<Source>) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val arr = JSONArray()
        sources.forEach { s ->
            arr.put(
                JSONObject()
                    .put("url", s.url)
                    .put("name", s.name)
                    .put("enabled", s.enabled)
                    .put("builtin", s.builtin)
            )
        }
        prefs.edit().putString(KEY_SOURCES, arr.toString()).apply()
    }

    fun enabledUrls(sources: List<Source>): List<String> = sources.filter { it.enabled }.map { it.url }
}
