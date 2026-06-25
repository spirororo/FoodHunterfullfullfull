package com.example.foodhunter.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.foodhunter.model.DishCollection
import com.example.foodhunter.model.DishDetails
import com.example.foodhunter.model.DishNote
import com.example.foodhunter.repo.CollectionRepository
import com.example.foodhunter.repo.DetailsResult
import com.example.foodhunter.repo.DishRepository
import com.example.foodhunter.repo.HistoryRepository
import com.example.foodhunter.repo.NoteRepository
import com.example.foodhunter.repo.ProfileRepository
import com.example.foodhunter.settings.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/**
 * Карточка блюда:
 *  - Принимает dishId через [openDish] (вызывается из навигации).
 *  - Реактивно собирает данные: кеш блюда (для офлайн-отображения), заметку текущего профиля
 *    и список коллекций (где это блюдо есть).
 *  - Сетевой запрос триггерится один раз при открытии и при [retry].
 *
 * При успешном сетевом ответе кеш обновляется, и UI автоматически переключится со "stale" версии
 * на свежую через подписку.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class DishDetailViewModel @Inject constructor(
    private val dishRepo: DishRepository,
    private val historyRepo: HistoryRepository,
    private val noteRepo: NoteRepository,
    private val collectionRepo: CollectionRepository,
    private val profileRepo: ProfileRepository,
    private val settings: SettingsRepository
) : ViewModel() {

    private val _currentDishId = MutableStateFlow<String?>(null)
    val currentDishId: StateFlow<String?> = _currentDishId.asStateFlow()

    private val _networkPhase = MutableStateFlow<NetworkPhase>(NetworkPhase.Idle)

    private val ttlMsFlow: Flow<Long> = settings.preferences
        .map { TimeUnit.HOURS.toMillis(it.cacheTtlHours.toLong()) }

    private val cachedFlow: Flow<DishDetails?> = combine(_currentDishId, ttlMsFlow) { id, ttl ->
        id to ttl
    }.flatMapLatest { (id, ttl) ->
        if (id == null) flowOf<DishDetails?>(null)
        else dishRepo.observeCachedDetails(id, ttl)
    }

    private val profileScopedFlow: Flow<ProfileScopedDetails> =
        combine(_currentDishId, profileRepo.activeProfile) { id, profile -> id to profile }
            .flatMapLatest { (id, profile) ->
                if (id == null || profile == null) flowOf(ProfileScopedDetails.EMPTY)
                else combine(
                    noteRepo.observeNote(profile.id, id),
                    collectionRepo.observeCollectionsContaining(profile.id, id)
                ) { note, collections -> ProfileScopedDetails(note, collections) }
            }

    val detailState: StateFlow<DetailState> = combine(
        _currentDishId,
        cachedFlow,
        profileScopedFlow,
        _networkPhase
    ) { id, cached, scope, network ->
        buildState(id, cached, scope, network)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, DetailState.Idle)

    private var loadJob: Job? = null

    fun openDish(dishId: String?) {
        if (dishId.isNullOrBlank()) {
            _currentDishId.value = null
            _networkPhase.value = NetworkPhase.Error("Не удалось открыть карточку блюда")
            return
        }
        val isSameDish = _currentDishId.value == dishId
        val phase = _networkPhase.value
        if (isSameDish && phase !is NetworkPhase.Error && phase !is NetworkPhase.Idle) {
            return
        }
        _currentDishId.value = dishId
        triggerLoad(dishId)
    }

    fun retry() {
        val id = _currentDishId.value ?: return
        triggerLoad(id)
    }

    fun setNote(text: String) {
        val dishId = _currentDishId.value ?: return
        viewModelScope.launch {
            val profile = profileRepo.activeProfile.firstOrNull() ?: return@launch
            val dish = dishRepo.peekCachedDish(dishId) ?: return@launch
            noteRepo.saveNote(profile.id, dish, text)
        }
    }

    fun toggleCollection(collectionId: String) {
        val dishId = _currentDishId.value ?: return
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

    private fun triggerLoad(id: String) {
        loadJob?.cancel()
        _networkPhase.value = NetworkPhase.Loading
        loadJob = viewModelScope.launch {
            try {
                val prefs = settings.preferences.firstOrNull() ?: return@launch
                val ttlMs = TimeUnit.HOURS.toMillis(prefs.cacheTtlHours.toLong())
                val result = dishRepo.loadDetails(id, ttlMs)
                val profile = profileRepo.activeProfile.firstOrNull()
                _networkPhase.value = when (result) {
                    is DetailsResult.Fresh -> {
                        if (profile != null) historyRepo.recordView(profile.id, result.details.toDish())
                        NetworkPhase.Fresh
                    }
                    is DetailsResult.OfflineCacheOnly -> {
                        if (profile != null) historyRepo.recordView(profile.id, result.details.toDish())
                        NetworkPhase.OfflineFallback
                    }
                    is DetailsResult.NetworkErrorNoCache ->
                        NetworkPhase.Error("Не удалось загрузить блюдо. Подключитесь к сети и повторите попытку.")
                    DetailsResult.NotFound ->
                        NetworkPhase.Error("Не удалось найти выбранное блюдо")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _networkPhase.value = NetworkPhase.Error("Не удалось загрузить данные блюда. Повторите попытку позже.")
            }
        }
    }

    private fun buildState(
        id: String?,
        cached: DishDetails?,
        scope: ProfileScopedDetails,
        network: NetworkPhase
    ): DetailState {
        if (id == null) return DetailState.Idle
        val note = scope.note
        val collections = scope.collections
        return when (network) {
            is NetworkPhase.Loading -> if (cached != null) {
                DetailState.Ready(
                    dish = cached,
                    isFromCache = true,
                    isStale = cached.isStale,
                    noteText = note?.text,
                    collectionsWithDish = collections
                )
            } else DetailState.Loading

            is NetworkPhase.Idle -> if (cached != null) {
                DetailState.Ready(cached, true, cached.isStale, note?.text, collections)
            } else DetailState.Idle

            is NetworkPhase.Fresh -> if (cached != null) {
                DetailState.Ready(cached, isFromCache = false, isStale = false, noteText = note?.text, collectionsWithDish = collections)
            } else DetailState.Loading

            is NetworkPhase.OfflineFallback -> if (cached != null) {
                DetailState.Ready(cached, isFromCache = true, isStale = cached.isStale, noteText = note?.text, collectionsWithDish = collections)
            } else DetailState.Failure("Нет подключения, и в кеше блюда нет.")

            is NetworkPhase.Error -> if (cached != null) {
                DetailState.Ready(cached, isFromCache = true, isStale = cached.isStale, noteText = note?.text, collectionsWithDish = collections)
            } else DetailState.Failure(network.message)
        }
    }

    private sealed interface NetworkPhase {
        data object Idle : NetworkPhase
        data object Loading : NetworkPhase
        data object Fresh : NetworkPhase
        data object OfflineFallback : NetworkPhase
        data class Error(val message: String) : NetworkPhase
    }

    private data class ProfileScopedDetails(
        val note: DishNote?,
        val collections: List<DishCollection>
    ) {
        companion object {
            val EMPTY = ProfileScopedDetails(null, emptyList())
        }
    }
}
