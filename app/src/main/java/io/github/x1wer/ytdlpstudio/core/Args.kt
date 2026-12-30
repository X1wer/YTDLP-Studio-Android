package io.github.x1wer.ytdlpstudio.core

/**
 * A yt-dlp parancsargumentumai. Parancssor-sztring sehol sem készül: minden érték
 * külön folyamatargumentum, a felhasználói bevitel pedig ellenőrzött.
 */
object Args {
    const val PROGRESS = "__YTS_P__"
    const val POSTPROCESS = "__YTS_PP__"
    const val REQUESTED = "__YTS_REQ__"
    const val OUTPUT = "__YTS_OUT__"

    const val PROGRESS_TEMPLATE = "download:$PROGRESS%(progress.status)s|%(progress.downloaded_bytes)s|" +
        "%(progress.total_bytes)s|%(progress.total_bytes_estimate)s|%(progress.speed)s|%(progress.eta)s|%(info.format_id)s"
    const val PP_TEMPLATE = "postprocess:$POSTPROCESS%(progress.postprocessor)s|%(progress.status)s"
    const val REQ_TEMPLATE = "before_dl:$REQUESTED%(requested_formats.:.format_id)j|" +
        "%(requested_formats.:.filesize)j|%(requested_formats.:.filesize_approx)j|%(filesize,filesize_approx)j"
    const val OUT_TEMPLATE = "after_move:$OUTPUT%(filepath)s"

    val POLITE = listOf(
        "--sleep-requests", "0.75", "--sleep-interval", "3", "--max-sleep-interval", "8", "--sleep-subtitles", "3",
    )

    /**
     * Megszakadt hálózatnál (pl. Wi-Fi → mobilnet) 1, 2, 4, 8, 16, majd 20 másodpercenként próbálkozik
     * újra, összesen kb. két percig. Szünet nélkül az összes próbálkozás egy pillanat alatt elfogyna.
     */
    val RETRIES = listOf(
        "--retries", "10", "--fragment-retries", "10",
        "--retry-sleep", "http:exp=1:20", "--retry-sleep", "fragment:exp=1:20",
    )

    /** Részlet letöltésekor az FFmpeg tölt: ugyanez az ő kapcsolóival (1, 3, 7, 15, 31 s szünetek). */
    const val FFMPEG_RECONNECT = "ffmpeg_i:-reconnect 1 -reconnect_streamed 1 -reconnect_on_network_error 1 -reconnect_delay_max 60"

    /** Az eszközök helye a telefonon (FFmpeg, QuickJS, gyorsítótár). */
    data class Tools(val ffmpeg: String? = null, val quickJs: String? = null, val cacheDir: String? = null)

    fun base(tools: Tools): List<String> {
        val fixed = listOf(
            "--ignore-config", "--encoding", "utf-8", "--newline", "--no-mtime", "--no-colors",
            "--windows-filenames", "--trim-filenames", "180", "--socket-timeout", "30",
        ) + RETRIES
        val args = fixed.toMutableList()
        tools.ffmpeg?.let { args += listOf("--ffmpeg-location", it) }
        tools.quickJs?.let { args += listOf("--js-runtimes", "quickjs:$it") }
        args += if (tools.cacheDir != null) listOf("--cache-dir", tools.cacheDir) else listOf("--no-cache-dir")
        return args
    }

    fun metadata(url: String, tools: Tools, allowPlaylist: Boolean = true): List<String> {
        val checked = Urls.validate(url)
        val args = base(tools).toMutableList()
        args += listOf("--dump-single-json", "--skip-download")
        val (hasVideo, hasList) = Urls.youtubeContext(checked)
        args += if (allowPlaylist && !(hasVideo && hasList)) listOf("--flat-playlist", "--yes-playlist") else listOf("--no-playlist")
        return args + listOf("--", checked)
    }

    private fun literal(text: String) = text.replace("%", "%%")

    fun clipSuffix(opts: DownloadOptions): String {
        if (!opts.isClip) return ""
        val start = TimeFmt.fileStamp(opts.start ?: 0.0)
        val endValue = opts.end ?: opts.duration
        val end = if (endValue != null) TimeFmt.fileStamp(endValue) else "…"
        return " ($start–$end)"
    }

    fun outputTemplate(opts: DownloadOptions, perLanguage: Boolean = false): String {
        var name = literal(opts.filenamePrefix) + "%(title).120B [%(id)s]" + literal(clipSuffix(opts))
        if (perLanguage) name += ".%(language|audio)s"
        return "$name.%(ext)s"
    }

