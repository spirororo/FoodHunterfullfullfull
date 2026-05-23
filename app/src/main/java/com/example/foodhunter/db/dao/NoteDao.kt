package com.example.foodhunter.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.foodhunter.db.entities.DishNoteEntity
import com.example.foodhunter.db.projection.NoteWithDishView
import kotlinx.coroutines.flow.Flow

@Dao
interface NoteDao {

    @Query("SELECT * FROM notes WHERE profileId = :profileId AND dishId = :dishId LIMIT 1")
    fun observe(profileId: String, dishId: String): Flow<DishNoteEntity?>

    @Query(
        """
        SELECT n.profileId AS profileId,
               n.dishId AS dishId,
               n.text AS text,
               n.updatedAt AS updatedAt,
               d.name AS dishName,
               d.thumb AS dishThumb
        FROM notes n
        INNER JOIN cached_dishes d ON d.dishId = n.dishId
        WHERE n.profileId = :profileId
        ORDER BY n.updatedAt DESC
        """
    )
    fun observeAllForProfile(profileId: String): Flow<List<NoteWithDishView>>

    @Query("SELECT COUNT(*) FROM notes WHERE profileId = :profileId")
    fun observeCount(profileId: String): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(note: DishNoteEntity)

    @Query("DELETE FROM notes WHERE profileId = :profileId AND dishId = :dishId")
    suspend fun delete(profileId: String, dishId: String)
}
