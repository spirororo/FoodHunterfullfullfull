package com.example.foodhunter.testutil

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.example.foodhunter.settings.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** In-memory DataStore<Preferences> для unit-тестов. */
class InMemoryPreferencesDataStore : DataStore<Preferences> {
    private val mutex = Mutex()
    private val backing = MutableStateFlow<Preferences>(emptyPreferences())

    override val data: Flow<Preferences> = backing.asStateFlow()

    override suspend fun updateData(
        transform: suspend (t: Preferences) -> Preferences
    ): Preferences = mutex.withLock {
        val updated = transform(backing.value)
        backing.value = updated
        updated
    }
}

fun createSettingsRepository(): SettingsRepository =
    SettingsRepository(InMemoryPreferencesDataStore())
