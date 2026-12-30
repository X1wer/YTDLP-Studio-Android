package io.github.x1wer.ytdlpstudio.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.x1wer.ytdlpstudio.R
import io.github.x1wer.ytdlpstudio.Texts
import io.github.x1wer.ytdlpstudio.core.Choices
import io.github.x1wer.ytdlpstudio.core.Estimate
import io.github.x1wer.ytdlpstudio.core.Langs
import io.github.x1wer.ytdlpstudio.core.Mode
import io.github.x1wer.ytdlpstudio.core.SubKind
import io.github.x1wer.ytdlpstudio.core.Subtitle
import io.github.x1wer.ytdlpstudio.core.TimeFmt
import io.github.x1wer.ytdlpstudio.core.ValidationException
import io.github.x1wer.ytdlpstudio.core.VideoInfo
import kotlin.math.roundToInt

fun LazyListScope.videoItems(vm: MainViewModel, info: VideoInfo, form: VideoForm, subLangs: String) {
    item(key = "v-header") { VideoHeader(vm, info) }
    item(key = "v-mode") { ModeCard(vm, info, form) }
    if (form.mode == Mode.FILE) return
    if (info.audioTracks.size > 1 && form.mode != Mode.SUBTITLES) item(key = "v-audio") { AudioTracksCard(vm, info, form) }
    if (form.mode != Mode.AUDIO) item(key = "v-subs") { SubtitlesCard(vm, info, form, subLangs) }
    item(key = "v-trim") { TrimCard(vm, info, form) }
    item(key = "v-more") { MoreOptionsCard(vm, form) }
}

@Composable
private fun VideoHeader(vm: MainViewModel, info: VideoInfo) {
    SectionCard {
        if (info.thumbnail.isNotEmpty()) Thumbnail(info.thumbnail)
        Text(info.title, style = MaterialTheme.typography.titleMedium)
        val meta = listOfNotNull(info.uploader.ifEmpty { null }, TimeFmt.duration(info.duration) ?: stringResource(R.string.duration_unknown))
        Text(meta.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (info.isLive) Chip(stringResource(R.string.live_badge), MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
            info.heights.firstOrNull()?.let { Chip(info.qualityLabel(it)) }
            if (info.audioTracks.size > 1) Chip(pluralStringResource(R.plurals.audio_tracks_count, info.audioTracks.size, info.audioTracks.size))
            if (info.subtitles.isNotEmpty()) Chip(pluralStringResource(R.plurals.subtitles_count, info.subtitles.size, info.subtitles.size))
        }
        if (info.playlistHint) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.playlist_hint), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                TextButton(onClick = { vm.openWholePlaylist(info) }) { Text(stringResource(R.string.action_open_playlist)) }
            }
        }
    }
}

