package com.example.foodhunter.repo

import app.cash.turbine.test
import com.example.foodhunter.model.Dish
import com.example.foodhunter.testutil.FakeDishCacheDao
import com.example.foodhunter.testutil.FakeHistoryDao
import com.example.foodhunter.testutil.MutableClock
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class HistoryRepositoryTest {

    private val cache = FakeDishCacheDao()
    private val dao = FakeHistoryDao(cache)
    private val clock = MutableClock(1_000L)
    private val repo = HistoryRepository(dao, cache, clock)

    private fun dish(id: String, name: String = "Dish $id") = Dish(
        id = id, name = name, thumb = "", category = null, area = null
    )

    @Test
    fun recordView_replacesExistingRowAndCachesDish() = runTest {
        clock.current = 1_000L
        repo.recordView("p1", dish("1", "Old"))
        clock.current = 2_000L
        repo.recordView("p1", dish("1", "Fresh"))

        repo.observeForProfile("p1").test {
            val entries = awaitItem()
            assertEquals(1, entries.size)
            assertEquals(2_000L, entries.single().openedAt)
            cancelAndIgnoreRemainingEvents()
        }
        assertNotNull(cache.getById("1"))
    }

    @Test
    fun history_isIsolatedPerProfile() = runTest {
        repo.recordView("p1", dish("1"))
        repo.recordView("p2", dish("1"))
        repo.recordView("p2", dish("2"))

        repo.observeViewedDishIds("p1").test {
            assertEquals(setOf("1"), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
        repo.observeViewedDishIds("p2").test {
            assertEquals(setOf("1", "2"), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun clearAll_onlyAffectsRequestedProfile() = runTest {
        repo.recordView("p1", dish("1"))
        repo.recordView("p2", dish("2"))

        repo.clearAll("p1")

        repo.observeForProfile("p1").test {
            assertEquals(emptyList<Any>(), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
        repo.observeForProfile("p2").test {
            assertEquals(listOf("2"), awaitItem().map { it.dish.id })
            cancelAndIgnoreRemainingEvents()
        }
    }
}
