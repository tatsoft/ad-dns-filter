package com.tatsoft.adsdnsfilter

import android.os.Build
import android.content.res.Configuration
import android.net.VpnService
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.core.os.LocaleListCompat
import androidx.core.view.WindowCompat
import com.tatsoft.adsdnsfilter.filter.Blocklist
import kotlinx.coroutines.delay

class MainActivity : AppCompatActivity() {

    private lateinit var app: AppController

    private val launcher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        app.awaitingConsent.value = false
        if (result.resultCode == RESULT_OK) {
            app.setStatus("starting")
            app.startFilter()
        } else {
            app.setStatus("failed", getString(R.string.vpn_denied))
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = AppController(this)
        applyPreferences()
        val darkMode = when (app.themeMode.value) {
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
            val dark = when (app.themeMode.value) {
                "dark" -> true
                "light" -> false
                else -> (configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                    Configuration.UI_MODE_NIGHT_YES
            }
            val useDynamic = app.dynamicColors.value && Build.VERSION.SDK_INT >= 31
            val colorScheme = when {
                useDynamic ->
                    if (dark) dynamicDarkColorScheme(this@MainActivity) else dynamicLightColorScheme(this@MainActivity)
                dark -> darkColorScheme()
                else -> lightColorScheme()
            }
            MaterialTheme(colorScheme = colorScheme) {
                LaunchedEffect(Unit) {
                    while (true) {
                        app.refresh()
                        delay(1000)
                    }
                }
                LaunchedEffect(Unit) { app.updateLists() }

                if (!app.onboarded.value) {
                    OnboardingScreen(onStart = {
                        app.markOnboarded()
                        toggleVpn()
                    })
                } else {
                    Scaffold(
                        topBar = {
                            TopAppBar(
                                title = { Text(stringResource(app.titleRes())) },
                                navigationIcon = {
                                    if (app.screen == SCREEN_LOGS) {
                                        IconButton(onClick = { app.screen = SCREEN_LISTS }) {
                                            Icon(
                                                Icons.Filled.ArrowBack,
                                                contentDescription = stringResource(R.string.back)
                                            )
                                        }
                                    }
                                },
                                actions = {
                                    when (app.screen) {
                                        SCREEN_HOME -> IconButton(
                                            onClick = { app.screen = SCREEN_SETTINGS }
                                        ) {
                                            Icon(
                                                Icons.Filled.Settings,
                                                contentDescription = stringResource(R.string.settings)
                                            )
                                        }
                                        SCREEN_LISTS -> IconButton(onClick = { app.updateLists() }) {
                                            Icon(
                                                Icons.Filled.Refresh,
                                                contentDescription = stringResource(R.string.update_lists)
                                            )
                                        }
                                        SCREEN_APPS -> IconButton(onClick = { app.clearExcluded() }) {
                                            Icon(
                                                Icons.Filled.Delete,
                                                contentDescription = stringResource(R.string.clear)
                                            )
                                        }
                                        SCREEN_LOGS -> IconButton(onClick = { app.clearLogs() }) {
                                            Icon(
                                                Icons.Filled.Delete,
                                                contentDescription = stringResource(R.string.clear_log)
                                            )
                                        }
                                        else -> {}
                                    }
                                }
                            )
                        },
                        bottomBar = {
                            if (app.isTab(app.screen)) {
                                BottomBar(app) { app.screen = it }
                            }
                        }
                    ) { padding ->
                        Column(Modifier.padding(padding)) {
                            when (app.screen) {
                                SCREEN_HOME -> HomeScreen(app, onToggleVpn = ::toggleVpn)
                                SCREEN_LISTS -> ListsScreen(app, onOpenLogs = { app.screen = SCREEN_LOGS })
                                SCREEN_SOURCES -> SourcesScreen(app)
                                SCREEN_APPS -> AppsScreen(app)
                                SCREEN_SETTINGS -> SettingsScreen(app)
                                SCREEN_LOGS -> LogsScreen(app)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun applyPreferences() {
        val tags = LocaleListCompat.forLanguageTags(if (app.lang.value == "ar") "ar" else "en")
        if (AppCompatDelegate.getApplicationLocales().toLanguageTags() != tags.toLanguageTags()) {
            AppCompatDelegate.setApplicationLocales(tags)
        }
        val mode = when (app.themeMode.value) {
            "dark" -> AppCompatDelegate.MODE_NIGHT_YES
            "light" -> AppCompatDelegate.MODE_NIGHT_NO
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
        if (AppCompatDelegate.getDefaultNightMode() != mode) {
            AppCompatDelegate.setDefaultNightMode(mode)
        }
    }

    private fun toggleVpn() {
        if (app.running.value) {
            app.setStatus("stopping")
            app.stopFilter()
            app.refresh()
        } else {
            val consent = VpnService.prepare(this)
            if (consent == null) {
                app.setStatus("starting")
                app.startFilter()
            } else {
                app.awaitingConsent.value = true
                app.setStatus("waiting", getString(R.string.waiting_vpn))
                launcher.launch(consent)
            }
        }
    }
}
