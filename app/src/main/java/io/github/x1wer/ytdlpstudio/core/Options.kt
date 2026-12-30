package io.github.x1wer.ytdlpstudio.core

import java.io.File

enum class Mode {
    VIDEO, AUDIO, SUBTITLES,

    /** Google Drive: a fájl eredeti, változatlan formában. */
    FILE,
}

object Choices {
    val CONTAINERS = listOf("mp4", "mkv", "webm")
    val VIDEO_CODECS = listOf("auto", "h264", "vp9", "av1")
    val AUDIO_FORMATS = listOf("mp3", "m4a", "opus", "flac", "wav", "aac", "original")
    val AUDIO_QUALITIES = listOf("best", "320", "256", "192", "128")
    val SUBTITLE_FORMATS = listOf("srt", "vtt")
    private val SELECTOR = Regex("""ba(\[[a-z_]+(?:[!*^$~]?=|!\*=)[A-Za-z0-9_.-]+])*""")

    fun isValidSelector(selector: String): Boolean = SELECTOR.matches(selector)
}

/** Egy letöltési feladat összes beállítása (a felület és a lejátszási lista ebből készít feladatot). */
data class DownloadOptions(
    val url: String,
    val mode: Mode = Mode.VIDEO,
    val container: String = "mp4",
    /** "best" vagy magasság, pl. "1080". */
    val quality: String = "best",
    val videoCodec: String = "auto",
    val audioFormat: String = "mp3",
    val audioQuality: String = "best",
    val audioSelectors: List<String> = emptyList(),
    val audioLanguages: List<String> = emptyList(),
    val preferredAudioLang: String = "",
    val subtitles: List<Subtitle> = emptyList(),
    /** Lejátszási listához: általános nyelvi preferencia (ami elérhető, letöltődik). */
    val subLangs: List<String> = emptyList(),
    val subtitleFormat: String = "srt",
    val embedSubtitles: Boolean = false,
    val embedMetadata: Boolean = true,
    val embedThumbnail: Boolean = true,
    val embedChapters: Boolean = true,
    val start: Double? = null,
    val end: Double? = null,
    val accurateCut: Boolean = false,
    val filenamePrefix: String = "",
    val title: String = "",
    val duration: Double? = null,
    /** Friss elemzés JSON-ja: a letöltés nem kéri le újra a YouTube-ot. */
    val infoJson: String = "",
    /** Lejátszási lista: kíméletes tempó (szünetek a kérések között). */
    val polite: Boolean = false,
    /** Almappa a mentési helyen belül (lejátszási lista neve). */
    val subfolder: String = "",
    /** Google-dokumentum exportformátuma (pl. "docx", "pdf"); üres = az alapértelmezett. */
    val fileFormat: String = "",
) {
    val isClip: Boolean get() = start != null || end != null
    val wantsSubtitles: Boolean get() = subtitles.isNotEmpty() || subLangs.isNotEmpty()
    val effectiveContainer: String
        get() = if (mode == Mode.VIDEO && audioSelectors.size > 1) "mkv" else container

    fun validate(fileExists: (String) -> Boolean = { File(it).isFile }) {
        Urls.validate(url)
        fun bad(): Nothing = throw ValidationException(ValidationError.BAD_OPTION)
        if (container !in Choices.CONTAINERS || videoCodec !in Choices.VIDEO_CODECS) bad()
        if (audioFormat !in Choices.AUDIO_FORMATS || audioQuality !in Choices.AUDIO_QUALITIES) bad()
        if (subtitleFormat !in Choices.SUBTITLE_FORMATS) bad()
        if (mode == Mode.FILE && (Drive.parse(url) == null || !Regex("[a-z0-9]{0,8}").matches(fileFormat))) bad()
        if (quality != "best" && (quality.toIntOrNull() ?: 0) !in 100..8640) bad()
        start?.let { if (it < 0) throw ValidationException(ValidationError.START_NEGATIVE) }
        end?.let { if (it <= 0) throw ValidationException(ValidationError.END_NOT_POSITIVE) }
        if (start != null && end != null && end - start < 0.5) throw ValidationException(ValidationError.CLIP_TOO_SHORT)
        if (duration != null && duration > 0 && start != null && start >= duration) {
            throw ValidationException(ValidationError.START_BEYOND_END)
        }
        if (mode == Mode.SUBTITLES && !wantsSubtitles) throw ValidationException(ValidationError.NO_SUBTITLE_SELECTED)
        if (audioSelectors.size != audioLanguages.size) throw ValidationException(ValidationError.BAD_AUDIO_TRACK)
        if (audioSelectors.any { !Choices.isValidSelector(it) }) throw ValidationException(ValidationError.BAD_AUDIO_TRACK)
        val langs = subtitles.map { it.language } + subLangs + listOfNotNull(preferredAudioLang.ifEmpty { null })
        if (langs.any { !Langs.isValidCode(it) }) throw ValidationException(ValidationError.BAD_LANGUAGE)
        if (infoJson.isNotEmpty() && !fileExists(infoJson)) throw ValidationException(ValidationError.INFO_EXPIRED)
    }
}
