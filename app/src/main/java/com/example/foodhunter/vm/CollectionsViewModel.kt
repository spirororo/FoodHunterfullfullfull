package com.example.foodhunter.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.foodhunter.model.DishCollection
import com.example.foodhunter.repo.CollectionRepository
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
class CollectionsViewModel @Inject constructor(
    private val profileRepo: ProfileRepository,
    private val collectionRepo: CollectionRepository
) : ViewModel() {

    val state: StateFlow<CollectionsScreenState> = profileRepo.activeProfile
        .flatMapLatest { profile ->
            if (profile == null) flowOf(CollectionsScreenState())
            else collectionRepo.observeCollections(profile.id)
                .map { CollectionsScreenState(profileId = profile.id, collections = it) }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, CollectionsScreenState())

    fun createCollection(name: String, colorHex: String) {
        viewModelScope.launch {
            val profileId = state.value.profileId ?: return@launch
            collectionRepo.createCollection(profileId, name, colorHex)
        }
    }

    fun renameCollection(id: String, newName: String) {
        viewModelScope.launch { collectionRepo.renameCollection(id, newName) }
    }

    fun changeColor(id: String, colorHex: String) {
        viewModelScope.launch { collectionRepo.setCollectionColor(id, colorHex) }
    }

    fun deleteCollection(id: String) {
        viewModelScope.launch { collectionRepo.deleteCollection(id) }
    }
}

data class CollectionsScreenState(
    val profileId: String? = null,
    val collections: List<DishCollection> = emptyList()
)
