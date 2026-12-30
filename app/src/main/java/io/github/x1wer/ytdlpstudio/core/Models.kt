package io.github.x1wer.ytdlpstudio.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

// --------------------------------------------------------------------------- //
// JSON-segédek (a yt-dlp kimenete: bármelyik mező hiányozhat vagy null lehet)
// --------------------------------------------------------------------------- //

internal fun JsonObject.str(key: String): String {
    val value = this[key]
    return if (value is JsonPrimitive && value !is JsonNull) value.content else ""
}

internal fun JsonObject.num(key: String): Double? {
    val value = this[key] as? JsonPrimitive ?: return null
    if (value is JsonNull) return null
    return value.doubleOrNull?.takeIf { !it.isNaN() && !it.isInfinite() }
}

internal fun JsonObject.bool(key: String): Boolean {
    val value = this[key] as? JsonPrimitive ?: return false
    return value.booleanOrNull ?: false
}

internal fun JsonObject.isNull(key: String): Boolean = this[key] == null || this[key] is JsonNull

internal fun JsonObject.objects(key: String): List<JsonObject> =
    (this[key] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()

internal fun JsonElement?.asObject(): JsonObject? = this as? JsonObject

// --------------------------------------------------------------------------- //
// Modellek
// --------------------------------------------------------------------------- //

/** Hangsáv-típus; az „AI-szinkron” csak akkor, ha a YouTube így jelöli. */
enum class AudioKind { ORIGINAL, DEFAULT, DUBBED, DUBBED_AUTO, DESCRIPTIVE }

data class AudioTrack(
    val key: String,
    val language: String,
    val kind: AudioKind,
    val selector: String,
    val note: String = "",
    val abr: Double = 0.0,
    val codecs: List<String> = emptyList(),
)

enum class SubKind { MANUAL, AUTO, TRANSLATED }

data class Subtitle(
    val language: String,
    val kind: SubKind,
    val name: String = "",
    /** Fordításnál a forrásnyelv. */
    val source: String = "",
) {
    /** A yt-dlp csoport: kézi (subtitles) vagy automatikus (automatic_captions). */
    val manualGroup: Boolean get() = kind == SubKind.MANUAL
    val key: String get() = (if (manualGroup) "manual:" else "auto:") + language
}

data class Chapter(val start: Double, val end: Double, val title: String)

data class Format(
    val formatId: String,
    val ext: String,
    val vcodec: String,
    val acodec: String,
    val height: Double?,
    val fps: Double?,
    val tbr: Double?,
    val abr: Double?,
    val filesize: Double?,
    val language: String,
    val languagePreference: Double?,
    val note: String,
    val protocol: String,
) {
    val isVideo: Boolean get() = vcodec != "none" && vcodec != "unknown"
    val isAudioOnly: Boolean get() = vcodec == "none" && acodec != "none" && acodec != "unknown"
}

data class VideoInfo(
    val url: String,
    val title: String,
    val duration: Double?,
    val uploader: String,
    val thumbnail: String,
    val videoId: String,
    val extractor: String = "",
    val webpageUrl: String = "",
    val isLive: Boolean = false,
    val hasDrm: Boolean = false,
    val audioTracks: List<AudioTrack> = emptyList(),
    val subtitles: List<Subtitle> = emptyList(),
    val heights: List<Int> = emptyList(),
    val fpsByHeight: Map<Int, Double> = emptyMap(),
    val chapters: List<Chapter> = emptyList(),
    val formats: List<Format> = emptyList(),
    /** Videó egy lejátszási lista részeként (watch?v=…&list=…). */
    val playlistHint: Boolean = false,
    /** Az elemzés mentett JSON-ja (a letöltés újrahasznosítja) és a benne lévő linkek lejárata. */
    val infoJson: String = "",
    val infoExpires: Long = 0,
) {
    val isDrive: Boolean get() = Drive.parse(url) != null
    val isYoutube: Boolean get() = extractor.lowercase().startsWith("youtube")
    val multiLanguageAudio: Boolean get() = audioTracks.count { it.language.isNotEmpty() } > 1

    fun qualityLabel(height: Int): String {
        val names = mapOf(4320 to "8K", 2160 to "4K", 1440 to "QHD", 1080 to "Full HD", 720 to "HD")
        var text = "${height}p"
        val fps = fpsByHeight[height] ?: 0.0
        if (fps > 31) text += "%.0f".format(java.util.Locale.ROOT, fps)
        names[height]?.let { text += " ($it)" }
        return text
    }

    companion object {
        fun fromJson(raw: JsonObject, url: String): VideoInfo {
            var rawFormats = raw.objects("formats").filter { it.str("format_id").isNotEmpty() }
            if (rawFormats.isEmpty() && raw.str("url").isNotEmpty()) rawFormats = listOf(raw)
            val formats = mutableListOf<Format>()
            val heights = sortedSetOf<Int>(reverseOrder())
            val fpsByHeight = mutableMapOf<Int, Double>()
            for (f in rawFormats) {
                // A yt-dlp a hiányzó kodeket null-lal jelzi (ismeretlen), a "none" = nincs ilyen sáv.
                val vcodec = if (f.isNull("vcodec")) "unknown" else f.str("vcodec")
                val acodec = if (f.isNull("acodec")) "unknown" else f.str("acodec")
                if (f.str("ext") == "mhtml" || "storyboard" in f.str("format_note")) continue
                val item = Format(
                    formatId = f.str("format_id"), ext = f.str("ext"), vcodec = vcodec, acodec = acodec,
                    height = f.num("height"), fps = f.num("fps"), tbr = f.num("tbr"), abr = f.num("abr"),
                    filesize = f.num("filesize") ?: f.num("filesize_approx"),
                    language = f.str("language"), languagePreference = f.num("language_preference"),
                    note = f.str("format_note"), protocol = f.str("protocol"),
                )
                formats += item
                val h = item.height?.toInt()
                if (vcodec != "none" && h != null && h > 0) {
                    heights += h
                    fpsByHeight[h] = maxOf(fpsByHeight[h] ?: 0.0, item.fps ?: 0.0)
                }
            }
            val chapters = raw.objects("chapters").mapNotNull { ch ->
                val start = ch.num("start_time") ?: return@mapNotNull null
                val end = ch.num("end_time") ?: return@mapNotNull null
                Chapter(start, end, ch.str("title"))
            }
            val liveStatus = raw.str("live_status")
            val (hasVideo, hasList) = Urls.youtubeContext(url)
            return VideoInfo(
                url = url,
                title = raw.str("title").ifEmpty { raw.str("fulltitle") },
                duration = raw.num("duration"),
                uploader = raw.str("uploader").ifEmpty { raw.str("channel") }.ifEmpty { raw.str("creator") },
                thumbnail = raw.str("thumbnail"),
                videoId = raw.str("id"),
                extractor = raw.str("extractor_key").ifEmpty { raw.str("extractor") },
                webpageUrl = raw.str("webpage_url").ifEmpty { url },
                isLive = raw.bool("is_live") || liveStatus == "is_live" || liveStatus == "is_upcoming",
                hasDrm = raw.bool("_has_drm") || rawFormats.any { it.bool("has_drm") },
                audioTracks = audioTracks(formats),
                subtitles = subtitles(raw),
                heights = heights.toList(),
                fpsByHeight = fpsByHeight,
                chapters = chapters,
                formats = formats,
                playlistHint = hasVideo && hasList,
            )
        }

        internal fun audioKind(note: String, preference: Double?, multi: Boolean): AudioKind {
            val low = note.lowercase()
            return when {
                "descriptive" in low || "audio description" in low -> AudioKind.DESCRIPTIVE
                "dubbed-auto" in low || "auto-dubbed" in low || "ai-dubbed" in low || "(ai)" in low -> AudioKind.DUBBED_AUTO
                "original" in low || (multi && preference != null && preference >= 10) -> AudioKind.ORIGINAL
                "dubbed" in low -> AudioKind.DUBBED
                multi -> AudioKind.DUBBED
                else -> AudioKind.DEFAULT
            }
        }

        private fun cleanNote(note: String): String {
            val noise = setOf("low", "medium", "high", "ultralow", "drc", "default", "")
            return note.split(',').map { it.trim() }.filter { it.lowercase() !in noise }.joinToString(", ")
        }

        /** Hangsávok nyelv (és változat) szerint csoportosítva, választó-szűrővel. */
        fun audioTracks(formats: List<Format>): List<AudioTrack> {
            val audio = formats.filter { it.isAudioOnly }
            if (audio.isEmpty()) return emptyList()
            val multi = audio.map { it.language }.filter { it.isNotEmpty() }.toSet().size > 1
            val groups = linkedMapOf<Pair<String, AudioKind>, MutableList<Format>>()
            for (f in audio) {
                val kind = if (f.language.isEmpty()) AudioKind.DEFAULT else audioKind(f.note, f.languagePreference, multi)
                groups.getOrPut(f.language to kind) { mutableListOf() } += f
            }
            val tracks = mutableListOf<AudioTrack>()
            for ((key, items) in groups) {
                val (language, kind) = key
                if (language.isNotEmpty() && !Langs.isValidCode(language)) continue
                val sameLangKinds = groups.keys.filter { it.first == language }.map { it.second }.toSet()
                var selector = if (language.isNotEmpty()) "ba[language=$language]" else "ba"
                if (language.isNotEmpty() && sameLangKinds.size > 1) {
                    selector += if (kind == AudioKind.DESCRIPTIVE) "[format_note*=descriptive]" else "[format_note!*=descriptive]"
                }
                val best = items.maxWith(compareBy<Format>({ "drc" !in it.formatId.lowercase() }, { it.abr ?: it.tbr ?: 0.0 }))
                val codecs = items.map { codecName(it.acodec) }.toSortedSet().toList()
                tracks += AudioTrack(
                    key = "${language.ifEmpty { "default" }}|${kind.name}", language = language, kind = kind,
                    selector = selector, note = cleanNote(best.note), abr = best.abr ?: best.tbr ?: 0.0, codecs = codecs,
                )
            }
            val order = listOf(AudioKind.ORIGINAL, AudioKind.DEFAULT, AudioKind.DUBBED, AudioKind.DUBBED_AUTO, AudioKind.DESCRIPTIVE)
            return tracks.sortedWith(compareBy({ order.indexOf(it.kind) }, { it.language }))
        }

        fun codecName(codec: String): String {
            val c = codec.lowercase()
            val names = listOf(
                "mp4a" to "AAC", "opus" to "Opus", "vorbis" to "Vorbis", "ec-3" to "E-AC-3", "ac-3" to "AC-3",
                "mp3" to "MP3", "flac" to "FLAC", "avc" to "H.264", "vp09" to "VP9", "vp9" to "VP9",
                "av01" to "AV1", "hev" to "H.265", "hvc" to "H.265",
            )
            return names.firstOrNull { c.startsWith(it.first) }?.second ?: c.substringBefore('.').uppercase()
        }

        fun subtitles(raw: JsonObject): List<Subtitle> {
            val result = mutableListOf<Subtitle>()
            val manualLangs = mutableSetOf<String>()
            (raw["subtitles"] as? JsonObject)?.forEach { (code, value) ->
                val options = (value as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
                if (code == "live_chat" || options.isEmpty() || !Langs.isValidCode(code)) return@forEach
                val name = options.firstNotNullOfOrNull { it.str("name").ifEmpty { null } }.orEmpty()
                result += Subtitle(code, SubKind.MANUAL, name)
                manualLangs += code
            }
            (raw["automatic_captions"] as? JsonObject)?.forEach { (code, value) ->
                val options = (value as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
                if (options.isEmpty() || !Langs.isValidCode(code)) return@forEach
                val name = options.firstNotNullOfOrNull { it.str("name").ifEmpty { null } }.orEmpty()
                var kind: SubKind? = null
                var source = ""
                for (option in options) {
                    val query = Urls.queryOf(option.str("url"))
                    if ("tlang" in query) {
                        kind = SubKind.TRANSLATED
                        source = query["lang"].orEmpty()
                        break
                    }
                    if (query["kind"] == "asr") kind = SubKind.AUTO
                }
                if (kind == null) {
                    // Csak a kézi felirat tükre: nem önálló választható elem.
                    if (code in manualLangs) return@forEach
                    kind = SubKind.AUTO
                }
                result += Subtitle(code, kind, name, source)
            }
            return result
        }

        /** Előre a kedvelt nyelvek, azon belül eredeti → automatikus → fordítás. */
        fun sortSubtitles(subs: List<Subtitle>, preferred: List<String>, label: (Subtitle) -> String): List<Subtitle> =
            subs.sortedWith(
                compareBy<Subtitle>(
                    { !Langs.matchesPreference(it.language, preferred) },
                    { s -> preferred.indexOfFirst { Langs.baseCode(it) == Langs.baseCode(s.language) }.let { if (it < 0) 99 else it } },
                    { it.kind.ordinal },
                    { label(it) },
                ),
            )
    }
}

data class PlaylistEntry(
    val index: Int,
    val videoId: String,
    val url: String,
    val title: String,
    val duration: Double?,
    val uploader: String = "",
    val available: Boolean = true,
    /** Drive-almappa: nem letölthető elem, hanem megnyitható. */
    val folder: Boolean = false,
)

data class PlaylistInfo(
    val url: String,
    val title: String,
    val uploader: String,
    val entries: List<PlaylistEntry>,
    /** Google Drive-mappa (nem lejátszási lista). */
    val drive: Boolean = false,
) {
    companion object {
        private val UNAVAILABLE_TITLES = setOf("[Private video]", "[Deleted video]", "[Unavailable video]")

        fun fromJson(raw: JsonObject, url: String): PlaylistInfo {
            val entries = raw.objects("entries").mapIndexed { i, e ->
                var link = e.str("url").ifEmpty { e.str("webpage_url") }
                val id = e.str("id")
                if (!link.startsWith("http") && id.isNotEmpty() && e.str("ie_key").lowercase().startsWith("youtube")) {
                    link = "https://www.youtube.com/watch?v=$id"
                }
                val title = e.str("title").ifEmpty { id }
                var unavailable = title in UNAVAILABLE_TITLES ||
                    e.str("availability") in setOf("private", "needs_auth", "subscriber_only")
                if (!Urls.isValid(link)) {
                    unavailable = true
                    link = ""
                }
                PlaylistEntry(
                    index = e.num("playlist_index")?.toInt() ?: (i + 1), videoId = id, url = link, title = title,
                    duration = e.num("duration"), uploader = e.str("uploader").ifEmpty { e.str("channel") },
                    available = !unavailable,
                )
            }
            return PlaylistInfo(url, raw.str("title"), raw.str("uploader").ifEmpty { raw.str("channel") }, entries)
        }
    }
}
