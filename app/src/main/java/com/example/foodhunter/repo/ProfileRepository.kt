package com.example.foodhunter.repo

import com.example.foodhunter.db.dao.ProfileDao
import com.example.foodhunter.db.entities.ProfileEntity
import com.example.foodhunter.model.Profile
import com.example.foodhunter.settings.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProfileRepository @Inject constructor(
    private val profileDao: ProfileDao,
    private val settings: SettingsRepository,
    private val clock: Clock
) {

    val profiles: Flow<List<Profile>> =
        profileDao.observeAll().map { items -> items.map(ProfileEntity::toDomain) }

    val activeProfile: Flow<Profile?> = combine(
        settings.preferences.map { it.activeProfileId }.distinctUntilChanged(),
        profileDao.observeAll()
    ) { activeId, all ->
        if (activeId == null) null
        else all.firstOrNull { it.id == activeId }?.toDomain()
    }

    suspend fun createProfile(name: String, colorHex: String): Profile {
        val trimmed = name.trim().ifBlank { "Профиль" }.take(MAX_NAME_LENGTH)
        val entity = ProfileEntity(
            id = UUID.randomUUID().toString(),
            name = trimmed,
            colorHex = colorHex,
            createdAt = clock.now()
        )
        profileDao.insert(entity)
        return entity.toDomain()
    }

    suspend fun renameProfile(id: String, newName: String) {
        val existing = profileDao.getById(id) ?: return
        val trimmed = newName.trim().ifBlank { existing.name }.take(MAX_NAME_LENGTH)
        if (trimmed == existing.name) return
        profileDao.update(existing.copy(name = trimmed))
    }

    suspend fun setProfileColor(id: String, colorHex: String) {
        val existing = profileDao.getById(id) ?: return
        if (existing.colorHex == colorHex) return
        profileDao.update(existing.copy(colorHex = colorHex))
    }

    /**
     * Удаляет профиль и возвращает результат операции.
     * Не позволяет удалить последний профиль: должно остаться хотя бы одно "лицо",
     * иначе при перезапуске приложение окажется в подвешенном состоянии без активного
     * профиля и без чего-либо доступного на экране выбора, кроме создания нового.
     *
     * Если удаляется текущий активный профиль, активным становится следующий по
     * времени создания. Это избавляет от висячих ссылок в DataStore и от лишнего
     * выкидывания пользователя на экран выбора профиля.
     */
    suspend fun deleteProfile(id: String): DeleteProfileResult {
        val existing = profileDao.getById(id) ?: return DeleteProfileResult.NotFound
        if (profileDao.count() <= 1) return DeleteProfileResult.WasLast
        val activeId = settings.preferences.first().activeProfileId
        profileDao.delete(existing)
        if (activeId == id) {
            val nextActive = profileDao.observeAll().first().firstOrNull()
            settings.setActiveProfile(nextActive?.id)
        }
        return DeleteProfileResult.Deleted
    }

    suspend fun activate(id: String) {
        if (profileDao.getById(id) == null) return
        settings.setActiveProfile(id)
    }

    suspend fun count(): Int = profileDao.count()

    companion object {
        const val MAX_NAME_LENGTH = 32
    }
}

sealed interface DeleteProfileResult {
    data object Deleted : DeleteProfileResult
    data object WasLast : DeleteProfileResult
    data object NotFound : DeleteProfileResult
}
