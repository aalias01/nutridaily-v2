package com.alvinalias.nutridaily.data.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.alvinalias.nutridaily.NutriDailyApp

class HealthConnectSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? NutriDailyApp ?: return Result.failure()
        val userId = inputData.getString(KEY_USER_ID) ?: app.authRepository.getCurrentUserId()
        return try {
            app.diaryRepository.flushHealthConnectQueue(userId)
            val remaining = app.database.hcSyncDao().getPendingQueueItemsForUser(userId)
            if (remaining.isEmpty()) Result.success() else Result.retry()
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        private const val KEY_USER_ID = "user_id"

        fun enqueue(context: Context, userId: String) {
            val request = OneTimeWorkRequestBuilder<HealthConnectSyncWorker>()
                .setInputData(workDataOf(KEY_USER_ID to userId))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                "hc_sync_$userId",
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }
}
