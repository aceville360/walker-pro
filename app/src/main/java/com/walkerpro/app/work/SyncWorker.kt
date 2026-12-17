package com.walkerpro.app.work

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.work.*
import com.walkerpro.app.data.SyncRepository
import java.util.concurrent.TimeUnit
import com.walkerpro.app.data.cachedSteps
import com.walkerpro.app.data.cachedPoints
import com.walkerpro.app.data.Notifications

/** M2 follow-up: periodic background sync under WorkManager. */
class SyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result = try {
        val c = HealthConnectClient.getOrCreate(applicationContext)
        val repo = SyncRepository(applicationContext)
        val r = repo.sync(c, goal = 5000, background = true)
        applicationContext.cachedSteps = r.todaySteps
        applicationContext.cachedPoints = com.walkerpro.app.data.Walker.balanceCache(applicationContext)
        Notifications.maybeNotify(applicationContext)
        Result.success()
    } catch (t: Throwable) {
        Result.retry()
    }

    companion object {
        private const val NAME = "stepclone-sync"

        fun schedule(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
                NAME, ExistingPeriodicWorkPolicy.KEEP, req
            )
        }
    }
}
