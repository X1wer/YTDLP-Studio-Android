package io.github.x1wer.ytdlpstudio.ui

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.x1wer.ytdlpstudio.BuildConfig
import io.github.x1wer.ytdlpstudio.R
import io.github.x1wer.ytdlpstudio.SettingsState
import io.github.x1wer.ytdlpstudio.Texts
import io.github.x1wer.ytdlpstudio.YtsApp
import io.github.x1wer.ytdlpstudio.core.DownloadOptions
import io.github.x1wer.ytdlpstudio.core.Drive
import io.github.x1wer.ytdlpstudio.core.DriveFileInfo
import io.github.x1wer.ytdlpstudio.core.ErrorType
import io.github.x1wer.ytdlpstudio.core.Explained
import io.github.x1wer.ytdlpstudio.core.Finalize
import io.github.x1wer.ytdlpstudio.core.Langs
import io.github.x1wer.ytdlpstudio.core.Mode
import io.github.x1wer.ytdlpstudio.core.PlaylistEntry
import io.github.x1wer.ytdlpstudio.core.PlaylistInfo
import io.github.x1wer.ytdlpstudio.core.TimeFmt
import io.github.x1wer.ytdlpstudio.core.Urls
import io.github.x1wer.ytdlpstudio.core.ValidationException
import io.github.x1wer.ytdlpstudio.core.Versions
import io.github.x1wer.ytdlpstudio.core.VideoInfo
import io.github.x1wer.ytdlpstudio.engine.Analysis
import io.github.x1wer.ytdlpstudio.engine.Analyzer
import io.github.x1wer.ytdlpstudio.engine.AppLog
import io.github.x1wer.ytdlpstudio.engine.CancelToken
import io.github.x1wer.ytdlpstudio.engine.CancelledException
import io.github.x1wer.ytdlpstudio.engine.EngineException
import io.github.x1wer.ytdlpstudio.engine.Updater
import io.github.x1wer.ytdlpstudio.engine.YtRuntime
import io.github.x1wer.ytdlpstudio.queue.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

sealed interface AnalysisState {
    data object Idle : AnalysisState
    data class Loading(val url: String) : AnalysisState
    data class Failed(val url: String, val error: Explained, val details: String) : AnalysisState
    data class VideoReady(val info: VideoInfo) : AnalysisState
    data class PlaylistReady(val info: PlaylistInfo) : AnalysisState
    data class FileReady(val info: DriveFileInfo) : AnalysisState
}

/** A videó letöltési űrlapja (a kijelölések kulcsai az elemzésből származnak). */
data class VideoForm(
    val mode: Mode = Mode.VIDEO,
    val container: String = "mp4",
    val quality: String = "best",
    val videoCodec: String = "auto",
    val audioFormat: String = "mp3",
    val audioQuality: String = "best",
    val audioKeys: List<String> = emptyList(),
    val subtitleKeys: List<String> = emptyList(),
    val subtitleFormat: String = "srt",
    val embedSubtitles: Boolean = false,
    val embedThumbnail: Boolean = true,
    val embedMetadata: Boolean = true,
    val trim: Boolean = false,
    val startText: String = "",
    val endText: String = "",
    val accurateCut: Boolean = false,
)

data class PlaylistForm(
    val selected: Set<Int> = emptySet(),
    val search: String = "",
    val mode: Mode = Mode.VIDEO,
    val container: String = "mp4",
    val quality: String = "best",
    val audioFormat: String = "mp3",
    val audioQuality: String = "best",
    val subfolder: Boolean = true,
    val numbering: Boolean = true,
    val subtitles: Boolean = false,
)

data class UpdateUi(
    val installed: String? = null,
    val backup: String? = null,
    val busy: Boolean = false,
    val status: String = "",
    val error: Boolean = false,
    val release: Updater.Release? = null,
    val appStatus: String = "",
    val appPage: String? = null,
)

