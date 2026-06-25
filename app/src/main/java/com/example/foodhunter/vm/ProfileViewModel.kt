package com.example.foodhunter.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.foodhunter.model.Profile
import com.example.foodhunter.repo.DeleteProfileResult
import com.example.foodhunter.repo.ProfileRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val profileRepo: ProfileRepository
) : ViewModel() {

    val state: StateFlow<ProfileScreenState> = combine(
        profileRepo.profiles,
        profileRepo.activeProfile
    ) { all, active -> ProfileScreenState(profiles = all, activeProfileId = active?.id) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, ProfileScreenState())

    private val _events = MutableSharedFlow<ProfileEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<ProfileEvent> = _events.asSharedFlow()

    fun createProfile(name: String, colorHex: String, onCreated: (Profile) -> Unit = {}) {
        viewModelScope.launch {
            val profile = profileRepo.createProfile(name, colorHex)
            onCreated(profile)
        }
    }

    fun renameProfile(id: String, name: String) {
        viewModelScope.launch { profileRepo.renameProfile(id, name) }
    }

    fun setColor(id: String, colorHex: String) {
        viewModelScope.launch { profileRepo.setProfileColor(id, colorHex) }
    }

    fun deleteProfile(id: String) {
        viewModelScope.launch {
            when (profileRepo.deleteProfile(id)) {
                DeleteProfileResult.WasLast ->
                    _events.tryEmit(ProfileEvent.CannotDeleteLast)
                DeleteProfileResult.NotFound,
                DeleteProfileResult.Deleted -> Unit
            }
        }
    }

    fun activate(id: String) {
        viewModelScope.launch { profileRepo.activate(id) }
    }
}

data class ProfileScreenState(
    val profiles: List<Profile> = emptyList(),
    val activeProfileId: String? = null
)

sealed interface ProfileEvent {
    data object CannotDeleteLast : ProfileEvent
}
