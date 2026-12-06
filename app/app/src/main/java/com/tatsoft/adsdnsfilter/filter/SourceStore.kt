package com.tatsoft.adsdnsfilter.filter

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Blocklist sources: built-in lists plus custom URLs added by the user. */
object SourceStore {
    data class Source(val url: String, val name: String, val enabled: Boolean, val builtin: Boolean)

    private const val PREFS = "filter"
    private const val KEY_SOURCES = "sources_v1"

    private val defaults = listOf(
        Source(
            "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts",
            "StevenBlack base",
            true,
            true
        ),
        Source(
            "https://raw.githubusercontent.com/StevenBlack/hosts/master/alternates/fakenews-gambling-porn/hosts",
            "StevenBlack fake news / gambling / porn",
            true,
            true
        ),
        Source(
            "https://raw.githubusercontent.com/StevenBlack/hosts/master/alternates/porn/hosts",
            "StevenBlack porn",
            true,
            true
        )
    )

    fun load(context: Context): List<Source> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_SOURCES, null) ?: return defaults
        return try {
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
