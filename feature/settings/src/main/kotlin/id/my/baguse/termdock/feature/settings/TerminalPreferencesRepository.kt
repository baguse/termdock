package id.my.baguse.termdock.feature.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import id.my.baguse.termdock.core.common.TerminalColorTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.terminalSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "terminal_settings",
)

data class AppPreferences(
    val fontSizeSp: Float = 13f,
    val darkTheme: Boolean = true,
    val biometricLockEnabled: Boolean = false,
    val terminalThemeId: String = TerminalColorTheme.DEFAULT_DARK.id,
    val extraKeysPreset: String = "DEFAULT",
    val keepScreenOn: Boolean = false,
    val hapticKeyFeedback: Boolean = false,
)

class TerminalPreferencesRepository(
    private val context: Context,
) {
    val preferences: Flow<AppPreferences> = context.terminalSettingsDataStore.data.map { prefs ->
        val dark = prefs[KEY_DARK_THEME] ?: true
        AppPreferences(
            fontSizeSp = (prefs[KEY_FONT_SIZE_SP] ?: 13f).coerceIn(10f, 22f),
            darkTheme = dark,
            biometricLockEnabled = prefs[KEY_BIOMETRIC_LOCK] ?: false,
            terminalThemeId = prefs[KEY_TERMINAL_THEME]
                ?: if (dark) TerminalColorTheme.DEFAULT_DARK.id else TerminalColorTheme.GITHUB_LIGHT.id,
            extraKeysPreset = prefs[KEY_EXTRA_KEYS_PRESET] ?: "DEFAULT",
            keepScreenOn = prefs[KEY_KEEP_SCREEN_ON] ?: false,
            hapticKeyFeedback = prefs[KEY_HAPTIC_KEY_FEEDBACK] ?: false,
        )
    }

    suspend fun setFontSizeSp(sizeSp: Float) {
        context.terminalSettingsDataStore.edit { prefs ->
            prefs[KEY_FONT_SIZE_SP] = sizeSp.coerceIn(10f, 22f)
        }
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.terminalSettingsDataStore.edit { prefs ->
            prefs[KEY_DARK_THEME] = enabled
        }
    }

    suspend fun setBiometricLockEnabled(enabled: Boolean) {
        context.terminalSettingsDataStore.edit { prefs ->
            prefs[KEY_BIOMETRIC_LOCK] = enabled
        }
    }

    suspend fun setTerminalThemeId(themeId: String) {
        context.terminalSettingsDataStore.edit { prefs ->
            prefs[KEY_TERMINAL_THEME] = themeId
        }
    }

    suspend fun setExtraKeysPreset(preset: String) {
        context.terminalSettingsDataStore.edit { prefs ->
            prefs[KEY_EXTRA_KEYS_PRESET] = preset
        }
    }

    suspend fun setKeepScreenOn(enabled: Boolean) {
        context.terminalSettingsDataStore.edit { prefs ->
            prefs[KEY_KEEP_SCREEN_ON] = enabled
        }
    }

    suspend fun setHapticKeyFeedback(enabled: Boolean) {
        context.terminalSettingsDataStore.edit { prefs ->
            prefs[KEY_HAPTIC_KEY_FEEDBACK] = enabled
        }
    }

    private companion object {
        val KEY_FONT_SIZE_SP = floatPreferencesKey("font_size_sp")
        val KEY_DARK_THEME = booleanPreferencesKey("dark_theme")
        val KEY_BIOMETRIC_LOCK = booleanPreferencesKey("biometric_lock_enabled")
        val KEY_TERMINAL_THEME = stringPreferencesKey("terminal_theme_id")
        val KEY_EXTRA_KEYS_PRESET = stringPreferencesKey("extra_keys_preset")
        val KEY_KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val KEY_HAPTIC_KEY_FEEDBACK = booleanPreferencesKey("haptic_key_feedback")
    }
}
