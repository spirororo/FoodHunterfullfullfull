package com.example.foodhunter.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.foodhunter.db.entities.CachedDishEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DishCacheDao {

    @Query("SELECT * FROM cached_dishes WHERE dishId = :id LIMIT 1")
    suspend fun getById(id: String): CachedDishEntity?

    @Query("SELECT * FROM cached_dishes WHERE dishId = :id LIMIT 1")
    fun observeById(id: String): Flow<CachedDishEntity?>

    @Query(
        """
        SELECT * FROM cached_dishes
        WHERE LOWER(name) LIKE '%' || LOWER(:query) || '%'
        ORDER BY name COLLATE NOCASE ASC
        LIMIT 50
        """
    )
    suspend fun searchByName(query: String): List<CachedDishEntity>

    @Query(
        """
        SELECT dishId FROM cached_dishes
        WHERE hasFullDetails = 1 AND fetchedAt < :before
        """
    )
    suspend fun staleFullDetailIds(before: Long): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(dish: CachedDishEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfMissing(dish: CachedDishEntity)

    @Query("DELETE FROM cached_dishes WHERE dishId = :id")
    suspend fun delete(id: String)

    /** Удаляет блюда, которые больше нигде не используются (нет в истории, заметках, коллекциях). */
    @Query(
        """
        DELETE FROM cached_dishes
        WHERE dishId NOT IN (SELECT DISTINCT dishId FROM history)
          AND dishId NOT IN (SELECT DISTINCT dishId FROM notes)
          AND dishId NOT IN (SELECT DISTINCT dishId FROM collection_dishes)
        """
    )
    suspend fun pruneOrphans(): Int
}
