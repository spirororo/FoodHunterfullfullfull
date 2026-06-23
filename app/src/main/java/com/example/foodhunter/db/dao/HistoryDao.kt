package com.example.foodhunter.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.foodhunter.db.entities.HistoryEntity
import com.example.foodhunter.db.projection.HistoryDishView
import kotlinx.coroutines.flow.Flow

@Dao
interface HistoryDao {

    @Query(
        """
        SELECT h.profileId AS profileId,
               h.dishId AS dishId,
               h.openedAt AS openedAt,
               d.name AS name,
               d.thumb AS thumb,
               d.category AS category,
               d.area AS area
        FROM history h
        INNER JOIN cached_dishes d ON d.dishId = h.dishId
        WHERE h.profileId = :profileId
        ORDER BY h.openedAt DESC
        """
    )
    fun observeForProfile(profileId: String): Flow<List<HistoryDishView>>

    @Query("SELECT COUNT(*) FROM history WHERE profileId = :profileId")
    fun observeCount(profileId: String): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: HistoryEntity)

    @Query("DELETE FROM history WHERE profileId = :profileId AND dishId = :dishId")
    suspend fun delete(profileId: String, dishId: String)

    @Query("DELETE FROM history WHERE profileId = :profileId")
    suspend fun clearForProfile(profileId: String)

    @Query("SELECT DISTINCT dishId FROM history WHERE profileId = :profileId")
    fun observeDishIds(profileId: String): Flow<List<String>>
}
