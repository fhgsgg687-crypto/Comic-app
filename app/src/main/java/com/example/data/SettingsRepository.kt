package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.spinSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "issuespin_settings"
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val ROLL_MODE = stringPreferencesKey("roll_mode")
        val MAX_ISSUE_ID = intPreferencesKey("max_issue_id")
        val MAX_SERIES_ID = intPreferencesKey("max_series_id")
        val MAX_ATTEMPTS = intPreferencesKey("max_attempts")
        val COOLDOWN_SECONDS = intPreferencesKey("cooldown_seconds")
        val RESOLVE_PUBLISHER = booleanPreferencesKey("resolve_publisher_names")
    }

    val settingsFlow: Flow<SpinSettings> = context.spinSettingsDataStore.data.map { prefs ->
        val mode = prefs[Keys.ROLL_MODE]?.let { raw ->
            runCatching { RollMode.valueOf(raw) }.getOrNull()
        } ?: RollMode.ALL_ISSUES

        SpinSettings(
            rollMode = mode,
            maxIssueId = (prefs[Keys.MAX_ISSUE_ID] ?: SpinSettings.DEFAULT_MAX_ISSUE_ID)
                .coerceIn(SpinSettings.MIN_MAX_ISSUE_ID, SpinSettings.MAX_MAX_ISSUE_ID),
            maxSeriesId = (prefs[Keys.MAX_SERIES_ID] ?: SpinSettings.DEFAULT_MAX_SERIES_ID)
                .coerceIn(SpinSettings.MIN_MAX_SERIES_ID, SpinSettings.MAX_MAX_SERIES_ID),
            maxAttempts = (prefs[Keys.MAX_ATTEMPTS] ?: SpinSettings.DEFAULT_MAX_ATTEMPTS)
                .coerceIn(SpinSettings.MIN_MAX_ATTEMPTS, SpinSettings.MAX_MAX_ATTEMPTS),
            cooldownSeconds = (prefs[Keys.COOLDOWN_SECONDS] ?: SpinSettings.DEFAULT_COOLDOWN_SECONDS)
                .coerceIn(SpinSettings.MIN_COOLDOWN_SECONDS, SpinSettings.MAX_COOLDOWN_SECONDS),
            resolvePublisherNames = prefs[Keys.RESOLVE_PUBLISHER] ?: true
        )
    }

    suspend fun updateRollMode(mode: RollMode) {
        context.spinSettingsDataStore.edit { it[Keys.ROLL_MODE] = mode.name }
    }

    suspend fun updateMaxIssueId(value: Int) {
        val clamped = value.coerceIn(SpinSettings.MIN_MAX_ISSUE_ID, SpinSettings.MAX_MAX_ISSUE_ID)
        context.spinSettingsDataStore.edit { it[Keys.MAX_ISSUE_ID] = clamped }
    }

    suspend fun updateMaxSeriesId(value: Int) {
        val clamped = value.coerceIn(SpinSettings.MIN_MAX_SERIES_ID, SpinSettings.MAX_MAX_SERIES_ID)
        context.spinSettingsDataStore.edit { it[Keys.MAX_SERIES_ID] = clamped }
    }

    suspend fun updateMaxAttempts(value: Int) {
        val clamped = value.coerceIn(SpinSettings.MIN_MAX_ATTEMPTS, SpinSettings.MAX_MAX_ATTEMPTS)
        context.spinSettingsDataStore.edit { it[Keys.MAX_ATTEMPTS] = clamped }
    }

    suspend fun updateCooldownSeconds(value: Int) {
        val clamped = value.coerceIn(SpinSettings.MIN_COOLDOWN_SECONDS, SpinSettings.MAX_COOLDOWN_SECONDS)
        context.spinSettingsDataStore.edit { it[Keys.COOLDOWN_SECONDS] = clamped }
    }

    suspend fun updateResolvePublisherNames(enabled: Boolean) {
        context.spinSettingsDataStore.edit { it[Keys.RESOLVE_PUBLISHER] = enabled }
    }

    suspend fun resetDefaults() {
        context.spinSettingsDataStore.edit {
            it[Keys.ROLL_MODE] = RollMode.ALL_ISSUES.name
            it[Keys.MAX_ISSUE_ID] = SpinSettings.DEFAULT_MAX_ISSUE_ID
            it[Keys.MAX_SERIES_ID] = SpinSettings.DEFAULT_MAX_SERIES_ID
            it[Keys.MAX_ATTEMPTS] = SpinSettings.DEFAULT_MAX_ATTEMPTS
            it[Keys.COOLDOWN_SECONDS] = SpinSettings.DEFAULT_COOLDOWN_SECONDS
            it[Keys.RESOLVE_PUBLISHER] = true
        }
    }
}
