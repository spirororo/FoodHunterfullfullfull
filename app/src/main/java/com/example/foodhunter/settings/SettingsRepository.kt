package com.example.foodhunter.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.foodhunter.vm.SortOrder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SettingsRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>
) {

    val preferences: Flow<AppPreferences> = dataStore.data.map { prefs ->
        AppPreferences(
            activeProfileId = prefs[Keys.ACTIVE_PROFILE_ID]?.takeIf { it.isNotBlank() },
            cacheTtlHours = (prefs[Keys.CACHE_TTL_HOURS] ?: AppPreferences.DEFAULT.cacheTtlHours)
                .coerceIn(MIN_TTL_HOURS, MAX_TTL_HOURS),
            backgroundSyncEnabled = prefs[Keys.BACKGROUND_SYNC] ?: AppPreferences.DEFAULT.backgroundSyncEnabled,
            themeMode = prefs[Keys.THEME_MODE].toThemeMode(),
            defaultSortOrder = prefs[Keys.DEFAULT_SORT].toSortOrder(),
            hasBootstrapped = prefs[Keys.BOOTSTRAPPED] == true
        )
    }

    suspend fun setActiveProfile(id: String?) {
        dataStore.edit { prefs ->
            if (id.isNullOrBlank()) {
                prefs.remove(Keys.ACTIVE_PROFILE_ID)
            } else {
                prefs[Keys.ACTIVE_PROFILE_ID] = id
            }
        }
    }

    suspend fun setCacheTtlHours(hours: Int) {
        dataStore.edit { prefs ->
            prefs[Keys.CACHE_TTL_HOURS] = hours.coerceIn(MIN_TTL_HOURS, MAX_TTL_HOURS)
        }
    }

    suspend fun setBackgroundSync(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[Keys.BACKGROUND_SYNC] = enabled }
    }

    suspend fun setTheme(mode: ThemeMode) {
        dataStore.edit { prefs -> prefs[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDefaultSort(order: SortOrder) {
        dataStore.edit { prefs -> prefs[Keys.DEFAULT_SORT] = order.name }
    }

    suspend fun markBootstrapped() {
        dataStore.edit { prefs -> prefs[Keys.BOOTSTRAPPED] = true }
    }

    private object Keys {
        val ACTIVE_PROFILE_ID = stringPreferencesKey("active_profile_id")
        val CACHE_TTL_HOURS = intPreferencesKey("cache_ttl_hours")
        val BACKGROUND_SYNC = booleanPreferencesKey("background_sync_enabled")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DEFAULT_SORT = stringPreferencesKey("default_sort")
        val BOOTSTRAPPED = booleanPreferencesKey("bootstrapped")
    }

    companion object {
        const val MIN_TTL_HOURS = 1
        const val MAX_TTL_HOURS = 24 * 30
        val TTL_OPTIONS = listOf(1, 6, 24, 72, 168)
    }
}

private fun String?.toThemeMode(): ThemeMode =
    runCatching { ThemeMode.valueOf(this ?: return AppPreferences.DEFAULT.themeMode) }
        .getOrDefault(AppPreferences.DEFAULT.themeMode)

private fun String?.toSortOrder(): SortOrder =
    runCatching { SortOrder.valueOf(this ?: return AppPreferences.DEFAULT.defaultSortOrder) }
        .getOrDefault(AppPreferences.DEFAULT.defaultSortOrder)
