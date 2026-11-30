package com.trimetric.app.health

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.trimetric.app.data.TriMetricDatabase
import java.util.concurrent.TimeUnit

/** Periodic sync entry point. It is intentionally conservative: Health Connect permissions are checked at run time. */
class HealthConnectSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        val dao = TriMetricDatabase.get(applicationContext).metricDao()
        val repository = HealthConnectRepository(applicationContext, dao)
        if (repository.availability() != androidx.health.connect.client.HealthConnectClient.SDK_AVAILABLE) {
            Result.retry()
        } else {
            repository.syncRecent(7)
            Result.success()
        }
    } catch (_: SecurityException) {
        // The user may revoke permissions at any time. Wait for the next explicit sync/permission grant.
        Result.success()
    } catch (_: Exception) {
        Result.retry()
    }
}

object BackgroundSyncScheduler {
    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<HealthConnectSyncWorker>(6, TimeUnit.HOURS).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "tri_metric_health_connect_sync",
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }
}
