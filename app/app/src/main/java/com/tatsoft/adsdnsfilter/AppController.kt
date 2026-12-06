package com.tatsoft.adsdnsfilter

import android.content.Context
import android.content.Intent
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.lifecycleScope
import com.tatsoft.adsdnsfilter.filter.Blocklist
import com.tatsoft.adsdnsfilter.filter.FilterVpnService
import com.tatsoft.adsdnsfilter.filter.SourceStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

const val SCREEN_HOME = "home"
const val SCREEN_LISTS = "lists"
const val SCREEN_SOURCES = "sources"
const val SCREEN_APPS = "apps"
const val SCREEN_SETTINGS = "settings"
const val SCREEN_LOGS = "logs"

private val STATUS_CODES = setOf("running", "stopped", "starting", "stopping", "waiting", "failed")

data class AppInfo(val label: String, val packageName: String)

data class BlockedLog(val domain: String, val time: Long)

class AppController(val activity: MainActivity) {

    val prefs = activity.getSharedPreferences("filter", Context.MODE_PRIVATE)
    val scope = activity.lifecycleScope

    val message = mutableStateOf<String?>(null)
    val status = mutableStateOf("")
    val statusDetail = mutableStateOf("")
    val awaitingConsent = mutableStateOf(false)
    val running = mutableStateOf(FilterVpnService.isRunning)
    val blocked = mutableStateOf(prefs.getInt("blocked", 0))
    val allowed = mutableStateOf(prefs.getInt("allowed", 0))
    val totalEntries = mutableStateOf(Blocklist.size)
    val downloaded = mutableStateOf(Blocklist.downloadedCount)
    val customCount = mutableStateOf(Blocklist.customCount)
    val youtubeExperiment = mutableStateOf(Blocklist.youtubeExperimentEnabled)
    val youtubeExperimentCount = mutableStateOf(Blocklist.youtubeExperimentCount)
    val rules = mutableStateOf(Blocklist.customEntries())
    val domain = mutableStateOf("")
    val isAllow = mutableStateOf(false)
    val updating = mutableStateOf(false)
    val upstreamDraft = mutableStateOf(prefs.getString("upstream", "8.8.8.8") ?: "8.8.8.8")
    val sources = mutableStateOf(SourceStore.load(activity))
    val newSource = mutableStateOf("")
    val excludedApps = mutableStateOf(loadExcluded())
    val installedApps = mutableStateOf<List<AppInfo>>(emptyList())
    val appsLoading = mutableStateOf(false)
    val appQuery = mutableStateOf("")
    val lastUpdate = mutableStateOf(prefs.getLong("last_update", 0L))
    val lastError = mutableStateOf<String?>(null)
    val onboarded = mutableStateOf(prefs.getBoolean("onboarded", false))
    val firstRun = prefs.getBoolean("first_run", false)
    val logs = mutableStateOf<List<BlockedLog>>(emptyList())
    val logQuery = mutableStateOf("")
    val lang = mutableStateOf(prefs.getString("lang", "en") ?: "en")
    val themeMode = mutableStateOf(prefs.getString("theme", "system") ?: "system")
    val dynamicColors = mutableStateOf(prefs.getBoolean("dynamic_colors", false))

    var screen by mutableStateOf(SCREEN_HOME)

    fun refresh() {
        running.value = FilterVpnService.isRunning
        blocked.value = prefs.getInt("blocked", 0)
        allowed.value = prefs.getInt("allowed", 0)
        totalEntries.value = Blocklist.size
        downloaded.value = Blocklist.downloadedCount
        customCount.value = Blocklist.customCount
        youtubeExperiment.value = Blocklist.youtubeExperimentEnabled
        youtubeExperimentCount.value = Blocklist.youtubeExperimentCount
        rules.value = Blocklist.customEntries()
        if (!awaitingConsent.value) {
            val code = prefs.getString("status", "") ?: ""
            val detail = prefs.getString("status_detail", "") ?: ""
            status.value = if (code in STATUS_CODES) code else ""
            statusDetail.value = if (code in STATUS_CODES) detail else ""
        }
        lastUpdate.value = prefs.getLong("last_update", 0L)
    }

