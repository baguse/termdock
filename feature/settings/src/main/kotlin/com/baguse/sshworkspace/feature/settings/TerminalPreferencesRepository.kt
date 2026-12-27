package com.baguse.sshworkspace.feature.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.terminalSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "terminal_settings",
)

data class AppPreferences(
    val fontSizeSp: Float = 13f,
    val darkTheme: Boolean = true,
    val biometricLockEnabled: Boolean = false,
)

class TerminalPreferencesRepository(
    private val context: Context,
) {
    val preferences: Flow<AppPreferences> = context.terminalSettingsDataStore.data.map { prefs ->
        AppPreferences(
            fontSizeSp = (prefs[KEY_FONT_SIZE_SP] ?: 13f).coerceIn(10f, 22f),
            darkTheme = prefs[KEY_DARK_THEME] ?: true,
            biometricLockEnabled = prefs[KEY_BIOMETRIC_LOCK] ?: false,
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

    private companion object {
        val KEY_FONT_SIZE_SP = floatPreferencesKey("font_size_sp")
        val KEY_DARK_THEME = booleanPreferencesKey("dark_theme")
        val KEY_BIOMETRIC_LOCK = booleanPreferencesKey("biometric_lock_enabled")
    }
}
