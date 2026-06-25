package com.example.foodhunter.repo

import com.example.foodhunter.db.dao.DishCacheDao
import com.example.foodhunter.db.dao.HistoryDao
import com.example.foodhunter.db.entities.HistoryEntity
import com.example.foodhunter.model.Dish
import com.example.foodhunter.model.HistoryEntry
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class HistoryRepository @Inject constructor(
    private val historyDao: HistoryDao,
    private val dishCache: DishCacheDao,
    private val clock: Clock
) {

    fun observeForProfile(profileId: String): Flow<List<HistoryEntry>> =
        historyDao.observeForProfile(profileId).map { rows ->
            rows.map { it.toHistoryEntry() }
        }

    fun observeViewedDishIds(profileId: String): Flow<Set<String>> =
        historyDao.observeDishIds(profileId).map { it.toSet() }

    suspend fun recordView(profileId: String, dish: Dish) {
        val now = clock.now()
        dishCache.insertIfMissing(dish.toCacheEntity(now))
        historyDao.upsert(HistoryEntity(profileId = profileId, dishId = dish.id, openedAt = now))
    }

    suspend fun remove(profileId: String, dishId: String) {
        historyDao.delete(profileId, dishId)
    }

    suspend fun clearAll(profileId: String) {
        historyDao.clearForProfile(profileId)
    }
}
