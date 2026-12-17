package com.example.engine.worker

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.data.db.ScanStatus
import com.example.data.db.SonicDatabase
import java.util.UUID
import java.util.concurrent.TimeUnit

class ScanCoordinator(private val context: Context) {
    private val workManager = WorkManager.getInstance(context)
    private val db = SonicDatabase.getInstance(context)

    fun startNewScan(forceFullRescan: Boolean = false) {
        val sessionId = UUID.randomUUID().toString()
        val request = OneTimeWorkRequestBuilder<MediaScanWorker>()
            .setInputData(
                workDataOf(
                    MediaScanWorker.KEY_SESSION_ID to sessionId,
                    MediaScanWorker.KEY_FORCE_RESCAN to forceFullRescan
                )
            )
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .build()

        workManager.enqueueUniqueWork(
            MediaScanWorker.UNIQUE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    suspend fun resumeScan() {
        val latest = db.scanStateDao().getLatestSession()
        if (latest != null) {
            val resuming = latest.copy(
                status = ScanStatus.RESUMING.name,
                updatedAt = System.currentTimeMillis()
            )
            db.scanStateDao().upsertSession(resuming)
            ScanNotificationHelper.updateNotification(context, resuming)
        }
        val request = OneTimeWorkRequestBuilder<MediaScanWorker>()
            .setInputData(
                workDataOf(
                    MediaScanWorker.KEY_SESSION_ID to (latest?.sessionId ?: UUID.randomUUID().toString()),
                    MediaScanWorker.KEY_FORCE_RESCAN to false
                )
            )
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .build()

        workManager.enqueueUniqueWork(
            MediaScanWorker.UNIQUE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    suspend fun pauseScan() {
        val latest = db.scanStateDao().getLatestSession()
        if (latest != null) {
            val paused = latest.copy(
                status = ScanStatus.PAUSED.name,
                currentStage = "Paused (Checkpoint Saved)",
                updatedAt = System.currentTimeMillis()
            )
            db.scanStateDao().upsertSession(paused)
            ScanNotificationHelper.updateNotification(context, paused)
        }
        workManager.cancelUniqueWork(MediaScanWorker.UNIQUE_WORK_NAME)
    }

    suspend fun cancelScan() {
        workManager.cancelUniqueWork(MediaScanWorker.UNIQUE_WORK_NAME)
        val latest = db.scanStateDao().getLatestSession()
        if (latest != null) {
            val stopped = latest.copy(
                status = ScanStatus.FAILED.name,
                currentStage = "Cancelled by User (Results Preserved)",
                endedAt = System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis()
            )
            db.scanStateDao().upsertSession(stopped)
            ScanNotificationHelper.updateNotification(context, stopped)
        }
    }
}
