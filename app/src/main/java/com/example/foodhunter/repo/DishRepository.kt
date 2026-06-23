package com.example.foodhunter.repo

import com.example.foodhunter.db.dao.DishCacheDao
import com.example.foodhunter.model.Dish
import com.example.foodhunter.model.DishDetails
import com.example.foodhunter.net.MealDbService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Репозиторий блюд: offline-first.
 *
 * Логика:
 * - При [search] сначала пытаемся через сеть. В случае [IOException] / отсутствия сети
 *   падаем на локальный поиск по кешу.
 * - [loadDetails] всегда сперва возвращает кеш (если он есть), а затем пытается обновить из сети.
 *   Сетевой ответ сохраняется в кеш и переопределяет ответ репозитория.
 * - Кеш не относится к конкретному профилю — это общий пул блюд. Принадлежность к коллекциям,
 *   истории, заметкам определяется в других DAO.
 */
@Singleton
class DishRepository @Inject constructor(
    private val api: MealDbService,
    private val cache: DishCacheDao,
    private val clock: Clock
) {

    suspend fun search(query: String): SearchResult = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext SearchResult.Network(emptyList())
        try {
            val raw = api.findByName(trimmed).meals.orEmpty()
            val dishes = raw.map { it.toDish() }
            val now = clock.now()
            raw.forEach { meal ->
                val summary = meal.toDish().toCacheEntity(now)
                cache.insertIfMissing(summary)
            }
            SearchResult.Network(dishes)
        } catch (e: IOException) {
            val cached = cache.searchByName(trimmed)
            SearchResult.Offline(cached.map { it.toDish() }, e)
        }
    }

    /**
     * Загрузка деталей блюда. Может вернуть как только что полученное, так и закешированное
     * с пометкой о том, что это fallback.
     */
    suspend fun loadDetails(id: String, ttlMs: Long): DetailsResult = withContext(Dispatchers.IO) {
        val cachedEntity = cache.getById(id)
        val cachedDetails = cachedEntity?.takeIf { it.hasFullDetails }?.toDetails(clock.now(), ttlMs)
        try {
            val raw = api.getById(id).meals?.firstOrNull()
            if (raw == null) {
                if (cachedDetails != null) DetailsResult.OfflineCacheOnly(cachedDetails, error = null)
                else DetailsResult.NotFound
            } else {
                val now = clock.now()
                val fresh = raw.toDishDetails(now)
                cache.upsert(fresh.toCacheEntity(now))
                DetailsResult.Fresh(fresh)
            }
        } catch (e: IOException) {
            if (cachedDetails != null) DetailsResult.OfflineCacheOnly(cachedDetails, error = e)
            else DetailsResult.NetworkErrorNoCache(e)
        }
    }

    /** Реактивно отдаёт кеш блюда (с проставленным [DishDetails.isStale]). */
    fun observeCachedDetails(id: String, ttlMs: Long): Flow<DishDetails?> =
        cache.observeById(id).map { entity ->
            if (entity == null || !entity.hasFullDetails) null
            else entity.toDetails(clock.now(), ttlMs)
        }

    /** Возвращает текущий кеш (превью), без блокирования вызывающего на Flow. */
    suspend fun peekCachedDish(id: String): Dish? = withContext(Dispatchers.IO) {
        cache.getById(id)?.toDish()
    }

    suspend fun peekCachedDetails(id: String, ttlMs: Long): DishDetails? = withContext(Dispatchers.IO) {
        cache.getById(id)?.takeIf { it.hasFullDetails }?.toDetails(clock.now(), ttlMs)
    }

    private suspend fun refreshOne(id: String): Boolean {
        val raw = api.getById(id).meals?.firstOrNull() ?: return false
        val now = clock.now()
        cache.upsert(raw.toDishDetails(now).toCacheEntity(now))
        return true
    }

    /**
     * Используется фоновым воркером: тянет из сети все блюда, которые "протухли".
     * Возвращает число успешно обновлённых.
     */
    suspend fun refreshStale(ttlMs: Long, ids: Collection<String>): Int = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext 0
        val now = clock.now()
        val staleIds = ids.intersect(cache.staleFullDetailIds(now - ttlMs).toSet())
        var ok = 0
        for (id in staleIds) {
            try {
                if (refreshOne(id)) ok++
            } catch (_: IOException) {
                continue
            } catch (_: Exception) {
                continue
            }
        }
        ok
    }
}

sealed interface SearchResult {
    val dishes: List<Dish>

    data class Network(override val dishes: List<Dish>) : SearchResult
    data class Offline(override val dishes: List<Dish>, val error: IOException) : SearchResult
}

sealed interface DetailsResult {
    data class Fresh(val details: DishDetails) : DetailsResult
    data class OfflineCacheOnly(val details: DishDetails, val error: IOException?) : DetailsResult
    data class NetworkErrorNoCache(val error: IOException) : DetailsResult
    data object NotFound : DetailsResult
}
