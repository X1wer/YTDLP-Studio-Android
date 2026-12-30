package io.github.x1wer.ytdlpstudio.core

/** Hozzávetőleges kimeneti méret bájtban (a yt-dlp választását közelíti). */
object Estimate {
    private fun sizeOf(f: Format, duration: Double?): Double? {
        f.filesize?.let { if (it > 0) return it }
        val rate = f.tbr ?: f.abr
        return if (rate != null && duration != null) rate * 1000 / 8 * duration else null
    }

    private fun codecRank(vcodec: String, preference: String, container: String): Int {
        val v = vcodec.lowercase()
        val family = when {
            v.startsWith("avc") -> "h264"
            v.startsWith("av01") -> "av1"
            v.startsWith("vp9") || v.startsWith("vp09") -> "vp9"
            else -> "other"
        }
        val pref = if (preference == "auto") (if (container == "mp4") "h264" else "") else preference
        if (pref.isNotEmpty() && family == pref) return 10
        return mapOf("av1" to 3, "vp9" to 2, "h264" to 1, "other" to 0).getValue(family)
    }

    fun size(info: VideoInfo, opts: DownloadOptions): Double? {
        val duration = info.duration
        if (info.formats.isEmpty() || duration == null || duration <= 0 || opts.mode == Mode.SUBTITLES || opts.mode == Mode.FILE) return null
        val span = if (opts.isClip) maxOf(0.0, (opts.end ?: duration) - (opts.start ?: 0.0)) else duration
        val fraction = span / duration

        fun bestAudio(selector: String?): Format? {
            var candidates = info.formats.filter { it.isAudioOnly }
            if (selector != null) {
                val lang = Regex("""\[language=([^]]+)]""").find(selector)?.groupValues?.get(1)
                if (lang != null) candidates = candidates.filter { it.language == lang }
            } else if (candidates.any { (it.languagePreference ?: 0.0) >= 10 }) {
                candidates = candidates.filter { (it.languagePreference ?: 0.0) >= 10 }
            }
            candidates = candidates.filter { "drc" !in it.formatId.lowercase() }.ifEmpty { candidates }
            if (opts.mode == Mode.VIDEO && opts.effectiveContainer == "mp4") {
                candidates = candidates.filter { it.acodec.startsWith("mp4a") }.ifEmpty { candidates }
            }
            if (opts.mode == Mode.VIDEO && opts.effectiveContainer == "webm") {
                candidates = candidates.filter { it.acodec.startsWith("opus") || it.acodec.startsWith("vorbis") }.ifEmpty { candidates }
            }
            return candidates.maxByOrNull { it.abr ?: it.tbr ?: 0.0 }
        }

        val selectors: List<String?> = opts.audioSelectors.ifEmpty { listOf(null) }
        var total = 0.0
        if (opts.mode == Mode.AUDIO) {
            for (sel in selectors) {
                val audio = bestAudio(sel)
                total += when {
                    opts.audioFormat == "wav" -> 1411.0 * 1000 / 8 * span
                    opts.audioFormat == "flac" -> 800.0 * 1000 / 8 * span
                    opts.audioFormat == "original" || (opts.audioFormat in setOf("m4a", "aac") && audio?.acodec?.startsWith("mp4a") == true) ->
                        (audio?.let { sizeOf(it, duration) } ?: 0.0) * fraction
                    else -> {
                        val kbps = when {
                            opts.audioFormat == "opus" && opts.audioQuality == "best" -> 160
                            opts.audioQuality == "best" -> 245
                            else -> opts.audioQuality.toInt()
                        }
                        kbps * 1000.0 / 8 * span
                    }
                }
            }
            return total.takeIf { it > 0 }
        }
        val cap = if (opts.quality == "best") 100_000 else opts.quality.toInt()
        var videos = info.formats.filter { it.isVideo && (it.height ?: 0.0) > 0 }
        if (opts.effectiveContainer == "webm") {
            videos = videos.filter { v -> listOf("vp9", "vp09", "vp8", "av01").any { v.vcodec.lowercase().startsWith(it) } }.ifEmpty { videos }
        }
        if (opts.videoCodec == "h264") videos = videos.filter { it.vcodec.lowercase().startsWith("avc") }.ifEmpty { videos }
        val allowed = videos.filter { (it.height ?: 0.0) <= cap }.ifEmpty { videos }
        val video = allowed.maxWithOrNull(
            compareBy<Format>({ it.height ?: 0.0 }, { it.fps ?: 0.0 },
                { codecRank(it.vcodec, opts.videoCodec, opts.effectiveContainer) }, { it.tbr ?: 0.0 }),
        ) ?: return null
        total += sizeOf(video, duration) ?: 0.0
        if (video.acodec == "none") {
            for (sel in selectors) bestAudio(sel)?.let { total += sizeOf(it, duration) ?: 0.0 }
        }
        return (total * fraction).takeIf { it > 0 }
    }
}
