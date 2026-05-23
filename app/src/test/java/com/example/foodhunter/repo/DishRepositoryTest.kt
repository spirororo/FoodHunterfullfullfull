package com.example.foodhunter.repo

import com.example.foodhunter.model.Dish
import com.example.foodhunter.net.MealDbSearchResult
import com.example.foodhunter.testutil.FakeDishCacheDao
import com.example.foodhunter.testutil.FakeMealDbService
import com.example.foodhunter.testutil.MutableClock
import com.example.foodhunter.testutil.rawMealOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.TimeUnit

class DishRepositoryTest {

    private val cache = FakeDishCacheDao()
    private val api = FakeMealDbService()
    private val clock = MutableClock(start = 1_000L)
    private val repo = DishRepository(api, cache, clock)

    @Test
    fun search_online_returnsNetworkResultAndPopulatesCacheSummaries() = runTest {
        api.searchHandler = {
            MealDbSearchResult(
                meals = listOf(
                    rawMealOf("1", "Pad Thai", "Noodles"),
                    rawMealOf("2", "Tom Yum", "Soup")
                )
            )
        }

        val result = repo.search("thai")

        assertTrue(result is SearchResult.Network)
        assertEquals(2, result.dishes.size)
        assertEquals(2, cache.items.value.size)
        assertTrue(cache.items.value.none { it.hasFullDetails })
    }

    @Test
    fun search_offline_fallsBackToCacheAndReportsIoException() = runTest {
        cache.upsert(
            Dish(id = "9", name = "Roasted Lamb", thumb = "", category = "Lamb", area = "GB")
                .toCacheEntity(now = clock.now())
        )
        api.searchHandler = { throw IOException("offline") }

        val result = repo.search("lamb")

        assertTrue(result is SearchResult.Offline)
        result as SearchResult.Offline
        assertEquals(listOf("9"), result.dishes.map { it.id })
    }

    @Test
    fun loadDetails_freshFromNetwork_persistsFullDetailsInCache() = runTest {
        api.detailsHandler = {
            MealDbSearchResult(
                meals = listOf(
                    rawMealOf(
                        id = "10",
                        name = "Pizza Margherita",
                        category = "Italian",
                        area = "Italy",
                        instructions = "Bake it",
                        ingredients = listOf("Tomato" to "1 can", "Mozzarella" to "200 g")
                    )
                )
            )
        }

        val result = repo.loadDetails("10", ttlMs = TimeUnit.HOURS.toMillis(24))

        assertTrue(result is DetailsResult.Fresh)
        val cached = cache.getById("10")
        assertNotNull(cached)
        assertTrue(cached!!.hasFullDetails)
    }

    @Test
    fun loadDetails_offlineWithCache_returnsOfflineCacheOnly() = runTest {
        api.detailsHandler = {
            MealDbSearchResult(
                meals = listOf(
                    rawMealOf("11", "Soup", "Soup", "Russia", "Cook it")
                )
            )
        }
        repo.loadDetails("11", ttlMs = TimeUnit.HOURS.toMillis(24))
        api.detailsHandler = { throw IOException("offline") }

        val result = repo.loadDetails("11", ttlMs = TimeUnit.HOURS.toMillis(24))

        assertTrue(result is DetailsResult.OfflineCacheOnly)
        assertEquals("Soup", (result as DetailsResult.OfflineCacheOnly).details.name)
    }

    @Test
    fun loadDetails_offlineWithoutCache_returnsNetworkErrorNoCache() = runTest {
        api.detailsHandler = { throw IOException("offline") }

        val result = repo.loadDetails("does-not-exist", ttlMs = TimeUnit.HOURS.toMillis(24))

        assertTrue(result is DetailsResult.NetworkErrorNoCache)
    }

    @Test
    fun loadDetails_apiReturnsNoMeal_returnsNotFound() = runTest {
        api.detailsHandler = { MealDbSearchResult(meals = emptyList()) }

        val result = repo.loadDetails("missing", ttlMs = TimeUnit.HOURS.toMillis(24))

        assertEquals(DetailsResult.NotFound, result)
    }

    @Test
    fun refreshStale_onlyRefreshesItemsOlderThanTtl_andOnlyThoseInPassedSet() = runTest {
        val ttl = 100L
        api.detailsHandler = { id ->
            MealDbSearchResult(meals = listOf(rawMealOf(id, "Stew $id", "Stew", "AU", "Stir")))
        }
        clock.current = 1_000L
        repo.loadDetails("1", ttl)
        repo.loadDetails("2", ttl)
        clock.current = 1_200L
        repo.loadDetails("3", ttl)

        clock.current = 1_500L
        val refreshed = repo.refreshStale(ttl, listOf("1", "2", "3"))

        assertEquals(3, refreshed)
        cache.items.value.forEach { assertEquals(1_500L, it.fetchedAt) }
    }
}
