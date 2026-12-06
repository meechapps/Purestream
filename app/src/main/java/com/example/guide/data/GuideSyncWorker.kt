package com.example.guide.data

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.PureStreamApp
import com.example.settings.data.DEFAULT_GUIDE_REFRESH_INTERVAL_HOURS
import java.util.concurrent.TimeUnit

private const val UNIQUE_PERIODIC_GUIDE_WORK = "purestream_guide_periodic_sync"
private const val UNIQUE_IMMEDIATE_GUIDE_WORK = "purestream_guide_manual_sync"

class GuideSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? PureStreamApp ?: return Result.failure()
        val syncResult = app.container.guideRepository.refreshAllGuides()
        return if (syncResult.isSuccess) {
            Result.success()
        } else {
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
    }
}

object GuideWorkScheduler {
    fun schedulePeriodicSync(context: Context) {
        val workManager = runCatching { WorkManager.getInstance(context.applicationContext) }.getOrNull() ?: return
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = PeriodicWorkRequestBuilder<GuideSyncWorker>(
            DEFAULT_GUIDE_REFRESH_INTERVAL_HOURS,
            TimeUnit.HOURS,
        )
            .setConstraints(constraints)
            .build()

        workManager.enqueueUniquePeriodicWork(
            UNIQUE_PERIODIC_GUIDE_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    fun enqueueImmediateSync(context: Context) {
        val workManager = runCatching { WorkManager.getInstance(context.applicationContext) }.getOrNull() ?: return
        val request = OneTimeWorkRequestBuilder<GuideSyncWorker>().build()
        workManager.enqueueUniqueWork(
            UNIQUE_IMMEDIATE_GUIDE_WORK,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }
}
