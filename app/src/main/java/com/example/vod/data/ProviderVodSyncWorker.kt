package com.example.vod.data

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
import java.util.concurrent.TimeUnit

private const val UNIQUE_PERIODIC_PROVIDER_VOD_WORK = "purestream_provider_vod_periodic_sync"
private const val UNIQUE_IMMEDIATE_PROVIDER_VOD_WORK = "purestream_provider_vod_manual_sync"

class ProviderVodSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? PureStreamApp ?: return Result.failure()
        val syncResult = app.container.providerVodRepository.refreshAllProviderLibraries()
        return if (syncResult.isSuccess) {
            Result.success()
        } else {
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
    }
}

object ProviderVodWorkScheduler {
    fun schedulePeriodicSync(context: Context) {
        val workManager = runCatching {
            WorkManager.getInstance(context.applicationContext)
        }.getOrNull() ?: return

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = PeriodicWorkRequestBuilder<ProviderVodSyncWorker>(
            PROVIDER_REFRESH_INTERVAL_HOURS,
            TimeUnit.HOURS,
        )
            .setConstraints(constraints)
            .build()

        workManager.enqueueUniquePeriodicWork(
            UNIQUE_PERIODIC_PROVIDER_VOD_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    fun enqueueImmediateSync(context: Context) {
        val workManager = runCatching {
            WorkManager.getInstance(context.applicationContext)
        }.getOrNull() ?: return

        val request = OneTimeWorkRequestBuilder<ProviderVodSyncWorker>().build()
        workManager.enqueueUniqueWork(
            UNIQUE_IMMEDIATE_PROVIDER_VOD_WORK,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }
}