    fun section(opts: DownloadOptions): String {
        val start = TimeFmt.format(opts.start ?: 0.0)
        val end = opts.end?.let { TimeFmt.format(it) } ?: "inf"
        return "*$start-$end"
    }

    private fun heightFilter(opts: DownloadOptions) = if (opts.quality != "best") "[height<=${opts.quality.toInt()}]" else ""

    private const val WEBM_VIDEO = "[vcodec~='^(vp0?9|vp8|av01)']"
    private const val WEBM_AUDIO = "[acodec~='^(opus|vorbis)']"

    fun videoFormat(opts: DownloadOptions): String {
        val h = heightFilter(opts)
        val webm = opts.effectiveContainer == "webm"
        val vf = if (webm) WEBM_VIDEO else ""
        val af = if (webm) WEBM_AUDIO else ""
        val options = mutableListOf<String>()
        if (opts.audioSelectors.isNotEmpty()) {
            val strict = opts.audioSelectors.joinToString("+") { it + af }
            val loose = opts.audioSelectors.joinToString("+")
            options += listOf("bv$vf$h+$strict", "bv$h+$loose", "bv+$loose")
        } else {
            if (opts.preferredAudioLang.isNotEmpty()) options += "bv$vf$h+ba$af[language^=${opts.preferredAudioLang}]"
            options += listOf("bv*$vf$h+ba$af", "bv*$h+ba", "b$h", "bv*+ba", "b")
        }
        return options.distinct().joinToString("/")
    }

    fun videoSort(opts: DownloadOptions): List<String> = when {
        opts.videoCodec == "h264" -> listOf("-S", "lang,vcodec:h264,res,fps,acodec:aac")
        opts.videoCodec == "vp9" -> listOf("-S", "lang,vcodec:vp9,res,fps")
        opts.videoCodec == "av1" -> listOf("-S", "lang,vcodec:av01,res,fps")
        // Azonos felbontásnál a legszélesebb körben lejátszható kodeket részesíti előnyben.
        opts.effectiveContainer == "mp4" -> listOf("-S", "lang,res,fps,hdr:12,vcodec:h264,acodec:aac")
        else -> emptyList()
    }

    fun audioFormat(opts: DownloadOptions): String {
        if (opts.audioSelectors.isNotEmpty()) {
            return opts.audioSelectors.joinToString(",") { "$it/${it.replaceFirst("ba", "b")}" }
        }
        val options = mutableListOf<String>()
        if (opts.preferredAudioLang.isNotEmpty()) options += "ba[language^=${opts.preferredAudioLang}]"
        return (options + listOf("ba", "b")).joinToString("/")
    }

    /**
     * Hangformátum-preferencia. A `res:480` csak akkor számít, ha az oldalon nincs külön hangsáv
     * (pl. Wikimedia): ilyenkor nem a 4K-s, hanem egy legfeljebb 480p-s változatból veszi a hangot.
     */
    fun audioSort(opts: DownloadOptions): List<String> = when (opts.audioFormat) {
        "m4a", "aac" -> listOf("-S", "lang,acodec:aac,res:480")
        "opus" -> listOf("-S", "lang,acodec:opus,res:480")
        else -> listOf("-S", "res:480")
    }

    /** A letöltés forrása: a friss elemzés JSON-ja (nincs újabb YouTube-lekérés) vagy a link. */
    fun source(opts: DownloadOptions): List<String> {
        val extra = if (opts.polite) POLITE else emptyList()
        return if (opts.infoJson.isNotEmpty()) extra + listOf("--load-info-json", opts.infoJson)
        else extra + listOf("--", Urls.validate(opts.url))
    }

