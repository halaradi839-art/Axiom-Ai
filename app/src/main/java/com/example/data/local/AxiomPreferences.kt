package com.example.data.local

import android.content.Context
import com.example.ui.theme.ThemeMode

interface AxiomPreferences {
    fun isTtsEnabled(): Boolean
    fun setTtsEnabled(enabled: Boolean)
    fun getThemeMode(): ThemeMode
    fun setThemeMode(mode: ThemeMode)
}

class SharedPrefsAxiomPreferences(context: Context) : AxiomPreferences {
    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    override fun isTtsEnabled(): Boolean = prefs.getBoolean(KEY_TTS_ENABLED, false)

    override fun setTtsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_TTS_ENABLED, enabled).apply()
    }

    override fun getThemeMode(): ThemeMode {
        val raw = prefs.getString(KEY_THEME_MODE, ThemeMode.DARK.name)
        return ThemeMode.entries.firstOrNull { it.name == raw } ?: ThemeMode.DARK
    }

    override fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
    }

    companion object {
        private const val PREFS_NAME = "axiom_preferences"
        private const val KEY_TTS_ENABLED = "tts_enabled"
        private const val KEY_THEME_MODE = "theme_mode"
    }
}
