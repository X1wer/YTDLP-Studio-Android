package io.github.x1wer.ytdlpstudio.engine

import io.github.x1wer.ytdlpstudio.core.Args
import io.github.x1wer.ytdlpstudio.core.DownloadOptions
import io.github.x1wer.ytdlpstudio.core.Drive
import io.github.x1wer.ytdlpstudio.core.ErrorType
import io.github.x1wer.ytdlpstudio.core.Errors
import io.github.x1wer.ytdlpstudio.core.Finalize
import io.github.x1wer.ytdlpstudio.core.Langs
import io.github.x1wer.ytdlpstudio.core.Mode
import io.github.x1wer.ytdlpstudio.core.PostStep
import io.github.x1wer.ytdlpstudio.core.Progress
import io.github.x1wer.ytdlpstudio.core.ProgressTracker
import io.github.x1wer.ytdlpstudio.core.Stage
import io.github.x1wer.ytdlpstudio.core.SubKind
import io.github.x1wer.ytdlpstudio.core.Subtitle
import io.github.x1wer.ytdlpstudio.core.SubtitleTrim
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import java.io.File

/** Figyelmeztetés egy egyébként sikeres letöltéshez (a felület a saját nyelvén írja ki). */
sealed interface JobWarning {
    data class SubtitlesMissing(val languages: List<String>, val reason: ErrorType, val summary: String = "") : JobWarning
    data class EmbedFailed(val error: String) : JobWarning
    /** A kiválasztott részletben nincs feliratszöveg (az üres fájl nem kerül mentésre). */
    data class NoCuesInClip(val languages: List<String>) : JobWarning
}

data class DownloadResult(
    val files: List<SavedFile>,
    val warnings: List<JobWarning>,
    /** A figyelmeztetések technikai háttere. */
    val details: List<String>,
    val location: String,
)

