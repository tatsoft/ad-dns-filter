package com.tatsoft.adsdnsfilter

import android.content.Intent
import android.content.res.Configuration
import android.net.VpnService
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.core.view.WindowCompat
import com.tatsoft.adsdnsfilter.filter.Blocklist
import com.tatsoft.adsdnsfilter.filter.FilterVpnService
import com.tatsoft.adsdnsfilter.filter.SourceStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val SCREEN_MAIN = "main"
private const val SCREEN_SETTINGS = "settings"
private const val SCREEN_SOURCES = "sources"
private const val SCREEN_APPS = "apps"

private val STATUS_CODES = setOf("running", "stopped", "starting", "stopping", "waiting", "failed")

data class AppInfo(val label: String, val packageName: String)

class MainActivity : AppCompatActivity() {

    private val prefs by lazy { getSharedPreferences("filter", MODE_PRIVATE) }
    private val message = mutableStateOf<String?>(null)
    private val status = mutableStateOf("")
    private val statusDetail = mutableStateOf("")
    private val awaitingConsent = mutableStateOf(false)
    private val restartHandler = Handler(Looper.getMainLooper())
    private var restartRunnable: Runnable? = null

    private val launcher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        awaitingConsent.value = false
        if (result.resultCode == RESULT_OK) {
            setStatus("starting")
            startFilter()
        } else {
            setStatus("failed", getString(R.string.vpn_denied))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyPreferences()
        val darkMode = when (prefs.getString("theme", "system") ?: "system") {
            "dark" -> true
            "light" -> false
            else -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        }
        WindowCompat.getInsetsController(window, window.decorView)
            .isAppearanceLightStatusBars = darkMode
        Blocklist.init(this)
        setContent {
            val configuration = LocalConfiguration.current
            val themeMode = prefs.getString("theme", "system") ?: "system"
            val dark = when (themeMode) {
                "dark" -> true
                "light" -> false
                else -> (configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                    Configuration.UI_MODE_NIGHT_YES
            }
            val lang = prefs.getString("lang", "en") ?: "en"

            fun setLanguage(l: String) {
                prefs.edit().putString("lang", l).apply()
                AppCompatDelegate.setApplicationLocales(
                    LocaleListCompat.forLanguageTags(if (l == "ar") "ar" else "en")
                )
            }

            fun setTheme(t: String) {
                prefs.edit().putString("theme", t).apply()
                AppCompatDelegate.setDefaultNightMode(
                    when (t) {
                        "dark" -> AppCompatDelegate.MODE_NIGHT_YES
                        "light" -> AppCompatDelegate.MODE_NIGHT_NO
                        else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                    }
                )
            }

            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                val running = remember { mutableStateOf(FilterVpnService.isRunning) }
                val blocked = remember { mutableStateOf(prefs.getInt("blocked", 0)) }
                val allowed = remember { mutableStateOf(prefs.getInt("allowed", 0)) }
                val totalEntries = remember { mutableStateOf(Blocklist.size) }
                val downloaded = remember { mutableStateOf(Blocklist.downloadedCount) }
                val customCount = remember { mutableStateOf(Blocklist.customCount) }
                val rules = remember { mutableStateOf(Blocklist.customEntries()) }
                val domain = remember { mutableStateOf("") }
                val isAllow = remember { mutableStateOf(false) }
                val updating = remember { mutableStateOf(false) }
                val upstreamDraft = remember {
                    mutableStateOf(prefs.getString("upstream", "8.8.8.8") ?: "8.8.8.8")
                }
                val sources = remember { mutableStateOf(SourceStore.load(this@MainActivity)) }
                val newSource = remember { mutableStateOf("") }
                val excludedApps = remember { mutableStateOf(loadExcluded()) }
                val installedApps = remember { mutableStateOf<List<AppInfo>>(emptyList()) }
                val appsLoading = remember { mutableStateOf(false) }
                val appQuery = remember { mutableStateOf("") }
                val screen = remember { mutableStateOf(SCREEN_MAIN) }
                val scope = rememberCoroutineScope()

                fun refresh() {
                    running.value = FilterVpnService.isRunning
                    blocked.value = prefs.getInt("blocked", 0)
                    allowed.value = prefs.getInt("allowed", 0)
                    totalEntries.value = Blocklist.size
                    downloaded.value = Blocklist.downloadedCount
                    customCount.value = Blocklist.customCount
                    rules.value = Blocklist.customEntries()
                    if (!awaitingConsent.value) {
                        val code = prefs.getString("status", "") ?: ""
                        val detail = prefs.getString("status_detail", "") ?: ""
                        status.value = if (code in STATUS_CODES) code else ""
                        statusDetail.value = if (code in STATUS_CODES) detail else ""
                    }
                }

                fun updateLists() {
                    updating.value = true
                    message.value = null
                    scope.launch {
                        val r = Blocklist.loadFromHosts(SourceStore.enabledUrls(sources.value))
                        updating.value = false
                        message.value = r.error ?: getString(R.string.update_result, r.entries)
                        refresh()
                    }
                }

                fun setSourceEnabled(s: SourceStore.Source) {
                    val next = sources.value.map { if (it.url == s.url) it.copy(enabled = !it.enabled) else it }
                    sources.value = next
                    SourceStore.save(this@MainActivity, next)
                    updateLists()
                }

                fun addSource() {
                    val url = newSource.value.trim()
                    if (!url.startsWith("http://") && !url.startsWith("https://")) {
                        message.value = getString(R.string.invalid_url)
                        return
                    }
                    if (sources.value.any { it.url == url }) {
                        message.value = getString(R.string.duplicate_source)
                        return
                    }
                    val name = url.substringAfter("://").substringBefore('/').ifBlank { url }
                    val next = sources.value + SourceStore.Source(url, name, true, false)
                    sources.value = next
                    SourceStore.save(this@MainActivity, next)
                    newSource.value = ""
                    updateLists()
                }

                fun removeSource(s: SourceStore.Source) {
                    if (s.builtin) return
                    val next = sources.value.filterNot { it.url == s.url }
                    sources.value = next
                    SourceStore.save(this@MainActivity, next)
                    updateLists()
                }

                fun loadApps() {
                    appsLoading.value = true
                    scope.launch {
                        val list = try {
                            withContext(Dispatchers.IO) {
                                val pm = packageManager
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
                    if (FilterVpnService.isRunning) restartVpn() else message.value = getString(R.string.apps_updated)
                }

                fun clearExcluded() {
                    excludedApps.value = emptySet()
                    saveExcluded(emptySet())
                    if (FilterVpnService.isRunning) restartVpn() else message.value = getString(R.string.apps_cleared)
                }

                LaunchedEffect(Unit) {
                    while (true) {
                        refresh()
                        delay(1000)
                    }
                }

                LaunchedEffect(Unit) { updateLists() }

                LaunchedEffect(screen.value) {
                    if (screen.value == SCREEN_APPS && installedApps.value.isEmpty() && !appsLoading.value) {
                        loadApps()
                    }
                }

                when {
                    screen.value == SCREEN_SOURCES -> SourcesScreen(
                        sources = sources.value,
                        updating = updating.value,
                        newSource = newSource.value,
                        onNewSourceChange = { newSource.value = it },
                        onToggle = { setSourceEnabled(it) },
                        onRemove = { removeSource(it) },
                        onAdd = { addSource() },
                        onUpdate = { updateLists() },
                        onBack = { screen.value = SCREEN_SETTINGS }
                    )

                    screen.value == SCREEN_APPS -> AppsScreen(
                        apps = installedApps.value,
                        loading = appsLoading.value,
                        query = appQuery.value,
                        excluded = excludedApps.value,
                        onQueryChange = { appQuery.value = it },
                        onToggle = { toggleApp(it) },
                        onClear = { clearExcluded() },
                        onBack = { screen.value = SCREEN_SETTINGS }
                    )

                    else -> Dashboard(
                        screen = screen.value,
                        running = running.value,
                        blocked = blocked.value,
                        allowed = allowed.value,
                        totalEntries = totalEntries.value,
                        downloaded = downloaded.value,
                        customCount = customCount.value,
                        rules = rules.value,
                        domain = domain.value,
                        isAllow = isAllow.value,
                        updating = updating.value,
                        upstreamDraft = upstreamDraft.value,
                        status = status.value,
                        statusDetail = statusDetail.value,
                        message = message.value,
                        sourceCount = sources.value.count { it.enabled },
                        appCount = excludedApps.value.size,
                        lang = lang,
                        themeMode = themeMode,
                        onSetLanguage = { setLanguage(it) },
                        onSetTheme = { setTheme(it) },
                        onToggleVpn = {
                            if (running.value) {
                                setStatus("stopping")
                                startService(Intent(this@MainActivity, FilterVpnService::class.java)
                                    .setAction(FilterVpnService.ACTION_STOP))
                                refresh()
                            } else {
                                val consent = VpnService.prepare(this@MainActivity)
                                if (consent == null) {
                                    setStatus("starting")
                                    startFilter()
                                } else {
                                    awaitingConsent.value = true
                                    setStatus("waiting", getString(R.string.waiting_vpn))
                                    launcher.launch(consent)
                                }
                            }
                        },
                        onUpdateLists = { updateLists() },
                        onOpenSettings = { screen.value = SCREEN_SETTINGS },
                        onOpenSources = { screen.value = SCREEN_SOURCES },
                        onOpenApps = { screen.value = SCREEN_APPS },
                        onBack = { screen.value = SCREEN_MAIN },
                        onSaveUpstream = {
                            val v = upstreamDraft.value.trim()
                            if (isValidUpstream(v)) {
                                prefs.edit().putString("upstream", v).apply()
                                upstreamDraft.value = v
                                message.value = getString(R.string.saved_restart)
                            } else {
                                message.value = getString(R.string.invalid_dns)
                            }
                        },
                        onUpstreamChange = { upstreamDraft.value = it },
                        onDomainChange = { domain.value = it },
                        onAllowToggle = { isAllow.value = it },
                        onAddRule = {
                            val d = domain.value.trim()
                            if (d.contains('.')) {
                                if (isAllow.value) Blocklist.addAllowed(d) else Blocklist.addBlocked(d)
                                domain.value = ""
                                refresh()
                                message.value = getString(R.string.rule_added, d)
                            }
                        },
                        onRemoveRule = { d, allow ->
                            if (allow) Blocklist.removeAllowed(d) else Blocklist.removeBlocked(d)
                            refresh()
                            message.value = getString(R.string.rule_removed, d)
                        },
                        onClearRules = {
                            Blocklist.clearCustom()
                            refresh()
                            message.value = getString(R.string.rules_cleared)
                        }
                    )
                }
            }
        }
    }

    private fun applyPreferences() {
        val lang = prefs.getString("lang", "en") ?: "en"
        val tags = LocaleListCompat.forLanguageTags(if (lang == "ar") "ar" else "en")
        if (AppCompatDelegate.getApplicationLocales().toLanguageTags() != tags.toLanguageTags()) {
            AppCompatDelegate.setApplicationLocales(tags)
        }
        val mode = when (prefs.getString("theme", "system") ?: "system") {
            "dark" -> AppCompatDelegate.MODE_NIGHT_YES
            "light" -> AppCompatDelegate.MODE_NIGHT_NO
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
        if (AppCompatDelegate.getDefaultNightMode() != mode) {
            AppCompatDelegate.setDefaultNightMode(mode)
        }
    }

    private fun setStatus(code: String, detail: String = "") {
        prefs.edit().putString("status", code).putString("status_detail", detail).apply()
        status.value = code
        statusDetail.value = detail
    }

    private fun startFilter() {
        startForegroundService(
            Intent(this, FilterVpnService::class.java).setAction(FilterVpnService.ACTION_START)
        )
    }

    private fun restartVpn() {
        setStatus("starting")
        restartRunnable?.let { restartHandler.removeCallbacks(it) }
        startService(Intent(this, FilterVpnService::class.java).setAction(FilterVpnService.ACTION_STOP))
        val runnable = Runnable { startFilter() }
        restartRunnable = runnable
        restartHandler.postDelayed(runnable, 800)
    }

    override fun onDestroy() {
        restartRunnable?.let { restartHandler.removeCallbacks(it) }
        super.onDestroy()
    }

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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Dashboard(
    screen: String,
    running: Boolean,
    blocked: Int,
    allowed: Int,
    totalEntries: Int,
    downloaded: Int,
    customCount: Int,
    rules: List<Pair<String, Boolean>>,
    domain: String,
    isAllow: Boolean,
    updating: Boolean,
    upstreamDraft: String,
    status: String,
    statusDetail: String,
    message: String?,
    sourceCount: Int,
    appCount: Int,
    lang: String,
    themeMode: String,
    onSetLanguage: (String) -> Unit,
    onSetTheme: (String) -> Unit,
    onToggleVpn: () -> Unit,
    onUpdateLists: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSources: () -> Unit,
    onOpenApps: () -> Unit,
    onBack: () -> Unit,
    onSaveUpstream: () -> Unit,
    onUpstreamChange: (String) -> Unit,
    onDomainChange: (String) -> Unit,
    onAllowToggle: (Boolean) -> Unit,
    onAddRule: () -> Unit,
    onRemoveRule: (String, Boolean) -> Unit,
    onClearRules: () -> Unit
) {
    val statusLabel = when (status) {
        "running" -> stringResource(R.string.status_running)
        "starting" -> stringResource(R.string.status_starting)
        "stopping" -> stringResource(R.string.status_stopping)
        "waiting" -> stringResource(R.string.status_waiting)
        "failed" -> stringResource(R.string.status_failed)
        "stopped" -> stringResource(R.string.status_stopped)
        else -> status
    }
    val isFailed = status == "failed"
    val statusLine = if (status == "failed" && statusDetail.isNotBlank()) {
        "$statusLabel — $statusDetail"
    } else {
        statusLabel
    }

    Scaffold(
        topBar = {
            if (screen == SCREEN_MAIN) {
                TopAppBar(
                    title = { Text(stringResource(R.string.app_name)) },
                    navigationIcon = {
                        TextButton(onClick = onUpdateLists) {
                            Text(if (updating) stringResource(R.string.updating) else stringResource(R.string.update))
                        }
                    },
                    actions = {
                        TextButton(onClick = onOpenSettings) { Text(stringResource(R.string.settings)) }
                    }
                )
            } else {
                TopAppBar(
                    title = { Text(stringResource(R.string.settings)) },
                    navigationIcon = { TextButton(onClick = onBack) { Text(stringResource(R.string.back)) } }
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (screen == SCREEN_MAIN) {
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
                ) {
                    val pillColor = when {
                        running -> MaterialTheme.colorScheme.primaryContainer
                        isFailed -> MaterialTheme.colorScheme.errorContainer
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    }
                    val onPill = when {
                        running -> MaterialTheme.colorScheme.onPrimaryContainer
                        isFailed -> MaterialTheme.colorScheme.onErrorContainer
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Surface(shape = CircleShape, color = pillColor) {
                        Text(
                            statusLabel,
                            color = onPill,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        )
                    }

                    Button(
                        onClick = onToggleVpn,
                        modifier = Modifier.size(180.dp),
                        shape = CircleShape
                    ) {
                        Text(
                            if (running) stringResource(R.string.stop) else stringResource(R.string.start),
                            style = MaterialTheme.typography.titleLarge
                        )
                    }

                    Text(
                        if (running) stringResource(R.string.stop_hint) else stringResource(R.string.start_hint),
                        style = MaterialTheme.typography.bodyMedium
                    )

                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(R.string.statistics), style = MaterialTheme.typography.titleSmall)
                            StatRow(stringResource(R.string.blocked), blocked.toString())
                            StatRow(stringResource(R.string.allowed), allowed.toString())
                            StatRow(stringResource(R.string.blocklist_entries), totalEntries.toString())
                            Text(
                                statusLine.ifBlank { stringResource(R.string.tap_start) },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                if (message != null) {
                    Text(
                        message,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SettingsCard(
                        lang = lang,
                        themeMode = themeMode,
                        onSetLanguage = onSetLanguage,
                        onSetTheme = onSetTheme
                    )

                    Card {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(R.string.upstream_dns), style = MaterialTheme.typography.titleMedium)
                            Text(
                                stringResource(R.string.upstream_desc),
                                style = MaterialTheme.typography.bodySmall
                            )
                            OutlinedTextField(
                                value = upstreamDraft,
                                onValueChange = onUpstreamChange,
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                label = { Text(stringResource(R.string.dns_server)) }
                            )
                            Button(onClick = onSaveUpstream) { Text(stringResource(R.string.save)) }
                        }
                    }

                    Card {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(R.string.blocklist), style = MaterialTheme.typography.titleMedium)
                            Text(
                                stringResource(R.string.downloaded_custom, downloaded, customCount),
                                style = MaterialTheme.typography.bodySmall
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = onUpdateLists, enabled = !updating) {
                                    Text(if (updating) stringResource(R.string.updating) else stringResource(R.string.update_lists))
                                }
                                TextButton(onClick = onClearRules) { Text(stringResource(R.string.clear_custom)) }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = onOpenSources) {
                                    Text(stringResource(R.string.sources_count, sourceCount))
                                }
                                TextButton(onClick = onOpenApps) {
                                    Text(stringResource(R.string.excluded_apps_count, appCount))
                                }
                            }
                            if (rules.isEmpty()) {
                                Text(stringResource(R.string.no_custom_rules), style = MaterialTheme.typography.bodySmall)
                            } else {
                                rules.forEach { (d, allow) ->
                                    val label = if (allow) stringResource(R.string.allow_domain, d)
                                    else stringResource(R.string.block_domain, d)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(label, modifier = Modifier.weight(1f))
                                        TextButton(onClick = { onRemoveRule(d, allow) }) {
                                            Text(stringResource(R.string.delete))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Card {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(R.string.add_rule), style = MaterialTheme.typography.titleMedium)
                            OutlinedTextField(
                                value = domain,
                                onValueChange = onDomainChange,
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                label = {
                                    Text(if (isAllow) stringResource(R.string.allowed_domain) else stringResource(R.string.blocked_domain))
                                },
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { onAddRule() })
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(onClick = onAddRule) {
                                    Text(if (isAllow) stringResource(R.string.allow) else stringResource(R.string.block))
                                }
                                TextButton(onClick = { onAllowToggle(!isAllow) }) {
                                    Text(if (isAllow) stringResource(R.string.blocking_mode) else stringResource(R.string.allow_mode))
                                }
                            }
                        }
                    }
                }
                if (message != null) {
                    Text(message, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(
    lang: String,
    themeMode: String,
    onSetLanguage: (String) -> Unit,
    onSetTheme: (String) -> Unit
) {
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.language), style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = lang == "en",
                    onClick = { onSetLanguage("en") },
                    label = { Text(stringResource(R.string.english)) }
                )
                FilterChip(
                    selected = lang == "ar",
                    onClick = { onSetLanguage("ar") },
                    label = { Text(stringResource(R.string.arabic)) }
                )
            }
            Text(stringResource(R.string.theme), style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = themeMode == "system",
                    onClick = { onSetTheme("system") },
                    label = { Text(stringResource(R.string.system)) }
                )
                FilterChip(
                    selected = themeMode == "light",
                    onClick = { onSetTheme("light") },
                    label = { Text(stringResource(R.string.light)) }
                )
                FilterChip(
                    selected = themeMode == "dark",
                    onClick = { onSetTheme("dark") },
                    label = { Text(stringResource(R.string.dark)) }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SourcesScreen(
    sources: List<SourceStore.Source>,
    updating: Boolean,
    newSource: String,
    onNewSourceChange: (String) -> Unit,
    onToggle: (SourceStore.Source) -> Unit,
    onRemove: (SourceStore.Source) -> Unit,
    onAdd: () -> Unit,
    onUpdate: () -> Unit,
    onBack: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.blocklist_sources)) },
                navigationIcon = { TextButton(onClick = onBack) { Text(stringResource(R.string.back)) } }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                stringResource(R.string.sources_desc),
                style = MaterialTheme.typography.bodySmall
            )
            sources.forEach { s ->
                Card {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp, end = 8.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = s.enabled, onCheckedChange = { onToggle(s) })
                        Column(Modifier.weight(1f)) {
                            Text(s.name, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                s.url,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!s.builtin) {
                            TextButton(onClick = { onRemove(s) }) { Text(stringResource(R.string.remove)) }
                        }
                    }
                }
            }
            Text(stringResource(R.string.add_a_source), style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = newSource,
                onValueChange = onNewSourceChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(stringResource(R.string.url_to_hosts)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onAdd() })
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onAdd, enabled = !updating) { Text(stringResource(R.string.add_source)) }
                TextButton(onClick = onUpdate, enabled = !updating) {
                    Text(if (updating) stringResource(R.string.updating) else stringResource(R.string.update_lists))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppsScreen(
    apps: List<AppInfo>,
    loading: Boolean,
    query: String,
    excluded: Set<String>,
    onQueryChange: (String) -> Unit,
    onToggle: (String) -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit
) {
    val filtered = remember(apps, query) {
        if (query.isBlank()) apps
        else apps.filter {
            it.label.contains(query, ignoreCase = true) || it.packageName.contains(query, ignoreCase = true)
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.excluded_apps)) },
                navigationIcon = { TextButton(onClick = onBack) { Text(stringResource(R.string.back)) } },
                actions = { TextButton(onClick = onClear) { Text(stringResource(R.string.clear)) } }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                stringResource(R.string.excluded_desc, excluded.size),
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(stringResource(R.string.search_apps)) }
            )
            if (loading) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else if (filtered.isEmpty()) {
                Text(stringResource(R.string.no_apps_found), style = MaterialTheme.typography.bodySmall)
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(filtered, key = { it.packageName }) { app ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = app.packageName in excluded,
                                onCheckedChange = { onToggle(app.packageName) }
                            )
                            Column(Modifier.weight(1f)) {
                                Text(app.label, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    app.packageName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}
