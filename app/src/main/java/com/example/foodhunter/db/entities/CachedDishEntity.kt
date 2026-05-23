package com.example.foodhunter.db.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Локальный кеш блюд. Заполняется при просмотре карточки, добавлении в коллекцию
 * или фоновой синхронизацией. Используется для офлайн-доступа и быстрого открытия деталей.
 *
 * [hasFullDetails] = true, когда entity была получена из lookup.php (со всеми ингредиентами).
 * Если данные получены только из search.php, флаг false — деталка обновится по сети при открытии.
 */
@Entity(tableName = "cached_dishes")
data class CachedDishEntity(
    @PrimaryKey val dishId: String,
    val name: String,
    val thumb: String,
    val category: String?,
    val area: String?,
    val instructions: String?,
    val youtube: String?,
    val ingredientsJson: String,
    val hasFullDetails: Boolean,
    val fetchedAt: Long
)
