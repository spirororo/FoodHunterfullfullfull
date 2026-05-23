package com.example.foodhunter.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.foodhunter.model.Profile
import com.example.foodhunter.repo.ProfileRepository
import com.example.foodhunter.settings.SettingsRepository
import com.example.foodhunter.work.WorkScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Vm для корневой навигации: на основе активного профиля решает, показывать ли пользователю
 * экран выбора профиля или основной граф приложения.
 * Также при наличии активного профиля включает фоновую синхронизацию по WorkManager.
 */
@HiltViewModel
class AppGateViewModel @Inject constructor(
    private val profileRepo: ProfileRepository,
    private val settings: SettingsRepository,
    private val workScheduler: WorkScheduler
) : ViewModel() {

    val state: StateFlow<AppGateState> = combine(
        settings.preferences,
        profileRepo.profiles,
        profileRepo.activeProfile
    ) { prefs, profiles, active ->
        AppGateState(
            isLoading = false,
            profiles = profiles,
            activeProfile = active,
            backgroundSyncEnabled = prefs.backgroundSyncEnabled,
            hasBootstrapped = prefs.hasBootstrapped
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AppGateState(isLoading = true))

    init {
        viewModelScope.launch {
            settings.preferences.collect { prefs ->
                if (prefs.activeProfileId != null && prefs.backgroundSyncEnabled) {
                    workScheduler.enableCacheRefresh()
                } else {
                    workScheduler.disableCacheRefresh()
                }
            }
        }
    }

    fun activate(profileId: String) {
        viewModelScope.launch {
            profileRepo.activate(profileId)
            settings.markBootstrapped()
        }
    }
}

data class AppGateState(
    val isLoading: Boolean = false,
    val profiles: List<Profile> = emptyList(),
    val activeProfile: Profile? = null,
    val backgroundSyncEnabled: Boolean = true,
    val hasBootstrapped: Boolean = false
)
