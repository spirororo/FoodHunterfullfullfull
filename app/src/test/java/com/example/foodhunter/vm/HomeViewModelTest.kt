package com.example.foodhunter.vm

import com.example.foodhunter.model.Dish
import com.example.foodhunter.net.MealDbSearchResult
import app.cash.turbine.test
import com.example.foodhunter.repo.CollectionRepository
import com.example.foodhunter.repo.DishRepository
import com.example.foodhunter.repo.HistoryRepository
import com.example.foodhunter.repo.ProfileRepository
import com.example.foodhunter.repo.toCacheEntity
import com.example.foodhunter.testutil.FakeCollectionDao
import com.example.foodhunter.testutil.FakeDishCacheDao
import com.example.foodhunter.testutil.FakeHistoryDao
import com.example.foodhunter.testutil.FakeMealDbService
import com.example.foodhunter.testutil.FakeNetworkMonitor
import com.example.foodhunter.testutil.FakeNoteDao
import com.example.foodhunter.testutil.FakeProfileDao
import com.example.foodhunter.testutil.MainDispatcherRule
import com.example.foodhunter.testutil.MutableClock
import com.example.foodhunter.testutil.createSettingsRepository
import com.example.foodhunter.testutil.rawMealOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val api = FakeMealDbService()
    private val cache = FakeDishCacheDao()
    private val historyDao = FakeHistoryDao(cache)
    private val collectionDao = FakeCollectionDao(cache)
    private val noteDao = FakeNoteDao(cache)
    private val profileDao = FakeProfileDao()
    private val networkMonitor = FakeNetworkMonitor(initial = true)
    private val clock = MutableClock(1_000L)

    private val settings = createSettingsRepository()
    private val dishRepo = DishRepository(api, cache, clock)
    private val historyRepo = HistoryRepository(historyDao, cache, clock)
    private val collectionRepo = CollectionRepository(collectionDao, cache, clock)
    private val profileRepo = ProfileRepository(profileDao, settings, clock)

    private fun newVm(): HomeViewModel = HomeViewModel(
        dishRepository = dishRepo,
        historyRepository = historyRepo,
        collectionRepository = collectionRepo,
        profileRepository = profileRepo,
        settings = settings,
        networkMonitor = networkMonitor
    )

    @Test
    fun initialState_isEmptyWithoutActiveProfile() = runTest {
        val vm = newVm()

        val state = vm.homeScreenState.value
        assertEquals("", vm.query.value)
        assertEquals(SearchState.Empty(), state.searchState)
        assertEquals(SortOrder.DEFAULT, state.sortOrder)
        assertTrue(state.viewedDishIds.isEmpty())
        assertTrue(state.collectedDishIds.isEmpty())
    }

    @Test
    fun doSearch_blankQuery_doesNotCallApi() = runTest {
        val vm = newVm()
        vm.doSearch()
        assertEquals(emptyList<String>(), api.searchRequests)
        val state = vm.homeScreenState.value.searchState
        assertEquals(SearchState.Empty("Введите название блюда"), state)
    }

    @Test
    fun doSearch_online_emitsEmptyLoadingFound() = runTest {
        api.searchHandler = {
            MealDbSearchResult(listOf(rawMealOf("1", "Pad Thai", "Noodles")))
        }
        val vm = newVm()
        val emissions = mutableListOf<SearchState>()

        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.homeScreenState.map { it.searchState }.take(3).toList(emissions)
        }

        vm.changeQuery("thai")
        vm.doSearch()
        job.join()

        assertEquals(SearchState.Empty(), emissions[0])
        assertEquals(SearchState.Loading, emissions[1])
        val found = emissions[2]
        assertTrue(found is SearchState.Found)
        assertEquals(SearchSource.Network, (found as SearchState.Found).source)
        assertEquals(listOf("1"), found.dishes.map { it.id })
    }

    @Test
    fun doSearch_offline_emitsCacheSource() = runTest {
        cache.upsert(
            Dish("1", "Pad Thai", "", "Noodles", "Thai").toCacheEntity(now = 0L)
        )
        api.searchHandler = { throw IOException("offline") }

        val vm = newVm()
        val emissions = mutableListOf<SearchState>()

        // Offline-first: при наличии кеша мы сразу показываем локальные результаты,
        // без промежуточного Loading. Поэтому различимых состояния два: Empty -> Found(Cache).
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.homeScreenState.map { it.searchState }.take(2).toList(emissions)
        }

        vm.changeQuery("thai")
        vm.doSearch()
        job.join()

        val found = emissions.last() as SearchState.Found
        assertEquals(SearchSource.Cache, found.source)
        assertEquals(listOf("1"), found.dishes.map { it.id })
    }

    @Test
    fun changeSortOrder_reordersFoundDishes() = runTest {
        // Имена содержат запрос — offline-first поиск читает из БД по name LIKE %query%.
        api.searchHandler = {
            MealDbSearchResult(
                listOf(
                    rawMealOf("1", "Banana Cake", "Dessert"),
                    rawMealOf("2", "Apple Cake", "Dessert")
                )
            )
        }
        val vm = newVm()

        vm.changeQuery("cake")
        vm.doSearch()
        assertSearchStateEventually(vm) {
            it is SearchState.Found && it.dishes.size == 2
        }

        vm.changeSortOrder(SortOrder.NAME_DESC)
        assertSearchStateEventually(vm) {
            it is SearchState.Found && it.dishes.first().name == "Banana Cake"
        }
    }

    @Test
    fun homeState_reactivelyUpdatesViewedDishIds_fromHistory_forActiveProfile() = runTest {
        val profile = profileRepo.createProfile("Аня", "#FFB74D")
        profileRepo.activate(profile.id)
        val vm = newVm()

        assertTrue(vm.homeScreenState.value.viewedDishIds.isEmpty())

        historyRepo.recordView(profile.id, Dish("42", "Pizza", "", "Italian", null))

        assertStateEventually(vm) { it.viewedDishIds.contains("42") }
    }

    @Test
    fun homeState_reactivelyUpdatesCollectedDishIds_perActiveProfile() = runTest {
        val profile = profileRepo.createProfile("Боб", "#81C784")
        profileRepo.activate(profile.id)
        val collection = collectionRepo.createCollection(profile.id, "Любимое", "#FFB74D")
        val vm = newVm()

        assertTrue(vm.homeScreenState.value.collectedDishIds.isEmpty())

        collectionRepo.addDishToCollection(
            collection.id,
            Dish("7", "Risotto", "", "Italian", null)
        )

        assertStateEventually(vm) { it.collectedDishIds.contains("7") }
    }

    @Test
    fun offlineStatus_reflectedInState() = runTest {
        val vm = newVm()
        assertTrue(vm.homeScreenState.value.isOnline)

        networkMonitor.setOnline(false)

        assertStateEventually(vm) { !it.isOnline }
    }

    @Test
    fun emptyApiResponse_emitsEmptyWithQuotedQuery() = runTest {
        val vm = newVm()
        vm.changeQuery("unknown")
        vm.doSearch()
        assertSearchStateEventually(vm) {
            it is SearchState.Empty && it.msg.contains("unknown")
        }
    }

    @Test
    fun changeSortOrder_persistsAsDefaultSort() = runTest {
        val vm = newVm()
        vm.changeSortOrder(SortOrder.NAME_DESC)

        settings.preferences.test {
            var current = awaitItem()
            while (current.defaultSortOrder != SortOrder.NAME_DESC) {
                current = awaitItem()
            }
            cancelAndIgnoreRemainingEvents()
        }
    }

    private suspend fun assertSearchStateEventually(
        vm: HomeViewModel,
        predicate: (SearchState) -> Boolean
    ) {
        repeat(200) {
            if (predicate(vm.homeScreenState.value.searchState)) return
            kotlinx.coroutines.delay(10)
        }
        throw AssertionError("Search state did not satisfy predicate. Last value: ${vm.homeScreenState.value.searchState}")
    }

    private suspend fun assertStateEventually(
        vm: HomeViewModel,
        predicate: (HomeScreenState) -> Boolean
    ) {
        repeat(200) {
            if (predicate(vm.homeScreenState.value)) return
            kotlinx.coroutines.delay(10)
        }
        throw AssertionError("Home state did not satisfy predicate. Last value: ${vm.homeScreenState.value}")
    }
}
