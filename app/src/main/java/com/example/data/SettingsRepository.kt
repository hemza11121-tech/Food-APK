package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.chess.AppLanguage
import com.example.chess.EngineProvider
import com.example.chess.SidePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "chess_vision_prefs")

data class UserSettings(
    val appLanguage: AppLanguage = AppLanguage.ARABIC,
    val engineProvider: EngineProvider = EngineProvider.STOCKFISH_19,
    val targetElo: Int = DEFAULT_TARGET_ELO,
    val searchDepth: Int = DEFAULT_SEARCH_DEPTH,
    val autoScanEnabled: Boolean = true,
    val scanIntervalMs: Long = DEFAULT_SCAN_INTERVAL_MS,
    val visionResolutionPx: Int = DEFAULT_VISION_RESOLUTION_PX,
    val overlayOpacity: Float = 0.85f,
    val useScreenshotFallback: Boolean = true,
    val sidePreference: SidePreference = SidePreference.AUTO
) {
    companion object {
        const val MIN_ELO = 500
        const val MAX_ELO = 2500
        const val DEFAULT_TARGET_ELO = 1500
        const val DEFAULT_SEARCH_DEPTH = 5
        const val MAX_SEARCH_DEPTH = 18
        const val DEFAULT_SCAN_INTERVAL_MS = 350L
        const val MIN_VISION_RESOLUTION_PX = 360
        const val MAX_VISION_RESOLUTION_PX = 1080
        const val DEFAULT_VISION_RESOLUTION_PX = 720
    }
}

class SettingsRepository(private val context: Context) {

    private object Keys {
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val ENGINE_PROVIDER = stringPreferencesKey("engine_provider")
        val TARGET_ELO = intPreferencesKey("target_elo")
        val SEARCH_DEPTH = intPreferencesKey("search_depth")
        val AUTO_SCAN_ENABLED = booleanPreferencesKey("auto_scan_enabled")
        val SCAN_INTERVAL_MS = longPreferencesKey("scan_interval_ms")
        val VISION_RESOLUTION_PX = intPreferencesKey("vision_resolution_px")
        val OVERLAY_OPACITY = floatPreferencesKey("overlay_opacity")
        val USE_SCREENSHOT_FALLBACK = booleanPreferencesKey("use_screenshot_fallback")
        val SIDE_PREFERENCE = stringPreferencesKey("side_preference")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        val language = prefs[Keys.APP_LANGUAGE]?.let { name ->
            runCatching { AppLanguage.valueOf(name) }.getOrNull()
        } ?: AppLanguage.ARABIC

        val provider = prefs[Keys.ENGINE_PROVIDER]?.let { name ->
            runCatching { EngineProvider.valueOf(name) }.getOrNull()
        } ?: EngineProvider.STOCKFISH_19

        val sidePref = prefs[Keys.SIDE_PREFERENCE]?.let { name ->
            runCatching { SidePreference.valueOf(name) }.getOrNull()
        } ?: SidePreference.AUTO

        UserSettings(
            appLanguage = language,
            engineProvider = provider,
            targetElo = (prefs[Keys.TARGET_ELO] ?: UserSettings.DEFAULT_TARGET_ELO)
                .coerceIn(UserSettings.MIN_ELO, UserSettings.MAX_ELO),
            searchDepth = (prefs[Keys.SEARCH_DEPTH] ?: UserSettings.DEFAULT_SEARCH_DEPTH)
                .coerceIn(2, UserSettings.MAX_SEARCH_DEPTH),
            autoScanEnabled = prefs[Keys.AUTO_SCAN_ENABLED] ?: true,
            scanIntervalMs = (prefs[Keys.SCAN_INTERVAL_MS] ?: UserSettings.DEFAULT_SCAN_INTERVAL_MS)
                .coerceIn(150L, 4000L),
            visionResolutionPx = (prefs[Keys.VISION_RESOLUTION_PX] ?: UserSettings.DEFAULT_VISION_RESOLUTION_PX)
                .coerceIn(UserSettings.MIN_VISION_RESOLUTION_PX, UserSettings.MAX_VISION_RESOLUTION_PX),
            overlayOpacity = (prefs[Keys.OVERLAY_OPACITY] ?: 0.85f).coerceIn(0.40f, 1.0f),
            useScreenshotFallback = prefs[Keys.USE_SCREENSHOT_FALLBACK] ?: true,
            sidePreference = sidePref
        )
    }

    suspend fun setAppLanguage(language: AppLanguage) {
        context.dataStore.edit { it[Keys.APP_LANGUAGE] = language.name }
    }

    suspend fun setEngineProvider(provider: EngineProvider) {
        context.dataStore.edit { it[Keys.ENGINE_PROVIDER] = provider.name }
    }

    suspend fun setTargetElo(elo: Int) {
        context.dataStore.edit {
            it[Keys.TARGET_ELO] = elo.coerceIn(UserSettings.MIN_ELO, UserSettings.MAX_ELO)
        }
    }

    suspend fun setSearchDepth(depth: Int) {
        context.dataStore.edit { it[Keys.SEARCH_DEPTH] = depth.coerceIn(2, UserSettings.MAX_SEARCH_DEPTH) }
    }

    suspend fun setAutoScanEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_SCAN_ENABLED] = enabled }
    }

    suspend fun setScanIntervalMs(intervalMs: Long) {
        context.dataStore.edit { it[Keys.SCAN_INTERVAL_MS] = intervalMs.coerceIn(150L, 4000L) }
    }

    suspend fun setVisionResolutionPx(resolutionPx: Int) {
        context.dataStore.edit {
            it[Keys.VISION_RESOLUTION_PX] = resolutionPx.coerceIn(
                UserSettings.MIN_VISION_RESOLUTION_PX,
                UserSettings.MAX_VISION_RESOLUTION_PX
            )
        }
    }

    suspend fun setOverlayOpacity(opacity: Float) {
        context.dataStore.edit { it[Keys.OVERLAY_OPACITY] = opacity.coerceIn(0.40f, 1.0f) }
    }

    suspend fun setUseScreenshotFallback(enabled: Boolean) {
        context.dataStore.edit { it[Keys.USE_SCREENSHOT_FALLBACK] = enabled }
    }

    suspend fun setSidePreference(side: SidePreference) {
        context.dataStore.edit { it[Keys.SIDE_PREFERENCE] = side.name }
    }
}
