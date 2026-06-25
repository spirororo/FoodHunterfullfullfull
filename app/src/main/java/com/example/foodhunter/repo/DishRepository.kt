package com.example.foodhunter.repo

import com.example.foodhunter.db.dao.DishCacheDao
import com.example.foodhunter.model.Dish
import com.example.foodhunter.model.DishDetails
import com.example.foodhunter.net.MealDbService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Репозиторий блюд — построен по принципу offline-first (single source of truth = локальная БД).
 *
 * Контракт:
 * - [searchStream]: UI читает результаты ВСЕГДА из локального кеша (Room). Сеть не отдаётся в UI
 *   напрямую — она лишь обновляет кеш, после чего реактивный поток заново эмитит данные из БД.
 *   Так без сети поиск работает по уже сохранённым блюдам, а при наличии сети кеш просто свежеет.
 * - [loadDetails]: возвращает кеш (если есть) и пытается обновить из сети; ошибки сети/сервера
 *   приводят к offline-fallback на кеш, а не к жёсткому провалу.
 * - Кеш не относится к конкретному профилю — это общий пул блюд. Принадлежность к коллекциям,
 *   истории, заметкам определяется в других DAO.
 */
@Singleton
class DishRepository @Inject constructor(
    private val api: MealDbService,
    private val cache: DishCacheDao,
    private val clock: Clock
) {

    /**
     * Offline-first поиск. Источник истины — локальная БД:
     *  1. сразу отдаём то, что уже есть в кеше ([SyncStatus.Refreshing]);
     *  2. идём в сеть и пишем результат в кеш (обновляя сводки уже известных блюд);
     *  3. подписываемся на кеш и эмитим из него с финальным статусом
     *     ([SyncStatus.UpToDate] — сеть обновила БД, либо [SyncStatus.Stale] — сеть недоступна,
     *     показываем локальные данные).
     */
    fun searchStream(query: String): Flow<SearchSnapshot> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return flowOf(SearchSnapshot(emptyList(), SyncStatus.UpToDate))
        }
        return flow {
            emit(SearchSnapshot(cache.searchByName(trimmed).map { it.toDish() }, SyncStatus.Refreshing))

            val status = try {
                val raw = api.findByName(trimmed).meals.orEmpty()
                cacheSearchSummaries(raw.map { it.toDish() })
                SyncStatus.UpToDate
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Намеренно широкая обработка: оффлайн (IOException), HTTP-ошибки,
                // битый JSON и т.п. — всё это повод показать локальные данные, а не общий фейл.
                SyncStatus.Stale(e)
            }

            emitAll(
                cache.observeByName(trimmed).map { rows ->
                    SearchSnapshot(rows.map { it.toDish() }, status)
                }
            )
        }
    }

    private suspend fun cacheSearchSummaries(dishes: List<Dish>) {
        if (dishes.isEmpty()) return
        val now = clock.now()
        // Новые блюда добавляем как сводки, не затирая полную детализацию ранее закешированных.
        cache.insertAllIfMissing(dishes.map { it.toCacheEntity(now) })
        // Для уже известных блюд освежаем сводку (название/превью/категория/регион).
        dishes.forEach { dish ->
            cache.updateSummary(dish.id, dish.name, dish.thumb, dish.category, dish.area)
        }
    }

    /**
     * Загрузка деталей блюда. Может вернуть как только что полученное, так и закешированное
     * с пометкой о том, что это fallback. Ошибки сети/сервера не валят сценарий, если есть кеш.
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
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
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
     * Возвращает подробный отчёт ([RefreshReport]), чтобы воркер мог честно отличить
     * "обновлять было нечего / всё прошло" от "сеть не дала обновить кеш" и при необходимости
     * вернуть retry, а не ложный success.
     */
    suspend fun refreshStale(ttlMs: Long, ids: Collection<String>): RefreshReport =
        withContext(Dispatchers.IO) {
            if (ids.isEmpty()) return@withContext RefreshReport.NOTHING
            val now = clock.now()
            val staleIds = ids.intersect(cache.staleFullDetailIds(now - ttlMs).toSet())
            var refreshed = 0
            var failed = 0
            for (id in staleIds) {
                try {
                    if (refreshOne(id)) refreshed++
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Любая ошибка обновления (сеть, HTTP, парсинг) — это неуспех конкретного блюда.
                    failed++
                }
            }
            RefreshReport(attempted = staleIds.size, refreshed = refreshed, failed = failed)
        }
}

/**
 * Снимок поиска: список блюд берётся из локальной БД, [status] описывает, что с синхронизацией.
 */
data class SearchSnapshot(
    val dishes: List<Dish>,
    val status: SyncStatus
)

sealed interface SyncStatus {
    /** Идёт обновление из сети; показываем то, что уже есть в кеше. */
    data object Refreshing : SyncStatus

    /** Сеть успешно обновила кеш — данные актуальны. */
    data object UpToDate : SyncStatus

    /** Сеть/сервер недоступны — отдаём локальные данные как есть. */
    data class Stale(val error: Throwable) : SyncStatus
}

/** Итог фонового обновления кеша. */
data class RefreshReport(
    val attempted: Int,
    val refreshed: Int,
    val failed: Int
) {
    /** Были блюда на обновление, но ни одно не удалось — кеш не стал свежее. */
    val allAttemptsFailed: Boolean get() = attempted > 0 && refreshed == 0 && failed > 0

    companion object {
        val NOTHING = RefreshReport(attempted = 0, refreshed = 0, failed = 0)
    }
}

sealed interface DetailsResult {
    data class Fresh(val details: DishDetails) : DetailsResult
    data class OfflineCacheOnly(val details: DishDetails, val error: Throwable?) : DetailsResult
    data class NetworkErrorNoCache(val error: Throwable) : DetailsResult
    data object NotFound : DetailsResult
}
