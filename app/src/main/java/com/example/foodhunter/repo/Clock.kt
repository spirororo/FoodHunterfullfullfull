package com.example.foodhunter.repo

/**
 * Простая абстракция времени, которую можно подменить в тестах.
 * В проде используется реальный системный таймер.
 */
fun interface Clock {
    fun now(): Long

    companion object {
        val System: Clock = Clock { java.lang.System.currentTimeMillis() }
    }
}
