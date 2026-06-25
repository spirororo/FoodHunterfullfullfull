package com.example.foodhunter.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.foodhunter.settings.AppPreferences
import com.example.foodhunter.settings.SettingsRepository
import com.example.foodhunter.settings.ThemeMode
import com.example.foodhunter.work.WorkScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settings: SettingsRepository,
    private val workScheduler: WorkScheduler
) : ViewModel() {

    val state: StateFlow<AppPreferences> = settings.preferences
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppPreferences.DEFAULT)

    val ttlOptions: List<Int> = SettingsRepository.TTL_OPTIONS

    fun setCacheTtlHours(hours: Int) {
        viewModelScope.launch { settings.setCacheTtlHours(hours) }
    }

    fun setBackgroundSync(enabled: Boolean) {
        viewModelScope.launch {
            settings.setBackgroundSync(enabled)
            if (enabled) workScheduler.enableCacheRefresh() else workScheduler.disableCacheRefresh()
        }
    }

    fun setTheme(mode: ThemeMode) {
        viewModelScope.launch { settings.setTheme(mode) }
    }

    fun setDefaultSort(order: SortOrder) {
        viewModelScope.launch { settings.setDefaultSort(order) }
    }
}
