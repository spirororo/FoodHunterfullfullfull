package com.example.foodhunter.vm

import com.example.foodhunter.model.Dish
import com.example.foodhunter.repo.CollectionRepository
import com.example.foodhunter.repo.DishRepository
import com.example.foodhunter.repo.ProfileRepository
import com.example.foodhunter.repo.toCacheEntity
import com.example.foodhunter.testutil.FakeCollectionDao
import com.example.foodhunter.testutil.FakeDishCacheDao
import com.example.foodhunter.testutil.FakeMealDbService
import com.example.foodhunter.testutil.FakeProfileDao
import com.example.foodhunter.testutil.MainDispatcherRule
import com.example.foodhunter.testutil.MutableClock
import com.example.foodhunter.testutil.createSettingsRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AddToCollectionViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val api = FakeMealDbService()
    private val cache = FakeDishCacheDao()
    private val collectionDao = FakeCollectionDao(cache)
    private val profileDao = FakeProfileDao()
    private val clock = MutableClock(1_000L)
    private val settings = createSettingsRepository()

    private val dishRepo = DishRepository(api, cache, clock)
    private val collectionRepo = CollectionRepository(collectionDao, cache, clock)
    private val profileRepo = ProfileRepository(profileDao, settings, clock)

    private fun newVm() = AddToCollectionViewModel(profileRepo, collectionRepo, dishRepo)

    @Test
    fun createCollection_fromSheet_immediatelyAddsCurrentDish() = runTest {
        val profile = profileRepo.createProfile("Аня", "#FFB74D")
        profileRepo.activate(profile.id)
        cache.upsert(Dish("42", "Pizza", "", "Italian", "Italy").toCacheEntity(clock.now()))

        val vm = newVm()
        vm.bind("42")
        awaitState(vm) { it.profileId == profile.id && it.dishId == "42" }

        vm.createCollection("Любимое", "#81C784")

        awaitState(vm) { it.collections.size == 1 && it.containingIds.size == 1 }
        val created = vm.state.value.collections.first()
        assertEquals("Любимое", created.name)
        // именно та коллекция, что создали, содержит блюдо
        assertTrue(collectionRepo.isDishInCollection(created.id, "42"))
        assertTrue(created.id in vm.state.value.containingIds)
    }

    @Test
    fun toggle_addsThenRemovesDishFromExistingCollection() = runTest {
        val profile = profileRepo.createProfile("Боб", "#81C784")
        profileRepo.activate(profile.id)
        val collection = collectionRepo.createCollection(profile.id, "Завтраки", "#FFB74D")
        cache.upsert(Dish("7", "Omelette", "", "Breakfast", "FR").toCacheEntity(clock.now()))

        val vm = newVm()
        vm.bind("7")
        awaitState(vm) { it.collections.any { c -> c.id == collection.id } }

        vm.toggle(collection.id)
        awaitState(vm) { collection.id in it.containingIds }

        vm.toggle(collection.id)
        awaitState(vm) { collection.id !in it.containingIds }
    }

    private suspend fun awaitState(
        vm: AddToCollectionViewModel,
        predicate: (AddToCollectionState) -> Boolean
    ) {
        repeat(200) {
            if (predicate(vm.state.value)) return
            delay(10)
        }
        throw AssertionError("State did not satisfy predicate. Last: ${vm.state.value}")
    }
}
