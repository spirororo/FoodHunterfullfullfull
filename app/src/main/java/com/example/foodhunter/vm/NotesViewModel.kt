package com.example.foodhunter.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.foodhunter.model.NoteWithDish
import com.example.foodhunter.repo.NoteRepository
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
class NotesViewModel @Inject constructor(
    private val profileRepo: ProfileRepository,
    private val noteRepo: NoteRepository
) : ViewModel() {

    val state: StateFlow<NotesScreenState> = profileRepo.activeProfile
        .flatMapLatest { profile ->
            if (profile == null) flowOf(NotesScreenState())
            else noteRepo.observeAllForProfile(profile.id)
                .map { notes -> NotesScreenState(profileId = profile.id, notes = notes) }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, NotesScreenState())

    fun deleteNote(dishId: String) {
        val profileId = state.value.profileId ?: return
        viewModelScope.launch { noteRepo.deleteNote(profileId, dishId) }
    }
}

data class NotesScreenState(
    val profileId: String? = null,
    val notes: List<NoteWithDish> = emptyList()
)
