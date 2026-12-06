package com.tatsoft.adsdnsfilter.filter

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Blocklist sources: built-in lists plus custom URLs added by the user. */
object SourceStore {
    data class Source(val url: String, val name: String, val enabled: Boolean, val builtin: Boolean)

    private const val PREFS = "filter"
    private const val KEY_SOURCES = "sources_v1"
    private const val KEY_SOURCES_VERSION = "sources_v2"

    // Keep the safe base list enabled by default. The broad alternates are
    // opt-in: they can block domains that apps need and are a common cause of
    // "all apps offline" reports.
    private val defaults = listOf(
        Source(
            "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts",
            "StevenBlack base",
            true,
            true
        )
    )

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
        if (prefs.getInt(KEY_SOURCES_VERSION, 1) < 2) {
            // Existing installs may have the broad alternates enabled. Disable
            // them for safety; the user can re-enable them one at a time.
            val migrated = parsed.map { s ->
                if (s.url.contains("/alternates/")) s.copy(enabled = false) else s
            }
            if (migrated != parsed) save(context, migrated)
            prefs.edit().putInt(KEY_SOURCES_VERSION, 2).apply()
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
