package app.glancein.data.sync

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class OutboxSyncRunner(private val outboxDao: OutboxDao, private val uploader: PunchUploader) {
    // Always run on IO: callers include Main-dispatcher coroutines (onResume),
    // and the upload path reads DataStore prefs and performs network I/O.
    suspend fun flushOnce(): Boolean = withContext(Dispatchers.IO) {
        val pending = outboxDao.getPendingPunches()
        if (pending.isNotEmpty()) {
            Log.d(TAG, "Flushing ${pending.size} pending punch(es)")
        }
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
            when (val result = uploader.uploadPunch(punch)) {
                is UploadResult.Success -> {
                    outboxDao.markSynced(entity.logId)
                    Log.d(TAG, "Synced punch ${entity.logId} (${entity.employeeName} ${entity.punchType})")
                }
                is UploadResult.RetryableFailure -> {
                    outboxDao.incrementRetry(entity.logId)
                    allSucceeded = false
                    Log.w(TAG, "Sync retry pending for ${entity.logId}: ${result.reason}")
                }
                is UploadResult.AuthFailure -> {
                    allSucceeded = false
                    Log.e(TAG, "Sync auth failure for ${entity.logId}: ${result.reason} (stopping flush)")
                    break
                }
            }
        }
        allSucceeded
    }

    private companion object {
        const val TAG = "GlanceInSync"
    }
}

class SyncWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as GlanceInApp).container
        val ok = container.syncRunner.flushOnce()
        return if (ok) Result.success() else Result.retry()
    }

    companion object {
        private const val WORK_NAME = "glancein_periodic_sync"
        private const val IMMEDIATE_WORK_NAME = "glancein_immediate_sync"

        /**
         * Enqueues a one-time sync that runs as soon as the device has network
         * connectivity (and the app is not force-stopped). WorkManager persists
         * the request across process death and reboot, so an offline punch
         * uploads whenever internet returns — unlike the 15-minute periodic
         * job, which only runs inside its window. KEEP coalesces bursts: a
         * pending job will flush every punch queued by the time it runs.
         */
        fun enqueueImmediateSync(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.KEEP,
                request,
            )
        }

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
