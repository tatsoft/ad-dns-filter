package com.tatsoft.adsdnsfilter

import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
fun OnboardingScreen(onStart: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_tile),
            contentDescription = null,
            modifier = Modifier.size(110.dp),
            tint = Color.Unspecified
        )
        Spacer(Modifier.height(16.dp))
        Text(
            stringResource(R.string.onboarding_title),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.onboarding_text),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        StepRow(1, stringResource(R.string.onboarding_step1))
        StepRow(2, stringResource(R.string.onboarding_step2))
        StepRow(3, stringResource(R.string.onboarding_step3))
        Spacer(Modifier.height(24.dp))
        Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.onboarding_start))
        }
    }
}

@Composable
private fun StepRow(number: Int, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(32.dp)
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("$number", style = MaterialTheme.typography.labelLarge)
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(text, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun HomeScreen(app: AppController, onToggleVpn: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        app.message.value?.let { MessageBanner(it) }
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
        ) {
            val status = app.status.value
            val pillText = statusLabel(status)
            val pillColor = when {
                app.running.value -> MaterialTheme.colorScheme.primaryContainer
                status == "failed" -> MaterialTheme.colorScheme.errorContainer
                else -> MaterialTheme.colorScheme.surfaceVariant
            }
            val onPill = when {
                app.running.value -> MaterialTheme.colorScheme.onPrimaryContainer
                status == "failed" -> MaterialTheme.colorScheme.onErrorContainer
                else -> MaterialTheme.colorScheme.onSurfaceVariant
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
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onToggleVpn()
                },
                modifier = Modifier.size(180.dp),
                shape = CircleShape
            ) {
                Text(
                    if (app.running.value) stringResource(R.string.stop) else stringResource(R.string.start),
                    style = MaterialTheme.typography.titleLarge
                )
            }
            Text(
                if (app.running.value) stringResource(R.string.stop_hint) else stringResource(R.string.start_hint),
                style = MaterialTheme.typography.bodyMedium
            )
            if (app.updating.value) LinearProgressIndicator(Modifier.fillMaxWidth())
            else Spacer(Modifier.height(1.dp))
        }
        if (app.totalEntries.value == 0) {
            EmptyStateCard(app) { app.updateLists() }
        } else {
            StatsGrid(app)
            Text(
                stringResource(R.string.last_updated) + ": " + app.formatTime(app.lastUpdate.value),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
        }
    }
}

@Composable
fun ListsScreen(app: AppController, onOpenLogs: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        app.message.value?.let { MessageBanner(it) }
        SectionCard(stringResource(R.string.upstream_dns)) {
            Text(stringResource(R.string.upstream_desc), style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(
                value = app.upstreamDraft.value,
                onValueChange = { app.upstreamDraft.value = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(stringResource(R.string.dns_server)) }
            )
            Button(onClick = { app.saveUpstream() }) { Text(stringResource(R.string.save)) }
        }
        SectionCard(stringResource(R.string.blocklist)) {
            Text(
                stringResource(R.string.downloaded_custom, app.downloaded.value, app.customCount.value),
                style = MaterialTheme.typography.bodySmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { app.updateLists() }, enabled = !app.updating.value) {
                    Text(if (app.updating.value) stringResource(R.string.updating) else stringResource(R.string.update_lists))
                }
                TextButton(onClick = { app.clearRules() }) { Text(stringResource(R.string.clear_custom)) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onOpenLogs) { Text(stringResource(R.string.logs)) }
                TextButton(onClick = { app.resetStats() }) { Text(stringResource(R.string.reset_stats)) }
            }
        }
        SectionCard(stringResource(R.string.custom_rules)) {
            if (app.rules.value.isEmpty()) {
                Text(stringResource(R.string.no_custom_rules), style = MaterialTheme.typography.bodySmall)
            } else {
                app.rules.value.forEach { (d, allow) ->
                    val label = if (allow) stringResource(R.string.allow_domain, d)
                    else stringResource(R.string.block_domain, d)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(label, modifier = Modifier.weight(1f))
                        TextButton(onClick = { app.removeRule(d, allow) }) {
                            Text(stringResource(R.string.delete))
                        }
                    }
                }
            }
        }
        SectionCard(stringResource(R.string.add_rule)) {
            OutlinedTextField(
                value = app.domain.value,
                onValueChange = { app.domain.value = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = {
                    Text(if (app.isAllow.value) stringResource(R.string.allowed_domain) else stringResource(R.string.blocked_domain))
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { app.addRule() })
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { app.addRule() }) {
                    Text(if (app.isAllow.value) stringResource(R.string.allow) else stringResource(R.string.block))
                }
                TextButton(onClick = { app.isAllow.value = !app.isAllow.value }) {
                    Text(if (app.isAllow.value) stringResource(R.string.blocking_mode) else stringResource(R.string.allow_mode))
                }
            }
        }
    }
}

