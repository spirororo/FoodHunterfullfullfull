package com.example.foodhunter.testutil

import com.example.foodhunter.db.dao.CollectionDao
import com.example.foodhunter.db.dao.DishCacheDao
import com.example.foodhunter.db.dao.HistoryDao
import com.example.foodhunter.db.dao.NoteDao
import com.example.foodhunter.db.dao.ProfileDao
import com.example.foodhunter.db.entities.CachedDishEntity
import com.example.foodhunter.db.entities.CollectionDishCrossRef
import com.example.foodhunter.db.entities.CollectionEntity
import com.example.foodhunter.db.entities.DishNoteEntity
import com.example.foodhunter.db.entities.HistoryEntity
import com.example.foodhunter.db.entities.ProfileEntity
import com.example.foodhunter.db.projection.CollectionDishView
import com.example.foodhunter.db.projection.CollectionWithCount
import com.example.foodhunter.db.projection.HistoryDishView
import com.example.foodhunter.db.projection.NoteWithDishView
import com.example.foodhunter.net.MealDbSearchResult
import com.example.foodhunter.net.MealDbService
import com.example.foodhunter.net.NetworkMonitor
import com.example.foodhunter.net.RawMeal
import com.example.foodhunter.repo.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

class MutableClock(start: Long = 0L) : Clock {
    var current: Long = start
    override fun now(): Long = current
    fun advance(ms: Long) {
        current += ms
    }
}

class FakeMealDbService : MealDbService {
    val searchRequests = mutableListOf<String>()
    val detailRequests = mutableListOf<String>()
    var searchHandler: suspend (String) -> MealDbSearchResult = { MealDbSearchResult(emptyList()) }
    var detailsHandler: suspend (String) -> MealDbSearchResult = { MealDbSearchResult(emptyList()) }

    override suspend fun findByName(name: String): MealDbSearchResult {
        searchRequests += name
        return searchHandler(name)
    }

    override suspend fun getById(id: String): MealDbSearchResult {
        detailRequests += id
        return detailsHandler(id)
    }
}

class FakeNetworkMonitor(initial: Boolean = true) : NetworkMonitor {
    private val _online = MutableStateFlow(initial)
    override val isOnline: Flow<Boolean> = _online

    fun setOnline(value: Boolean) {
        _online.value = value
    }
}

class FakeProfileDao : ProfileDao {
    val items = MutableStateFlow<List<ProfileEntity>>(emptyList())

    override fun observeAll(): Flow<List<ProfileEntity>> =
        items.map { it.sortedBy(ProfileEntity::createdAt) }

    override fun observeById(id: String): Flow<ProfileEntity?> =
        items.map { list -> list.firstOrNull { it.id == id } }

    override suspend fun getById(id: String): ProfileEntity? =
        items.value.firstOrNull { it.id == id }

    override suspend fun count(): Int = items.value.size

    override suspend fun insert(profile: ProfileEntity) {
        items.value = (items.value.filterNot { it.id == profile.id } + profile)
    }

    override suspend fun update(profile: ProfileEntity) {
        items.value = items.value.map { if (it.id == profile.id) profile else it }
    }

    override suspend fun delete(profile: ProfileEntity) {
        items.value = items.value.filterNot { it.id == profile.id }
    }
}

class FakeDishCacheDao : DishCacheDao {
    val items = MutableStateFlow<List<CachedDishEntity>>(emptyList())

    override suspend fun getById(id: String): CachedDishEntity? =
        items.value.firstOrNull { it.dishId == id }

    override fun observeById(id: String): Flow<CachedDishEntity?> =
        items.map { list -> list.firstOrNull { it.dishId == id } }

    override suspend fun searchByName(query: String): List<CachedDishEntity> =
        items.value.filter { it.name.contains(query, ignoreCase = true) }
            .sortedBy { it.name.lowercase() }

    override fun observeByName(query: String): Flow<List<CachedDishEntity>> =
        items.map { list ->
            list.filter { it.name.contains(query, ignoreCase = true) }
                .sortedBy { it.name.lowercase() }
        }.distinctUntilChanged()

    override suspend fun staleFullDetailIds(before: Long): List<String> =
        items.value.filter { it.hasFullDetails && it.fetchedAt < before }.map { it.dishId }

    override suspend fun upsert(dish: CachedDishEntity) {
        items.value = (items.value.filterNot { it.dishId == dish.dishId } + dish)
    }

    override suspend fun insertIfMissing(dish: CachedDishEntity) {
        if (items.value.none { it.dishId == dish.dishId }) {
            items.value = items.value + dish
        }
    }

    override suspend fun insertAllIfMissing(dishes: List<CachedDishEntity>) {
        dishes.forEach { dish ->
            if (items.value.none { it.dishId == dish.dishId }) {
                items.value = items.value + dish
            }
        }
    }

    override suspend fun updateSummary(
        id: String,
        name: String,
        thumb: String,
        category: String?,
        area: String?
    ) {
        items.value = items.value.map { entity ->
            if (entity.dishId == id) {
                entity.copy(name = name, thumb = thumb, category = category, area = area)
            } else {
                entity
            }
        }
    }

