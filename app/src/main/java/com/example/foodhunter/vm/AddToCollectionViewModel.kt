package com.example.foodhunter.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.foodhunter.model.DishCollection
import com.example.foodhunter.repo.CollectionRepository
import com.example.foodhunter.repo.DishRepository
import com.example.foodhunter.repo.ProfileRepository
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

/**
 * Vm для bottom-sheet "Добавить блюдо в коллекцию". Принимает текущий dishId, показывает все
 * коллекции активного профиля, помечая те, в которых уже есть блюдо.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AddToCollectionViewModel @Inject constructor(
    private val profileRepo: ProfileRepository,
    private val collectionRepo: CollectionRepository,
    private val dishRepo: DishRepository
) : ViewModel() {

    private val _dishId = MutableStateFlow<String?>(null)

    val state: StateFlow<AddToCollectionState> = combine(
        _dishId,
        profileRepo.activeProfile
    ) { id, profile -> id to profile }
        .flatMapLatest { (id, profile) ->
            if (id == null || profile == null) flowOf(AddToCollectionState())
            else combine(
                collectionRepo.observeCollections(profile.id),
                collectionRepo.observeCollectionsContaining(profile.id, id)
            ) { all, containing ->
                AddToCollectionState(
                    dishId = id,
                    profileId = profile.id,
                    collections = all,
                    containingIds = containing.map { it.id }.toSet()
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, AddToCollectionState())

    fun bind(dishId: String) {
        _dishId.value = dishId
    }

    fun toggle(collectionId: String) {
        val current = state.value
        val dishId = current.dishId ?: return
        viewModelScope.launch {
            val cachedDish = dishRepo.peekCachedDish(dishId) ?: return@launch
            val cachedFull = dishRepo.peekCachedDetails(dishId, Long.MAX_VALUE)
            val already = collectionRepo.isDishInCollection(collectionId, dishId)
            if (already) {
                collectionRepo.removeDishFromCollection(collectionId, dishId)
            } else {
                collectionRepo.addDishToCollection(
                    collectionId = collectionId,
                    dish = cachedDish,
                    details = cachedFull?.takeIf { it.instructions.isNotBlank() }
                )
            }
        }
    }

    /**
     * Создаёт коллекцию прямо из шторки "Добавить в коллекцию" и сразу кладёт в неё текущее блюдо.
     * Иначе действие "добавить в коллекцию" не выполняло бы своё обещание: пришлось бы создавать
     * коллекцию, а потом отдельно тапать по ней.
     */
    fun createCollection(name: String, colorHex: String) {
        val current = state.value
        val profileId = current.profileId ?: return
        val dishId = current.dishId ?: return
        viewModelScope.launch {
            val created = collectionRepo.createCollection(profileId, name, colorHex)
            val cachedDish = dishRepo.peekCachedDish(dishId) ?: return@launch
            val cachedFull = dishRepo.peekCachedDetails(dishId, Long.MAX_VALUE)
            collectionRepo.addDishToCollection(
                collectionId = created.id,
                dish = cachedDish,
                details = cachedFull?.takeIf { it.instructions.isNotBlank() }
            )
        }
    }
}

data class AddToCollectionState(
    val dishId: String? = null,
    val profileId: String? = null,
    val collections: List<DishCollection> = emptyList(),
    val containingIds: Set<String> = emptySet()
)
