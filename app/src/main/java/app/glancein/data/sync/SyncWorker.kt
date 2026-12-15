package app.glancein.data.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.glancein.GlanceInApp
import app.glancein.data.local.OutboxDao
import com.glancein.kiosk.domain.model.PunchRecord
import com.glancein.kiosk.domain.model.PunchType
import com.glancein.kiosk.domain.sync.PunchUploader
import com.glancein.kiosk.domain.sync.UploadResult
import java.util.concurrent.TimeUnit

class OutboxSyncRunner(
    private val outboxDao: OutboxDao,
    private val uploader: PunchUploader,
) {
    suspend fun flushOnce(): Boolean {
        val pending = outboxDao.getPendingPunches()
        var allSucceeded = true
        for (entity in pending) {
            val punch = PunchRecord(
                logId = entity.logId,
                employeeId = entity.employeeId,
                employeeName = entity.employeeName,
                type = PunchType.valueOf(entity.punchType),
                deviceTimestampUtcMs = entity.deviceTimestampUtcMs,
                elapsedRealtimeMs = entity.elapsedRealtimeMs,
                confidence = entity.confidence,
            )
            when (uploader.uploadPunch(punch)) {
                is UploadResult.Success -> outboxDao.markSynced(entity.logId)
                is UploadResult.RetryableFailure -> {
                    outboxDao.incrementRetry(entity.logId)
                    allSucceeded = false
                }
                is UploadResult.AuthFailure -> {
                    allSucceeded = false
                    break
                }
            }
        }
        return allSucceeded
    }
}

class SyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as GlanceInApp).container
        val ok = container.syncRunner.flushOnce()
        return if (ok) Result.success() else Result.retry()
    }

    companion object {
        private const val WORK_NAME = "glancein_periodic_sync"

        fun schedulePeriodic(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }
}