    override suspend fun delete(id: String) {
        items.value = items.value.filterNot { it.dishId == id }
    }

    override suspend fun pruneOrphans(): Int = 0
}

class FakeHistoryDao(
    private val cache: FakeDishCacheDao
) : HistoryDao {
    val entries = MutableStateFlow<List<HistoryEntity>>(emptyList())

    override fun observeForProfile(profileId: String): Flow<List<HistoryDishView>> =
        combine(entries, cache.items) { history, dishes ->
            history.asSequence()
                .filter { it.profileId == profileId }
                .sortedByDescending { it.openedAt }
                .mapNotNull { entry ->
                    val dish = dishes.firstOrNull { it.dishId == entry.dishId } ?: return@mapNotNull null
                    HistoryDishView(
                        profileId = entry.profileId,
                        dishId = entry.dishId,
                        openedAt = entry.openedAt,
                        name = dish.name,
                        thumb = dish.thumb,
                        category = dish.category,
                        area = dish.area
                    )
                }.toList()
        }

    override fun observeCount(profileId: String): Flow<Int> =
        entries.map { list -> list.count { it.profileId == profileId } }

    override suspend fun upsert(entry: HistoryEntity) {
        entries.value = entries.value.filterNot {
            it.profileId == entry.profileId && it.dishId == entry.dishId
        } + entry
    }

    override suspend fun delete(profileId: String, dishId: String) {
        entries.value = entries.value.filterNot { it.profileId == profileId && it.dishId == dishId }
    }

    override suspend fun clearForProfile(profileId: String) {
        entries.value = entries.value.filterNot { it.profileId == profileId }
    }

    override fun observeDishIds(profileId: String): Flow<List<String>> =
        entries.map { list -> list.filter { it.profileId == profileId }.map { it.dishId }.distinct() }
}

class FakeCollectionDao(
    private val cache: FakeDishCacheDao
) : CollectionDao {
    val collections = MutableStateFlow<List<CollectionEntity>>(emptyList())
    val crossRefs = MutableStateFlow<List<CollectionDishCrossRef>>(emptyList())

    override fun observeForProfile(profileId: String): Flow<List<CollectionWithCount>> =
        combine(collections, crossRefs) { cols, refs ->
            cols.filter { it.profileId == profileId }
                .sortedWith(compareBy({ it.sortIndex }, { it.createdAt }))
                .map { col ->
                    CollectionWithCount(
                        id = col.id,
                        profileId = col.profileId,
                        name = col.name,
                        colorHex = col.colorHex,
                        sortIndex = col.sortIndex,
                        createdAt = col.createdAt,
                        dishCount = refs.count { it.collectionId == col.id }
                    )
                }
        }

    override fun observeById(id: String): Flow<CollectionEntity?> =
        collections.map { list -> list.firstOrNull { it.id == id } }

    override suspend fun getById(id: String): CollectionEntity? =
        collections.value.firstOrNull { it.id == id }

    override suspend fun maxSortIndex(profileId: String): Int =
        collections.value.filter { it.profileId == profileId }.maxOfOrNull { it.sortIndex } ?: -1

    override suspend fun insert(collection: CollectionEntity) {
        collections.value = collections.value.filterNot { it.id == collection.id } + collection
    }

    override suspend fun update(collection: CollectionEntity) {
        collections.value = collections.value.map { if (it.id == collection.id) collection else it }
    }

    override suspend fun delete(collection: CollectionEntity) {
        collections.value = collections.value.filterNot { it.id == collection.id }
        crossRefs.value = crossRefs.value.filterNot { it.collectionId == collection.id }
    }

    override fun observeDishes(collectionId: String): Flow<List<CollectionDishView>> =
        combine(crossRefs, cache.items) { refs, dishes ->
            refs.filter { it.collectionId == collectionId }
                .sortedByDescending { it.addedAt }
                .mapNotNull { ref ->
                    val dish = dishes.firstOrNull { it.dishId == ref.dishId } ?: return@mapNotNull null
                    CollectionDishView(
                        dishId = ref.dishId,
                        name = dish.name,
                        thumb = dish.thumb,
                        category = dish.category,
                        area = dish.area,
                        addedAt = ref.addedAt
                    )
                }
        }

    override fun observeCollectionsContaining(
        profileId: String,
        dishId: String
    ): Flow<List<CollectionWithCount>> =
        combine(collections, crossRefs) { cols, refs ->
            cols.filter { col ->
                col.profileId == profileId && refs.any { it.collectionId == col.id && it.dishId == dishId }
            }.sortedBy { it.sortIndex }
                .map { col ->
                    CollectionWithCount(
                        id = col.id,
                        profileId = col.profileId,
                        name = col.name,
                        colorHex = col.colorHex,
                        sortIndex = col.sortIndex,
                        createdAt = col.createdAt,
                        dishCount = refs.count { it.collectionId == col.id }
                    )
                }
        }

    override fun observeAllCollectedDishIds(profileId: String): Flow<List<String>> =
        combine(collections, crossRefs) { cols, refs ->
            val profileCollectionIds = cols.filter { it.profileId == profileId }.map { it.id }.toSet()
            refs.filter { it.collectionId in profileCollectionIds }.map { it.dishId }.distinct()
        }.distinctUntilChanged()

    override suspend fun addDish(crossRef: CollectionDishCrossRef) {
        crossRefs.value = crossRefs.value.filterNot {
            it.collectionId == crossRef.collectionId && it.dishId == crossRef.dishId
        } + crossRef
    }

    override suspend fun removeDish(collectionId: String, dishId: String) {
        crossRefs.value = crossRefs.value.filterNot {
            it.collectionId == collectionId && it.dishId == dishId
        }
    }

    override suspend fun contains(collectionId: String, dishId: String): Boolean =
        crossRefs.value.any { it.collectionId == collectionId && it.dishId == dishId }
}

