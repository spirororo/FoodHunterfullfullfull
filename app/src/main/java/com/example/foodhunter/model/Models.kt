package com.example.foodhunter.model

data class Dish(
    val id: String,
    val name: String,
    val thumb: String,
    val category: String?,
    val area: String? = null
)

data class DishDetails(
    val id: String,
    val name: String,
    val thumb: String,
    val category: String,
    val area: String,
    val instructions: String,
    val youtube: String?,
    val ingredients: List<IngredientLine>,
    val fetchedAt: Long = 0L,
    val isStale: Boolean = false
) {
    fun toDish(): Dish = Dish(id = id, name = name, thumb = thumb, category = category, area = area)
}

data class IngredientLine(
    val what: String,
    val howMuch: String
)

data class Profile(
    val id: String,
    val name: String,
    val colorHex: String,
    val createdAt: Long
)

data class DishCollection(
    val id: String,
    val profileId: String,
    val name: String,
    val colorHex: String,
    val sortIndex: Int,
    val createdAt: Long,
    val dishCount: Int = 0
)

data class CollectionWithDishes(
    val collection: DishCollection,
    val dishes: List<Dish>
)

data class DishNote(
    val profileId: String,
    val dishId: String,
    val text: String,
    val updatedAt: Long
)

data class NoteWithDish(
    val note: DishNote,
    val dishName: String,
    val dishThumb: String
)

data class HistoryEntry(
    val dish: Dish,
    val openedAt: Long
)
