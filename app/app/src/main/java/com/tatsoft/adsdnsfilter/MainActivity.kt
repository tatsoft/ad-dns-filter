package com.tatsoft.adsdnsfilter

import android.content.Intent
import android.net.VpnService
import android.os.Bundle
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val HOSTS_LISTS = listOf(
    "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts"
)

private const val SCREEN_MAIN = "main"
private const val SCREEN_SETTINGS = "settings"

class MainActivity : ComponentActivity() {

    private val prefs by lazy { getSharedPreferences("filter", MODE_PRIVATE) }
    private val message = mutableStateOf<String?>(null)
    private val status = mutableStateOf("")
    private val awaitingConsent = mutableStateOf(false)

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

            LaunchedEffect(Unit) {
                while (true) {
                    refresh()
                    delay(1000)
                }
            }

            LaunchedEffect(Unit) {
                val r = Blocklist.loadFromHosts(HOSTS_LISTS)
                message.value = r.error ?: "${r.entries} blocklist entries loaded"
                refresh()
            }

            Dashboard(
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
                onUpdateLists = {
                    updating.value = true
                    message.value = null
                    scope.launch {
                        val r = Blocklist.loadFromHosts(HOSTS_LISTS)
                        updating.value = false
                        message.value = r.error ?: "${r.entries} blocklist entries"
                        refresh()
                    }
                },
                onOpenSettings = { screen.value = SCREEN_SETTINGS },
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

    private fun startFilter() {
        startForegroundService(
            Intent(this, FilterVpnService::class.java).setAction(FilterVpnService.ACTION_START)
        )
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
    onToggleVpn: () -> Unit,
    onUpdateLists: () -> Unit,
    onOpenSettings: () -> Unit,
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
