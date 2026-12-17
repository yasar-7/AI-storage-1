package com.example.engine.worker

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.ForegroundInfo
import com.example.MainActivity
import com.example.R
import com.example.data.db.ScanSessionEntity
import com.example.data.db.ScanStatus

object ScanNotificationHelper {
    const val CHANNEL_ID = "sonic_scan_channel"
    const val NOTIFICATION_ID = 4041

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.scan_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = context.getString(R.string.scan_channel_desc)
                    setShowBadge(false)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun buildNotification(context: Context, session: ScanSessionEntity): Notification {
        ensureChannel(context)
        val openIntent = PendingIntent.getActivity(
            context,
            100,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val status = runCatching { ScanStatus.valueOf(session.status) }.getOrDefault(ScanStatus.RUNNING)
        val isPaused = status == ScanStatus.PAUSED || status == ScanStatus.INTERRUPTED
        val processed = session.photosAnalysed + session.videosAnalysed +
            session.audioAnalysed + session.documentsAnalysed
        val total = (processed + session.remainingCount).coerceAtLeast(session.discoveredCount)

        val title = when (status) {
            ScanStatus.RUNNING, ScanStatus.RESUMING -> "Sonic AI Scan Running • ${session.currentCategory}"
            ScanStatus.PAUSED -> "Sonic AI Scan Paused • ${session.currentCategory}"
            ScanStatus.INTERRUPTED -> "Sonic AI Scan Interrupted • Ready to Resume"
            ScanStatus.COMPLETED -> "Sonic AI Scan Completed"
            ScanStatus.PARTIAL -> "Sonic AI Scan Partial"
            ScanStatus.PERMISSION_REQUIRED -> "Media Permission Required"
            ScanStatus.NEEDS_REVIEW -> "Scan Complete • Review Suggested Tags"
            ScanStatus.FAILED -> "Sonic AI Scan Stopped"
        }

        val body = "Processed: $processed • Remaining: ${session.remainingCount} • Stage: ${session.currentStage}"

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(openIntent)
            .setOngoing(status == ScanStatus.RUNNING || status == ScanStatus.RESUMING)
            .setOnlyAlertOnce(true)
            .setProgress(total.coerceAtLeast(1), processed.coerceAtMost(total.coerceAtLeast(1)), total == 0)

        if (isPaused) {
            builder.addAction(
                android.R.drawable.ic_media_play,
                "Resume",
                controlIntent(context, ScanControlReceiver.ACTION_RESUME_SCAN, session.sessionId, 201)
            )
        } else if (status == ScanStatus.RUNNING || status == ScanStatus.RESUMING) {
            builder.addAction(
                android.R.drawable.ic_media_pause,
                "Pause",
                controlIntent(context, ScanControlReceiver.ACTION_PAUSE_SCAN, session.sessionId, 202)
            )
        }

        if (status == ScanStatus.RUNNING || status == ScanStatus.RESUMING || isPaused) {
            builder.addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Cancel",
                controlIntent(context, ScanControlReceiver.ACTION_CANCEL_SCAN, session.sessionId, 203)
            )
        }

        return builder.build()
    }

    fun buildForegroundInfo(context: Context, session: ScanSessionEntity): ForegroundInfo {
        val notification = buildNotification(context, session)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    fun updateNotification(context: Context, session: ScanSessionEntity) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification(context, session))
    }

    private fun controlIntent(
        context: Context,
        action: String,
        sessionId: String,
        reqCode: Int
    ): PendingIntent {
        val intent = Intent(context, ScanControlReceiver::class.java).apply {
            this.action = action
            putExtra(ScanControlReceiver.EXTRA_SESSION_ID, sessionId)
        }
        return PendingIntent.getBroadcast(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
