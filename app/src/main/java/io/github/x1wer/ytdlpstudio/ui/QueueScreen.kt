package io.github.x1wer.ytdlpstudio.ui

import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DownloadDone
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.x1wer.ytdlpstudio.R
import io.github.x1wer.ytdlpstudio.Texts
import io.github.x1wer.ytdlpstudio.core.ErrorKind
import io.github.x1wer.ytdlpstudio.core.Mode
import io.github.x1wer.ytdlpstudio.core.TimeFmt
import io.github.x1wer.ytdlpstudio.engine.SavedFile
import io.github.x1wer.ytdlpstudio.queue.Job
import io.github.x1wer.ytdlpstudio.queue.JobStatus
import kotlinx.coroutines.delay

@Composable
fun QueueScreen(vm: MainViewModel) {
    val jobs by vm.queue.jobs.collectAsState()
    val cooldown by vm.queue.cooldownUntil.collectAsState()
    val waitingWifi by vm.queue.waitingForWifi.collectAsState()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "title") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.tab_queue), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                if (jobs.any { it.finished }) TextButton(onClick = vm.queue::clearFinished) { Text(stringResource(R.string.action_clear_finished)) }
            }
        }
        if (cooldown > 0) item(key = "cooldown") { CooldownBanner(cooldown, vm) }
        if (waitingWifi) item(key = "wifi") {
            Banner(Icons.Outlined.Wifi, stringResource(R.string.wifi_waiting), null,
                MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
        }
        if (jobs.isEmpty()) {
            item(key = "empty") {
                Column(Modifier.fillMaxWidth().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Outlined.DownloadDone, contentDescription = null, modifier = Modifier.size(56.dp),
                        tint = MaterialTheme.colorScheme.outline)
                    Spacer(Modifier.size(12.dp))
                    Text(stringResource(R.string.queue_empty_title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.queue_empty_text), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp))
                }
            }
        }
        items(jobs, key = { it.id }) { job -> JobCard(vm, job, cooldown > 0) }
    }
}

@Composable
private fun CooldownBanner(until: Long, vm: MainViewModel) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(until) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val kind by vm.queue.cooldownKind.collectAsState()
    val site by vm.queue.cooldownSite.collectAsState()
    val status = LocalStatusColors.current
    val youtube = site == "youtube"
    Banner(
        icon = Icons.Outlined.Schedule,
        title = if (youtube) stringResource(R.string.cooldown_title) else stringResource(R.string.cooldown_title_site, site),
        text = when {
            !youtube -> stringResource(R.string.cooldown_text_site, site)
            kind == ErrorKind.BOT_CHECK -> stringResource(R.string.err_bot_check_m)
            else -> stringResource(R.string.cooldown_text)
        } + "\n" +
            stringResource(R.string.cooldown_remaining, Texts.clock((until - now) / 1000)),
        container = status.warningContainer,
        onContainer = status.onWarningContainer,
        actions = { FilledTonalButton(onClick = vm.queue::resumeNow) { Text(stringResource(R.string.action_resume_now)) } },
    )
}