@Composable
fun SourcesScreen(app: AppController) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        app.message.value?.let { MessageBanner(it) }
        Text(stringResource(R.string.sources_desc), style = MaterialTheme.typography.bodySmall)
        app.sources.value.forEach { s ->
            Card {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp, end = 8.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = s.enabled, onCheckedChange = { app.setSourceEnabled(s) })
                    Column(Modifier.weight(1f)) {
                        Text(s.name, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            s.url,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!s.builtin) {
                        TextButton(onClick = { app.removeSource(s) }) { Text(stringResource(R.string.remove)) }
                    }
                }
            }
        }
        Text(stringResource(R.string.add_a_source), style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = app.newSource.value,
            onValueChange = { app.newSource.value = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text(stringResource(R.string.url_to_hosts)) }
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { app.addSource() }, enabled = !app.updating.value) {
                Text(stringResource(R.string.add_source))
            }
            TextButton(onClick = { app.updateLists() }, enabled = !app.updating.value) {
                Text(if (app.updating.value) stringResource(R.string.updating) else stringResource(R.string.update_lists))
            }
        }
    }
}

@Composable
fun AppsScreen(app: AppController) {
    LaunchedEffect(Unit) {
        if (app.installedApps.value.isEmpty() && !app.appsLoading.value) app.loadApps()
    }
    val filtered = remember(app.installedApps.value, app.appQuery.value) {
        val q = app.appQuery.value
        if (q.isBlank()) app.installedApps.value
        else app.installedApps.value.filter {
            it.label.contains(q, ignoreCase = true) || it.packageName.contains(q, ignoreCase = true)
        }
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        app.message.value?.let { MessageBanner(it) }
        Text(
            stringResource(R.string.excluded_desc, app.excludedApps.value.size),
            style = MaterialTheme.typography.bodySmall
        )
        OutlinedTextField(
            value = app.appQuery.value,
            onValueChange = { app.appQuery.value = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text(stringResource(R.string.search_apps)) }
        )
        if (app.appsLoading.value) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        } else if (filtered.isEmpty()) {
            Text(stringResource(R.string.no_apps_found), style = MaterialTheme.typography.bodySmall)
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(filtered, key = { it.packageName }) { item ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = item.packageName in app.excludedApps.value,
                            onCheckedChange = { app.toggleApp(item.packageName) }
                        )
                        Column(Modifier.weight(1f)) {
                            Text(item.label, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                item.packageName,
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

@Composable
fun SettingsScreen(app: AppController) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionCard(stringResource(R.string.language)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = app.lang.value == "en",
                    onClick = { app.setLanguage("en") },
                    label = { Text(stringResource(R.string.english)) }
                )
                FilterChip(
                    selected = app.lang.value == "ar",
                    onClick = { app.setLanguage("ar") },
                    label = { Text(stringResource(R.string.arabic)) }
                )
            }
        }
        SectionCard(stringResource(R.string.theme)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = app.themeMode.value == "system",
                    onClick = { app.setTheme("system") },
                    label = { Text(stringResource(R.string.system)) }
                )
                FilterChip(
                    selected = app.themeMode.value == "light",
                    onClick = { app.setTheme("light") },
                    label = { Text(stringResource(R.string.light)) }
                )
                FilterChip(
                    selected = app.themeMode.value == "dark",
                    onClick = { app.setTheme("dark") },
                    label = { Text(stringResource(R.string.dark)) }
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.dynamic_colors),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium
                )
                Switch(checked = app.dynamicColors.value, onCheckedChange = { app.setDynamicColors(it) })
            }
        }
    }
}

