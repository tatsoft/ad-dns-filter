package com.tatsoft.adsdnsfilter

import androidx.compose.animation.AnimatedVisibility
import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
fun OnboardingScreen(onStart: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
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
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.onboarding_text),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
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
                Text(
                    "$number",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
fun HomeScreen(app: AppController, onToggleVpn: () -> Unit) {
    LaunchedEffect(Unit) {
        app.loadLogs()
        while (true) {
            delay(5000)
            app.loadLogs()
        }
    }
    val recent = app.logs.value.takeLast(5).reversed()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { AppMessage(app) }
        item { StatusHero(app, onToggleVpn) }
        if (app.totalEntries.value == 0) {
            item { EmptyStateCard(app) { app.updateLists() } }
        } else {
            item { BlocklistCard(app) { app.updateLists() } }
            item { StatsGrid(app) }
        }
        item { RecentBlocksCard(app, recent) { app.screen = SCREEN_LOGS } }
        item { Spacer(Modifier.height(4.dp)) }
    }
}

@Composable
private fun StatusHero(app: AppController, onToggleVpn: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val status = app.status.value
    val running = app.running.value
    val failed = status == "failed"
    val dotColor = when {
        running -> MaterialTheme.colorScheme.primary
        failed -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.outline
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).background(dotColor, CircleShape))
                Spacer(Modifier.width(10.dp))
                Text(
                    statusLabel(status),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                if (app.updating.value) {
                    Text(
                        stringResource(R.string.updating),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Text(
                if (app.statusDetail.value.isNotBlank()) app.statusDetail.value else stringResource(R.string.start_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onToggleVpn()
                },
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                Text(
                    if (running) stringResource(R.string.stop) else stringResource(R.string.start),
                    style = MaterialTheme.typography.titleMedium
                )
            }
            Text(
                if (running) stringResource(R.string.stop_hint) else stringResource(R.string.start_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth()
            )
            if (app.updating.value) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun BlocklistCard(app: AppController, onUpdate: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.blocklist),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                    Text(
                        app.totalEntries.value.toString(),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
            Text(
                stringResource(R.string.downloaded_custom, app.downloaded.value, app.customCount.value),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                stringResource(R.string.last_updated) + ": " + app.formatTime(app.lastUpdate.value),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onUpdate,
                    enabled = !app.updating.value,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (app.updating.value) stringResource(R.string.updating) else stringResource(R.string.update_lists))
                }
                TextButton(onClick = { app.screen = SCREEN_LOGS }) {
                    Text(stringResource(R.string.view_log))
                }
            }
            app.lastError.value?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun StatsGrid(app: AppController) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatBox(
                Modifier.weight(1f),
                stringResource(R.string.blocked),
                app.blocked.value.toString(),
                MaterialTheme.colorScheme.error
            )
            Spacer(Modifier.width(8.dp))
            StatBox(
                Modifier.weight(1f),
                stringResource(R.string.allowed),
                app.allowed.value.toString(),
                MaterialTheme.colorScheme.primary
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatBox(
                Modifier.weight(1f),
                stringResource(R.string.blocklist_entries),
                app.totalEntries.value.toString(),
                MaterialTheme.colorScheme.secondary
            )
            Spacer(Modifier.width(8.dp))
            StatBox(
                Modifier.weight(1f),
                stringResource(R.string.sources),
                app.sources.value.count { it.enabled }.toString(),
                MaterialTheme.colorScheme.tertiary
            )
        }
    }
}

@Composable
private fun RecentBlocksCard(
    app: AppController,
    recent: List<BlockedLog>,
    onOpenLogs: () -> Unit
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.recent_blocks),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onOpenLogs) { Text(stringResource(R.string.view_log)) }
            }
            if (recent.isEmpty()) {
                Text(
                    stringResource(R.string.no_recent_blocks),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                recent.forEach { log ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.size(8.dp).background(MaterialTheme.colorScheme.error, CircleShape)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                log.domain,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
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
    }
}

@Composable
private fun StatBox(
    modifier: Modifier = Modifier,
    label: String,
    value: String,
    accent: Color
) {
    Card(modifier) {
        Column {
            Box(Modifier.fillMaxWidth().height(4.dp).background(accent))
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
}

@Composable
fun ListsScreen(app: AppController, onOpenLogs: () -> Unit) {
    var ruleFilter by remember { mutableStateOf("all") }
    var ruleQuery by remember { mutableStateOf("") }
    val rules = app.rules.value
    val filteredRules = remember(rules, ruleFilter, ruleQuery) {
        val q = ruleQuery.trim()
        rules.filter { (d, allow) ->
            val matchFilter = when (ruleFilter) {
                "block" -> !allow
                "allow" -> allow
                else -> true
            }
            matchFilter && (q.isEmpty() || d.contains(q, ignoreCase = true))
        }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { AppMessage(app) }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.blocklist),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                            Text(
                                app.totalEntries.value.toString(),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Text(
                        stringResource(R.string.downloaded_custom, app.downloaded.value, app.customCount.value),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        stringResource(R.string.last_updated) + ": " + app.formatTime(app.lastUpdate.value),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { app.updateLists() },
                            enabled = !app.updating.value,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (app.updating.value) stringResource(R.string.updating) else stringResource(R.string.update_lists))
                        }
                        TextButton(onClick = onOpenLogs) { Text(stringResource(R.string.view_log)) }
                    }
                    app.lastError.value?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.custom_rules),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        if (rules.isNotEmpty()) {
                            TextButton(onClick = { app.clearRules() }) {
                                Text(stringResource(R.string.clear_all))
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = ruleFilter == "all",
                            onClick = { ruleFilter = "all" },
                            label = { Text(stringResource(R.string.filter_all)) }
                        )
                        FilterChip(
                            selected = ruleFilter == "block",
                            onClick = { ruleFilter = "block" },
                            label = { Text(stringResource(R.string.filter_blocked)) }
                        )
                        FilterChip(
                            selected = ruleFilter == "allow",
                            onClick = { ruleFilter = "allow" },
                            label = { Text(stringResource(R.string.filter_allowed)) }
                        )
                    }
                    OutlinedTextField(
                        value = ruleQuery,
                        onValueChange = { ruleQuery = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(stringResource(R.string.search_rules)) }
                    )
                    if (filteredRules.isEmpty()) {
                        Text(
                            if (rules.isEmpty()) stringResource(R.string.no_custom_rules)
                            else stringResource(R.string.no_rules_match),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        filteredRules.forEach { (d, allow) ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    Modifier.size(8.dp).background(
                                        if (allow) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.error,
                                        CircleShape
                                    )
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (allow) stringResource(R.string.allow_domain, d)
                                    else stringResource(R.string.block_domain, d),
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                TextButton(onClick = { app.removeRule(d, allow) }) {
                                    Text(stringResource(R.string.delete))
                                }
                            }
                        }
                    }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.add_rule), style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = app.domain.value,
                        onValueChange = { app.domain.value = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = {
                            Text(
                                if (app.isAllow.value) stringResource(R.string.allowed_domain)
                                else stringResource(R.string.blocked_domain)
                            )
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { app.addRule() })
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilterChip(
                            selected = app.isAllow.value,
                            onClick = { app.isAllow.value = true },
                            label = { Text(stringResource(R.string.allow)) }
                        )
                        FilterChip(
                            selected = !app.isAllow.value,
                            onClick = { app.isAllow.value = false },
                            label = { Text(stringResource(R.string.block)) }
                        )
                        Button(
                            onClick = { app.addRule() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (app.isAllow.value) stringResource(R.string.allow) else stringResource(R.string.block))
                        }
                    }
                    Text(
                        stringResource(R.string.add_rule_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.upstream_dns), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.upstream_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = app.upstreamDraft.value,
                        onValueChange = { app.upstreamDraft.value = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(stringResource(R.string.dns_server)) }
                    )
                    Button(
                        onClick = { app.saveUpstream() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.save))
                    }
                }
            }
        }
    }
}

