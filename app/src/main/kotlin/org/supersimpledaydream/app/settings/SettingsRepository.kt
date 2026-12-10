package org.supersimpledaydream.app.settings

import android.content.Context
import org.supersimpledaydream.core.settings.AppSettings

/** Persists [AppSettings] in SharedPreferences using the core string-map codec. */
class SettingsRepository(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): AppSettings =
        AppSettings.fromMap(prefs.all.mapValues { (_, value) -> value.toString() })

    fun save(settings: AppSettings) {
        prefs.edit().apply {
            clear()
            settings.toMap().forEach { (key, value) -> putString(key, value) }
        }.apply()
    }

    companion object {
        private const val PREFS_NAME = "super_simple_daydream"
    }
}
