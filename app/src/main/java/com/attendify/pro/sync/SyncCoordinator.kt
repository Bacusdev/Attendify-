package com.attendify.pro.sync

import android.content.Context
import androidx.work.*
import java.util.concurrent.TimeUnit

/** Upload pending events first, then pull other devices' records, then send a heartbeat. */
class SyncCoordinator(
    private val engine: AttendanceSyncEngine,
    private val isReady: () -> Boolean,
    private val refresh: suspend () -> Unit,
    private val heartbeat: suspend (SyncSummary) -> Unit
) {
    suspend fun run(): SyncSummary? {
        if (!isReady()) return null // events stay PENDING; nothing is discarded
        val summary = engine.run()
        runCatching { refresh() }
        runCatching { heartbeat(summary) }
        return summary
    }
}

object SyncDependencies { lateinit var provider: () -> SyncCoordinator }

class AttendanceSyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val summary = SyncDependencies.provider().run()
        return if (summary?.shouldRetry == true) Result.retry() else Result.success()
    }
}

object SyncScheduler {
    private const val ONE_TIME = "attendance-sync-now"
    private const val PERIODIC = "attendance-sync-periodic"
    private val net = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun syncNow(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<AttendanceSyncWorker>().setConstraints(net)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()
        WorkManager.getInstance(ctx).enqueueUniqueWork(ONE_TIME, ExistingWorkPolicy.APPEND_OR_REPLACE, req)
    }

    fun schedulePeriodic(ctx: Context) {
        val req = PeriodicWorkRequestBuilder<AttendanceSyncWorker>(15, TimeUnit.MINUTES).setConstraints(net)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, req)
    }
}
