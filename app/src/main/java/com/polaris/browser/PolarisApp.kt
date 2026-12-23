package com.polaris.browser

import android.app.Application
import androidx.core.content.edit
import android.content.res.Configuration
import android.content.res.Resources
import androidx.annotation.StringRes
import java.util.Locale

internal fun resolveLanguage(choice: String, system: String): String =
    when (val language = if (choice == "auto") system else choice) {
        "ru", "es" -> language
        else -> "en"
    }

class PolarisApp : Application() {
    private val preferences by lazy { getSharedPreferences("interface", MODE_PRIVATE) }
    internal var choice: String
        get() = preferences.getString("language", "auto") ?: "auto"
        set(value) {
            preferences.edit { putString("language", value) }
            refreshLanguage()
        }

    override fun onCreate() {
        super.onCreate()
        refreshLanguage()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        refreshLanguage()
    }

    private fun refreshLanguage() {
        val language = resolveLanguage(choice, Resources.getSystem().configuration.locales[0].language)
        val config = Configuration(resources.configuration)
        config.setLocale(Locale.forLanguageTag(language))
        strings = createConfigurationContext(config).resources
    }
}

// Use application resources so background jobs and open tabs share the current language.
@Volatile private lateinit var strings: Resources
internal val interfaceLanguage get() = strings.configuration.locales[0].language

internal fun tr(@StringRes id: Int, vararg args: Any?): String =
    if (args.isEmpty()) strings.getString(id) else strings.getString(id, *args)
