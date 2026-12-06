package com.tatsoft.adsdnsfilter

import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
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

data class AppInfo(val label: String, val packageName: String)

class MainActivity : ComponentActivity() {

    private val prefs by lazy { getSharedPreferences("filter", MODE_PRIVATE) }
    private val message = mutableStateOf<String?>(null)
    private val status = mutableStateOf("")
    private val awaitingConsent = mutableStateOf(false)
    private val restartHandler = Handler(Looper.getMainLooper())
    private var restartRunnable: Runnable? = null

    private val launcher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        awaitingConsent.value = false
        if (result.resultCode == RESULT_OK) {
            status.value = "Starting…"
            startFilter()
        } else {
            status.value = "VPN permission was denied"
            message.value = "VPN permission was denied"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Blocklist.init(this)
        setContent {
            val screen = remember { mutableStateOf(SCREEN_MAIN) }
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
            val sources = remember { mutableStateOf(SourceStore.load(this)) }
            val newSource = remember { mutableStateOf("") }
            val excludedApps = remember { mutableStateOf(loadExcluded()) }
            val installedApps = remember { mutableStateOf<List<AppInfo>>(emptyList()) }
            val appsLoading = remember { mutableStateOf(false) }
            val appQuery = remember { mutableStateOf("") }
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
                    status.value = prefs.getString("status", "") ?: ""
                }
            }