@Composable
private fun ModeCard(vm: MainViewModel, info: VideoInfo, form: VideoForm) {
    val ctx = LocalContext.current
    SectionCard(title = stringResource(R.string.what_to_download)) {
        val modes = buildList {
            add(Mode.VIDEO to R.string.mode_video)
            add(Mode.AUDIO to R.string.mode_audio)
            if (!info.isDrive || info.subtitles.isNotEmpty()) add(Mode.SUBTITLES to R.string.mode_subtitles)
            if (info.isDrive) add(Mode.FILE to R.string.mode_file_short)
        }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            modes.forEachIndexed { i, (mode, label) ->
                SegmentedButton(
                    selected = form.mode == mode,
                    onClick = { vm.editForm { it.copy(mode = mode) } },
                    shape = SegmentedButtonDefaults.itemShape(i, modes.size),
                    label = { Text(stringResource(label), maxLines = 1) },
                )
            }
        }
        when (form.mode) {
            Mode.VIDEO -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Dropdown(stringResource(R.string.label_format), form.container, Choices.CONTAINERS, { it.uppercase() },
                    { v -> vm.editForm { it.copy(container = v) } }, Modifier.weight(1f))
                val qualities = listOf("best") + info.heights.map { it.toString() }
                Dropdown(stringResource(R.string.label_quality), form.quality, qualities,
                    { if (it == "best") ctx.getString(R.string.quality_best) else info.qualityLabel(it.toInt()) },
                    { v -> vm.editForm { it.copy(quality = v) } }, Modifier.weight(1.3f))
            }
            Mode.AUDIO -> AudioFormatRow(form.audioFormat, form.audioQuality,
                { v -> vm.editForm { it.copy(audioFormat = v) } }, { v -> vm.editForm { it.copy(audioQuality = v) } })
            Mode.FILE -> Text(stringResource(R.string.mode_file_hint), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Mode.SUBTITLES -> Text(
                stringResource(if (info.subtitles.isEmpty()) R.string.subtitles_none_available else R.string.action_choose_subtitles),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (form.mode == Mode.VIDEO && form.audioKeys.size > 1 && form.container != "mkv") {
            Text(stringResource(R.string.mkv_forced), style = MaterialTheme.typography.bodySmall, color = LocalStatusColors.current.warning)
        }
        val size = remember(info, form) { vm.buildOptions(info, form).getOrNull()?.let { Estimate.size(info, it) } }
        if (size != null) {
            Text(stringResource(R.string.estimated_size, TimeFmt.size(size, Texts.locale(ctx))),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AudioTracksCard(vm: MainViewModel, info: VideoInfo, form: VideoForm) {
    val ctx = LocalContext.current
    SectionCard(title = stringResource(R.string.section_audio_tracks)) {
        Text(stringResource(R.string.audio_tracks_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        info.audioTracks.forEach { track ->
            CheckRow(
                title = Texts.audioTrackLabel(ctx, track),
                detail = Texts.audioTrackDetail(ctx, track),
                checked = track.key in form.audioKeys,
                onChange = { on -> vm.editForm { it.copy(audioKeys = if (on) it.audioKeys + track.key else it.audioKeys - track.key) } },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SubtitlesCard(vm: MainViewModel, info: VideoInfo, form: VideoForm, subLangs: String) {
    val ctx = LocalContext.current
    var open by rememberSaveable { mutableStateOf(false) }
    val preferred = remember(subLangs) { Langs.parseList(subLangs) }
    val sorted = remember(info, preferred, Texts.locale(ctx)) {
        VideoInfo.sortSubtitles(info.subtitles, preferred) { Texts.subtitleLabel(ctx, it) }
    }
    SectionCard(
        title = stringResource(R.string.section_subtitles),
        trailing = { Icon(Icons.Outlined.Subtitles, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
    ) {
        if (info.subtitles.isEmpty()) {
            Text(stringResource(R.string.subtitles_none_available), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@SectionCard
        }
        val selected = sorted.filter { it.key in form.subtitleKeys }
        if (selected.isEmpty()) {
            Text(stringResource(R.string.subtitles_none_selected), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                selected.forEach { sub ->
                    InputChip(
                        selected = true,
                        onClick = { vm.editForm { it.copy(subtitleKeys = it.subtitleKeys - sub.key) } },
                        label = { Text(Texts.subtitleLabel(ctx, sub), maxLines = 1) },
                        trailingIcon = { Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.action_clear), Modifier.size(InputChipDefaults.IconSize)) },
                    )
                }
            }
        }
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.action_choose_subtitles))
        }
        if (selected.isNotEmpty() || form.mode == Mode.SUBTITLES) {
            Dropdown(stringResource(R.string.subtitle_format), form.subtitleFormat, Choices.SUBTITLE_FORMATS, { it.uppercase() },
                { v -> vm.editForm { it.copy(subtitleFormat = v) } }, Modifier.fillMaxWidth())
        }
        if (form.mode == Mode.VIDEO && selected.isNotEmpty()) {
            SwitchRow(stringResource(R.string.embed_subtitles), form.embedSubtitles, { v -> vm.editForm { it.copy(embedSubtitles = v) } })
        }
    }
    if (open) {
        ModalBottomSheet(onDismissRequest = { open = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            SubtitlePicker(sorted, form.subtitleKeys, onToggle = { sub, on ->
                vm.editForm { it.copy(subtitleKeys = if (on) it.subtitleKeys + sub.key else it.subtitleKeys - sub.key) }
            }, onDone = { open = false })
        }
    }
}

@Composable
private fun SubtitlePicker(subs: List<Subtitle>, selected: List<String>, onToggle: (Subtitle, Boolean) -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf<SubKind?>(null) }
    val visible = subs.filter { s ->
        (filter == null || s.kind == filter) &&
            (query.isBlank() || Texts.subtitleLabel(ctx, s).contains(query.trim(), ignoreCase = true) || s.language.startsWith(query.trim(), ignoreCase = true))
    }
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.section_subtitles), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            Button(onClick = onDone) { Text(stringResource(R.string.action_done)) }
        }
        Spacer(Modifier.size(8.dp))
        OutlinedTextField(
            value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            shape = RoundedCornerShape(12.dp), leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            placeholder = { Text(stringResource(R.string.search_language)) },
        )
        Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val filters = listOf(null to R.string.filter_all, SubKind.MANUAL to R.string.filter_manual,
                SubKind.AUTO to R.string.filter_auto, SubKind.TRANSLATED to R.string.filter_translated)
            filters.forEach { (kind, label) ->
                if (kind == null || subs.any { it.kind == kind }) {
                    FilterChip(selected = filter == kind, onClick = { filter = kind }, label = { Text(stringResource(label)) })
                }
            }
        }
        if (filter == SubKind.TRANSLATED || (filter == null && subs.any { it.kind == SubKind.TRANSLATED })) {
            Text(stringResource(R.string.translated_note), style = MaterialTheme.typography.bodySmall, color = LocalStatusColors.current.warning)
        }
        LazyColumn(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            items(visible, key = { it.key }) { sub ->
                CheckRow(
                    title = Texts.subtitleLabel(ctx, sub),
                    detail = sub.language,
                    checked = sub.key in selected,
                    onChange = { onToggle(sub, it) },
                )
            }
        }
    }
}

@Composable
private fun TrimCard(vm: MainViewModel, info: VideoInfo, form: VideoForm) {
    val ctx = LocalContext.current
    SectionCard(trailing = null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.ContentCut, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                SwitchRow(stringResource(R.string.section_trim), form.trim && !info.isLive, enabled = !info.isLive, onChange = { on ->
                    vm.editForm {
                        it.copy(trim = on,
                            startText = it.startText.ifEmpty { TimeFmt.format(0.0) },
                            endText = it.endText.ifEmpty { info.duration?.let { d -> TimeFmt.format(d) }.orEmpty() })
                    }
                })
            }
        }
        if (info.isLive) {
            Text(stringResource(R.string.trim_live), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@SectionCard
        }
        AnimatedVisibility(form.trim) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val duration = info.duration
                val start = runCatching { TimeFmt.parse(form.startText) }.getOrNull() ?: 0.0
                val end = runCatching { TimeFmt.parse(form.endText) }.getOrNull() ?: duration
                if (duration != null && duration > 1) {
                    RangeSlider(
                        value = start.coerceIn(0.0, duration).toFloat()..(end ?: duration).coerceIn(0.0, duration).toFloat(),
                        onValueChange = { range ->
                            vm.editForm {
                                it.copy(startText = TimeFmt.format(range.start.roundToInt().toDouble()),
                                    endText = TimeFmt.format(range.endInclusive.roundToInt().toDouble()))
                            }
                        },
                        valueRange = 0f..duration.toFloat(),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TimeField(stringResource(R.string.trim_start), form.startText, { v -> vm.editForm { it.copy(startText = v) } }, Modifier.weight(1f))
                    TimeField(stringResource(R.string.trim_end), form.endText, { v -> vm.editForm { it.copy(endText = v) } }, Modifier.weight(1f))
                }
                if (info.chapters.isNotEmpty()) {
                    val none = -1
                    Dropdown(stringResource(R.string.trim_choose_chapter), none, listOf(none) + info.chapters.indices.toList(),
                        { i -> if (i < 0) "—" else info.chapters[i].let { c -> "${TimeFmt.duration(c.start) ?: "0:00"} ${c.title}" } },
                        { i ->
                            if (i >= 0) {
                                val c = info.chapters[i]
                                vm.editForm { it.copy(startText = TimeFmt.format(c.start), endText = TimeFmt.format(c.end)) }
                            }
                        }, Modifier.fillMaxWidth())
                }
                val length = if (end != null) end - start else null
                if (length != null && length > 0) {
                    Text(stringResource(R.string.clip_length, TimeFmt.duration(length) ?: "0:00"),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                SwitchRow(stringResource(R.string.accurate_cut), form.accurateCut, { v -> vm.editForm { it.copy(accurateCut = v) } })
            }
        }
    }
}

@Composable
private fun TimeField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier) {
    val ctx = LocalContext.current
    val error = try {
        TimeFmt.parse(value)
        null
    } catch (e: ValidationException) {
        Texts.validation(ctx, e.error)
    }
    OutlinedTextField(
        value = value, onValueChange = onChange, modifier = modifier, singleLine = true, label = { Text(label) },
        isError = error != null, shape = RoundedCornerShape(12.dp),
        supportingText = { Text(error ?: stringResource(R.string.trim_hint), maxLines = 2) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
    )
}

@Composable
private fun MoreOptionsCard(vm: MainViewModel, form: VideoForm) {
    val ctx = LocalContext.current
    var open by rememberSaveable { mutableStateOf(false) }
    SectionCard {
        Row(
            Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(10.dp))
            Text(stringResource(R.string.more_options), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, contentDescription = null)
        }
        AnimatedVisibility(open) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (form.mode == Mode.VIDEO) {
                    Dropdown(stringResource(R.string.video_codec), form.videoCodec, Choices.VIDEO_CODECS,
                        { if (it == "auto") ctx.getString(R.string.codec_auto) else it.uppercase().replace("H264", "H.264") },
                        { v -> vm.editForm { it.copy(videoCodec = v) } }, Modifier.fillMaxWidth())
                }
                if (form.mode != Mode.SUBTITLES) {
                    SwitchRow(stringResource(R.string.embed_thumbnail), form.embedThumbnail, { v -> vm.editForm { it.copy(embedThumbnail = v) } })
                    SwitchRow(stringResource(R.string.embed_metadata), form.embedMetadata, { v -> vm.editForm { it.copy(embedMetadata = v) } })
                }
            }
        }
    }
}
