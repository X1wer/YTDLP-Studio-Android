package io.github.x1wer.ytdlpstudio.queue

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.x1wer.ytdlpstudio.MainActivity
import io.github.x1wer.ytdlpstudio.R
import io.github.x1wer.ytdlpstudio.Texts
import io.github.x1wer.ytdlpstudio.core.Explained

/** Értesítések: futó letöltés (előtérszolgáltatás), kész és sikertelen letöltés. */
object Notifications {
    const val CHANNEL_PROGRESS = "progress"
    const val CHANNEL_RESULT = "result"
    const val ID_PROGRESS = 1

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_PROGRESS, context.getString(R.string.channel_progress), NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_RESULT, context.getString(R.string.channel_result), NotificationManager.IMPORTANCE_DEFAULT),
        )
    }

    fun openQueueIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_QUEUE)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    fun progress(context: Context, title: String, text: String, percent: Int?, cancelId: String?): Notification {
        val builder = NotificationCompat.Builder(context, CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openQueueIntent(context))
            .setProgress(100, percent ?: 0, percent == null)
        if (cancelId != null) {
            val cancel = Intent(context, DownloadService::class.java).setAction(DownloadService.ACTION_CANCEL)
                .putExtra(DownloadService.EXTRA_JOB, cancelId)
            builder.addAction(
                0, context.getString(R.string.action_cancel),
                PendingIntent.getService(context, 1, cancel, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
            )
        }
        return builder.build()
    }

    private fun canPost(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun finished(context: Context, job: Job) {
        if (!canPost(context)) return
        val file = job.result?.files?.firstOrNull()
        val builder = NotificationCompat.Builder(context, CHANNEL_RESULT)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notification_done))
            .setContentText(job.title)
            .setAutoCancel(true)
            .setContentIntent(openQueueIntent(context))
        if (file != null) {
            val open = Intent(Intent.ACTION_VIEW).setDataAndType(file.uri, file.mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            builder.addAction(
                0, context.getString(R.string.action_open),
                PendingIntent.getActivity(context, job.id.hashCode(), open, PendingIntent.FLAG_IMMUTABLE),
            )
        }
        runCatching { NotificationManagerCompat.from(context).notify(job.id.hashCode(), builder.build()) }
    }

    fun failed(context: Context, job: Job, error: Explained) {
        if (!canPost(context)) return
        val notification = NotificationCompat.Builder(context, CHANNEL_RESULT)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notification_failed))
            .setContentText(job.title + " – " + Texts.errorTitle(context, error))
            .setAutoCancel(true)
            .setContentIntent(openQueueIntent(context))
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(job.id.hashCode(), notification) }
    }
}
