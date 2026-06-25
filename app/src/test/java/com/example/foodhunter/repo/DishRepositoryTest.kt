package com.example.foodhunter.repo

import com.example.foodhunter.model.Dish
import com.example.foodhunter.net.MealDbSearchResult
import com.example.foodhunter.testutil.FakeDishCacheDao
import com.example.foodhunter.testutil.FakeMealDbService
import com.example.foodhunter.testutil.MutableClock
import com.example.foodhunter.testutil.rawMealOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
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

    // --- searchStream: offline-first single source of truth ---

    @Test
    fun searchStream_online_writesNetworkResultsToCacheAndEmitsFromDb() = runTest {
        // TheMealDB ищет по названию, поэтому в кеш ложатся блюда, чьи имена матчат запрос.
        api.searchHandler = {
            MealDbSearchResult(
                meals = listOf(
                    rawMealOf("1", "Pad Thai", "Noodles"),
                    rawMealOf("2", "Thai Green Curry", "Curry")
                )
            )
        }

        val emissions = repo.searchStream("thai").take(2).toList()

        // 1) сразу отдаём то, что есть локально (пусто), со статусом "обновляем"
        assertTrue(emissions[0].status is SyncStatus.Refreshing)
        assertTrue(emissions[0].dishes.isEmpty())

        // 2) после сетевого обновления данные читаются ИЗ БД, статус — актуально
        assertTrue(emissions[1].status is SyncStatus.UpToDate)
        assertEquals(listOf("1", "2"), emissions[1].dishes.map { it.id }.sorted())

        // сеть лишь пополнила кеш сводками (без полной детализации)
        assertEquals(2, cache.items.value.size)
        assertTrue(cache.items.value.none { it.hasFullDetails })
    }

    @Test
    fun searchStream_offline_emitsCachedResultsWithStaleStatus() = runTest {
        cache.upsert(
            Dish(id = "9", name = "Roasted Lamb", thumb = "", category = "Lamb", area = "GB")
                .toCacheEntity(now = clock.now())
        )
        api.searchHandler = { throw IOException("offline") }

        val emissions = repo.searchStream("lamb").take(2).toList()

        val last = emissions.last()
        assertTrue(last.status is SyncStatus.Stale)
        assertEquals(listOf("9"), last.dishes.map { it.id })
    }

    @Test
    fun searchStream_nonIoNetworkError_stillFallsBackToCache() = runTest {
        // Раньше fallback срабатывал только на IOException. Теперь HTTP/парсинг-ошибки
        // тоже приводят к показу локальных данных, а не к общему провалу.
        cache.upsert(
            Dish(id = "5", name = "Beef Wellington", thumb = "", category = "Beef", area = "GB")
                .toCacheEntity(now = clock.now())
        )
        api.searchHandler = { throw IllegalStateException("HTTP 500 / broken json") }

        val last = repo.searchStream("beef").take(2).toList().last()

        assertTrue(last.status is SyncStatus.Stale)
        assertEquals(listOf("5"), last.dishes.map { it.id })
    }

    @Test
    fun searchStream_blankQuery_emitsEmptyUpToDate() = runTest {
        val snapshot = repo.searchStream("   ").first()

        assertEquals(SyncStatus.UpToDate, snapshot.status)
        assertTrue(snapshot.dishes.isEmpty())
        assertTrue(api.searchRequests.isEmpty())
    }

    // --- loadDetails ---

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
    fun loadDetails_nonIoError_withCache_returnsOfflineCacheOnly() = runTest {
        api.detailsHandler = {
            MealDbSearchResult(meals = listOf(rawMealOf("12", "Curry", "Curry", "IN", "Simmer")))
        }
        repo.loadDetails("12", ttlMs = TimeUnit.HOURS.toMillis(24))
        api.detailsHandler = { throw IllegalStateException("HTTP 503") }

        val result = repo.loadDetails("12", ttlMs = TimeUnit.HOURS.toMillis(24))

        assertTrue(result is DetailsResult.OfflineCacheOnly)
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

    // --- refreshStale: honest reporting for the background worker ---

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
        val report = repo.refreshStale(ttl, listOf("1", "2", "3"))

        assertEquals(3, report.refreshed)
        assertEquals(0, report.failed)
        cache.items.value.forEach { assertEquals(1_500L, it.fetchedAt) }
    }

    @Test
    fun refreshStale_networkFailure_reportedAsFailedNotSilentSuccess() = runTest {
        val ttl = 100L
        clock.current = 1_000L
        api.detailsHandler = {
            MealDbSearchResult(meals = listOf(rawMealOf("1", "Stew", "Stew", "AU", "Stir")))
        }
        repo.loadDetails("1", ttl)

        // блюдо протухло, а сеть теперь недоступна
        clock.current = 1_000L + ttl + 1
        api.detailsHandler = { throw IOException("offline") }

        val report = repo.refreshStale(ttl, listOf("1"))

        assertEquals(1, report.attempted)
        assertEquals(0, report.refreshed)
        assertEquals(1, report.failed)
        assertTrue(report.allAttemptsFailed)
    }

    @Test
    fun refreshStale_nothingStale_isNotTreatedAsFailure() = runTest {
        val report = repo.refreshStale(ttlMs = 100L, ids = emptyList())

        assertEquals(0, report.attempted)
        assertTrue(!report.allAttemptsFailed)
    }
}
