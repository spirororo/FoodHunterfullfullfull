package com.example.foodhunter.vm

import com.example.foodhunter.model.Dish
import com.example.foodhunter.model.DishDetails
import com.example.foodhunter.net.MealDbSearchResult
import com.example.foodhunter.repo.CollectionRepository
import com.example.foodhunter.repo.DishRepository
import com.example.foodhunter.repo.HistoryRepository
import com.example.foodhunter.repo.NoteRepository
import com.example.foodhunter.repo.ProfileRepository
import com.example.foodhunter.repo.toCacheEntity
import com.example.foodhunter.testutil.FakeCollectionDao
import com.example.foodhunter.testutil.FakeDishCacheDao
import com.example.foodhunter.testutil.FakeHistoryDao
import com.example.foodhunter.testutil.FakeMealDbService
import com.example.foodhunter.testutil.FakeNoteDao
import com.example.foodhunter.testutil.FakeProfileDao
import com.example.foodhunter.testutil.MainDispatcherRule
import com.example.foodhunter.testutil.MutableClock
import com.example.foodhunter.testutil.createSettingsRepository
import com.example.foodhunter.testutil.rawMealOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException
import java.util.concurrent.TimeUnit

class DishDetailViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val api = FakeMealDbService()
    private val cache = FakeDishCacheDao()
    private val historyDao = FakeHistoryDao(cache)
    private val noteDao = FakeNoteDao(cache)
    private val collectionDao = FakeCollectionDao(cache)
    private val profileDao = FakeProfileDao()
    private val clock = MutableClock(1_000L)
    private val settings = createSettingsRepository()

    private val dishRepo = DishRepository(api, cache, clock)
    private val historyRepo = HistoryRepository(historyDao, cache, clock)
    private val noteRepo = NoteRepository(noteDao, cache, clock)
    private val collectionRepo = CollectionRepository(collectionDao, cache, clock)
    private val profileRepo = ProfileRepository(profileDao, settings, clock)

    private fun newVm() = DishDetailViewModel(
        dishRepo, historyRepo, noteRepo, collectionRepo, profileRepo, settings
    )

    @Test
    fun openDish_freshFromNetwork_emitsReadyAndRecordsHistory() = runTest {
        val profile = profileRepo.createProfile("Аня", "#FFB74D")
        profileRepo.activate(profile.id)
        api.detailsHandler = {
            MealDbSearchResult(
                listOf(rawMealOf("7", "Pizza", "Italian", "Italy", "Bake it"))
            )
        }
        val vm = newVm()

        vm.openDish("7")

        assertDetailEventually(vm) {
            it is DetailState.Ready && it.dish.id == "7" && !it.isFromCache
        }
        assertTrue(historyDao.entries.value.any { it.profileId == profile.id && it.dishId == "7" })
    }

    @Test
    fun openDish_offlineWithCache_returnsCachedDetailsWithStaleFlag() = runTest {
        val profile = profileRepo.createProfile("Боб", "#81C784")
        profileRepo.activate(profile.id)

        // Bootstrap full cache entry
        clock.current = 1_000L
        api.detailsHandler = {
            MealDbSearchResult(listOf(rawMealOf("8", "Burger", "Fast", "US", "Grill")))
        }
        val warmVm = newVm()
        warmVm.openDish("8")
        assertDetailEventually(warmVm) { it is DetailState.Ready }

        // Now go offline + advance time past TTL
        api.detailsHandler = { throw IOException("offline") }
        clock.current = 1_000L + TimeUnit.HOURS.toMillis(48)

        val vm = newVm()
        vm.openDish("8")

        assertDetailEventually(vm) {
            it is DetailState.Ready && it.isFromCache && it.isStale
        }
    }

    @Test
    fun openDish_offlineWithoutCache_returnsFailure() = runTest {
        api.detailsHandler = { throw IOException("offline") }
        val vm = newVm()

        vm.openDish("does-not-exist")

        assertDetailEventually(vm) {
            it is DetailState.Failure
        }
    }

    @Test
    fun setNote_persistsForActiveProfileAndIsObservedReactively() = runTest {
        val profile = profileRepo.createProfile("Cat", "#FFB74D")
        profileRepo.activate(profile.id)
        api.detailsHandler = {
            MealDbSearchResult(listOf(rawMealOf("9", "Pho", "Soup", "VN", "Boil")))
        }
        val vm = newVm()
        vm.openDish("9")
        assertDetailEventually(vm) { it is DetailState.Ready }

        vm.setNote("оставить дольше")

        assertDetailEventually(vm) {
            it is DetailState.Ready && it.noteText == "оставить дольше"
        }
    }

    @Test
    fun toggleCollection_addsAndRemovesDishFromCollection_reflectedInState() = runTest {
        val profile = profileRepo.createProfile("Cat", "#FFB74D")
        profileRepo.activate(profile.id)
        val collection = collectionRepo.createCollection(profile.id, "Любимое", "#FFB74D")
        api.detailsHandler = {
            MealDbSearchResult(listOf(rawMealOf("10", "Tiramisu", "Dessert", "IT", "Layer")))
        }
        val vm = newVm()
        vm.openDish("10")
        assertDetailEventually(vm) { it is DetailState.Ready }

        vm.toggleCollection(collection.id)
        assertDetailEventually(vm) {
            it is DetailState.Ready && it.collectionsWithDish.any { c -> c.id == collection.id }
        }

        vm.toggleCollection(collection.id)
        assertDetailEventually(vm) {
            it is DetailState.Ready && it.collectionsWithDish.none { c -> c.id == collection.id }
        }
    }

    @Test
    fun retry_afterFailure_recoversWhenNetworkBack() = runTest {
        api.detailsHandler = { throw IOException("offline") }
        val vm = newVm()
        vm.openDish("11")
        assertDetailEventually(vm) { it is DetailState.Failure }

        api.detailsHandler = {
            MealDbSearchResult(listOf(rawMealOf("11", "Risotto", "Italian", "Italy", "Stir")))
        }
        vm.retry()

        assertDetailEventually(vm) {
            it is DetailState.Ready && it.dish.id == "11" && !it.isFromCache
        }
    }

    private suspend fun assertDetailEventually(
        vm: DishDetailViewModel,
        predicate: (DetailState) -> Boolean
    ) {
        repeat(200) {
            if (predicate(vm.detailState.value)) return
            delay(10)
        }
        throw AssertionError("Detail state did not satisfy predicate. Last value: ${vm.detailState.value}")
    }
}