    /** A fő (videó vagy hang) letöltés argumentumai a munkamappába. */
    fun media(opts: DownloadOptions, workDir: String, tools: Tools, fileExists: (String) -> Boolean): List<String> {
        opts.validate(fileExists)
        require(opts.mode != Mode.SUBTITLES) { "subtitle-only job has no media download" }
        val perLanguage = opts.mode == Mode.AUDIO && opts.audioSelectors.size > 1
        val args = base(tools).toMutableList()
        args += listOf(
            "--no-playlist", "--no-quiet", "--progress", "--progress-delta", "0.5",
            "--progress-template", PROGRESS_TEMPLATE, "--progress-template", PP_TEMPLATE,
            "--print", REQ_TEMPLATE, "--print", OUT_TEMPLATE,
            "-P", workDir, "-o", outputTemplate(opts, perLanguage),
            "--no-write-subs", "--no-write-auto-subs",
        )
        if (opts.isClip) {
            args += listOf("--download-sections", section(opts), "--downloader-args", FFMPEG_RECONNECT)
            if (opts.accurateCut) args += "--force-keyframes-at-cuts"
        }
        if (opts.embedMetadata) args += "--embed-metadata"
        if (!opts.embedChapters || opts.isClip) args += "--no-embed-chapters"
        else if (!opts.embedMetadata) args += "--embed-chapters"
        if (opts.mode == Mode.AUDIO) {
            args += listOf("-f", audioFormat(opts)) + audioSort(opts) + "--extract-audio"
            if (opts.audioFormat != "original") args += listOf("--audio-format", opts.audioFormat)
            if (opts.audioFormat in setOf("mp3", "m4a", "aac", "opus")) {
                args += listOf("--audio-quality", if (opts.audioQuality == "best") "0" else "${opts.audioQuality}K")
            }
            if (opts.embedThumbnail && opts.audioFormat != "wav") args += listOf("--embed-thumbnail", "--convert-thumbnails", "jpg")
        } else {
            val container = opts.effectiveContainer
            args += listOf("-f", videoFormat(opts)) + videoSort(opts)
            args += if (container == "webm") listOf("--merge-output-format", "webm/mkv", "--remux-video", "webm>webm/mkv")
            else listOf("--merge-output-format", container, "--remux-video", container)
            if (opts.audioSelectors.size > 1) args += "--audio-multistreams"
            if (opts.embedThumbnail && container in setOf("mp4", "mkv")) args += listOf("--embed-thumbnail", "--convert-thumbnails", "jpg")
        }
        return args + source(opts)
    }

    /** Egy feliratletöltési lépés (lásd [subtitlePlan]). */
    data class SubtitleStep(val langs: List<String>, val manual: Boolean, val auto: Boolean, val suffix: String)

    /** Feliratletöltés videó nélkül; a nyelvkódok a yt-dlp JSON-jából származnak. */
    fun subtitles(opts: DownloadOptions, workDir: String, tools: Tools, step: SubtitleStep, fileExists: (String) -> Boolean): List<String> {
        opts.validate(fileExists)
        if (step.langs.isEmpty() || step.langs.any { !Langs.isValidCode(it) }) {
            throw ValidationException(ValidationError.BAD_LANGUAGE)
        }
        var name = outputTemplate(opts).removeSuffix(".%(ext)s")
        if (step.suffix.isNotEmpty()) name += "." + step.suffix
        val args = base(tools).toMutableList()
        args += listOf(
            "--no-playlist", "--skip-download", "--no-quiet", "-P", workDir,
            "-o", "subtitle:$name.%(ext)s", "-o", outputTemplate(opts),
            "--sub-langs", step.langs.distinct().joinToString(",") { escapeRegex(it) },
            if (step.manual) "--write-subs" else "--no-write-subs",
            if (step.auto) "--write-auto-subs" else "--no-write-auto-subs",
        )
        args += if (opts.subtitleFormat == "srt") listOf("--sub-format", "srt/vtt/best", "--convert-subs", "srt")
        else listOf("--sub-format", "vtt/srt/best", "--convert-subs", "vtt")
        return args + source(opts)
    }

    /** Python re.escape megfelelője a nyelvkódokhoz (a kötőjelet is escape-eli). */
    fun escapeRegex(text: String): String = buildString {
        for (c in text) {
            if (!c.isLetterOrDigit() && c != '_') append('\\')
            append(c)
        }
    }

    /**
     * A feliratletöltések csoportosítása yt-dlp-hívásokra. A yt-dlp azonos nyelvkódnál a kézi
     * feliratot választja; ha olyan automatikus feliratot kérnek, amelynek nyelvén kézi is van,
     * azt külön hívás tölti le `.auto` utótaggal, hogy a fájlnevek ne ütközzenek.
     */
    fun subtitlePlan(opts: DownloadOptions): List<SubtitleStep> {
        if (opts.subLangs.isNotEmpty()) return listOf(SubtitleStep(opts.subLangs, manual = true, auto = true, suffix = ""))
        val manual = opts.subtitles.filter { it.manualGroup }.map { it.language }
        val auto = opts.subtitles.filter { !it.manualGroup }.map { it.language }
        val clean = auto.filter { it !in manual }
        val conflict = auto.filter { it in manual }
        val plan = mutableListOf<SubtitleStep>()
        if (manual.isNotEmpty() || clean.isNotEmpty()) {
            plan += SubtitleStep(manual + clean, manual = manual.isNotEmpty(), auto = clean.isNotEmpty(), suffix = "")
        }
        if (conflict.isNotEmpty()) plan += SubtitleStep(conflict, manual = false, auto = true, suffix = "auto")
        return plan
    }
}
