package io.github.x1wer.ytdlpstudio.queue

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import io.github.x1wer.ytdlpstudio.Settings
import io.github.x1wer.ytdlpstudio.Texts
import io.github.x1wer.ytdlpstudio.localized
import io.github.x1wer.ytdlpstudio.core.ErrorKind
import io.github.x1wer.ytdlpstudio.core.ErrorType
import io.github.x1wer.ytdlpstudio.core.Explained
import io.github.x1wer.ytdlpstudio.core.Progress
import io.github.x1wer.ytdlpstudio.core.Stage
import io.github.x1wer.ytdlpstudio.core.Urls
import io.github.x1wer.ytdlpstudio.core.ValidationException
import io.github.x1wer.ytdlpstudio.engine.AppLog
import io.github.x1wer.ytdlpstudio.engine.CancelledException
import io.github.x1wer.ytdlpstudio.engine.DownloadTask
import io.github.x1wer.ytdlpstudio.engine.EngineException
import io.github.x1wer.ytdlpstudio.engine.Saver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * A letöltési sor: egyszerre egy feladat fut, a többi sorban vár. Ha a YouTube korlátoz
 * (429 / robotellenőrzés), a sor 15 percig nem indít újat, majd az érintett letöltést egyszer
 * automatikusan újrapróbálja.
 */
class DownloadQueue(private val context: Context, private val settings: Settings) {
    companion object {
        const val COOLDOWN_MS = 15 * 60 * 1000L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _jobs = MutableStateFlow<List<Job>>(emptyList())
    val jobs: StateFlow<List<Job>> = _jobs

    /** A szünet vége (epoch ms), 0 = nincs szünet. */
    private val _cooldownUntil = MutableStateFlow(0L)
    val cooldownUntil: StateFlow<Long> = _cooldownUntil
    private val _cooldownKind = MutableStateFlow(ErrorKind.RATE_LIMIT)
    val cooldownKind: StateFlow<ErrorKind> = _cooldownKind
    /** A korlátozó oldal ([Urls.siteKey]); csak ennek a letöltései várnak. */
    private val _cooldownSite = MutableStateFlow("youtube")
    val cooldownSite: StateFlow<String> = _cooldownSite
    private val _waitingForWifi = MutableStateFlow(false)
    val waitingForWifi: StateFlow<Boolean> = _waitingForWifi

    private var worker: kotlinx.coroutines.Job? = null
    private var running: Pair<String, DownloadTask>? = null
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)