@Composable
private fun JobCard(vm: MainViewModel, job: Job, paused: Boolean) {
    val ctx = LocalContext.current
    val status = LocalStatusColors.current
    SectionCard {
        Row(verticalAlignment = Alignment.Top) {
            val (icon, tint) = when (job.status) {
                JobStatus.QUEUED -> Icons.Outlined.HourglassTop to MaterialTheme.colorScheme.onSurfaceVariant
                JobStatus.RUNNING -> Icons.Outlined.PlayArrow to MaterialTheme.colorScheme.primary
                JobStatus.DONE -> (if (job.result?.warnings.isNullOrEmpty()) Icons.Outlined.CheckCircle else Icons.Outlined.WarningAmber) to
                    (if (job.result?.warnings.isNullOrEmpty()) status.success else status.warning)
                JobStatus.FAILED -> Icons.Outlined.ErrorOutline to MaterialTheme.colorScheme.error
                JobStatus.CANCELLED -> Icons.Outlined.Close to MaterialTheme.colorScheme.onSurfaceVariant
            }
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.padding(top = 2.dp).size(22.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(job.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(Texts.jobSummary(ctx, job.opts), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            JobActions(vm, job)
        }
        when (job.status) {
            JobStatus.RUNNING -> {
                val p = job.progress
                if (p.percent != null) LinearProgressIndicator(progress = { (p.percent / 100).toFloat() }, modifier = Modifier.fillMaxWidth())
                else LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(Texts.progressLine(ctx, p), style = MaterialTheme.typography.bodySmall)
            }
            JobStatus.QUEUED -> Text(
                stringResource(if (job.autoRetries > 0 && job.error != null && paused) R.string.status_retry_pending else R.string.status_queued),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            JobStatus.DONE -> {
                val result = job.result
                if (result != null) {
                    Text(stringResource(R.string.saved_in, result.location), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    result.files.drop(1).forEach {
                        Text("+ ${it.name} (${TimeFmt.size(it.size.toDouble(), Texts.locale(ctx))})", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (result.warnings.isNotEmpty()) {
                        WarningBlock(vm, job, pluralStringResource(R.plurals.warnings_count, result.warnings.size, result.warnings.size),
                            result.warnings.joinToString("\n\n") { Texts.warning(ctx, it) }, result.details.joinToString("\n\n"))
                    }
                }
            }
            JobStatus.FAILED -> job.error?.let { error ->
                WarningBlock(vm, job, Texts.errorTitle(ctx, error), Texts.errorMessage(ctx, error), job.errorDetails, isError = true)
            }
            JobStatus.CANCELLED -> Text(stringResource(R.string.status_cancelled), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Lenyitható figyelmeztetés / hiba a kártyán: cím, érthető magyarázat, technikai részletek. */
@Composable
private fun WarningBlock(vm: MainViewModel, job: Job, title: String, message: String, details: String, isError: Boolean = false) {
    val color = if (isError) MaterialTheme.colorScheme.error else LocalStatusColors.current.warning
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))) {
        Row(
            Modifier.fillMaxWidth().clickable { vm.queue.toggleExpanded(job.id) }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(if (isError) Icons.Outlined.ErrorOutline else Icons.Outlined.WarningAmber, contentDescription = null, tint = color,
                modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(title, style = MaterialTheme.typography.labelLarge, color = color, modifier = Modifier.weight(1f))
            Icon(if (job.expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = stringResource(if (job.expanded) R.string.details_hide else R.string.details_show))
        }
        AnimatedVisibility(job.expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(message, style = MaterialTheme.typography.bodyMedium)
                if (details.isNotBlank()) Expandable(details)
            }
        }
    }
}

@Composable
private fun JobActions(vm: MainViewModel, job: Job) {
    val ctx = LocalContext.current
    Box {
        Row {
            when (job.status) {
                JobStatus.QUEUED, JobStatus.RUNNING -> IconButton(onClick = { vm.queue.cancel(job.id) }) {
                    Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.action_cancel))
                }
                JobStatus.DONE -> job.result?.files?.firstOrNull()?.let { file ->
                    IconButton(onClick = { openFile(ctx, file, vm) }) {
                        Icon(if (job.opts.mode == Mode.FILE) Icons.AutoMirrored.Outlined.OpenInNew else Icons.Outlined.PlayArrow,
                            contentDescription = stringResource(R.string.action_open))
                    }
                    IconButton(onClick = { shareFiles(ctx, job.result.files) }) {
                        Icon(Icons.Outlined.Share, contentDescription = stringResource(R.string.action_share))
                    }
                }
                JobStatus.FAILED, JobStatus.CANCELLED -> IconButton(onClick = { vm.queue.retry(job.id) }) {
                    Icon(Icons.Outlined.Refresh, contentDescription = stringResource(R.string.action_retry))
                }
            }
            if (job.finished) {
                IconButton(onClick = { vm.queue.remove(job.id) }) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = stringResource(R.string.action_remove))
                }
            }
        }
    }
}

private fun openFile(context: Context, file: SavedFile, vm: MainViewModel) {
    val intent = Intent(Intent.ACTION_VIEW).setDataAndType(file.uri, file.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { context.startActivity(intent) }.onFailure { vm.toast(context.getString(R.string.open_failed)) }
}

private fun shareFiles(context: Context, files: List<SavedFile>) {
    val intent = if (files.size == 1) {
        Intent(Intent.ACTION_SEND).setType(files[0].mime).putExtra(Intent.EXTRA_STREAM, files[0].uri)
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*")
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(files.map { it.uri }))
    }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { context.startActivity(Intent.createChooser(intent, null)) }
}
