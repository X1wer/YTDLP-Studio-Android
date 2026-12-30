package io.github.x1wer.ytdlpstudio.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.x1wer.ytdlpstudio.R
import io.github.x1wer.ytdlpstudio.Texts
import io.github.x1wer.ytdlpstudio.core.DriveFileInfo
import io.github.x1wer.ytdlpstudio.core.DriveKind
import io.github.x1wer.ytdlpstudio.core.ErrorKind
import io.github.x1wer.ytdlpstudio.core.Mode
import io.github.x1wer.ytdlpstudio.core.PlaylistInfo
import io.github.x1wer.ytdlpstudio.core.TimeFmt
import io.github.x1wer.ytdlpstudio.engine.Saver
import io.github.x1wer.ytdlpstudio.engine.YtRuntime

/** Ennél régebbi yt-dlp-nél a Letöltés lapon frissítést javasol. */
private const val OUTDATED_DAYS = 45

@Composable
fun DownloadScreen(vm: MainViewModel) {
    val analysis by vm.analysis.collectAsState()
    val engine by YtRuntime.state.collectAsState()
    val update by vm.update.collectAsState()
    val settings by vm.settings.collectAsState()
    val plForm by vm.playlist.collectAsState()
    val form by vm.form.collectAsState()
    val fileFormat by vm.fileFormat.collectAsState()
    val parents by vm.parents.collectAsState()
    val context = LocalContext.current
    BackHandler(enabled = parents.isNotEmpty(), onBack = vm::closeFolder)
    val age = io.github.x1wer.ytdlpstudio.core.Versions.ageDays(update.installed)

    Column(Modifier.fillMaxSize().imePadding()) {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "title") {
                Column {
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
                    Text(stringResource(R.string.hint_share), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item(key = "url") { UrlCard(vm, busy = analysis is AnalysisState.Loading) }
            if (engine == YtRuntime.State.PREPARING || engine == YtRuntime.State.IDLE) {
                item(key = "engine") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(R.string.engine_preparing), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            if (age != null && age > OUTDATED_DAYS) {
                item(key = "outdated") {
                    val status = LocalStatusColors.current
                    Banner(
                        icon = Icons.Outlined.SystemUpdate,
                        title = stringResource(R.string.ytdlp_outdated_title, age.toInt()),
                        text = if (update.busy || update.error) update.status else stringResource(R.string.ytdlp_outdated_text),
                        container = status.warningContainer, onContainer = status.onWarningContainer,
                        actions = {
                            if (update.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            else FilledTonalButton(onClick = vm::updateNow) { Text(stringResource(R.string.action_update_ytdlp)) }
                        },
                    )
                }
            }
            when (val state = analysis) {
                AnalysisState.Idle -> Unit
                is AnalysisState.Loading -> item(key = "loading") { LoadingCard(onCancel = vm::cancelAnalysis) }
                is AnalysisState.Failed -> item(key = "error") {
                    val kind = state.error.type.kind
                    Banner(
                        icon = Icons.Outlined.ErrorOutline,
                        title = Texts.errorTitle(context, state.error),
                        text = Texts.errorMessage(context, state.error),
                        container = MaterialTheme.colorScheme.errorContainer,
                        onContainer = MaterialTheme.colorScheme.onErrorContainer,
                        details = state.details,
                        actions = {
                            if (kind == ErrorKind.UPDATE || kind == ErrorKind.BOT_CHECK) {
                                TextButton(onClick = vm::updateNow, enabled = !update.busy) { Text(stringResource(R.string.action_update_ytdlp)) }
                            }
                            if (state.error.type.retryable) {
                                TextButton(onClick = { vm.analyze(state.url) }) { Text(stringResource(R.string.action_retry)) }
                            }
                        },
                    )
                }
                is AnalysisState.VideoReady -> videoItems(vm, state.info, form, settings.subLangs)
                is AnalysisState.PlaylistReady -> playlistItems(vm, state.info, plForm, settings.subLangs)
                is AnalysisState.FileReady -> item(key = "file") { DriveFileCard(state.info, fileFormat) { vm.fileFormat.value = it } }
            }
            if (analysis is AnalysisState.VideoReady || analysis is AnalysisState.PlaylistReady || analysis is AnalysisState.FileReady) {
                item(key = "location") {
                    val sub = if (analysis is AnalysisState.PlaylistReady && plForm.subfolder) "…" else ""
                    val tree = settings.saveTree.takeIf { it.isNotEmpty() }?.let { android.net.Uri.parse(it) }
                    Text(
                        stringResource(R.string.saving_to, Saver(context, tree).locationLabel(sub)),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        when (val state = analysis) {
            is AnalysisState.VideoReady -> ActionBar(
                primary = stringResource(R.string.action_download_now),
                onPrimary = { vm.download(now = true) },
                onSecondary = { vm.download(now = false) },
            )
            is AnalysisState.PlaylistReady -> {
                val count = state.info.entries.count { it.available && it.index in plForm.selected }
                ActionBar(
                    primary = pluralStringResource(if (state.info.drive) R.plurals.action_download_items else R.plurals.action_download_selected, count, count),
                    enabled = count > 0,
                    onPrimary = { vm.downloadPlaylist(state.info, now = true) },
                    onSecondary = { vm.downloadPlaylist(state.info, now = false) },
                )
            }
            is AnalysisState.FileReady -> ActionBar(
                primary = stringResource(R.string.action_download_now),
                onPrimary = { vm.downloadFile(state.info, now = true) },
                onSecondary = { vm.downloadFile(state.info, now = false) },
            )
            else -> Unit
        }
    }
}

@Composable
private fun UrlCard(vm: MainViewModel, busy: Boolean) {
    val url by vm.url.collectAsState()
    val context = LocalContext.current
    SectionCard {
        OutlinedTextField(
            value = url,
            onValueChange = { vm.url.value = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.url_label)) },
            placeholder = { Text("https://www.youtube.com/watch?v=…") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { vm.analyze() }),
            trailingIcon = {
                if (url.isNotEmpty()) {
                    IconButton(onClick = vm::clear) { Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.action_clear)) }
                }
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = {
                    val text = context.clipboardText()
                    val link = io.github.x1wer.ytdlpstudio.core.Urls.extract(text)
                    if (link.startsWith("http")) vm.onShared(link) else vm.toast(context.getString(R.string.clipboard_empty))
                },
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Outlined.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.action_paste))
            }
            Button(onClick = { vm.analyze() }, enabled = url.isNotBlank() && !busy, modifier = Modifier.weight(1f)) {
                Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.action_analyze))
            }
        }
    }
}