    init {
        connectivity?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                scope.launch { pump() }
            }
        })
    }

    val hasActive: Boolean get() = _jobs.value.any { it.active }

    fun add(newJobs: List<Job>, startNow: Boolean) {
        if (newJobs.isEmpty()) return
        _jobs.update { list ->
            if (startNow) {
                val firstQueued = list.indexOfFirst { it.status == JobStatus.QUEUED }.let { if (it < 0) list.size else it }
                list.take(firstQueued) + newJobs + list.drop(firstQueued)
            } else list + newJobs
        }
        if (_cooldownUntil.value > 0 && newJobs.any { Urls.siteKey(it.opts.url) == _cooldownSite.value }) {
            AppLog.i("${_cooldownSite.value} is limiting requests: its downloads start after the pause")
        }
        DownloadService.start(context)
        pump()
    }

    private fun edit(id: String, block: (Job) -> Job) {
        _jobs.update { list -> list.map { if (it.id == id) block(it) else it } }
    }

    fun toggleExpanded(id: String) = edit(id) { it.copy(expanded = !it.expanded) }

    fun cancel(id: String) {
        val job = _jobs.value.firstOrNull { it.id == id } ?: return
        if (running?.first == id) running?.second?.cancel()
        else if (job.status == JobStatus.QUEUED) edit(id) { it.copy(status = JobStatus.CANCELLED) }
    }

    fun cancelAll() {
        _jobs.update { list -> list.map { if (it.status == JobStatus.QUEUED) it.copy(status = JobStatus.CANCELLED) else it } }
        running?.second?.cancel()
    }

    fun retry(id: String) {
        edit(id) { it.copy(status = JobStatus.QUEUED, progress = Progress(), error = null, errorDetails = "", result = null) }
        DownloadService.start(context)
        pump()
    }

    fun remove(id: String) {
        _jobs.update { list -> list.filterNot { it.id == id && it.finished } }
    }

    fun clearFinished() {
        _jobs.update { list -> list.filter { it.active } }
    }

    fun startCooldown(kind: ErrorKind, url: String) {
        _cooldownKind.value = kind
        _cooldownSite.value = Urls.siteKey(url)
        _cooldownUntil.value = System.currentTimeMillis() + COOLDOWN_MS
        AppLog.i("${_cooldownSite.value} is limiting requests: pausing its downloads for 15 minutes")
        if (hasActive) DownloadService.start(context)
    }

    fun resumeNow() {
        _cooldownUntil.value = 0
        pump()
    }

    private fun wifiBlocked(): Boolean =
        settings.value.wifiOnly && (connectivity?.isActiveNetworkMetered ?: false)

    fun pump() {
        if (worker?.isActive == true) return
        worker = scope.launch {
            while (true) {
                val until = _cooldownUntil.value
                if (until > 0 && System.currentTimeMillis() >= until) _cooldownUntil.value = 0
                // Korlátozás alatt csak a korlátozó oldal letöltései várnak; más oldalak mehetnek.
                val cooling = _cooldownUntil.value > 0
                val queued = _jobs.value.filter { it.status == JobStatus.QUEUED }
                if (queued.isEmpty()) break
                val next = queued.firstOrNull { !(cooling && Urls.siteKey(it.opts.url) == _cooldownSite.value) }
                if (next == null) {
                    delay(1000)
                    continue
                }
                if (wifiBlocked()) {
                    _waitingForWifi.value = true
                    delay(3000)
                    continue
                }
                _waitingForWifi.value = false
                runJob(next)
            }
            _waitingForWifi.value = false
        }
    }

    private suspend fun runJob(job: Job) {
        val tree = settings.value.saveTree.takeIf { it.isNotEmpty() }?.let { Uri.parse(it) }
        val task = DownloadTask(
            initial = job.opts,
            jobId = job.id,
            saver = Saver(context, tree),
            subtitleTitle = { sub, lang -> Texts.subtitleTitle(context.localized(), sub, lang) },
            onProgress = { p -> scope.launch { edit(job.id) { if (it.status == JobStatus.RUNNING) it.copy(progress = p) else it } } },
        )
        running = job.id to task
        edit(job.id) { it.copy(status = JobStatus.RUNNING, progress = Progress(Stage.STARTING), error = null, errorDetails = "") }
        try {
            val result = task.run()
            edit(job.id) { it.copy(status = JobStatus.DONE, result = result, progress = Progress(Stage.DONE, percent = 100.0)) }
            Notifications.finished(context.localized(), job.copy(result = result))
        } catch (_: CancelledException) {
            edit(job.id) { it.copy(status = JobStatus.CANCELLED) }
            AppLog.i("Cancelled: ${job.title}")
        } catch (e: EngineException) {
            fail(job, e.explained, e.details)
        } catch (e: ValidationException) {
            fail(job, Explained(ErrorType.UNKNOWN, Texts.validation(context.localized(), e.error)), e.toString())
        } catch (e: Exception) {
            if (task.cancelled) {
                edit(job.id) { it.copy(status = JobStatus.CANCELLED) }
                return
            }
            AppLog.i("Unexpected error: $e")
            fail(job, Explained(ErrorType.UNKNOWN, e.message ?: e.toString()), e.stackTraceToString().take(4000))
        } finally {
            running = null
        }
    }

    private fun fail(job: Job, explained: Explained, details: String) {
        AppLog.i("Failed: ${job.title}: ${explained.type} ${details.lineSequence().firstOrNull().orEmpty()}")
        if (explained.type.throttled) {
            startCooldown(explained.type.kind, job.opts.url)
            if (job.autoRetries < 1) {
                // A korlátozás után a sor ezt a letöltést egyszer automatikusan újrapróbálja.
                edit(job.id) {
                    it.copy(status = JobStatus.QUEUED, autoRetries = it.autoRetries + 1, progress = Progress(),
                        error = explained, errorDetails = details)
                }
                return
            }
        }
        edit(job.id) { it.copy(status = JobStatus.FAILED, error = explained, errorDetails = details) }
        Notifications.failed(context.localized(), job, explained)
    }
}
