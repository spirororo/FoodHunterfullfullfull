package com.example.foodhunter.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.foodhunter.model.Dish
import com.example.foodhunter.model.DishCollection
import com.example.foodhunter.repo.CollectionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CollectionDetailViewModel @Inject constructor(
    private val collectionRepo: CollectionRepository
) : ViewModel() {

    private val _collectionId = MutableStateFlow<String?>(null)

    val state: StateFlow<CollectionDetailState> = _collectionId
        .flatMapLatest { id ->
            if (id == null) flowOf(CollectionDetailState())
            else combine(
                collectionRepo.observeCollection(id),
                collectionRepo.observeDishesInCollection(id)
            ) { collection, dishes ->
                CollectionDetailState(collection = collection, dishes = dishes)
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, CollectionDetailState())

    fun bind(collectionId: String) {
        _collectionId.value = collectionId
    }

    fun removeDish(dishId: String) {
        val id = _collectionId.value ?: return
        viewModelScope.launch { collectionRepo.removeDishFromCollection(id, dishId) }
    }

    fun rename(newName: String) {
        val id = _collectionId.value ?: return
        viewModelScope.launch { collectionRepo.renameCollection(id, newName) }
    }

    fun changeColor(colorHex: String) {
        val id = _collectionId.value ?: return
        viewModelScope.launch { collectionRepo.setCollectionColor(id, colorHex) }
    }

    fun deleteCollection() {
        val id = _collectionId.value ?: return
        viewModelScope.launch { collectionRepo.deleteCollection(id) }
    }
}

data class CollectionDetailState(
    val collection: DishCollection? = null,
    val dishes: List<Dish> = emptyList()
)
