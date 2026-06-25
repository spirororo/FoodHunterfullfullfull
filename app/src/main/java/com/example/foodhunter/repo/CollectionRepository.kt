package com.example.foodhunter.repo

import com.example.foodhunter.db.dao.CollectionDao
import com.example.foodhunter.db.dao.DishCacheDao
import com.example.foodhunter.db.entities.CollectionDishCrossRef
import com.example.foodhunter.db.entities.CollectionEntity
import com.example.foodhunter.model.Dish
import com.example.foodhunter.model.DishCollection
import com.example.foodhunter.model.DishDetails
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CollectionRepository @Inject constructor(
    private val collectionDao: CollectionDao,
    private val dishCache: DishCacheDao,
    private val clock: Clock
) {

    fun observeCollections(profileId: String): Flow<List<DishCollection>> =
        collectionDao.observeForProfile(profileId).map { rows -> rows.map { it.toDomain() } }

    fun observeCollection(id: String): Flow<DishCollection?> =
        collectionDao.observeById(id).map { it?.toDomain() }

    fun observeDishesInCollection(collectionId: String): Flow<List<Dish>> =
        collectionDao.observeDishes(collectionId).map { rows -> rows.map { it.toDish() } }

    fun observeCollectionsContaining(profileId: String, dishId: String): Flow<List<DishCollection>> =
        collectionDao.observeCollectionsContaining(profileId, dishId)
            .map { rows -> rows.map { it.toDomain() } }

    fun observeAllCollectedDishIds(profileId: String): Flow<Set<String>> =
        collectionDao.observeAllCollectedDishIds(profileId).map { it.toSet() }

    suspend fun createCollection(profileId: String, name: String, colorHex: String): DishCollection {
        val trimmed = name.trim().ifBlank { "Без названия" }.take(MAX_NAME_LENGTH)
        val now = clock.now()
        val nextIndex = collectionDao.maxSortIndex(profileId) + 1
        val entity = CollectionEntity(
            id = UUID.randomUUID().toString(),
            profileId = profileId,
            name = trimmed,
            colorHex = colorHex,
            sortIndex = nextIndex,
            createdAt = now
        )
        collectionDao.insert(entity)
        return entity.toDomain()
    }

    suspend fun renameCollection(id: String, newName: String) {
        val existing = collectionDao.getById(id) ?: return
        val trimmed = newName.trim().ifBlank { existing.name }.take(MAX_NAME_LENGTH)
        if (trimmed == existing.name) return
        collectionDao.update(existing.copy(name = trimmed))
    }

    suspend fun setCollectionColor(id: String, colorHex: String) {
        val existing = collectionDao.getById(id) ?: return
        if (existing.colorHex == colorHex) return
        collectionDao.update(existing.copy(colorHex = colorHex))
    }

    suspend fun deleteCollection(id: String) {
        val existing = collectionDao.getById(id) ?: return
        collectionDao.delete(existing)
    }

    /**
     * Кладёт блюдо в коллекцию. Если есть полная детализация — кешируем её полностью
     * (это нужно для офлайна: подробности должны быть видны без сети). Иначе кешируем
     * заглушку из карточки.
     */
    suspend fun addDishToCollection(
        collectionId: String,
        dish: Dish,
        details: DishDetails? = null
    ) {
        val now = clock.now()
        val cacheEntity = details?.toCacheEntity(now) ?: dish.toCacheEntity(now)
        if (details != null) {
            dishCache.upsert(cacheEntity)
        } else {
            dishCache.insertIfMissing(cacheEntity)
        }
        collectionDao.addDish(
            CollectionDishCrossRef(
                collectionId = collectionId,
                dishId = dish.id,
                addedAt = now
            )
        )
    }

    suspend fun removeDishFromCollection(collectionId: String, dishId: String) {
        collectionDao.removeDish(collectionId, dishId)
    }

    suspend fun isDishInCollection(collectionId: String, dishId: String): Boolean =
        collectionDao.contains(collectionId, dishId)

    companion object {
        const val MAX_NAME_LENGTH = 48
    }
}