    fun updateLists() {
        if (updating.value) return
        updating.value = true
        message.value = null
        val urls = SourceStore.enabledUrls(sources.value)
        scope.launch {
            val r = Blocklist.loadFromHosts(urls)
            updating.value = false
            lastUpdate.value = System.currentTimeMillis()
            prefs.edit().putLong("last_update", lastUpdate.value).apply()
            if (r.error != null) {
                lastError.value = r.error
            } else {
                lastError.value = null
                message.value = activity.getString(R.string.update_result, r.entries)
            }
            refresh()
            loadLogs()
        }
    }

    fun setSourceEnabled(s: SourceStore.Source) {
        val next = sources.value.map { if (it.url == s.url) it.copy(enabled = !it.enabled) else it }
        sources.value = next
        SourceStore.save(activity, next)
        updateLists()
    }

    fun addSource() {
        val url = newSource.value.trim()
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            message.value = activity.getString(R.string.invalid_url)
            return
        }
        if (sources.value.any { it.url == url }) {
            message.value = activity.getString(R.string.duplicate_source)
            return
        }
        val name = url.substringAfter("://").substringBefore('/').ifBlank { url }
        val next = sources.value + SourceStore.Source(url, name, true, false)
        sources.value = next
        SourceStore.save(activity, next)
        newSource.value = ""
        updateLists()
    }

    fun removeSource(s: SourceStore.Source) {
        if (s.builtin) return
        val next = sources.value.filterNot { it.url == s.url }
        sources.value = next
        SourceStore.save(activity, next)
        updateLists()
    }

    fun setYouTubeExperiment(enabled: Boolean) {
        Blocklist.setYouTubeExperiment(enabled)
        youtubeExperiment.value = Blocklist.youtubeExperimentEnabled
        youtubeExperimentCount.value = Blocklist.youtubeExperimentCount
        message.value = activity.getString(
            when {
                Blocklist.youtubeExperimentEnabled -> R.string.youtube_experiment_enabled
                enabled -> R.string.youtube_experiment_failed
                else -> R.string.youtube_experiment_disabled
            }
        )
        refresh()
    }

    fun loadApps() {
        if (appsLoading.value) return
        appsLoading.value = true
        scope.launch {
            val list = try {
                withContext(Dispatchers.IO) {
                    val pm = activity.packageManager
                    pm.getInstalledApplications(0).mapNotNull { info ->
                        runCatching {
                            AppInfo(pm.getApplicationLabel(info).toString(), info.packageName)
                        }.getOrNull()
                    }.sortedBy { it.label.lowercase() }
                }
            } catch (t: Throwable) {
                emptyList()
            }
            installedApps.value = list
            appsLoading.value = false
        }
    }

    fun toggleApp(pkg: String) {
        val next = excludedApps.value.toMutableSet()
        if (next.contains(pkg)) next.remove(pkg) else next.add(pkg)
        excludedApps.value = next
        saveExcluded(next)
        if (FilterVpnService.isRunning) {
            setStatus("starting")
            stopFilter()
            scope.launch {
                delay(800)
                startFilter()
            }
        } else {
            message.value = activity.getString(R.string.apps_updated)
        }
    }

    fun clearExcluded() {
        excludedApps.value = emptySet()
        saveExcluded(emptySet())
        if (FilterVpnService.isRunning) {
            setStatus("starting")
            stopFilter()
            scope.launch {
                delay(800)
                startFilter()
            }
        } else {
            message.value = activity.getString(R.string.apps_cleared)
        }
    }

    fun setLanguage(l: String) {
        prefs.edit().putString("lang", l).apply()
        lang.value = l
        AppCompatDelegate.setApplicationLocales(
            LocaleListCompat.forLanguageTags(if (l == "ar") "ar" else "en")
        )
    }

    fun setTheme(t: String) {
        prefs.edit().putString("theme", t).apply()
        themeMode.value = t
        AppCompatDelegate.setDefaultNightMode(
            when (t) {
                "dark" -> AppCompatDelegate.MODE_NIGHT_YES
                "light" -> AppCompatDelegate.MODE_NIGHT_NO
                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            }
        )
    }

    fun setDynamicColors(enabled: Boolean) {
        prefs.edit().putBoolean("dynamic_colors", enabled).apply()
        dynamicColors.value = enabled
    }

    fun setStatus(code: String, detail: String = "") {
        prefs.edit().putString("status", code).putString("status_detail", detail).apply()
        status.value = code
        statusDetail.value = detail
    }

    fun startFilter() {
        activity.startForegroundService(
            Intent(activity, FilterVpnService::class.java).setAction(FilterVpnService.ACTION_START)
        )
    }

    fun stopFilter() {
        activity.startService(
            Intent(activity, FilterVpnService::class.java).setAction(FilterVpnService.ACTION_STOP)
        )
    }

    fun saveUpstream() {
        val v = upstreamDraft.value.trim()
        if (isValidUpstream(v)) {
            prefs.edit().putString("upstream", v).apply()
            upstreamDraft.value = v
            message.value = activity.getString(R.string.saved_restart)
        } else {
            message.value = activity.getString(R.string.invalid_dns)
        }
    }

    fun addRule() {
        val d = domain.value.trim()
        if (d.contains('.')) {
            if (isAllow.value) Blocklist.addAllowed(d) else Blocklist.addBlocked(d)
            domain.value = ""
            refresh()
            message.value = activity.getString(R.string.rule_added, d)
        }
    }

    fun removeRule(d: String, allow: Boolean) {
        if (allow) Blocklist.removeAllowed(d) else Blocklist.removeBlocked(d)
        refresh()
        message.value = activity.getString(R.string.rule_removed, d)
    }

    fun clearRules() {
        Blocklist.clearCustom()
        refresh()
        message.value = activity.getString(R.string.rules_cleared)
    }

    fun resetStats() {
        prefs.edit().putInt("blocked", 0).putInt("allowed", 0).apply()
        refresh()
        message.value = activity.getString(R.string.stats_reset)
    }

    fun markOnboarded() {
        prefs.edit().putBoolean("onboarded", true).apply()
        onboarded.value = true
    }

    fun markFirstRun() {
        prefs.edit().putBoolean("first_run", true).apply()
    }

    fun loadLogs() {
        val raw = prefs.getString("blocked_log", null) ?: return
        val arr = try {
            JSONArray(raw)
        } catch (t: Throwable) {
            return
        }
        val list = buildList {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                add(BlockedLog(o.optString("d"), o.optLong("t", 0L)))
            }
        }
        logs.value = list
    }

    fun allowDomain(domain: String) {
        Blocklist.addAllowed(domain)
        refresh()
        loadLogs()
        message.value = activity.getString(R.string.domain_allowed, domain)
    }

    fun clearLogs() {
        prefs.edit()
            .putBoolean(FilterVpnService.CLEAR_LOG_REQUEST, true)
            .remove("blocked_log")
            .apply()
        logs.value = emptyList()
        message.value = activity.getString(R.string.log_cleared)
    }

    fun formatTime(ms: Long): String =
        if (ms <= 0L) activity.getString(R.string.never)
        else SimpleDateFormat("dd MMM HH:mm", Locale.getDefault()).format(Date(ms))

    fun titleRes(): Int = when (screen) {
        SCREEN_HOME -> R.string.app_name
        SCREEN_LISTS -> R.string.lists
        SCREEN_SOURCES -> R.string.sources
        SCREEN_APPS -> R.string.excluded_apps
        SCREEN_SETTINGS -> R.string.settings
        SCREEN_LOGS -> R.string.logs
        else -> R.string.app_name
    }

    fun isTab(s: String): Boolean = s in setOf(
        SCREEN_HOME, SCREEN_LISTS, SCREEN_SOURCES, SCREEN_APPS, SCREEN_SETTINGS
    )

    private fun loadExcluded(): Set<String> = prefs.getStringSet("excluded_apps", emptySet()) ?: emptySet()

    private fun saveExcluded(set: Set<String>) {
        prefs.edit().putStringSet("excluded_apps", set).apply()
    }

    private fun isValidUpstream(v: String): Boolean {
        val parts = v.split('.')
        if (parts.size == 4) {
            return parts.all { it.toIntOrNull()?.let { n -> n in 0..255 } == true }
        }
        return v.isNotEmpty() && v.contains(':') && v.all { it == ':' || it.isLetterOrDigit() }
    }
}
