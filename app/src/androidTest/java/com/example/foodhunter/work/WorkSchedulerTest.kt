package com.example.foodhunter.work

import android.content.Context
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.Configuration
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/**
 * Закрывает связку "планировщик ↔ WorkManager": проверяет, что [WorkScheduler] действительно
 * ставит периодическую unique-работу с нужным constraint и интервалом, а не только то, что
 * тело воркера что-то делает. Для offline-first задания WorkManager — обязательная часть.
 */
@RunWith(AndroidJUnit4::class)
class WorkSchedulerTest {

    private lateinit var context: Context
    private lateinit var workManager: WorkManager
    private lateinit var scheduler: WorkScheduler

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        val config = Configuration.Builder()
            .setMinimumLoggingLevel(Log.DEBUG)
            .setExecutor(SynchronousExecutor())
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
        workManager = WorkManager.getInstance(context)
        scheduler = WorkScheduler(context)
    }

    @Test
    fun enableCacheRefresh_schedulesUniquePeriodicWorkWithNetworkConstraint() {
        scheduler.enableCacheRefresh()

        val infos = workManager
            .getWorkInfosForUniqueWork(WorkScheduler.WORK_NAME)
            .get()

        assertEquals(1, infos.size)
        val info = infos.first()
        assertEquals(WorkInfo.State.ENQUEUED, info.state)
        assertTrue(info.tags.contains(WorkScheduler.WORK_TAG))
        assertEquals(NetworkType.CONNECTED, info.constraints.requiredNetworkType)

        val periodicity = info.periodicityInfo
        assertNotNull(periodicity)
        assertEquals(
            TimeUnit.HOURS.toMillis(WorkScheduler.REFRESH_INTERVAL_HOURS),
            periodicity!!.repeatIntervalMillis
        )
    }

    @Test
    fun disableCacheRefresh_cancelsScheduledWork() {
        scheduler.enableCacheRefresh()
        scheduler.disableCacheRefresh()

        val infos = workManager
            .getWorkInfosForUniqueWork(WorkScheduler.WORK_NAME)
            .get()

        assertTrue(infos.isEmpty() || infos.all { it.state == WorkInfo.State.CANCELLED })
    }
}
