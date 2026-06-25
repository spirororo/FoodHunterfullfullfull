package com.example.foodhunter.work

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import com.example.foodhunter.db.AppDatabase
import com.example.foodhunter.db.entities.CachedDishEntity
import com.example.foodhunter.db.entities.CollectionDishCrossRef
import com.example.foodhunter.db.entities.CollectionEntity
import com.example.foodhunter.db.entities.HistoryEntity
import com.example.foodhunter.db.entities.ProfileEntity
import com.example.foodhunter.net.MealDbSearchResult
import com.example.foodhunter.net.MealDbService
import com.example.foodhunter.net.RawMeal
import com.example.foodhunter.repo.Clock
import com.example.foodhunter.repo.DishRepository
import com.example.foodhunter.settings.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

@RunWith(AndroidJUnit4::class)
class CacheRefreshWorkerTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var settings: SettingsRepository
    private lateinit var fakeApi: FakeMealApi
    private lateinit var dishRepo: DishRepository

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        settings = SettingsRepository(TestDataStore())
        fakeApi = FakeMealApi()
        dishRepo = DishRepository(fakeApi, db.dishCacheDao(), Clock.System)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun worker_skipsWhenNoActiveProfile() = runTest {
        val worker = build()
        val result = worker.doWork()
        assertEquals(ListenableWorker.Result.success(), result.shapeOnly())
    }

    @Test
    fun worker_refreshesStaleDishesInUsersCollectionsAndHistory() = runBlocking {
        val profileId = "p1"
        db.profileDao().insert(ProfileEntity(profileId, "Anna", "#FFB74D", createdAt = 0L))
        settings.setActiveProfile(profileId)
        settings.setBackgroundSync(true)
        settings.setCacheTtlHours(1)

        val ancient = System.currentTimeMillis() - 1000L * 60 * 60 * 24
        db.dishCacheDao().upsert(
            CachedDishEntity(
                dishId = "d1",
                name = "Old Name",
                thumb = "",
                category = null,
                area = null,
                instructions = "stale",
                youtube = null,
                ingredientsJson = "[]",
                hasFullDetails = true,
                fetchedAt = ancient
            )
        )
        db.historyDao().upsert(HistoryEntity(profileId, "d1", openedAt = 1L))
        db.collectionDao().insert(CollectionEntity("c1", profileId, "C1", "#FFB74D", 0, 0L))
        db.collectionDao().addDish(CollectionDishCrossRef("c1", "d1", addedAt = 2L))

        fakeApi.detailsHandler = { id ->
            MealDbSearchResult(
                meals = listOf(
                    RawMealStub.with(id = id, name = "Fresh Name", instructions = "fresh")
                )
            )
        }

        val worker = build()
        val result = worker.doWork()

        assertTrue(result is ListenableWorker.Result.Success)
        val refreshedEntity = db.dishCacheDao().getById("d1")
        assertEquals("Fresh Name", refreshedEntity?.name)
        assertEquals("fresh", refreshedEntity?.instructions)
    }

    @Test
    fun worker_retriesWhenStaleDishesExistButNetworkFails() = runBlocking {
        val profileId = "p1"
        db.profileDao().insert(ProfileEntity(profileId, "Anna", "#FFB74D", createdAt = 0L))
        settings.setActiveProfile(profileId)
        settings.setBackgroundSync(true)
        settings.setCacheTtlHours(1)

        val ancient = System.currentTimeMillis() - 1000L * 60 * 60 * 24
        db.dishCacheDao().upsert(
            CachedDishEntity(
                dishId = "d1",
                name = "Old Name",
                thumb = "",
                category = null,
                area = null,
                instructions = "stale",
                youtube = null,
                ingredientsJson = "[]",
                hasFullDetails = true,
                fetchedAt = ancient
            )
        )
        db.historyDao().upsert(HistoryEntity(profileId, "d1", openedAt = 1L))

        // Сеть недоступна — обновить протухшее блюдо не получится.
        fakeApi.detailsHandler = { throw IOException("offline") }

        val result = build().doWork()

        // Раньше воркер вернул бы success(refreshed=0). Теперь это честный retry.
        assertTrue(result is ListenableWorker.Result.Retry)
        // Данные не должны были стать "свежими" под видом успеха.
        assertEquals("Old Name", db.dishCacheDao().getById("d1")?.name)
    }

    private fun build(): CacheRefreshWorker =
        TestListenableWorkerBuilder<CacheRefreshWorker>(context)
            .setWorkerFactory(
                object : androidx.work.WorkerFactory() {
                    override fun createWorker(
                        appContext: Context,
                        workerClassName: String,
                        workerParameters: androidx.work.WorkerParameters
                    ) = CacheRefreshWorker(
                        appContext = appContext,
                        params = workerParameters,
                        dishRepo = dishRepo,
                        settings = settings,
                        profileDao = db.profileDao(),
                        collectionDao = db.collectionDao(),
                        historyDao = db.historyDao(),
                        dishCache = db.dishCacheDao()
                    )
                }
            )
            .build()

    private fun ListenableWorker.Result.shapeOnly(): ListenableWorker.Result =
        if (this is ListenableWorker.Result.Success) ListenableWorker.Result.success() else this
}

private class FakeMealApi : MealDbService {
    var detailsHandler: suspend (String) -> MealDbSearchResult = { MealDbSearchResult(emptyList()) }
    override suspend fun findByName(name: String): MealDbSearchResult = MealDbSearchResult(emptyList())
    override suspend fun getById(id: String): MealDbSearchResult = detailsHandler(id)
}

private class TestDataStore : DataStore<Preferences> {
    private val mutex = Mutex()
    private val backing = MutableStateFlow<Preferences>(emptyPreferences())
    override val data: Flow<Preferences> = backing
    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
        mutex.withLock {
            val updated = transform(backing.value)
            backing.value = updated
            updated
        }
}

private object RawMealStub {
    fun with(id: String, name: String, instructions: String): RawMeal = RawMeal(
        idMeal = id,
        strMeal = name,
        strCategory = "Cat",
        strArea = "Area",
        strInstructions = instructions,
        strMealThumb = null,
        strYoutube = null,
        strIngredient1 = null, strMeasure1 = null,
        strIngredient2 = null, strMeasure2 = null,
        strIngredient3 = null, strMeasure3 = null,
        strIngredient4 = null, strMeasure4 = null,
        strIngredient5 = null, strMeasure5 = null,
        strIngredient6 = null, strMeasure6 = null,
        strIngredient7 = null, strMeasure7 = null,
        strIngredient8 = null, strMeasure8 = null,
        strIngredient9 = null, strMeasure9 = null,
        strIngredient10 = null, strMeasure10 = null,
        strIngredient11 = null, strMeasure11 = null,
        strIngredient12 = null, strMeasure12 = null,
        strIngredient13 = null, strMeasure13 = null,
        strIngredient14 = null, strMeasure14 = null,
        strIngredient15 = null, strMeasure15 = null,
        strIngredient16 = null, strMeasure16 = null,
        strIngredient17 = null, strMeasure17 = null,
        strIngredient18 = null, strMeasure18 = null,
        strIngredient19 = null, strMeasure19 = null,
        strIngredient20 = null, strMeasure20 = null
    )
}
