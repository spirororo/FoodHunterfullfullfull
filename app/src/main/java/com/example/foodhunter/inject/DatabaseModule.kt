package com.example.foodhunter.inject

import android.content.Context
import androidx.room.Room
import com.example.foodhunter.db.AppDatabase
import com.example.foodhunter.db.dao.CollectionDao
import com.example.foodhunter.db.dao.DishCacheDao
import com.example.foodhunter.db.dao.HistoryDao
import com.example.foodhunter.db.dao.NoteDao
import com.example.foodhunter.db.dao.ProfileDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    @Suppress("DEPRECATION")
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, DB_NAME)
            // Учебный проект: новой схемы версия 2 без миграций — допускаем пересборку БД.
            // Перегрузка с параметром dropAllTables появилась только в Room 2.7+, на 2.6.x
            // используем устаревший вариант осознанно.
            .fallbackToDestructiveMigration()
            .build()

    @Provides
    fun provideProfileDao(db: AppDatabase): ProfileDao = db.profileDao()

    @Provides
    fun provideDishCacheDao(db: AppDatabase): DishCacheDao = db.dishCacheDao()

    @Provides
    fun provideHistoryDao(db: AppDatabase): HistoryDao = db.historyDao()

    @Provides
    fun provideCollectionDao(db: AppDatabase): CollectionDao = db.collectionDao()

    @Provides
    fun provideNoteDao(db: AppDatabase): NoteDao = db.noteDao()

    private const val DB_NAME = "foodhunter.db"
}