            fun updateLists() {
                updating.value = true
                message.value = null
                scope.launch {
                    val r = Blocklist.loadFromHosts(SourceStore.enabledUrls(sources.value))
                    updating.value = false
                    message.value = r.error ?: "${r.entries} blocklist entries"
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
                    message.value = "Enter a valid http(s) URL"
                    return
                }
                if (sources.value.any { it.url == url }) {
                    message.value = "That source is already listed"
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
                if (FilterVpnService.isRunning) restartVpn() else message.value = "Excluded apps updated"
            }

            fun clearExcluded() {
                excludedApps.value = emptySet()
                saveExcluded(emptySet())
                if (FilterVpnService.isRunning) restartVpn() else message.value = "Excluded apps cleared"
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
                    message = message.value,
                    sourceCount = sources.value.count { it.enabled },
                    appCount = excludedApps.value.size,
                    onToggleVpn = {
                        if (running.value) {
                            status.value = "Stopping…"
                            startService(Intent(this@MainActivity, FilterVpnService::class.java)
                                .setAction(FilterVpnService.ACTION_STOP))
                            refresh()
                        } else {
                            val consent = VpnService.prepare(this@MainActivity)
                            if (consent == null) {
                                status.value = "Starting…"
                                startFilter()
                            } else {
                                awaitingConsent.value = true
                                status.value = "Waiting for VPN permission…"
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
                            message.value = "Saved. Restart the VPN to apply."
                        } else {
                            message.value = "Enter a valid IPv4/IPv6 DNS server (e.g. 8.8.8.8)"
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
                            message.value = "Rule added: $d"
                        }
                    },
                    onRemoveRule = { d, allow ->
                        if (allow) Blocklist.removeAllowed(d) else Blocklist.removeBlocked(d)
                        refresh()
                        message.value = "Rule removed: $d"
                    },
                    onClearRules = {
                        Blocklist.clearCustom()
                        refresh()
                        message.value = "Custom rules cleared"
                    }
                )
            }
        }
    }

    private fun startFilter() {
        startForegroundService(
            Intent(this, FilterVpnService::class.java).setAction(FilterVpnService.ACTION_START)
        )
    }

    private fun restartVpn() {
        status.value = "Restarting…"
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
    message: String?,
    sourceCount: Int,
    appCount: Int,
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
    Scaffold(
        topBar = {
            if (screen == SCREEN_MAIN) {
                TopAppBar(
                    title = { Text("Ad DNS Filter") },
                    navigationIcon = {
                        TextButton(onClick = onUpdateLists) { Text(if (updating) "Updating…" else "Update") }
                    },
                    actions = {
                        TextButton(onClick = onOpenSettings) { Text("Settings") }
                    }
                )
            } else {
                TopAppBar(
                    title = { Text("Settings") },
                    navigationIcon = { TextButton(onClick = onBack) { Text("Back") } }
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
                    val isFailed = status.startsWith("Failed")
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
                    val pillText = when {
                        running -> "Running"
                        status.startsWith("Failed") -> "Failed"
                        status.startsWith("Waiting") -> "Waiting"
                        status.startsWith("Starting") || status.startsWith("Stopping") -> status
                        else -> "Stopped"
                    }
                    Surface(shape = CircleShape, color = pillColor) {
                        Text(
                            pillText,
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
                            if (running) "Stop" else "Start",
                            style = MaterialTheme.typography.titleLarge
                        )
                    }

                    Text(
                        if (running) "Tap Stop to disable filtering" else "Tap Start to block ads locally",
                        style = MaterialTheme.typography.bodyMedium
                    )

                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Statistics", style = MaterialTheme.typography.titleSmall)
                            StatRow("Blocked", blocked.toString())
                            StatRow("Allowed", allowed.toString())
                            StatRow("Blocklist entries", totalEntries.toString())
                            Text(
                                status.ifBlank { "Tap Start to begin" },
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
                    Card {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Upstream DNS", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Queries that are not blocked are forwarded here. Restart the VPN to apply.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            OutlinedTextField(
                                value = upstreamDraft,
                                onValueChange = onUpstreamChange,
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                label = { Text("DNS server") }
                            )
                            Button(onClick = onSaveUpstream) { Text("Save") }
                        }
                    }

                    Card {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Blocklist", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Downloaded: $downloaded    Custom rules: $customCount",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = onUpdateLists, enabled = !updating) {
                                    Text(if (updating) "Updating…" else "Update lists")
                                }
                                TextButton(onClick = onClearRules) { Text("Clear custom") }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = onOpenSources) { Text("Sources ($sourceCount)") }
                                TextButton(onClick = onOpenApps) { Text("Excluded apps ($appCount)") }
                            }
                            if (rules.isEmpty()) {
                                Text("No custom rules", style = MaterialTheme.typography.bodySmall)
                            } else {
                                rules.forEach { (d, allow) ->
                                    val label = if (allow) "allow $d" else "block $d"
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(label, modifier = Modifier.weight(1f))
                                        TextButton(onClick = { onRemoveRule(d, allow) }) { Text("Delete") }
                                    }
                                }
                            }
                        }
                    }

                    Card {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Add rule", style = MaterialTheme.typography.titleMedium)
                            OutlinedTextField(
                                value = domain,
                                onValueChange = onDomainChange,
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                label = { Text(if (isAllow) "Allowed domain" else "Blocked domain") },
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { onAddRule() })
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(onClick = onAddRule) { Text(if (isAllow) "Allow" else "Block") }
                                TextButton(onClick = { onAllowToggle(!isAllow) }) {
                                    Text(if (isAllow) "Blocking mode" else "Allow mode")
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
                title = { Text("Blocklist sources") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "Each source is a hosts list. Enabled sources are downloaded when the list updates and when the app starts.",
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
                            TextButton(onClick = { onRemove(s) }) { Text("Remove") }
                        }
                    }
                }
            }
            Text("Add a source", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = newSource,
                onValueChange = onNewSourceChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("URL to a hosts list") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onAdd() })
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onAdd, enabled = !updating) { Text("Add source") }
                TextButton(onClick = onUpdate, enabled = !updating) {
                    Text(if (updating) "Updating…" else "Update lists")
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
                title = { Text("Excluded apps") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
                actions = { TextButton(onClick = onClear) { Text("Clear") } }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "${excluded.size} apps excluded. The VPN restarts to apply changes.",
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Search apps") }
            )
            if (loading) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else if (filtered.isEmpty()) {
                Text("No apps found", style = MaterialTheme.typography.bodySmall)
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
