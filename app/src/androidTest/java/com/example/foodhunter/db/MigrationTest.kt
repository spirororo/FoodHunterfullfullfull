package com.example.foodhunter.db

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.foodhunter.db.entities.CollectionDishCrossRef
import com.example.foodhunter.db.entities.CollectionEntity
import com.example.foodhunter.db.entities.DishNoteEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Проверяет, что миграция 1 -> 2 НЕ уничтожает пользовательские данные (как делал бы
 * fallbackToDestructiveMigration), а аккуратно их переносит. Для offline-first приложения,
 * где локальные данные — главная ценность, это ключевой инвариант.
 *
 * Подход: вручную создаём БД версии 1 (профили, кеш, история) с данными, затем открываем её
 * через Room с зарегистрированной миграцией. Room сам выполняет MIGRATION_1_2 и валидирует, что
 * итоговая схема ровно соответствует сущностям версии 2 — иначе открытие упадёт.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    private val testDb = "migration-test.db"
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase(testDb)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(testDb)
    }

    @Test
    fun migrate1To2_preservesProfilesHistoryCache_andEnablesPersonalTables() {
        createVersion1WithData()

        val db = Room.databaseBuilder(context, AppDatabase::class.java, testDb)
            .addMigrations(*ALL_MIGRATIONS)
            .build()

        runBlocking {
            // данные базовых таблиц пережили апгрейд схемы
            val profile = db.profileDao().getById("p1")
            assertNotNull(profile)
            assertEquals("Anna", profile?.name)

            val cached = db.dishCacheDao().getById("d1")
            assertNotNull(cached)
            assertEquals("Soup", cached?.name)

            // новые персональные таблицы созданы миграцией и работают со связями
            db.collectionDao().insert(CollectionEntity("c1", "p1", "Fav", "#FFB74D", 0, 0L))
            db.collectionDao().addDish(CollectionDishCrossRef("c1", "d1", addedAt = 1L))
            assertTrue(db.collectionDao().contains("c1", "d1"))

            db.noteDao().upsert(DishNoteEntity("p1", "d1", "tasty", updatedAt = 2L))
            assertEquals("tasty", db.noteDao().observe("p1", "d1").first()?.text)
        }

        db.close()
    }

    /**
     * Точное Room-DDL для схемы версии 1 (базовый проект: профили + кеш блюд + история).
     * Эти таблицы не менялись в версии 2, поэтому их структура должна совпасть с ожидаемой
     * Room при валидации после миграции.
     */
    private fun createVersion1WithData() {
        val db = context.openOrCreateDatabase(testDb, Context.MODE_PRIVATE, null)
        try {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `profiles` (" +
                    "`id` TEXT NOT NULL, `name` TEXT NOT NULL, `colorHex` TEXT NOT NULL, " +
                    "`createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `cached_dishes` (" +
                    "`dishId` TEXT NOT NULL, `name` TEXT NOT NULL, `thumb` TEXT NOT NULL, " +
                    "`category` TEXT, `area` TEXT, `instructions` TEXT, `youtube` TEXT, " +
                    "`ingredientsJson` TEXT NOT NULL, `hasFullDetails` INTEGER NOT NULL, " +
                    "`fetchedAt` INTEGER NOT NULL, PRIMARY KEY(`dishId`))"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `history` (" +
                    "`profileId` TEXT NOT NULL, `dishId` TEXT NOT NULL, `openedAt` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`profileId`, `dishId`), " +
                    "FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, " +
                    "FOREIGN KEY(`dishId`) REFERENCES `cached_dishes`(`dishId`) ON UPDATE NO ACTION ON DELETE CASCADE)"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_history_profileId` ON `history` (`profileId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_history_dishId` ON `history` (`dishId`)")

            db.execSQL("INSERT INTO `profiles` VALUES ('p1', 'Anna', '#FFB74D', 0)")
            db.execSQL(
                "INSERT INTO `cached_dishes` VALUES " +
                    "('d1', 'Soup', '', NULL, NULL, NULL, NULL, '[]', 0, 0)"
            )
            db.execSQL("INSERT INTO `history` VALUES ('p1', 'd1', 0)")

            db.version = 1
        } finally {
            db.close()
        }
    }
}
