package com.shayor.meridian

import android.app.UiModeManager
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.shayor.meridian.data.ThemeMode
import com.shayor.meridian.ui.Page
import com.shayor.meridian.ui.Shell
import com.shayor.meridian.ui.kit.Clock
import com.shayor.meridian.ui.kit.Tone

class MainActivity : ComponentActivity() {
    private val model: AppModel by viewModels()
    private val app get() = application as MeridianApp

    override fun onCreate(savedInstanceState: Bundle?) {
        applyTheme(app.prefs.now.theme, resources.configuration)
        super.onCreate(savedInstanceState)
        setContent { Shell(model) { applyTheme(it, resources.configuration) } }
        if (savedInstanceState == null) openFrom(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openFrom(intent)
    }

    override fun onStart() {
        super.onStart()
        Clock.now = System.currentTimeMillis()
        app.alerts.visible = true
        app.repository.wire.hold("app")
        model.returned()
        app.updater.shown()
    }

    override fun onStop() {
        app.alerts.visible = false
        app.updater.hidden()
        app.repository.wire.release("app")
        super.onStop()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyTheme(app.prefs.now.theme, newConfig)
    }

    private fun applyTheme(theme: ThemeMode, config: Configuration) {
        Tone.dark = theme.isDark(systemDark(config))
        val bars = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { Tone.dark }
        enableEdgeToEdge(bars, bars)
        // Told to the system too, so the launch screen has the right colour the next time.
        if (Build.VERSION.SDK_INT >= 31) getSystemService(UiModeManager::class.java).setApplicationNightMode(
            when (theme) {
                ThemeMode.Light -> UiModeManager.MODE_NIGHT_NO
                ThemeMode.Dark -> UiModeManager.MODE_NIGHT_YES
                ThemeMode.Auto -> UiModeManager.MODE_NIGHT_AUTO
            },
        )
    }

    private fun systemDark(config: Configuration) = config.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    private fun openFrom(intent: Intent) {
        val id = intent.getLongExtra(STORY, 0)
        if (id != 0L) model.openById(id)
        intent.removeExtra(STORY)
        intent.getLongArrayExtra(BRIEFING)?.let { model.navigator.open(Page.Briefing(it.toList())) }
        intent.removeExtra(BRIEFING)
    }

    companion object {
        const val STORY = "story"
        /** The stories of a morning briefing, in order. */
        const val BRIEFING = "briefing"
    }
}
