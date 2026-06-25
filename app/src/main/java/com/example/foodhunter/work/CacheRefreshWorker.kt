package com.example.foodhunter.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.foodhunter.db.dao.CollectionDao
import com.example.foodhunter.db.dao.DishCacheDao
import com.example.foodhunter.db.dao.HistoryDao
import com.example.foodhunter.db.dao.ProfileDao
import com.example.foodhunter.repo.DishRepository
import com.example.foodhunter.settings.SettingsRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Периодический воркер. Раз в [WorkScheduler.REFRESH_INTERVAL_HOURS] часов делает следующее:
 *  1. Берёт активный профиль из настроек.
 *  2. Собирает множество "интересующих" блюд: всё, что есть у пользователя в коллекциях
 *     и в истории просмотров.
 *  3. Из них выбирает те, у которых полный кеш протух по текущему TTL.
 *  4. Тянет каждое из сети, обновляя кеш.
 *  5. После — чистит "осиротевшие" записи кеша (на которые никто не ссылается).
 *
 * Это и есть смысл фоновой обработки: офлайн-сценарии должны работать без сети, и для этого
 * содержимое регулярно подтягивается на свежий уровень. Без этого "офлайн-первый" режим
 * был бы только декларацией.
 */
@HiltWorker
class CacheRefreshWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val dishRepo: DishRepository,
    private val settings: SettingsRepository,
    private val profileDao: ProfileDao,
    private val collectionDao: CollectionDao,
    private val historyDao: HistoryDao,
    private val dishCache: DishCacheDao
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = settings.preferences.first()
        if (!prefs.backgroundSyncEnabled) return Result.success(workDataOf(KEY_SKIPPED to true))

        val activeProfileId = prefs.activeProfileId
            ?: return Result.success(workDataOf(KEY_SKIPPED to true))
        if (profileDao.getById(activeProfileId) == null) {
            return Result.success(workDataOf(KEY_SKIPPED to true))
        }

        val collectedIds = collectionDao.observeAllCollectedDishIds(activeProfileId).first().toSet()
        val historyIds = historyDao.observeDishIds(activeProfileId).first().toSet()
        val candidates = collectedIds + historyIds
        if (candidates.isEmpty()) {
            dishCache.pruneOrphans()
            return Result.success(workDataOf(KEY_REFRESHED to 0))
        }

        val ttlMs = TimeUnit.HOURS.toMillis(prefs.cacheTtlHours.toLong())
        val report = try {
            dishRepo.refreshStale(ttlMs, candidates)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return Result.retry()
        }
        dishCache.pruneOrphans()

        // Если были блюда на обновление, но сеть/сервер не дали обновить ни одного — это НЕ успех.
        // Возвращаем retry, чтобы WorkManager попробовал позже, а не сделал вид, что всё ок.
        return if (report.allAttemptsFailed) {
            Result.retry()
        } else {
            Result.success(workDataOf(KEY_REFRESHED to report.refreshed, KEY_FAILED to report.failed))
        }
    }

    companion object {
        const val KEY_REFRESHED = "refreshed_count"
        const val KEY_FAILED = "failed_count"
        const val KEY_SKIPPED = "skipped"
    }
}
