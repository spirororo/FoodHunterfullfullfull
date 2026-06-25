package com.example.foodhunter.repo

import app.cash.turbine.test
import com.example.foodhunter.model.Dish
import com.example.foodhunter.testutil.FakeCollectionDao
import com.example.foodhunter.testutil.FakeDishCacheDao
import com.example.foodhunter.testutil.MutableClock
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CollectionRepositoryTest {

    private val cache = FakeDishCacheDao()
    private val dao = FakeCollectionDao(cache)
    private val clock = MutableClock(1_000L)
    private val repo = CollectionRepository(dao, cache, clock)

    private val profileA = "profile-a"
    private val profileB = "profile-b"

    private val dish = Dish(
        id = "100", name = "Lasagna", thumb = "img", category = "Pasta", area = "Italy"
    )

    @Test
    fun createCollection_assignsSequentialSortIndices_perProfile() = runTest {
        val first = repo.createCollection(profileA, "Завтраки", "#FFB74D")
        clock.advance(10)
        val second = repo.createCollection(profileA, "Ужины", "#81C784")
        clock.advance(10)
        val otherProfile = repo.createCollection(profileB, "Завтраки", "#64B5F6")

        assertEquals(0, first.sortIndex)
        assertEquals(1, second.sortIndex)
        assertEquals(0, otherProfile.sortIndex)
    }

    @Test
    fun addDishToCollection_alsoCachesDishSummary() = runTest {
        val collection = repo.createCollection(profileA, "Wishlist", "#FFB74D")

        repo.addDishToCollection(collection.id, dish, details = null)

        assertNotNull(cache.getById(dish.id))
        assertTrue(repo.isDishInCollection(collection.id, dish.id))
    }

    @Test
    fun removeDishFromCollection_dropsRelationButKeepsCacheEntry() = runTest {
        val collection = repo.createCollection(profileA, "Wishlist", "#FFB74D")
        repo.addDishToCollection(collection.id, dish, details = null)

        repo.removeDishFromCollection(collection.id, dish.id)

        assertFalse(repo.isDishInCollection(collection.id, dish.id))
        assertNotNull(cache.getById(dish.id))
    }

    @Test
    fun observeAllCollectedDishIds_isReactiveAndScopedPerProfile() = runTest {
        val a1 = repo.createCollection(profileA, "A1", "#FFB74D")
        val b1 = repo.createCollection(profileB, "B1", "#64B5F6")
        repo.observeAllCollectedDishIds(profileA).test {
            assertEquals(emptySet<String>(), awaitItem())
            repo.addDishToCollection(a1.id, dish)
            assertEquals(setOf("100"), awaitItem())
            repo.addDishToCollection(b1.id, dish.copy(id = "200", name = "X"))
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun observeCollectionsContaining_filtersByProfile() = runTest {
        val a1 = repo.createCollection(profileA, "Завтрак", "#FFB74D")
        val b1 = repo.createCollection(profileB, "Завтрак", "#64B5F6")
        repo.addDishToCollection(a1.id, dish)
        repo.addDishToCollection(b1.id, dish)

        repo.observeCollectionsContaining(profileA, dish.id).test {
            assertEquals(listOf(a1.id), awaitItem().map { it.id })
            cancelAndIgnoreRemainingEvents()
        }
    }
}
