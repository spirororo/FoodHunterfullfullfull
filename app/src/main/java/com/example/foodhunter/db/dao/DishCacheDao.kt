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

    /** Реактивный поиск по кешу — основной источник результатов для UI (offline-first). */
    @Query(
        """
        SELECT * FROM cached_dishes
        WHERE LOWER(name) LIKE '%' || LOWER(:query) || '%'
        ORDER BY name COLLATE NOCASE ASC
        LIMIT 50
        """
    )
    fun observeByName(query: String): Flow<List<CachedDishEntity>>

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

    /** Добавляет новые блюда из поиска, не затирая уже сохранённую полную детализацию. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIfMissing(dishes: List<CachedDishEntity>)

    /** Освежает только поля-сводку существующего блюда (не трогая instructions/hasFullDetails). */
    @Query(
        """
        UPDATE cached_dishes
        SET name = :name, thumb = :thumb, category = :category, area = :area
        WHERE dishId = :id
        """
    )
    suspend fun updateSummary(id: String, name: String, thumb: String, category: String?, area: String?)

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