@Composable
fun LogsScreen(app: AppController) {
    LaunchedEffect(Unit) {
        app.loadLogs()
        while (true) {
            delay(1500)
            app.loadLogs()
        }
    }
    val filtered = remember(app.logs.value, app.logQuery.value) {
        val q = app.logQuery.value.trim()
        if (q.isEmpty()) app.logs.value
        else app.logs.value.filter { it.domain.contains(q, ignoreCase = true) }
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        app.message.value?.let { MessageBanner(it) }
        OutlinedTextField(
            value = app.logQuery.value,
            onValueChange = { app.logQuery.value = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text(stringResource(R.string.search_logs)) }
        )
        if (filtered.isEmpty()) {
            Text(
                stringResource(R.string.no_logs),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 16.dp)
            )
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                itemsIndexed(filtered) { _, log ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(log.domain, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                app.formatTime(log.time),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = { app.allowDomain(log.domain) }) {
                            Text(stringResource(R.string.allow))
                        }
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = { app.clearLogs() }) {
                Text(stringResource(R.string.clear_log))
            }
        }
    }
}

@Composable
fun BottomBar(app: AppController, onSelect: (String) -> Unit) {
    NavigationBar {
        val items = listOf(
            Triple(SCREEN_HOME, R.string.home, Icons.Filled.Home),
            Triple(SCREEN_LISTS, R.string.lists, Icons.Filled.List),
            Triple(SCREEN_SOURCES, R.string.sources, Icons.Filled.Star),
            Triple(SCREEN_APPS, R.string.apps, Icons.Filled.Person),
            Triple(SCREEN_SETTINGS, R.string.settings, Icons.Filled.Settings)
        )
        items.forEach { (screen, labelRes, icon) ->
            NavigationBarItem(
                selected = app.screen == screen,
                onClick = { onSelect(screen) },
                icon = { Icon(icon, contentDescription = null) },
                label = { Text(stringResource(labelRes)) }
            )
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun StatBox(modifier: Modifier = Modifier, label: String, value: String) {
    Card(modifier) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun StatsGrid(app: AppController) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatBox(Modifier.weight(1f), stringResource(R.string.blocked), app.blocked.value.toString())
            Spacer(Modifier.width(8.dp))
            StatBox(Modifier.weight(1f), stringResource(R.string.allowed), app.allowed.value.toString())
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatBox(Modifier.weight(1f), stringResource(R.string.blocklist_entries), app.totalEntries.value.toString())
            StatBox(Modifier.weight(1f), stringResource(R.string.sources), app.sources.value.count { it.enabled }.toString())
        }
    }
}

@Composable
private fun EmptyStateCard(app: AppController, onDownload: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                Icons.Filled.Refresh,
                contentDescription = null,
                modifier = Modifier.size(36.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                stringResource(R.string.no_lists_yet),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center
            )
            Text(
                stringResource(R.string.update_failed),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            app.lastError.value?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, maxLines = 3)
            }
            Button(onClick = onDownload, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.download_lists))
            }
        }
    }
}

@Composable
private fun MessageBanner(text: String) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Text(
            text,
            modifier = Modifier.padding(12.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
    }
}

@Composable
private fun statusLabel(code: String): String = when (code) {
    "running" -> stringResource(R.string.status_running)
    "starting" -> stringResource(R.string.status_starting)
    "stopping" -> stringResource(R.string.status_stopping)
    "waiting" -> stringResource(R.string.status_waiting)
    "failed" -> stringResource(R.string.status_failed)
    "stopped" -> stringResource(R.string.status_stopped)
    else -> if (code.isEmpty()) stringResource(R.string.status_stopped) else code
}
