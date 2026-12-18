package com.alvinalias.nutridaily.data.sync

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
import com.alvinalias.nutridaily.NutriDailyApp
import com.alvinalias.nutridaily.data.supabase.SupabaseClientManager
import io.github.jan.supabase.auth.auth
import java.util.concurrent.TimeUnit

/**
 * Background Supabase snapshot sync worker:
 * - enqueued immediately on Share / food mutations so changes reach family members right away
 * - scheduled daily (24h, network-connected) so both phones stay aligned and Supabase Free stays awake.
 */
class CloudSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? NutriDailyApp ?: return Result.failure()
        val client = SupabaseClientManager.getClient() ?: return Result.success()
        try {
            client.auth.awaitInitialization()
        } catch (_: Exception) {
            return Result.retry()
        }
        val sessionUserId = client.auth.currentSessionOrNull()?.user?.id
        val userId = sessionUserId ?: app.authRepository.getCurrentUserId()
        if (userId == "local-user" || sessionUserId == null) {
            return Result.success()
        }
        val result = app.syncClient.syncAllResult(userId)
        return if (result.isSuccess) Result.success() else Result.retry()
    }

    companion object {
        private const val UNIQUE_IMMEDIATE_NAME = "nutridaily_cloud_sync_now"
        private const val UNIQUE_DAILY_NAME = "nutridaily_cloud_sync_daily"

        private fun connectedConstraints(): Constraints =
            Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

        fun enqueueImmediate(context: Context) {
            val request = OneTimeWorkRequestBuilder<CloudSyncWorker>()
                .setConstraints(connectedConstraints())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_IMMEDIATE_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }

        fun scheduleDaily(context: Context) {
            val request = PeriodicWorkRequestBuilder<CloudSyncWorker>(24, TimeUnit.HOURS)
                .setConstraints(connectedConstraints())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_DAILY_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