enum class Tab { DOWNLOAD, QUEUE, SETTINGS }
enum class Overlay { NONE, LOG, LICENSES }

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val yts = app as YtsApp
    val settings: StateFlow<SettingsState> = yts.settings.state
    val queue = yts.queue
    private fun ctx() = yts.localized()
    private fun str(id: Int, vararg args: Any) = ctx().getString(id, *args)

    private val _tab = MutableStateFlow(Tab.DOWNLOAD)
    val tab: StateFlow<Tab> = _tab
    private val _overlay = MutableStateFlow(Overlay.NONE)
    val overlay: StateFlow<Overlay> = _overlay

    val url = MutableStateFlow("")
    private val _analysis = MutableStateFlow<AnalysisState>(AnalysisState.Idle)
    val analysis: StateFlow<AnalysisState> = _analysis
    private val _form = MutableStateFlow(VideoForm())
    val form: StateFlow<VideoForm> = _form
    private val _playlist = MutableStateFlow(PlaylistForm())
    val playlist: StateFlow<PlaylistForm> = _playlist
    /** A megnyitott Drive-almappa szülőmappái a kijelölésükkel (a Vissza gombhoz). */
    private val _parents = MutableStateFlow<List<Pair<PlaylistInfo, PlaylistForm>>>(emptyList())
    val parents: StateFlow<List<Pair<PlaylistInfo, PlaylistForm>>> = _parents
    /** Google-dokumentum kiválasztott exportformátuma. */
    val fileFormat = MutableStateFlow("")
    private val _update = MutableStateFlow(UpdateUi())
    val update: StateFlow<UpdateUi> = _update

    private val _messages = MutableSharedFlow<UiMessage>(extraBufferCapacity = 4)
    val messages: SharedFlow<UiMessage> = _messages

    data class UiMessage(val text: String, val openQueue: Boolean = false)

    private var token: CancelToken? = null

    init {
        viewModelScope.launch {
            runCatching { YtRuntime.ready() }.onSuccess { refreshVersions() }
        }
    }

    fun select(tab: Tab) {
        _tab.value = tab
    }

    fun show(overlay: Overlay) {
        _overlay.value = overlay
    }

    fun toast(text: String, openQueue: Boolean = false) {
        _messages.tryEmit(UiMessage(text, openQueue))
    }

    // -- elemzés --------------------------------------------------------------------- //

    /** Megosztásból vagy vágólapról érkező szöveg: a benne lévő link elemzése. */
    fun onShared(text: String?) {
        val link = Urls.extract(text)
        if (link.isEmpty()) return
        url.value = link
        _tab.value = Tab.DOWNLOAD
        analyze()
    }

    fun analyze(target: String = url.value, allowPlaylist: Boolean = true) {
        val link = Urls.extract(target)
        url.value = link
        _parents.value = emptyList()
        try {
            Urls.validate(link)
        } catch (e: ValidationException) {
            _analysis.value = AnalysisState.Failed(link, Explained(ErrorType.UNKNOWN, Texts.validation(ctx(), e.error)), "")
            return
        }
        token?.cancel()
        val current = CancelToken().also { token = it }
        _analysis.value = AnalysisState.Loading(link)
        viewModelScope.launch {
            try {
                val paths = YtRuntime.ready()
                val result = withContext(Dispatchers.IO) { Analyzer.analyze(link, paths, current, allowPlaylist) }
                if (current.cancelled) return@launch
                when (result) {
                    is Analysis.Video -> {
                        _form.value = initialForm(result.info, settings.value)
                        _analysis.value = AnalysisState.VideoReady(result.info)
                    }
                    is Analysis.Playlist -> {
                        val s = settings.value
                        _playlist.value = PlaylistForm(
                            selected = result.info.entries.filter { it.available }.map { it.index }.toSet(),
                            mode = if (result.info.drive) Mode.FILE else if (s.mode == Mode.SUBTITLES) Mode.VIDEO else s.mode,
                            container = s.container, quality = s.quality, audioFormat = s.audioFormat,
                            audioQuality = s.audioQuality, subfolder = s.playlistSubfolder, numbering = s.playlistNumbering && !result.info.drive,
                        )
                        _analysis.value = AnalysisState.PlaylistReady(result.info)
                    }
                    is Analysis.DriveFile -> {
                        fileFormat.value = result.info.kind.exports.firstOrNull().orEmpty()
                        _analysis.value = AnalysisState.FileReady(result.info)
                    }
                }
            } catch (_: CancelledException) {
                // a felhasználó megszakította
            } catch (e: EngineException) {
                if (current.cancelled) return@launch
                _analysis.value = AnalysisState.Failed(link, e.explained, e.details)
                // A korlátozás az egész hálózatra vonatkozik: a sor is szüneteljen.
                if (e.explained.type.throttled) queue.startCooldown(e.explained.type.kind, link)
            } catch (e: Exception) {
                if (current.cancelled) return@launch
                AppLog.i("Analysis error: $e")
                _analysis.value = AnalysisState.Failed(link, Explained(ErrorType.UNKNOWN, e.message ?: e.toString()), e.stackTraceToString().take(4000))
            }
        }
    }

    fun openFolder(entry: PlaylistEntry) {
        val current = (_analysis.value as? AnalysisState.PlaylistReady)?.info ?: return
        val stack = _parents.value + (current to _playlist.value)
        analyze(entry.url)
        _parents.value = stack
    }

    /** Vissza a szülőmappába, újabb lekérés nélkül. */
    fun closeFolder() {
        val (info, form) = _parents.value.lastOrNull() ?: return
        token?.cancel()
        url.value = info.url
        _playlist.value = form
        _analysis.value = AnalysisState.PlaylistReady(info)
        _parents.update { it.dropLast(1) }
    }

    fun cancelAnalysis() {
        if (_parents.value.isNotEmpty()) return closeFolder()
        token?.cancel()
        _analysis.value = AnalysisState.Idle
    }

    fun clear() {
        token?.cancel()
        _parents.value = emptyList()
        url.value = ""
        _analysis.value = AnalysisState.Idle
    }

    /** Egy lejátszási listához tartozó videónál a teljes lista megnyitása. */
    fun openWholePlaylist(info: VideoInfo) {
        val list = Urls.queryOf(info.url)["list"] ?: return
        analyze("https://www.youtube.com/playlist?list=$list")
    }

    private fun initialForm(info: VideoInfo, s: SettingsState): VideoForm {
        val quality = if (s.quality == "best" || (s.quality.toIntOrNull() ?: 0) in info.heights) s.quality
        else info.heights.firstOrNull { it <= (s.quality.toIntOrNull() ?: 0) }?.toString() ?: "best"
        return VideoForm(
            mode = s.mode, container = s.container, quality = quality, videoCodec = s.videoCodec,
            audioFormat = s.audioFormat, audioQuality = s.audioQuality, subtitleFormat = s.subtitleFormat,
            embedSubtitles = s.embedSubtitles, embedThumbnail = s.embedThumbnail, embedMetadata = s.embedMetadata,
            accurateCut = s.accurateCut,
        )
    }

    fun editForm(block: (VideoForm) -> VideoForm) = _form.update(block)
    fun editPlaylist(block: (PlaylistForm) -> PlaylistForm) = _playlist.update(block)

    // -- letöltés -------------------------------------------------------------------- //

    /** Az űrlapból a letöltési beállítások; hibás bevitelnél a hiba szövege. */
    fun buildOptions(info: VideoInfo, f: VideoForm): Result<DownloadOptions> = runCatching {
        val tracks = info.audioTracks.filter { it.key in f.audioKeys }
        val subs = info.subtitles.filter { it.key in f.subtitleKeys }
        val trim = f.trim && !info.isLive && f.mode != Mode.FILE
        val start = if (trim) TimeFmt.parse(f.startText) else null
        val end = if (trim) TimeFmt.parse(f.endText) else null
        val opts = DownloadOptions(
            url = if (f.mode == Mode.FILE) info.url else info.webpageUrl.ifEmpty { info.url },
            mode = f.mode, container = f.container, quality = f.quality, videoCodec = f.videoCodec,
            audioFormat = f.audioFormat, audioQuality = f.audioQuality,
            audioSelectors = tracks.map { it.selector }, audioLanguages = tracks.map { it.language },
            subtitles = if (f.mode == Mode.AUDIO || f.mode == Mode.FILE) emptyList() else subs,
            subtitleFormat = f.subtitleFormat, embedSubtitles = f.embedSubtitles && f.mode == Mode.VIDEO,
            embedThumbnail = f.embedThumbnail, embedMetadata = f.embedMetadata, embedChapters = f.embedMetadata,
            start = start?.takeIf { it > 0 || end != null }, end = end?.takeIf { info.duration == null || it < info.duration },
            accurateCut = f.accurateCut, title = info.title, duration = info.duration,
            infoJson = Analyzer.reusableInfoJson(info),
        )
        opts.validate()
        opts
    }

    fun download(now: Boolean) {
        val state = _analysis.value as? AnalysisState.VideoReady ?: return
        val f = _form.value
        val result = buildOptions(state.info, f)
        val opts = result.getOrElse { e ->
            toast(if (e is ValidationException) Texts.validation(ctx(), e.error) else e.message ?: e.toString())
            return
        }
        yts.settings.update {
            it.copy(mode = if (f.mode == Mode.FILE) it.mode else f.mode, container = f.container, quality = f.quality, videoCodec = f.videoCodec,
                audioFormat = f.audioFormat, audioQuality = f.audioQuality, subtitleFormat = f.subtitleFormat,
                embedSubtitles = f.embedSubtitles, embedThumbnail = f.embedThumbnail, embedMetadata = f.embedMetadata,
                accurateCut = f.accurateCut)
        }
        val job = Job(UUID.randomUUID().toString(), state.info.title.ifEmpty { state.info.url }, opts)
        queue.add(listOf(job), startNow = now)
        toast(str(if (now) R.string.started_download else R.string.added_to_queue), openQueue = true)
    }

    fun downloadFile(info: DriveFileInfo, now: Boolean) {
        val format = fileFormat.value
        val name = info.nameFor(format)
        val opts = DownloadOptions(url = info.url, mode = Mode.FILE, fileFormat = format, title = name)
        queue.add(listOf(Job(UUID.randomUUID().toString(), name, opts)), startNow = now)
        toast(str(if (now) R.string.started_download else R.string.added_to_queue), openQueue = true)
    }

    fun downloadPlaylist(info: PlaylistInfo, now: Boolean) {
        val f = _playlist.value
        val entries = info.entries.filter { it.available && it.index in f.selected }
        if (entries.isEmpty()) {
            toast(str(R.string.playlist_empty_selection))
            return
        }
        val s = settings.value
        val folder = if (f.subfolder) Finalize.safeFolder(info.title, str(if (info.drive) R.string.drive_folder_default else R.string.playlist_default_name)) else ""
        val width = maxOf(2, entries.maxOf { it.index }.toString().length)
        val subLangs = if (f.subtitles && f.mode == Mode.VIDEO) Langs.parseList(s.subLangs) else emptyList()
        val jobs = entries.map { e ->
            // Drive-mappában a dokumentum, kép stb. videó- vagy hangmódban is eredetiben jön.
            val mode = if (info.drive && !Drive.isMedia("", e.title)) Mode.FILE else f.mode
            val opts = DownloadOptions(
                url = e.url, mode = mode, container = f.container, quality = f.quality,
                audioFormat = f.audioFormat, audioQuality = f.audioQuality, subLangs = subLangs,
                subtitleFormat = s.subtitleFormat, embedSubtitles = s.embedSubtitles && subLangs.isNotEmpty(),
                embedThumbnail = s.embedThumbnail, embedMetadata = s.embedMetadata, embedChapters = s.embedMetadata,
                filenamePrefix = if (f.numbering) e.index.toString().padStart(width, '0') + " - " else "",
                title = e.title, duration = e.duration, polite = true, subfolder = folder,
            )
            Job(UUID.randomUUID().toString(), e.title, opts)
        }
        if (!info.drive) yts.settings.update { it.copy(playlistSubfolder = f.subfolder, playlistNumbering = f.numbering) }
        queue.add(jobs, startNow = now)
        toast(str(if (now) R.string.started_download else R.string.added_to_queue), openQueue = true)
    }

    // -- beállítások ----------------------------------------------------------------- //

    fun updateSettings(block: (SettingsState) -> SettingsState) = yts.settings.update(block)

    fun setLanguage(tag: String) {
        val locales = if (tag == "system") LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(tag)
        AppCompatDelegate.setApplicationLocales(locales)
    }

    fun currentLanguage(): String {
        val locales = AppCompatDelegate.getApplicationLocales()
        return if (locales.isEmpty) "system" else locales[0]?.language ?: "system"
    }

    // -- yt-dlp frissítés ------------------------------------------------------------ //

    /** Hány napos a telepített yt-dlp (a figyelmeztetéshez). */
    fun ytdlpAge(): Long? = Versions.ageDays(_update.value.installed)

    private suspend fun refreshVersions() {
        val paths = YtRuntime.ready()
        val (installed, backup) = withContext(Dispatchers.IO) { Updater.installedVersion(paths) to Updater.backupVersion(paths) }
        _update.update { it.copy(installed = installed, backup = backup) }
        AppLog.i("yt-dlp ${installed ?: "?"}, app ${BuildConfig.VERSION_NAME}")
    }

    private fun channel() = if (settings.value.updateChannel == "nightly") Updater.Channel.NIGHTLY else Updater.Channel.STABLE

    fun checkUpdate() {
        if (_update.value.busy) return
        _update.update { it.copy(busy = true, error = false, status = str(R.string.update_checking), release = null) }
        viewModelScope.launch {
            try {
                YtRuntime.ready()
                val release = withContext(Dispatchers.IO) { Updater.latest(channel()) }
                val newer = Versions.isNewer(release.tag, _update.value.installed)
                _update.update {
                    it.copy(busy = false, release = release.takeIf { newer },
                        status = if (newer) str(R.string.update_available, release.tag, release.date) else str(R.string.update_up_to_date))
                }
            } catch (e: Exception) {
                AppLog.i("Update check failed: $e")
                _update.update { it.copy(busy = false, error = true, status = str(R.string.update_failed, e.message ?: e.toString())) }
            }
        }
    }

    /** Frissítés keresése és – ha van újabb – azonnali telepítése (a „régi yt-dlp” sávból). */
    fun updateNow() {
        if (_update.value.busy) return
        _update.update { it.copy(busy = true, error = false, status = str(R.string.update_checking)) }
        viewModelScope.launch {
            try {
                YtRuntime.ready()
                val release = withContext(Dispatchers.IO) { Updater.latest(channel()) }
                if (!Versions.isNewer(release.tag, _update.value.installed)) {
                    _update.update { it.copy(busy = false, status = str(R.string.update_up_to_date)) }
                    toast(str(R.string.update_up_to_date))
                    return@launch
                }
                _update.update { it.copy(busy = false, release = release) }
                install()
            } catch (e: Exception) {
                _update.update { it.copy(busy = false, error = true, status = str(R.string.update_failed, e.message ?: e.toString())) }
                toast(str(R.string.update_failed, e.message ?: e.toString()))
            }
        }
    }

    fun install() {
        val release = _update.value.release ?: return
        if (_update.value.busy) return
        _update.update { it.copy(busy = true, error = false, status = str(R.string.update_downloading)) }
        viewModelScope.launch {
            try {
                val paths = YtRuntime.ready()
                val version = withContext(Dispatchers.IO) {
                    Updater.install(paths, release) { phase ->
                        val text = str(if (phase == Updater.Phase.TESTING) R.string.update_testing else R.string.update_downloading)
                        _update.update { it.copy(status = text) }
                    }
                }
                refreshVersions()
                _update.update { it.copy(busy = false, release = null, status = str(R.string.update_done, version)) }
                toast(str(R.string.update_done, version))
            } catch (e: Exception) {
                AppLog.i("Update failed: $e")
                _update.update { it.copy(busy = false, error = true, status = str(R.string.update_failed, e.message ?: e.toString())) }
            }
        }
    }

    fun restore() {
        if (_update.value.busy) return
        _update.update { it.copy(busy = true, error = false) }
        viewModelScope.launch {
            try {
                val paths = YtRuntime.ready()
                val version = withContext(Dispatchers.IO) { Updater.restore(paths) }
                refreshVersions()
                _update.update { it.copy(busy = false, status = str(R.string.update_restored, version ?: "?")) }
            } catch (e: Exception) {
                _update.update { it.copy(busy = false, error = true, status = str(R.string.update_failed, e.message ?: e.toString())) }
            }
        }
    }

    fun checkAppUpdate() {
        _update.update { it.copy(appStatus = str(R.string.update_checking), appPage = null) }
        viewModelScope.launch {
            try {
                val (tag, page) = withContext(Dispatchers.IO) { Updater.latestApp() }
                val newer = Versions.isNewer(tag, BuildConfig.VERSION_NAME.substringBefore('-'))
                _update.update {
                    it.copy(appStatus = if (newer) str(R.string.app_update_available, tag) else str(R.string.app_up_to_date),
                        appPage = page.takeIf { newer })
                }
            } catch (e: Exception) {
                _update.update { it.copy(appStatus = str(R.string.update_failed, e.message ?: e.toString())) }
            }
        }
    }
}
