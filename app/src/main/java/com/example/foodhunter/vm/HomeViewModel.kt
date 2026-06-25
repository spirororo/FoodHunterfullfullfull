package com.example.foodhunter.vm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.foodhunter.model.Profile
import com.example.foodhunter.net.NetworkMonitor
import com.example.foodhunter.repo.CollectionRepository
import com.example.foodhunter.repo.DishRepository
import com.example.foodhunter.repo.HistoryRepository
import com.example.foodhunter.repo.ProfileRepository
import com.example.foodhunter.repo.SearchSnapshot
import com.example.foodhunter.repo.SyncStatus
import com.example.foodhunter.settings.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Главный экран. Сохраняет реактивную архитектуру из ДЗ 6 и расширяет её:
 *   - источник 5: активный профиль (определяет, чьи viewedDishIds / collectedDishIds показываем);
 *   - источник 6: онлайн-статус (нужен для UI и для подсветки оффлайн-источника поиска).
 *
 * Все профильно-зависимые потоки переподписываются через flatMapLatest активного профиля.
 * Если активного профиля нет — отдаём пустое состояние; навигация должна увести пользователя
 * на экран выбора профиля.
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val dishRepository: DishRepository,
    private val historyRepository: HistoryRepository,
    private val collectionRepository: CollectionRepository,
    private val profileRepository: ProfileRepository,
    private val settings: SettingsRepository,
    networkMonitor: NetworkMonitor
) : ViewModel() {

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _sortOrder = MutableStateFlow(SortOrder.DEFAULT)
    private val _manualSearchVersion = MutableStateFlow(0L)
    private val _searchTrigger = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val _isOnline = MutableStateFlow(true)

    init {
        viewModelScope.launch {
            settings.preferences.firstOrNull()?.let { prefs ->
                _sortOrder.value = prefs.defaultSortOrder
            }
        }
        viewModelScope.launch {
            networkMonitor.isOnline.collect { online -> _isOnline.value = online }
        }
    }

    private sealed interface SearchIntent {
        val query: String
        data class Auto(override val query: String) : SearchIntent
        data class Manual(override val query: String) : SearchIntent
    }

    private data class SearchDraft(val query: String, val manualSearchVersion: Long)

    private val rawSearchState: Flow<SearchState> = merge(
        _query
            .map { SearchDraft(it.trim(), _manualSearchVersion.value) }
            .debounce(DEBOUNCE_MS)
            .distinctUntilChanged()
            .filter { draft -> draft.manualSearchVersion == _manualSearchVersion.value }
            .map { draft -> SearchIntent.Auto(draft.query) },
        _searchTrigger.map { SearchIntent.Manual(_query.value.trim()) }
    ).flatMapLatest { intent -> buildSearchFlow(intent) }

    private val perProfileStreams: Flow<ProfileScopedData> =
        profileRepository.activeProfile.flatMapLatest { profile ->
            if (profile == null) flowOf(ProfileScopedData.EMPTY)
            else combine(
                historyRepository.observeViewedDishIds(profile.id),
                collectionRepository.observeAllCollectedDishIds(profile.id)
            ) { viewed, collected ->
                ProfileScopedData(profile, viewed, collected)
            }
        }

    val homeScreenState: StateFlow<HomeScreenState> = combine(
        rawSearchState.onStart { emit(SearchState.Empty()) },
        _sortOrder,
        perProfileStreams,
        _isOnline
    ) { search, order, scope, online ->
        HomeScreenState(
            searchState = applySorting(search, order),
            sortOrder = order,
            viewedDishIds = scope.viewedIds,
            collectedDishIds = scope.collectedIds,
            isOnline = online
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, HomeScreenState())

    fun changeQuery(text: String) {
        _query.value = text
    }

    fun changeSortOrder(order: SortOrder) {
        _sortOrder.value = order
        viewModelScope.launch { settings.setDefaultSort(order) }
    }

    fun doSearch() {
        _manualSearchVersion.value += 1
        _searchTrigger.tryEmit(Unit)
    }

    /**
     * Offline-first: данные для UI берутся из потока репозитория, который читает локальный кеш и
     * подмешивает статус синхронизации. Сеть в UI напрямую не попадает — она лишь обновляет кеш.
     */
    private fun buildSearchFlow(intent: SearchIntent): Flow<SearchState> {
        if (intent.query.isBlank()) {
            return flowOf(
                SearchState.Empty(
                    if (intent is SearchIntent.Manual) "Введите название блюда"
                    else DEFAULT_EMPTY_SEARCH_MESSAGE
                )
            )
        }
        return dishRepository.searchStream(intent.query)
            .map { snapshot -> snapshot.toSearchState(intent.query) }
            .catch { e ->
                if (e is CancellationException) throw e
                emit(SearchState.Failure("Не удалось выполнить поиск. Проверьте подключение и повторите попытку."))
            }
    }

    private fun SearchSnapshot.toSearchState(query: String): SearchState = when {
        dishes.isNotEmpty() -> SearchState.Found(
            dishes = dishes,
            // Источник = "сеть", только когда сеть реально обновила кеш; иначе показываем как кеш.
            source = if (status is SyncStatus.UpToDate) SearchSource.Network else SearchSource.Cache
        )
        status is SyncStatus.Refreshing -> SearchState.Loading
        status is SyncStatus.Stale -> SearchState.Failure(
            "Нет подключения и ничего не найдено в локальном кеше. " +
                "Подключитесь к сети, чтобы искать новые блюда."
        )
        else -> SearchState.Empty("По запросу \"$query\" ничего не найдено")
    }

    private fun applySorting(state: SearchState, order: SortOrder): SearchState {
        if (state !is SearchState.Found) return state
        return when (order) {
            SortOrder.DEFAULT -> state
            SortOrder.NAME_ASC -> state.copy(dishes = state.dishes.sortedBy { it.name.lowercase() })
            SortOrder.NAME_DESC -> state.copy(dishes = state.dishes.sortedByDescending { it.name.lowercase() })
        }
    }

    private data class ProfileScopedData(
        val profile: Profile?,
        val viewedIds: Set<String>,
        val collectedIds: Set<String>
    ) {
        companion object {
            val EMPTY = ProfileScopedData(null, emptySet(), emptySet())
        }
    }

    companion object {
        const val DEBOUNCE_MS = 500L
    }
}
