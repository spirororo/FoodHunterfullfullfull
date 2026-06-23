package com.example.foodhunter.repo

import com.example.foodhunter.db.dao.DishCacheDao
import com.example.foodhunter.db.dao.NoteDao
import com.example.foodhunter.db.entities.DishNoteEntity
import com.example.foodhunter.model.Dish
import com.example.foodhunter.model.DishNote
import com.example.foodhunter.model.NoteWithDish
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NoteRepository @Inject constructor(
    private val noteDao: NoteDao,
    private val dishCache: DishCacheDao,
    private val clock: Clock
) {

    fun observeNote(profileId: String, dishId: String): Flow<DishNote?> =
        noteDao.observe(profileId, dishId).map { it?.toDomain() }

    fun observeAllForProfile(profileId: String): Flow<List<NoteWithDish>> =
        noteDao.observeAllForProfile(profileId).map { rows -> rows.map { it.toDomain() } }

    fun observeCount(profileId: String): Flow<Int> = noteDao.observeCount(profileId)

    suspend fun saveNote(profileId: String, dish: Dish, text: String): DishNote? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            noteDao.delete(profileId, dish.id)
            return null
        }
        val now = clock.now()
        dishCache.insertIfMissing(dish.toCacheEntity(now))
        val entity = DishNoteEntity(
            profileId = profileId,
            dishId = dish.id,
            text = trimmed.take(MAX_NOTE_LENGTH),
            updatedAt = now
        )
        noteDao.upsert(entity)
        return entity.toDomain()
    }

    suspend fun deleteNote(profileId: String, dishId: String) {
        noteDao.delete(profileId, dishId)
    }

    companion object {
        const val MAX_NOTE_LENGTH = 2_000
    }
}
