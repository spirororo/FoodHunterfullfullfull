package com.example.foodhunter.db

import androidx.room.Database
import androidx.room.RoomDatabase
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

@Database(
    entities = [
        ProfileEntity::class,
        CachedDishEntity::class,
        HistoryEntity::class,
        CollectionEntity::class,
        CollectionDishCrossRef::class,
        DishNoteEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao
    abstract fun dishCacheDao(): DishCacheDao
    abstract fun historyDao(): HistoryDao
    abstract fun collectionDao(): CollectionDao
    abstract fun noteDao(): NoteDao
}
