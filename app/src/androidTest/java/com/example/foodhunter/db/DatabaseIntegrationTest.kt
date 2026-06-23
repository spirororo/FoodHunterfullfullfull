package com.example.foodhunter.db

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.foodhunter.db.entities.CachedDishEntity
import com.example.foodhunter.db.entities.CollectionDishCrossRef
import com.example.foodhunter.db.entities.CollectionEntity
import com.example.foodhunter.db.entities.DishNoteEntity
import com.example.foodhunter.db.entities.HistoryEntity
import com.example.foodhunter.db.entities.ProfileEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseIntegrationTest {

    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun deletingProfile_cascadesToHistoryNotesCollections() = runTest {
        val profile = ProfileEntity("p1", "Anna", "#FFB74D", createdAt = 1L)
        db.profileDao().insert(profile)
        db.dishCacheDao().upsert(
            CachedDishEntity("d1", "Soup", "", null, null, null, null, "[]", false, fetchedAt = 0L)
        )
        db.historyDao().upsert(HistoryEntity("p1", "d1", openedAt = 2L))
        db.noteDao().upsert(DishNoteEntity("p1", "d1", "note", updatedAt = 3L))
        val collection = CollectionEntity("c1", "p1", "Завтрак", "#FFB74D", sortIndex = 0, createdAt = 4L)
        db.collectionDao().insert(collection)
        db.collectionDao().addDish(CollectionDishCrossRef("c1", "d1", addedAt = 5L))

        db.profileDao().delete(profile)

        assertEquals(0, db.historyDao().observeForProfile("p1").first().size)
        assertNull(db.noteDao().observe("p1", "d1").first())
        assertEquals(0, db.collectionDao().observeForProfile("p1").first().size)
        // Кеш не каскадируется по профилю
        assertTrue(db.dishCacheDao().getById("d1") != null)
    }

    @Test
    fun deletingCollection_cascadesToCrossRefsOnly() = runTest {
        val profile = ProfileEntity("p1", "Anna", "#FFB74D", createdAt = 1L)
        db.profileDao().insert(profile)
        db.dishCacheDao().upsert(
            CachedDishEntity("d1", "Soup", "", null, null, null, null, "[]", false, fetchedAt = 0L)
        )
        val collection = CollectionEntity("c1", "p1", "C1", "#FFB74D", sortIndex = 0, createdAt = 2L)
        db.collectionDao().insert(collection)
        db.collectionDao().addDish(CollectionDishCrossRef("c1", "d1", addedAt = 3L))

        db.collectionDao().delete(collection)

        assertEquals(emptyList<String>(), db.collectionDao().observeAllCollectedDishIds("p1").first())
        assertTrue(db.dishCacheDao().getById("d1") != null)
    }

    @Test
    fun history_isObservedReactivelyAndScopedPerProfile() = runTest {
        db.profileDao().insert(ProfileEntity("p1", "A", "#FFB74D", 0L))
        db.profileDao().insert(ProfileEntity("p2", "B", "#81C784", 0L))
        db.dishCacheDao().upsert(
            CachedDishEntity("d1", "X", "", null, null, null, null, "[]", false, fetchedAt = 0L)
        )
        db.historyDao().upsert(HistoryEntity("p1", "d1", openedAt = 100L))

        val p1History = db.historyDao().observeForProfile("p1").first()
        val p2History = db.historyDao().observeForProfile("p2").first()

        assertEquals(1, p1History.size)
        assertEquals("X", p1History.single().name)
        assertEquals(0, p2History.size)
    }

    @Test
    fun pruneOrphans_keepsDishesThatAreReferenced_dropsOthers() = runTest {
        db.profileDao().insert(ProfileEntity("p1", "A", "#FFB74D", 0L))
        val collection = CollectionEntity("c1", "p1", "C1", "#FFB74D", 0, 0L)
        db.collectionDao().insert(collection)
        db.dishCacheDao().upsert(
            CachedDishEntity("kept", "Kept", "", null, null, null, null, "[]", false, fetchedAt = 0L)
        )
        db.dishCacheDao().upsert(
            CachedDishEntity("orphan", "Orphan", "", null, null, null, null, "[]", false, fetchedAt = 0L)
        )
        db.collectionDao().addDish(CollectionDishCrossRef("c1", "kept", 1L))

        db.dishCacheDao().pruneOrphans()

        assertTrue(db.dishCacheDao().getById("kept") != null)
        assertNull(db.dishCacheDao().getById("orphan"))
    }
}
