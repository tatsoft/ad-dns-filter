package com.tatsoft.adsdnsfilter.filter

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Holds the downloaded lists in memory plus custom rules, and exposes suffix matching. */
object Blocklist {
    data class LoadResult(val entries: Int, val error: String?)

    private val lock = Any()
    private val downloaded = HashSet<String>()
    private val customBlocked = HashSet<String>()
    private val allowed = HashSet<String>()
    @Volatile var lastUpdate: Long = 0L
        private set

    private lateinit var prefs: android.content.SharedPreferences
    private lateinit var downloadedFile: File
    private lateinit var appContext: Context
    private val loadExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "blocklist-load") }
    private val downloadedLoad = CountDownLatch(1)
    @Volatile private var initialized = false
    private val youtubeExperimentBlocked = HashSet<String>()
    @Volatile private var youtubeExperimentEnabledFlag = false

    @Synchronized
    fun init(context: Context) {
        if (initialized) return
        val app = context.applicationContext
        appContext = app
        prefs = app.getSharedPreferences("rules", Context.MODE_PRIVATE)
        downloadedFile = File(app.filesDir, "blocklist_downloaded.txt")
        val custom = prefs.getStringSet("custom_blocked", emptySet())?.map { it.lowercase() } ?: emptySet()
        val allow = prefs.getStringSet("custom_allowed", emptySet())?.map { it.lowercase() } ?: emptySet()
        val experimentOn = prefs.getBoolean("youtube_experiment", false)
        synchronized(lock) {
            downloaded.clear()
            customBlocked.clear()
            allowed.clear()
            youtubeExperimentBlocked.clear()
            customBlocked.addAll(custom)
            allowed.addAll(allow)
        }
        loadBundledDefault(app)
        if (experimentOn) loadYouTubeExperiment()
        youtubeExperimentEnabledFlag = experimentOn && youtubeExperimentBlocked.isNotEmpty()
        startDownloadedLoad(app)
        initialized = true
    }

    private fun loadYouTubeExperiment() {
        val entries = appContext.assets.open("youtube_experimental.txt")
            .bufferedReader()
            .use { parseHosts(it.readText()) }
        synchronized(lock) { youtubeExperimentBlocked.addAll(entries) }
    }

    @Synchronized
    fun setYouTubeExperiment(enabled: Boolean) {
        synchronized(lock) {
            youtubeExperimentBlocked.clear()
            if (enabled) {
                try {
                    val entries = appContext.assets.open("youtube_experimental.txt")
                        .bufferedReader()
                        .use { parseHosts(it.readText()) }
                    youtubeExperimentBlocked.addAll(entries)
                    youtubeExperimentEnabledFlag = true
                } catch (t: Throwable) {
                    youtubeExperimentEnabledFlag = false
                }
            } else {
                youtubeExperimentEnabledFlag = false
            }
        }
        prefs.edit().putBoolean("youtube_experiment", youtubeExperimentEnabledFlag).apply()
    }

    private fun loadBundledDefault(context: Context) {
        try {
            val entries = context.assets.open("default_blocklist.txt")
                .bufferedReader()
                .use { parseHosts(it.readText()) }
            synchronized(lock) { downloaded.addAll(entries) }
        } catch (t: Throwable) {
            // The bundled list is optional; never block startup over it.
        }
    }

    private fun startDownloadedLoad(context: Context) {
        loadExecutor.execute {
            try {
                if (downloadedFile.exists()) {
                    val entries = downloadedFile.bufferedReader().useLines { lines ->
                        lines.map { it.trim().lowercase(Locale.ROOT) }
                            .filter { it.contains('.') }
                            .toSet()
                    }
                    synchronized(lock) { downloaded.addAll(entries) }
                }
            } catch (t: Throwable) {
                // Keep the bundled list if the cache cannot be read.
            } finally {
                downloadedLoad.countDown()
            }
        }
    }

    fun awaitDownloadedLoad(timeoutMs: Long = 5_000) {
        try {
            downloadedLoad.await(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (t: Throwable) {
            // Proceed with whatever is already loaded.
        }
    }

    private fun saveDownloaded() {
        val snapshot = synchronized(lock) { downloaded.toSet() }
        try {
            val tmp = File(downloadedFile.parentFile, downloadedFile.name + ".tmp")
            tmp.bufferedWriter().use { writer ->
                snapshot.forEach {
                    writer.write(it)
                    writer.write("\n")
                }
            }
            if (!tmp.renameTo(downloadedFile)) {
                if (downloadedFile.exists()) downloadedFile.delete()
                if (!tmp.renameTo(downloadedFile)) tmp.delete()
            }
        } catch (t: Throwable) {
            // The in-memory list stays active; the cache updates on the next successful save.
        }
    }

    val size: Int
        get() = synchronized(lock) {
            downloaded.size + customBlocked.size + youtubeExperimentBlocked.size
        }

    val downloadedCount: Int
        get() = synchronized(lock) { downloaded.size }

    val customCount: Int
        get() = synchronized(lock) { customBlocked.size + allowed.size }

    val youtubeExperimentEnabled: Boolean
        get() = youtubeExperimentEnabledFlag

    val youtubeExperimentCount: Int
        get() = synchronized(lock) { youtubeExperimentBlocked.size }

    suspend fun loadFromHosts(urls: List<String>): LoadResult = withContext(Dispatchers.IO) {
        awaitDownloadedLoad()
        val client = OkHttpClient()
        val merged = HashSet<String>()
        val failures = ArrayList<String>()
        for (url in urls) {
            try {
                val request = Request.Builder().url(url).build()
                val text = client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) error("HTTP ${response.code}")
                    BufferedReader(InputStreamReader(response.body!!.byteStream(), Charsets.UTF_8)).readText()
                }
                parseHosts(text).forEach(merged::add)
            } catch (t: Throwable) {
                val label = url.substringAfterLast('/').take(24)
                failures.add("$label: ${t.message ?: t.javaClass.simpleName}")
            }
        }
        val result = synchronized(lock) {
            if (merged.isNotEmpty()) {
                downloaded.addAll(merged)
                lastUpdate = System.currentTimeMillis()
            }
            val total = downloaded.size + customBlocked.size
            val error = if (merged.isEmpty() && failures.isNotEmpty()) failures.joinToString("; ") else null
            Pair(total, error)
        }
        saveDownloaded()
        LoadResult(result.first, result.second)
    }

    /** Custom rules only: domain to false (blocked) or true (allowed). */
    fun customEntries(): List<Pair<String, Boolean>> = synchronized(lock) {
        (customBlocked.map { it to false } + allowed.map { it to true }).sortedBy { it.first }
    }

    fun addBlocked(domain: String) {
        val d = normalize(domain)
        if (d.contains('.') && !allowed.contains(d)) {
            synchronized(lock) {
                customBlocked.add(d)
                persistLocked()
            }
        }
    }

    fun removeBlocked(domain: String) {
        synchronized(lock) {
            customBlocked.remove(normalize(domain))
            persistLocked()
        }
    }

    fun addAllowed(domain: String) {
        val d = normalize(domain)
        if (d.contains('.')) {
            synchronized(lock) {
                allowed.add(d)
                customBlocked.remove(d)
                persistLocked()
            }
        }
    }

    fun removeAllowed(domain: String) {
        synchronized(lock) {
            allowed.remove(normalize(domain))
            persistLocked()
        }
    }

    /** Removes only the custom rules, keeping the downloaded lists. */
    fun clearCustom() {
        synchronized(lock) {
            customBlocked.clear()
            allowed.clear()
            persistLocked()
        }
    }

    private fun persistLocked() {
        prefs.edit()
            .putStringSet("custom_blocked", HashSet(customBlocked))
            .putStringSet("custom_allowed", HashSet(allowed))
            .apply()
    }

    private fun normalize(domain: String): String =
        domain.trim().lowercase(Locale.ROOT).removePrefix(".").removePrefix("*.")

    fun isBlocked(domain: String): Boolean {
        val d = normalize(domain)
        if (d.isEmpty()) return false
        synchronized(lock) {
            if (allowed.contains(d)) return false
            if (customBlocked.contains(d)) return true
            if (downloaded.contains(d)) return true
            if (youtubeExperimentBlocked.contains(d)) return true
            var idx = d.lastIndexOf('.')
            while (idx > 0) {
                val suffix = d.substring(idx + 1)
                if (customBlocked.contains(suffix) || downloaded.contains(suffix) ||
                    youtubeExperimentBlocked.contains(suffix)
                ) return true
                idx = d.lastIndexOf('.', idx - 1)
            }
            return false
        }
    }

    private fun parseHosts(text: String): List<String> {
        val out = ArrayList<String>()
        for (line in text.lineSequence()) {
            val l = line.trim()
            if (l.isEmpty() || l.startsWith("#") || l.startsWith("!")) continue
            val parts = l.split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (parts.size < 2) continue
            val ip = parts[0]
            val isIp = ip == "0.0.0.0" || ip == "127.0.0.1" || ip == "::" || ip == "0:0:0:0:0:0:0:0"
            if (!isIp) continue
            val domain = parts[1].lowercase(Locale.ROOT).removePrefix(".").removePrefix("*.")
            if (domain.contains('.') && domain.indexOf('.') == domain.lastIndexOf('.')) continue
            if (domain.contains('.')) out.add(domain)
        }
        return out
    }
}