/** Egy letöltési feladat teljes végrehajtása egy saját munkamappában. */
class DownloadTask(
    initial: DownloadOptions,
    private val jobId: String,
    private val saver: Saver,
    /** A beágyazott felirat sávneve (pl. „Magyar – automatikus fordítás”). */
    private val subtitleTitle: (Subtitle?, String) -> String,
    private val onProgress: (Progress) -> Unit,
) {
    private data class SubFile(val file: File, val sub: Subtitle?, val lang: String)

    private val token = CancelToken()
    private var opts = initial
    private var lastEmit = 0L

    fun cancel() = token.cancel()
    val cancelled: Boolean get() = token.cancelled

    suspend fun run(): DownloadResult {
        val paths = YtRuntime.ready()
        return withContext(Dispatchers.IO) { execute(paths) }
    }

    private fun emit(progress: Progress, force: Boolean = true) {
        val now = System.currentTimeMillis()
        if (!force && now - lastEmit < 250) return
        lastEmit = now
        onProgress(progress)
    }

    private fun execute(paths: EnginePaths): DownloadResult {
        if (opts.infoJson.isNotEmpty() && !File(opts.infoJson).isFile) opts = opts.copy(infoJson = "")
        opts.validate()
        val work = File(paths.jobs, jobId)
        work.deleteRecursively()
        work.mkdirs()
        try {
            emit(Progress(Stage.STARTING))
            var media = emptyList<File>()
            if (opts.mode == Mode.FILE) {
                media = listOf(downloadFile(work))
                token.check()
            } else if (opts.mode != Mode.SUBTITLES) {
                media = try {
                    downloadMedia(paths, work)
                } catch (e: EngineException) {
                    if (opts.infoJson.isEmpty() || !Errors.isStaleSource(e.details)) throw e
                    AppLog.i("Saved analysis links expired, fetching again")
                    opts = opts.copy(infoJson = "")
                    downloadMedia(paths, work)
                }
                token.check()
            }
            val warnings = mutableListOf<JobWarning>()
            val details = mutableListOf<String>()
            var subs = emptyList<SubFile>()
            if (opts.wantsSubtitles) {
                val outcome = downloadSubtitles(paths, work, warnings, details)
                subs = outcome.first
                if (opts.mode == Mode.SUBTITLES && subs.isEmpty()) {
                    val (rateLimited, translatedUnavailable) = outcome.second
                    val joined = details.joinToString("\n")
                    throw when {
                        translatedUnavailable && !rateLimited -> EngineException(ErrorType.TRANSLATED_UNAVAILABLE, joined)
                        rateLimited -> EngineException(ErrorType.SUBTITLES_RATE_LIMITED, joined)
                        else -> EngineException(ErrorType.SUBTITLES_FAILED, joined)
                    }
                }
            }
            token.check()
            if (subs.isNotEmpty() && opts.isClip) {
                emit(Progress(Stage.FINISHING, PostStep.SUBTITLES))
                val offset = if (media.isNotEmpty() && opts.mode == Mode.VIDEO) probeOffset(paths, media[0]) else 0.0
                if (offset > 0) AppLog.i("Fast cut: audio starts %.3f s later, subtitles follow".format(offset))
                val empty = mutableListOf<String>()
                subs = subs.filter { s ->
                    val kept = SubtitleTrim.trimFile(s.file, opts.start ?: 0.0, opts.end, offset)
                    AppLog.i("Subtitle retimed ($kept cues kept): ${s.file.name}")
                    if (kept == 0) {
                        s.file.delete()
                        empty += s.lang
                    }
                    kept > 0
                }
                if (empty.isNotEmpty()) {
                    if (opts.mode == Mode.SUBTITLES && subs.isEmpty()) throw EngineException(ErrorType.NO_CUES_IN_CLIP)
                    warnings += JobWarning.NoCuesInClip(empty)
                }
            }
            if (subs.isNotEmpty() && opts.embedSubtitles && opts.mode == Mode.VIDEO && media.isNotEmpty()) {
                emit(Progress(Stage.FINISHING, PostStep.SUBTITLES))
                try {
                    for (video in media) mux(paths, video, subs)
                    subs.forEach { it.file.delete() }
                    subs = emptyList()
                    AppLog.i("Subtitles embedded into the video")
                } catch (e: CancelledException) {
                    throw e
                } catch (e: Exception) {
                    warnings += JobWarning.EmbedFailed(e.message ?: e.toString())
                    details += "Embedding subtitles: $e"
                    AppLog.i("WARNING: embedding subtitles failed, kept as separate files: $e")
                }
            }
            token.check()
            emit(Progress(Stage.FINISHING, PostStep.MOVE))
            val langs = opts.subtitles.map { it.language } + opts.subLangs
            val groups = Finalize.groups(media.map { it.name }, subs.map { it.file.name }, langs)
            val files = (media + subs.map { it.file }).associateBy { it.name }
            val saved = saver.save(groups, files, opts.subfolder)
            saved.forEach { AppLog.i("Saved: ${it.name}") }
            emit(Progress(Stage.DONE, percent = 100.0))
            return DownloadResult(saved, warnings, details, saver.locationLabel(opts.subfolder))
        } finally {
            work.deleteRecursively()
        }
    }

    // -- Google Drive-fájl ---------------------------------------------------------- //

    private fun downloadFile(work: File): File {
        val link = Drive.parse(opts.url) ?: throw EngineException(ErrorType.UNSUPPORTED_URL)
        AppLog.i("Download: ${opts.title.ifEmpty { opts.url }}")
        val target = DriveClient.resolve(link, token)
        // A kész fájl a munkamappából másolódik a Letöltések közé: addig kétszer foglal helyet.
        return DriveClient.download(target, opts.fileFormat, opts.filenamePrefix, work, if (saver.sameStorage) 2 else 1, token) {
            emit(it, force = it.reconnecting)
        }
    }

    // -- médialetöltés -------------------------------------------------------------- //

    private fun downloadMedia(paths: EnginePaths, work: File): List<File> {
        val command = paths.ytdlpCommand() + Args.media(opts, work.path, paths.tools()) { File(it).isFile }
        AppLog.i("Download: ${opts.title.ifEmpty { opts.url }}")
        val tracker = ProgressTracker()
        val outputs = mutableListOf<File>()
        val errors = mutableListOf<String>()
        var last = Progress(Stage.DOWNLOADING)
        val clipLength = if (opts.isClip) (opts.end ?: opts.duration)?.let { maxOf(0.5, it - (opts.start ?: 0.0)) } else null
        var lastLog = 0L
        val process = EngineProcess.start(command, paths.environment(), work)
        val code = token.run(process) { p ->
            p.forEachLine { line ->
                when {
                    line.startsWith(Args.PROGRESS) -> tracker.onProgress(line.removePrefix(Args.PROGRESS))?.let {
                        last = it
                        emit(it, force = false)
                        val now = System.currentTimeMillis()
                        if (now - lastLog > 5000) {
                            lastLog = now
                            AppLog.i("Downloading: ${it.percent?.let { p -> "%.1f%%".format(p) } ?: "…"}")
                        }
                    }
                    line.startsWith(Args.REQUESTED) -> tracker.onRequested(line.removePrefix(Args.REQUESTED))
                    line.startsWith(Args.POSTPROCESS) -> {
                        val (name, status) = line.removePrefix(Args.POSTPROCESS).split("|", limit = 2).let { it[0] to it.getOrElse(1) { "" } }
                        if (status == "started") emit(Progress(Stage.PROCESSING, PostStep.of(name)))
                    }
                    line.startsWith(Args.OUTPUT) -> {
                        val file = File(line.removePrefix(Args.OUTPUT).trim())
                        outputs += file
                        AppLog.i("Finished: ${file.name}")
                    }
                    clipLength != null && ProgressTracker.isFfmpegStatus(line) ->
                        ProgressTracker.ffmpegProgress(line, clipLength)?.let {
                            // Az FFmpeg várakozás közben is kiírja az állapotát: amíg nem halad, marad az „Újracsatlakozás”.
                            if (!last.reconnecting || it.percent != last.percent) {
                                last = it
                                emit(it, force = false)
                            }
                        }
                    line.startsWith("[download]") && "%" in line && " of " in line -> Unit
                    else -> {
                        Errors.errorLine(line)?.let { errors += it }
                        if (Errors.isRetryLine(line)) {
                            // Amíg a hálózatra vár, ne a legutóbbi sebesség látszódjon.
                            last = last.copy(reconnecting = true, speed = null, eta = null)
                            emit(last)
                        }
                        AppLog.i(line)
                    }
                }
            }
            p.waitFor()
        }
        token.check()
        if (code != 0) {
            val details = errors.joinToString("\n").ifEmpty { "yt-dlp exited with code $code" }
            throw EngineException(Errors.explain(details), details)
        }
        val found = outputs.filter { it.isFile && it.canonicalPath.startsWith(work.canonicalPath) }.ifEmpty { scanMedia(work) }
        if (found.isEmpty()) throw EngineException(ErrorType.NO_OUTPUT)
        return found
    }

    private fun scanMedia(work: File): List<File> {
        val skip = setOf("part", "ytdl", "srt", "vtt", "json", "jpg", "png", "webp", "tmp", "ass", "lrc")
        return work.listFiles().orEmpty()
            .filter { it.isFile && it.extension.lowercase() !in skip && ".part-Frag" !in it.name && !Regex("""\.f\d+[\w-]*\.\w+$""").containsMatchIn(it.name) }
            .sortedByDescending { it.length() }
    }

    // -- feliratok ------------------------------------------------------------------- //

    private fun subtitleAttempt(paths: EnginePaths, work: File, step: Args.SubtitleStep): Triple<Int, List<String>, List<File>> {
        val before = work.list().orEmpty().toSet()
        val command = paths.ytdlpCommand() + Args.subtitles(opts, work.path, paths.tools(), step) { File(it).isFile }
        val messages = mutableListOf<String>()
        val process = EngineProcess.start(command, paths.environment(), work)
        val code = token.run(process) { p ->
            p.forEachLine { line ->
                if (line.startsWith("ERROR:") || line.startsWith("WARNING:")) messages += line
                AppLog.i(line)
            }
            p.waitFor()
        }
        token.check()
        val subtitleExt = setOf("srt", "vtt", "ass", "ttml", "json3", "srv3")
        val created = work.listFiles().orEmpty().filter { it.isFile && it.name !in before && it.extension.lowercase() in subtitleExt }
        return Triple(code, messages, created)
    }

    /** Visszaadja a letöltött feliratokat és (429-korlátozás, fordítás nem elérhető) jelzőket. */
    private fun downloadSubtitles(
        paths: EnginePaths,
        work: File,
        warnings: MutableList<JobWarning>,
        details: MutableList<String>,
    ): Pair<List<SubFile>, Pair<Boolean, Boolean>> {
        val found = mutableListOf<SubFile>()
        var rateLimited = false
        var translatedUnavailable = false
        for (step in Args.subtitlePlan(opts)) {
            token.check()
            emit(Progress(Stage.SUBTITLES))
            var (code, messages, created) = subtitleAttempt(paths, work, step)
            val joinedFirst = messages.joinToString("\n")
            if (code != 0 && opts.infoJson.isNotEmpty() && "429" !in joinedFirst && Errors.isStaleSource(joinedFirst)) {
                AppLog.i("Saved analysis subtitle links expired, fetching again")
                opts = opts.copy(infoJson = "")
                val retry = subtitleAttempt(paths, work, step)
                code = retry.first
                messages = retry.second
                created = created + retry.third
            }
            val manualLangs = opts.subtitles.filter { it.manualGroup }.map { it.language }.toSet()
            for (file in created.sortedBy { it.name }) {
                val lang = Finalize.languageOf(file.name, step.langs)
                val manual = step.suffix.isEmpty() && lang in manualLangs
                val sub = opts.subtitles.firstOrNull { it.language == lang && it.manualGroup == manual }
                found += SubFile(file, sub, lang)
            }
            val got = created.map { Finalize.languageOf(it.name, step.langs) }.toSet()
            // Lejátszási listánál a kedvelt nyelvek opcionálisak.
            val missing = if (opts.subLangs.isNotEmpty()) emptyList() else step.langs.filter { it !in got }
            if (code != 0 || missing.isNotEmpty()) {
                val joined = messages.joinToString("\n")
                val translated = missing.isNotEmpty() && missing.all { lang ->
                    opts.subtitles.any { it.kind == SubKind.TRANSLATED && it.language == lang }
                }
                val warning = when {
                    // A YouTube a fordított feliratokat a saját lejátszóján kívül tartósan elutasítja (429);
                    // várakozással nem oldható meg, ezért nem korlátozásként kezeljük.
                    "429" in joined && translated -> {
                        translatedUnavailable = true
                        JobWarning.SubtitlesMissing(missing, ErrorType.TRANSLATED_UNAVAILABLE)
                    }
                    "429" in joined -> {
                        rateLimited = true
                        JobWarning.SubtitlesMissing(missing, ErrorType.SUBTITLES_RATE_LIMITED)
                    }
                    messages.isNotEmpty() -> Errors.explain(joined).let { JobWarning.SubtitlesMissing(missing, it.type, it.summary) }
                    else -> JobWarning.SubtitlesMissing(missing, ErrorType.SUBTITLES_FAILED)
                }
                warnings += warning
                details += joined.ifEmpty { "yt-dlp exit code: $code" }
                AppLog.i("WARNING: subtitles not downloaded: ${missing.joinToString()}")
            }
        }
        return found to (rateLimited to translatedUnavailable)
    }

    // -- FFmpeg ---------------------------------------------------------------------- //

    private fun runTool(paths: EnginePaths, command: List<String>, dir: File, onLine: (String) -> Unit = {}): Pair<Int, List<String>> {
        val tail = ArrayDeque<String>()
        val process = EngineProcess.start(command, paths.environment(), dir)
        val code = token.run(process) { p ->
            p.forEachLine { line ->
                tail.addLast(line)
                if (tail.size > 8) tail.removeFirst()
                onLine(line)
            }
            p.waitFor()
        }
        token.check()
        return code to tail.toList()
    }

    private fun probeJson(paths: EnginePaths, args: List<String>, media: File): JsonObject? {
        val process = EngineProcess.start(listOf(paths.ffprobe.path) + args + media.path, paths.environment(), media.parentFile, mergeStderr = false)
        val (code, out) = token.run(process) { p ->
            val text = p.readStdout(5_000_000)
            p.waitFor() to text
        }
        if (code != 0) return null
        return runCatching { Json.parseToJsonElement(out) as? JsonObject }.getOrNull()
    }

    /** A gyors vágásnál a hang később indulhat; ennyivel kell a feliratokat is eltolni. */
    private fun probeOffset(paths: EnginePaths, media: File): Double {
        val data = probeJson(paths, listOf("-v", "error", "-show_entries", "format=start_time:stream=codec_type,start_time", "-of", "json"), media)
            ?: return 0.0
        val formatStart = ((data["format"] as? JsonObject)?.get("start_time") as? JsonPrimitive)?.content?.toDoubleOrNull() ?: 0.0
        val starts = (data["streams"] as? JsonArray).orEmpty().mapNotNull { s ->
            val obj = s as? JsonObject ?: return@mapNotNull null
            if ((obj["codec_type"] as? JsonPrimitive)?.content != "audio") return@mapNotNull null
            (obj["start_time"] as? JsonPrimitive)?.doubleOrNull
        }
        if (starts.isEmpty()) return 0.0
        val offset = starts.min() - formatStart
        return if (offset > 0.02 && offset < 30) offset else 0.0
    }

    private fun mux(paths: EnginePaths, video: File, subs: List<SubFile>) {
        val ext = video.extension.lowercase()
        require(ext in setOf("mp4", "m4v", "mkv", "webm", "mov")) { "embedding not supported for .$ext" }
        val existing = probeJson(paths, listOf("-v", "error", "-select_streams", "s", "-show_entries", "stream=index", "-of", "json"), video)
            ?.let { (it["streams"] as? JsonArray)?.size } ?: 0
        val codec = when (ext) {
            "mp4", "m4v", "mov" -> "mov_text"
            "webm" -> "webvtt"
            else -> "copy"
        }
        val temp = File(video.parentFile, video.nameWithoutExtension + ".subs-tmp." + ext)
        val cmd = mutableListOf(paths.ffmpeg.path, "-hide_banner", "-nostdin", "-y", "-i", video.path)
        subs.forEach { cmd += listOf("-i", it.file.path) }
        cmd += listOf("-map", "0")
        subs.indices.forEach { cmd += listOf("-map", "${it + 1}:0") }
        cmd += listOf("-c", "copy", "-c:s", codec)
        subs.forEachIndexed { i, s ->
            val index = existing + i
            Langs.iso639_2(s.lang)?.let { cmd += listOf("-metadata:s:s:$index", "language=$it") }
            cmd += listOf("-metadata:s:s:$index", "title=${subtitleTitle(s.sub, s.lang)}")
        }
        if (ext in setOf("mp4", "m4v", "mov")) cmd += listOf("-movflags", "+faststart")
        cmd += temp.path
        val (code, tail) = runTool(paths, cmd, video.parentFile!!)
        if (code != 0 || !temp.isFile || temp.length() == 0L) {
            temp.delete()
            throw IllegalStateException(tail.takeLast(2).joinToString(" ").ifEmpty { "FFmpeg error" })
        }
        if (!temp.renameTo(video)) {
            video.delete()
            if (!temp.renameTo(video)) throw IllegalStateException("cannot replace ${video.name}")
        }
    }
}

private fun JsonArray?.orEmpty(): List<kotlinx.serialization.json.JsonElement> = this ?: emptyList()