@Composable
fun SourcesScreen(app: AppController) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { AppMessage(app) }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.blocklist_sources),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "${app.sources.value.count { it.enabled }}/${app.sources.value.size}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        stringResource(R.string.sources_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        stringResource(R.string.last_updated) + ": " + app.formatTime(app.lastUpdate.value),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = { app.updateLists() },
                        enabled = !app.updating.value,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (app.updating.value) stringResource(R.string.updating) else stringResource(R.string.update_lists))
                    }
                }
            }
        }
        item {
            if (app.sources.value.none { it.enabled }) {
                Card(Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(R.string.safe_mode),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }
        items(app.sources.value, key = { it.url }) { s ->
            Card(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp, end = 8.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Switch(checked = s.enabled, onCheckedChange = { app.setSourceEnabled(s) })
                    Column(Modifier.weight(1f)) {
                        Text(s.name, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            s.url,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            if (s.enabled) stringResource(R.string.enabled) else stringResource(R.string.disabled),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (s.enabled) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!s.builtin) {
                        IconButton(onClick = { app.removeSource(s) }) {
                            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.remove))
                        }
                    }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.add_a_source), style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = app.newSource.value,
                        onValueChange = { app.newSource.value = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(stringResource(R.string.url_to_hosts)) }
                    )
                    Text(
                        stringResource(R.string.add_source_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = { app.addSource() },
                        enabled = !app.updating.value,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.add_source))
                    }
                }
            }
        }
    }
}

