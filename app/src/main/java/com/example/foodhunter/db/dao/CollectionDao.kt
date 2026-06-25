package com.example.foodhunter.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.foodhunter.db.entities.CollectionDishCrossRef
import com.example.foodhunter.db.entities.CollectionEntity
import com.example.foodhunter.db.projection.CollectionDishView
import com.example.foodhunter.db.projection.CollectionWithCount
import kotlinx.coroutines.flow.Flow

@Dao
interface CollectionDao {

    @Query(
        """
        SELECT c.*, 
               (SELECT COUNT(*) FROM collection_dishes cd WHERE cd.collectionId = c.id) AS dishCount
        FROM collections c
        WHERE c.profileId = :profileId
        ORDER BY c.sortIndex ASC, c.createdAt ASC
        """
    )
    fun observeForProfile(profileId: String): Flow<List<CollectionWithCount>>

    @Query("SELECT * FROM collections WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<CollectionEntity?>

    @Query("SELECT * FROM collections WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): CollectionEntity?

    @Query("SELECT COALESCE(MAX(sortIndex), -1) FROM collections WHERE profileId = :profileId")
    suspend fun maxSortIndex(profileId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(collection: CollectionEntity)

    @Update
    suspend fun update(collection: CollectionEntity)

    @Delete
    suspend fun delete(collection: CollectionEntity)

    @Query(
        """
        SELECT d.dishId AS dishId,
               d.name AS name,
               d.thumb AS thumb,
               d.category AS category,
               d.area AS area,
               cd.addedAt AS addedAt
        FROM collection_dishes cd
        INNER JOIN cached_dishes d ON d.dishId = cd.dishId
        WHERE cd.collectionId = :collectionId
        ORDER BY cd.addedAt DESC
        """
    )
    fun observeDishes(collectionId: String): Flow<List<CollectionDishView>>

    @Query(
        """
        SELECT c.id AS id, c.profileId AS profileId, c.name AS name,
               c.colorHex AS colorHex, c.sortIndex AS sortIndex, c.createdAt AS createdAt,
               (SELECT COUNT(*) FROM collection_dishes cd WHERE cd.collectionId = c.id) AS dishCount
        FROM collections c
        INNER JOIN collection_dishes cd ON cd.collectionId = c.id
        WHERE c.profileId = :profileId AND cd.dishId = :dishId
        ORDER BY c.sortIndex ASC
        """
    )
    fun observeCollectionsContaining(profileId: String, dishId: String): Flow<List<CollectionWithCount>>

    @Query(
        """
        SELECT DISTINCT cd.dishId FROM collection_dishes cd
        INNER JOIN collections c ON c.id = cd.collectionId
        WHERE c.profileId = :profileId
        """
    )
    fun observeAllCollectedDishIds(profileId: String): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addDish(crossRef: CollectionDishCrossRef)

    @Query("DELETE FROM collection_dishes WHERE collectionId = :collectionId AND dishId = :dishId")
    suspend fun removeDish(collectionId: String, dishId: String)

    @Query(
        """
        SELECT EXISTS(SELECT 1 FROM collection_dishes WHERE collectionId = :collectionId AND dishId = :dishId)
        """
    )
    suspend fun contains(collectionId: String, dishId: String): Boolean
}
