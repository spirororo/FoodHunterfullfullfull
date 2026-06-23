package com.example.foodhunter.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.foodhunter.model.HistoryEntry
import com.example.foodhunter.repo.HistoryRepository
import com.example.foodhunter.repo.ProfileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val profileRepo: ProfileRepository,
    private val historyRepo: HistoryRepository
) : ViewModel() {

    val state: StateFlow<HistoryScreenState> = profileRepo.activeProfile
        .flatMapLatest { profile ->
            if (profile == null) flowOf(HistoryScreenState())
            else historyRepo.observeForProfile(profile.id)
                .map { entries -> HistoryScreenState(profileId = profile.id, entries = entries) }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, HistoryScreenState())

    fun remove(dishId: String) {
        val profileId = state.value.profileId ?: return
        viewModelScope.launch { historyRepo.remove(profileId, dishId) }
    }

    fun clearAll() {
        val profileId = state.value.profileId ?: return
        viewModelScope.launch { historyRepo.clearAll(profileId) }
    }
}

data class HistoryScreenState(
    val profileId: String? = null,
    val entries: List<HistoryEntry> = emptyList()
)
