package com.example.foodhunter.inject

import com.example.foodhunter.repo.Clock
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppBindingsModule {

    @Provides
    @Singleton
    fun provideClock(): Clock = Clock.System
}
