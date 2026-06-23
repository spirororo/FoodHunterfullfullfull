package com.example.foodhunter.repo

import com.example.foodhunter.db.entities.CachedDishEntity
import com.example.foodhunter.db.entities.CollectionEntity
import com.example.foodhunter.db.entities.DishNoteEntity
import com.example.foodhunter.db.entities.ProfileEntity
import com.example.foodhunter.db.projection.CollectionDishView
import com.example.foodhunter.db.projection.CollectionWithCount
import com.example.foodhunter.db.projection.HistoryDishView
import com.example.foodhunter.db.projection.NoteWithDishView
import com.example.foodhunter.model.Dish
import com.example.foodhunter.model.DishCollection
import com.example.foodhunter.model.DishDetails
import com.example.foodhunter.model.DishNote
import com.example.foodhunter.model.HistoryEntry
import com.example.foodhunter.model.IngredientLine
import com.example.foodhunter.model.NoteWithDish
import com.example.foodhunter.model.Profile
import com.example.foodhunter.net.RawMeal
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

private val GSON = Gson()
private val INGREDIENT_LIST_TYPE = object : TypeToken<List<IngredientLine>>() {}.type

fun List<IngredientLine>.toJson(): String = GSON.toJson(this)

fun String?.parseIngredients(): List<IngredientLine> =
    if (this.isNullOrBlank()) emptyList()
    else runCatching { GSON.fromJson<List<IngredientLine>>(this, INGREDIENT_LIST_TYPE) }
        .getOrElse { emptyList() }
        ?: emptyList()

fun RawMeal.toDish(): Dish = Dish(
    id = idMeal,
    name = strMeal,
    thumb = strMealThumb.orEmpty(),
    category = strCategory,
    area = strArea
)

fun RawMeal.toDishDetails(now: Long): DishDetails {
    val ingredients = listOf(
        strIngredient1 to strMeasure1, strIngredient2 to strMeasure2,
        strIngredient3 to strMeasure3, strIngredient4 to strMeasure4,
        strIngredient5 to strMeasure5, strIngredient6 to strMeasure6,
        strIngredient7 to strMeasure7, strIngredient8 to strMeasure8,
        strIngredient9 to strMeasure9, strIngredient10 to strMeasure10,
        strIngredient11 to strMeasure11, strIngredient12 to strMeasure12,
        strIngredient13 to strMeasure13, strIngredient14 to strMeasure14,
        strIngredient15 to strMeasure15, strIngredient16 to strMeasure16,
        strIngredient17 to strMeasure17, strIngredient18 to strMeasure18,
        strIngredient19 to strMeasure19, strIngredient20 to strMeasure20
    )
        .filter { (name, _) -> !name.isNullOrBlank() }
        .map { (name, measure) ->
            IngredientLine(what = name!!.trim(), howMuch = measure?.trim().orEmpty())
        }

    return DishDetails(
        id = idMeal,
        name = strMeal,
        thumb = strMealThumb.orEmpty(),
        category = strCategory ?: "—",
        area = strArea ?: "—",
        instructions = strInstructions.orEmpty(),
        youtube = strYoutube,
        ingredients = ingredients,
        fetchedAt = now,
        isStale = false
    )
}

fun DishDetails.toCacheEntity(now: Long): CachedDishEntity = CachedDishEntity(
    dishId = id,
    name = name,
    thumb = thumb,
    category = category.takeIf { it != "—" },
    area = area.takeIf { it != "—" },
    instructions = instructions.ifBlank { null },
    youtube = youtube,
    ingredientsJson = ingredients.toJson(),
    hasFullDetails = true,
    fetchedAt = now
)

fun Dish.toCacheEntity(now: Long): CachedDishEntity = CachedDishEntity(
    dishId = id,
    name = name,
    thumb = thumb,
    category = category,
    area = area,
    instructions = null,
    youtube = null,
    ingredientsJson = "[]",
    hasFullDetails = false,
    fetchedAt = now
)

fun CachedDishEntity.toDish(): Dish = Dish(
    id = dishId,
    name = name,
    thumb = thumb,
    category = category,
    area = area
)

fun CachedDishEntity.toDetails(now: Long, ttlMs: Long): DishDetails = DishDetails(
    id = dishId,
    name = name,
    thumb = thumb,
    category = category ?: "—",
    area = area ?: "—",
    instructions = instructions.orEmpty(),
    youtube = youtube,
    ingredients = ingredientsJson.parseIngredients(),
    fetchedAt = fetchedAt,
    isStale = now - fetchedAt > ttlMs
)

fun ProfileEntity.toDomain(): Profile = Profile(
    id = id,
    name = name,
    colorHex = colorHex,
    createdAt = createdAt
)

fun Profile.toEntity(): ProfileEntity = ProfileEntity(
    id = id,
    name = name,
    colorHex = colorHex,
    createdAt = createdAt
)

fun CollectionEntity.toDomain(dishCount: Int = 0): DishCollection = DishCollection(
    id = id,
    profileId = profileId,
    name = name,
    colorHex = colorHex,
    sortIndex = sortIndex,
    createdAt = createdAt,
    dishCount = dishCount
)

fun CollectionWithCount.toDomain(): DishCollection = DishCollection(
    id = id,
    profileId = profileId,
    name = name,
    colorHex = colorHex,
    sortIndex = sortIndex,
    createdAt = createdAt,
    dishCount = dishCount
)

fun CollectionDishView.toDish(): Dish = Dish(
    id = dishId,
    name = name,
    thumb = thumb,
    category = category,
    area = area
)

fun HistoryDishView.toHistoryEntry(): HistoryEntry = HistoryEntry(
    dish = Dish(
        id = dishId,
        name = name,
        thumb = thumb,
        category = category,
        area = area
    ),
    openedAt = openedAt
)

fun DishNoteEntity.toDomain(): DishNote = DishNote(
    profileId = profileId,
    dishId = dishId,
    text = text,
    updatedAt = updatedAt
)

fun NoteWithDishView.toDomain(): NoteWithDish = NoteWithDish(
    note = DishNote(
        profileId = profileId,
        dishId = dishId,
        text = text,
        updatedAt = updatedAt
    ),
    dishName = dishName,
    dishThumb = dishThumb
)
