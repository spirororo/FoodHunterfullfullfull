package com.example.foodhunter.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Миграции схемы. Для offline-first приложения локальные данные — это главная ценность,
 * поэтому при изменении схемы мы НЕ пересобираем БД, а аккуратно переносим данные.
 *
 * v1 -> v2: к базовому проекту (профили, кеш блюд, история) добавлен персональный слой —
 * коллекции, связь "коллекция-блюдо" и заметки. Существующие профили, история и кеш
 * сохраняются полностью.
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `collections` (
                `id` TEXT NOT NULL,
                `profileId` TEXT NOT NULL,
                `name` TEXT NOT NULL,
                `colorHex` TEXT NOT NULL,
                `sortIndex` INTEGER NOT NULL,
                `createdAt` INTEGER NOT NULL,
                PRIMARY KEY(`id`),
                FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_collections_profileId` ON `collections` (`profileId`)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `collection_dishes` (
                `collectionId` TEXT NOT NULL,
                `dishId` TEXT NOT NULL,
                `addedAt` INTEGER NOT NULL,
                PRIMARY KEY(`collectionId`, `dishId`),
                FOREIGN KEY(`collectionId`) REFERENCES `collections`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(`dishId`) REFERENCES `cached_dishes`(`dishId`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_collection_dishes_collectionId` ON `collection_dishes` (`collectionId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_collection_dishes_dishId` ON `collection_dishes` (`dishId`)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `notes` (
                `profileId` TEXT NOT NULL,
                `dishId` TEXT NOT NULL,
                `text` TEXT NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                PRIMARY KEY(`profileId`, `dishId`),
                FOREIGN KEY(`profileId`) REFERENCES `profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(`dishId`) REFERENCES `cached_dishes`(`dishId`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_notes_profileId` ON `notes` (`profileId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_notes_dishId` ON `notes` (`dishId`)")
    }
}

/** Все миграции приложения в порядке версий. */
val ALL_MIGRATIONS: Array<Migration> = arrayOf(MIGRATION_1_2)
