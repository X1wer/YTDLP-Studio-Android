package io.github.x1wer.ytdlpstudio.queue

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.github.x1wer.ytdlpstudio.R
import io.github.x1wer.ytdlpstudio.Texts
import io.github.x1wer.ytdlpstudio.YtsApp
import io.github.x1wer.ytdlpstudio.localized
import io.github.x1wer.ytdlpstudio.engine.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Előtérszolgáltatás, amíg van futó vagy várakozó letöltés: így a letöltés akkor is folytatódik,
 * ha az alkalmazás a háttérbe kerül vagy a képernyő kikapcsol.
 */
class DownloadService : Service() {
    companion object {
        const val ACTION_CANCEL = "io.github.x1wer.ytdlpstudio.CANCEL"
        const val EXTRA_JOB = "job"

        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java)) }
                .onFailure { AppLog.i("Could not start the download service: $it") }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var started = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val queue = (application as YtsApp).queue
        if (intent?.action == ACTION_CANCEL) intent.getStringExtra(EXTRA_JOB)?.let { queue.cancel(it) }
        if (!started) {
            started = true
            ServiceCompat.startForeground(
                this, Notifications.ID_PROGRESS,
                localized().let { Notifications.progress(it, it.getString(R.string.app_name), it.getString(R.string.status_starting), null, null) },
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
            scope.launch { watch(queue) }
        }
        return START_NOT_STICKY
    }

    private suspend fun watch(queue: DownloadQueue) {
        val manager = androidx.core.app.NotificationManagerCompat.from(this)
        while (scope.isActive) {
            val ctx = localized()
            val jobs = queue.jobs.value
            val runningJob = jobs.firstOrNull { it.status == JobStatus.RUNNING }
            val waiting = jobs.count { it.status == JobStatus.QUEUED }
            if (runningJob == null && waiting == 0) break
            val cooldown = queue.cooldownUntil.value
            val notification = when {
                runningJob != null -> {
                    var text = Texts.progressLine(ctx, runningJob.progress)
                    if (waiting > 0) text += " · " + ctx.resources.getQuantityString(R.plurals.queue_waiting, waiting, waiting)
                    Notifications.progress(ctx, runningJob.title, text, runningJob.progress.percent?.toInt(), runningJob.id)
                }
                cooldown > 0 -> Notifications.progress(
                    ctx, queue.cooldownSite.value.let { if (it == "youtube") ctx.getString(R.string.cooldown_title) else ctx.getString(R.string.cooldown_title_site, it) },
                    ctx.getString(R.string.cooldown_remaining, Texts.clock((cooldown - System.currentTimeMillis()) / 1000)),
                    null, null,
                )
                else -> Notifications.progress(ctx, ctx.getString(R.string.app_name),
                    ctx.resources.getQuantityString(R.plurals.queue_waiting, waiting, waiting), null, null)
            }
            runCatching { manager.notify(Notifications.ID_PROGRESS, notification) }
            delay(1000)
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        started = false
        super.onDestroy()
    }
}
