package io.github.x1wer.ytdlpstudio.queue

import io.github.x1wer.ytdlpstudio.core.DownloadOptions
import io.github.x1wer.ytdlpstudio.core.Explained
import io.github.x1wer.ytdlpstudio.core.Progress
import io.github.x1wer.ytdlpstudio.engine.DownloadResult

enum class JobStatus { QUEUED, RUNNING, DONE, FAILED, CANCELLED }

data class Job(
    val id: String,
    val title: String,
    val opts: DownloadOptions,
    val status: JobStatus = JobStatus.QUEUED,
    val progress: Progress = Progress(),
    val result: DownloadResult? = null,
    val error: Explained? = null,
    val errorDetails: String = "",
    /** Hányszor indult újra automatikusan (korlátozás után legfeljebb egyszer). */
    val autoRetries: Int = 0,
    /** A felhasználó lenyitotta a részleteket. */
    val expanded: Boolean = false,
) {
    val active: Boolean get() = status == JobStatus.QUEUED || status == JobStatus.RUNNING
    val finished: Boolean get() = !active
}
