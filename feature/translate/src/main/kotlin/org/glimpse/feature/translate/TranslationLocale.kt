package org.glimpse.feature.translate

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources

internal fun Context.withAppLocale(): Context {
    val appLocales = getSystemService(LocaleManager::class.java)?.applicationLocales
    val config = Configuration(resources.configuration)
    if (appLocales != null && !appLocales.isEmpty) {
        config.setLocales(appLocales)
    } else {
        config.setLocales(Resources.getSystem().configuration.locales)
    }
    return createConfigurationContext(config)
}