class FakeNoteDao(
    private val cache: FakeDishCacheDao
) : NoteDao {
    val notes = MutableStateFlow<List<DishNoteEntity>>(emptyList())

    override fun observe(profileId: String, dishId: String): Flow<DishNoteEntity?> =
        notes.map { list -> list.firstOrNull { it.profileId == profileId && it.dishId == dishId } }

    override fun observeAllForProfile(profileId: String): Flow<List<NoteWithDishView>> =
        combine(notes, cache.items) { all, dishes ->
            all.filter { it.profileId == profileId }
                .sortedByDescending { it.updatedAt }
                .mapNotNull { note ->
                    val dish = dishes.firstOrNull { it.dishId == note.dishId } ?: return@mapNotNull null
                    NoteWithDishView(
                        profileId = note.profileId,
                        dishId = note.dishId,
                        text = note.text,
                        updatedAt = note.updatedAt,
                        dishName = dish.name,
                        dishThumb = dish.thumb
                    )
                }
        }

    override fun observeCount(profileId: String): Flow<Int> =
        notes.map { list -> list.count { it.profileId == profileId } }

    override suspend fun upsert(note: DishNoteEntity) {
        notes.value = notes.value.filterNot {
            it.profileId == note.profileId && it.dishId == note.dishId
        } + note
    }

    override suspend fun delete(profileId: String, dishId: String) {
        notes.value = notes.value.filterNot { it.profileId == profileId && it.dishId == dishId }
    }
}

@Suppress("LongParameterList")
fun rawMealOf(
    id: String,
    name: String,
    category: String? = null,
    area: String? = null,
    instructions: String? = null,
    thumb: String? = null,
    ingredients: List<Pair<String, String>> = emptyList()
): RawMeal {
    val padded: MutableList<Pair<String?, String?>> =
        ingredients.map<Pair<String, String>, Pair<String?, String?>> { it.first to it.second }
            .toMutableList()
    while (padded.size < 20) padded += null to null
    return RawMeal(
        idMeal = id,
        strMeal = name,
        strCategory = category,
        strArea = area,
        strInstructions = instructions,
        strMealThumb = thumb,
        strYoutube = null,
        strIngredient1 = padded[0]?.first, strMeasure1 = padded[0]?.second,
        strIngredient2 = padded[1]?.first, strMeasure2 = padded[1]?.second,
        strIngredient3 = padded[2]?.first, strMeasure3 = padded[2]?.second,
        strIngredient4 = padded[3]?.first, strMeasure4 = padded[3]?.second,
        strIngredient5 = padded[4]?.first, strMeasure5 = padded[4]?.second,
        strIngredient6 = padded[5]?.first, strMeasure6 = padded[5]?.second,
        strIngredient7 = padded[6]?.first, strMeasure7 = padded[6]?.second,
        strIngredient8 = padded[7]?.first, strMeasure8 = padded[7]?.second,
        strIngredient9 = padded[8]?.first, strMeasure9 = padded[8]?.second,
        strIngredient10 = padded[9]?.first, strMeasure10 = padded[9]?.second,
        strIngredient11 = padded[10]?.first, strMeasure11 = padded[10]?.second,
        strIngredient12 = padded[11]?.first, strMeasure12 = padded[11]?.second,
        strIngredient13 = padded[12]?.first, strMeasure13 = padded[12]?.second,
        strIngredient14 = padded[13]?.first, strMeasure14 = padded[13]?.second,
        strIngredient15 = padded[14]?.first, strMeasure15 = padded[14]?.second,
        strIngredient16 = padded[15]?.first, strMeasure16 = padded[15]?.second,
        strIngredient17 = padded[16]?.first, strMeasure17 = padded[16]?.second,
        strIngredient18 = padded[17]?.first, strMeasure18 = padded[17]?.second,
        strIngredient19 = padded[18]?.first, strMeasure19 = padded[18]?.second,
        strIngredient20 = padded[19]?.first, strMeasure20 = padded[19]?.second
    )
}