@Composable
private fun LoadingCard(onCancel: () -> Unit) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.analyzing), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.analyzing_detail), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
        }
    }
}

@Composable
private fun ActionBar(primary: String, onPrimary: () -> Unit, onSecondary: () -> Unit, enabled: Boolean = true) {
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    fun closeKeyboard() {
        focus.clearFocus()
        keyboard?.hide()
    }
    Surface(tonalElevation = 3.dp, shadowElevation = 6.dp, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { closeKeyboard(); onSecondary() }, enabled = enabled, modifier = Modifier.weight(1f).height(48.dp)) {
                    Text(stringResource(R.string.action_add_queue), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Button(onClick = { closeKeyboard(); onPrimary() }, enabled = enabled, modifier = Modifier.weight(1.2f).height(48.dp)) {
                    Text(primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

// -- Google Drive-fájl -------------------------------------------------------------------- //

@Composable
private fun DriveFileCard(info: DriveFileInfo, format: String, onFormat: (String) -> Unit) {
    val ctx = LocalContext.current
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(info.nameFor(format), style = MaterialTheme.typography.titleMedium)
                val kind = when (info.kind) {
                    DriveKind.DOCUMENT -> stringResource(R.string.drive_document)
                    DriveKind.SPREADSHEET -> stringResource(R.string.drive_spreadsheet)
                    DriveKind.PRESENTATION -> stringResource(R.string.drive_presentation)
                    else -> "Google Drive"
                }
                val size = info.size?.let { TimeFmt.size(it.toDouble(), Texts.locale(ctx)) } ?: stringResource(R.string.drive_size_unknown)
                Text("$kind · $size", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (info.kind.exports.size > 1) {
            Dropdown(stringResource(R.string.label_format), format, info.kind.exports,
                { if (it == "pdf") "PDF" else ctx.getString(R.string.drive_export_office, it.uppercase()) }, onFormat, Modifier.fillMaxWidth())
        }
    }
}

/** Almappa a Drive-mappában: koppintásra a tartalma nyílik meg. */
@Composable
private fun FolderRow(title: String, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).heightIn(min = 48.dp).padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Folder, contentDescription = null, modifier = Modifier.padding(horizontal = 8.dp).size(24.dp),
            tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(stringResource(R.string.drive_folder_open), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// -- lejátszási lista --------------------------------------------------------------------- //

private fun LazyListScope.playlistItems(vm: MainViewModel, info: PlaylistInfo, form: PlaylistForm, subLangs: String) {
    item(key = "pl-header") {
        val ctx = LocalContext.current
        val available = info.entries.count { it.available }
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (info.drive) Icons.Outlined.Folder else Icons.Outlined.VideoLibrary, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(info.title.ifEmpty { stringResource(if (info.drive) R.string.drive_folder_default else R.string.playlist_default_name) }, style = MaterialTheme.typography.titleMedium)
                    val meta = listOfNotNull(info.uploader.ifEmpty { null }, pluralStringResource(if (info.drive) R.plurals.drive_items else R.plurals.playlist_videos, info.entries.size, info.entries.size))
                    Text(meta.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            val modes = listOfNotNull(Mode.FILE.takeIf { info.drive }, Mode.VIDEO, Mode.AUDIO)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                modes.forEachIndexed { i, mode ->
                    SegmentedButton(
                        selected = form.mode == mode,
                        onClick = { vm.editPlaylist { it.copy(mode = mode) } },
                        shape = SegmentedButtonDefaults.itemShape(i, modes.size),
                    ) {
                        Text(stringResource(when (mode) {
                            Mode.FILE -> R.string.mode_file_short
                            Mode.VIDEO -> R.string.mode_video
                            else -> R.string.mode_audio
                        }), maxLines = 1)
                    }
                }
            }
            if (form.mode == Mode.VIDEO) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Dropdown(stringResource(R.string.label_format), form.container, io.github.x1wer.ytdlpstudio.core.Choices.CONTAINERS,
                        { it.uppercase() }, { v -> vm.editPlaylist { it.copy(container = v) } }, Modifier.weight(1f))
                    val qualities = listOf("best", "2160", "1440", "1080", "720", "480", "360")
                    Dropdown(stringResource(R.string.label_quality), form.quality, qualities,
                        { if (it == "best") ctx.getString(R.string.quality_best) else "${it}p" },
                        { v -> vm.editPlaylist { it.copy(quality = v) } }, Modifier.weight(1f))
                }
                if (!info.drive) SwitchRow(stringResource(R.string.playlist_subtitles, subLangs), form.subtitles, { v -> vm.editPlaylist { it.copy(subtitles = v) } })
            } else if (form.mode == Mode.AUDIO) {
                AudioFormatRow(form.audioFormat, form.audioQuality,
                    { v -> vm.editPlaylist { it.copy(audioFormat = v) } }, { v -> vm.editPlaylist { it.copy(audioQuality = v) } })
            }
            if (info.drive) {
                Text(stringResource(if (form.mode == Mode.FILE) R.string.mode_file_hint else R.string.drive_folder_note),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            SwitchRow(stringResource(if (info.drive) R.string.drive_subfolder else R.string.playlist_subfolder), form.subfolder, { v -> vm.editPlaylist { it.copy(subfolder = v) } })
            SwitchRow(stringResource(R.string.playlist_numbering), form.numbering, { v -> vm.editPlaylist { it.copy(numbering = v) } })
            if (!info.drive) Row(verticalAlignment = Alignment.Top) {
                Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(16.dp).padding(top = 2.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.playlist_polite), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            OutlinedTextField(
                value = form.search, onValueChange = { v -> vm.editPlaylist { it.copy(search = v) } },
                modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(12.dp),
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                placeholder = { Text(stringResource(R.string.search_playlist)) },
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                val chosen = info.entries.count { it.available && it.index in form.selected }
                Text(stringResource(R.string.playlist_selected, chosen, available), style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f))
                TextButton(onClick = { vm.editPlaylist { it.copy(selected = info.entries.filter { e -> e.available }.map { e -> e.index }.toSet()) } }) {
                    Text(stringResource(R.string.select_all))
                }
                TextButton(onClick = { vm.editPlaylist { it.copy(selected = emptySet()) } }) { Text(stringResource(R.string.select_none)) }
            }
        }
    }
    val query = form.search.trim().lowercase()
    val visible = if (query.isEmpty()) info.entries else info.entries.filter { query in it.title.lowercase() }
    items(visible, key = { "pl-${it.index}-${it.videoId}" }) { entry ->
        if (entry.folder) {
            FolderRow(entry.title) { vm.openFolder(entry) }
            return@items
        }
        val detail = listOfNotNull(
            TimeFmt.duration(entry.duration),
            entry.uploader.ifEmpty { null },
            if (!entry.available) stringResource(R.string.playlist_unavailable) else null,
        ).joinToString(" · ")
        CheckRow(
            title = if (info.drive) entry.title else "${entry.index}. ${entry.title}",
            checked = entry.available && entry.index in form.selected,
            enabled = entry.available,
            detail = detail,
            onChange = { on -> vm.editPlaylist { it.copy(selected = if (on) it.selected + entry.index else it.selected - entry.index) } },
        )
    }
}

@Composable
fun AudioFormatRow(format: String, quality: String, onFormat: (String) -> Unit, onQuality: (String) -> Unit) {
    val ctx = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Dropdown(stringResource(R.string.label_format), format, io.github.x1wer.ytdlpstudio.core.Choices.AUDIO_FORMATS,
            { if (it == "original") ctx.getString(R.string.audio_format_original) else it.uppercase() }, onFormat, Modifier.weight(1f))
        // A minőség felirata hosszabb („Legjobb (VBR)”), ezért szélesebb mező.
        Dropdown(stringResource(R.string.label_quality), quality, io.github.x1wer.ytdlpstudio.core.Choices.AUDIO_QUALITIES,
            { if (it == "best") ctx.getString(R.string.audio_quality_best) else ctx.getString(R.string.kbps, it) },
            onQuality, Modifier.weight(1.25f), enabled = format in setOf("mp3", "m4a", "aac", "opus"))
    }
}

@Composable
fun Thumbnail(url: String) {
    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
        RemoteImage(url, Modifier.fillMaxSize(), corner = 14.dp)
    }
}
