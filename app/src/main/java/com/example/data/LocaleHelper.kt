package com.example.data

import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import com.example.chess.AppLanguage
import java.util.Locale

object LocaleHelper {

    fun localizedContext(baseContext: Context, language: AppLanguage): Context {
        val locale = Locale.forLanguageTag(language.tag)
        val config = Configuration(baseContext.resources.configuration).apply {
            setLocale(locale)
            setLayoutDirection(locale)
        }
        val configContext = baseContext.createConfigurationContext(config)
        return LocaleContextWrapper(baseContext, configContext.resources)
    }

    /**
     * Preserves the underlying ContextWrapper chain (e.g., ComponentActivity for
     * ActivityResultRegistryOwner / OnBackPressedDispatcherOwner, or Service) while
     * serving localized Resources for the chosen language.
     */
    private class LocaleContextWrapper(
        base: Context,
        private val localizedResources: Resources
    ) : ContextWrapper(base) {
        override fun getResources(): Resources = localizedResources
        override fun getAssets(): AssetManager = localizedResources.assets
    }
}