@Composable
fun AppsScreen(app: AppController) {
    LaunchedEffect(Unit) {
        if (app.installedApps.value.isEmpty() && !app.appsLoading.value) app.loadApps()
    }
    var onlyExcluded by remember { mutableStateOf(false) }
    val filtered = remember(app.installedApps.value, app.appQuery.value, onlyExcluded, app.excludedApps.value) {
        val q = app.appQuery.value.trim()
        app.installedApps.value.filter { item ->
            val matchQ = q.isEmpty() || item.label.contains(q, ignoreCase = true) ||
                item.packageName.contains(q, ignoreCase = true)
            val matchExcl = !onlyExcluded || item.packageName in app.excludedApps.value
            matchQ && matchExcl
        }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item { AppMessage(app) }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.excluded_desc, app.excludedApps.value.size),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.apps_count, app.installedApps.value.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = { app.clearExcluded() },
                            enabled = app.excludedApps.value.isNotEmpty()
                        ) {
                            Text(stringResource(R.string.clear))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !onlyExcluded,
                            onClick = { onlyExcluded = false },
                            label = { Text(stringResource(R.string.all_apps)) }
                        )
                        FilterChip(
                            selected = onlyExcluded,
                            onClick = { onlyExcluded = true },
                            label = { Text(stringResource(R.string.excluded_only, app.excludedApps.value.size)) }
                        )
                    }
                    OutlinedTextField(
                        value = app.appQuery.value,
                        onValueChange = { app.appQuery.value = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(stringResource(R.string.search_apps)) }
                    )
                }
            }
        }
        if (app.appsLoading.value) {
            item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        } else if (filtered.isEmpty()) {
            item {
                Text(
                    if (onlyExcluded) stringResource(R.string.no_excluded_apps)
                    else stringResource(R.string.no_apps_found),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            items(filtered, key = { it.packageName }) { item ->
                Card(Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp, end = 8.dp, bottom = 4.dp),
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
    val context = app.activity
    val version = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "0.0.0"
    }
    val configuration = LocalConfiguration.current
    val isDark = (configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES
    val logo = if (isDark) R.drawable.halo_logo_light else R.drawable.halo_logo
    LaunchedEffect(Unit) {
        app.loadLogs()
        while (true) {
            delay(5000)
            app.loadLogs()
        }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { AppMessage(app) }
        item {
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(R.drawable.ic_tile),
                        contentDescription = null,
                        modifier = Modifier.size(52.dp),
                        tint = Color.Unspecified
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            stringResource(R.string.app_tagline),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        item {
            SectionCard(stringResource(R.string.settings_appearance)) {
                SettingBlock(
                    stringResource(R.string.language),
                    stringResource(R.string.language_hint)
                ) {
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
                SettingBlock(
                    stringResource(R.string.theme),
                    stringResource(R.string.theme_hint)
                ) {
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
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(R.string.dynamic_colors), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            stringResource(R.string.dynamic_colors_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = app.dynamicColors.value, onCheckedChange = { app.setDynamicColors(it) })
                }
            }
        }
        item {
            SectionCard(stringResource(R.string.settings_data)) {
                SettingRow(
                    stringResource(R.string.update_lists),
                    stringResource(R.string.last_updated) + ": " + app.formatTime(app.lastUpdate.value)
                ) {
                    Button(
                        onClick = { app.updateLists() },
                        enabled = !app.updating.value,
                        contentPadding = PaddingValues(horizontal = 12.dp)
                    ) {
                        Text(if (app.updating.value) stringResource(R.string.updating) else stringResource(R.string.update))
                    }
                }
                SettingRow(
                    stringResource(R.string.statistics),
                    stringResource(R.string.blocked_counts, app.blocked.value, app.allowed.value)
                ) {
                    TextButton(onClick = { app.resetStats() }) { Text(stringResource(R.string.reset)) }
                }
                SettingRow(
                    stringResource(R.string.logs),
                    stringResource(R.string.log_entries, app.logs.value.size)
                ) {
                    TextButton(onClick = { app.screen = SCREEN_LOGS }) { Text(stringResource(R.string.view)) }
                }
                SettingRow(
                    stringResource(R.string.clear_log),
                    stringResource(R.string.clear_log_summary)
                ) {
                    TextButton(onClick = { app.clearLogs() }) { Text(stringResource(R.string.clear)) }
                }
                SettingRow(
                    stringResource(R.string.blocklist_sources),
                    stringResource(
                        R.string.sources_summary,
                        app.sources.value.count { it.enabled },
                        app.sources.value.size
                    )
                ) {
                    TextButton(onClick = { app.screen = SCREEN_SOURCES }) { Text(stringResource(R.string.manage)) }
                }
                SettingRow(
                    stringResource(R.string.excluded_apps),
                    stringResource(R.string.excluded_summary, app.excludedApps.value.size)
                ) {
                    TextButton(onClick = { app.screen = SCREEN_APPS }) { Text(stringResource(R.string.manage)) }
                }
            }
        }
        item {
            SectionCard(stringResource(R.string.settings_about)) {
                Image(
                    painter = painterResource(logo),
                    contentDescription = stringResource(R.string.about_logo),
                    modifier = Modifier.fillMaxWidth().height(120.dp),
                    contentScale = ContentScale.Fit
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    stringResource(R.string.about_owner),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    stringResource(R.string.about_company),
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    stringResource(R.string.about_company_legal),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier.fillMaxWidth().height(1.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                )
                Spacer(Modifier.height(8.dp))
                InfoRow(stringResource(R.string.about_label_email), stringResource(R.string.about_email))
                InfoRow(stringResource(R.string.about_label_phone), stringResource(R.string.about_phone))
                InfoRow(stringResource(R.string.about_label_location), stringResource(R.string.about_location))
                InfoRow(stringResource(R.string.about_label_vat), stringResource(R.string.about_vat))
                InfoRow(stringResource(R.string.about_label_cr), stringResource(R.string.about_cr))
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier.fillMaxWidth().height(1.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.app_version) + ": " + version,
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    stringResource(R.string.app_description),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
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
    val visible = remember(filtered) { filtered.reversed() }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item { AppMessage(app) }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.logs),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        if (app.logQuery.value.isBlank()) stringResource(R.string.log_entries, app.logs.value.size)
                        else stringResource(R.string.log_filtered, filtered.size, app.logs.value.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = { app.clearLogs() }) { Text(stringResource(R.string.clear_log)) }
            }
        }
        item {
            OutlinedTextField(
                value = app.logQuery.value,
                onValueChange = { app.logQuery.value = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(stringResource(R.string.search_logs)) }
            )
        }
        if (visible.isEmpty()) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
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
                            stringResource(R.string.no_logs),
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            stringResource(R.string.no_logs_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            itemsIndexed(visible) { _, log ->
                Card(Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp, end = 8.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier.size(8.dp).background(MaterialTheme.colorScheme.error, CircleShape)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                log.domain,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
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
private fun AppMessage(app: AppController) {
    AnimatedVisibility(visible = app.message.value != null) {
        app.message.value?.let { MessageBanner(it) }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun SettingBlock(title: String, summary: String, control: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.bodyMedium)
        Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        control()
    }
}

@Composable
private fun SettingRow(
    title: String,
    summary: String,
    trailing: @Composable () -> Unit
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing()
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.End
        )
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
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 3
                )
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
