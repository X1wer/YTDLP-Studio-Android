package io.github.x1wer.ytdlpstudio.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

enum class Stage { QUEUED, STARTING, DOWNLOADING, PROCESSING, SUBTITLES, FINISHING, DONE }

/** A yt-dlp utófeldolgozó lépései (a felület a saját nyelvén nevezi meg őket). */
enum class PostStep { MERGE, EXTRACT_AUDIO, REMUX, CONVERT, METADATA, THUMBNAIL, SUBTITLES, MOVE, FIXUP, CHAPTERS, OTHER;
    companion object {
        fun of(name: String): PostStep = when {
            name == "Merger" || name == "FFmpegConcat" -> MERGE
            name == "ExtractAudio" -> EXTRACT_AUDIO
            name == "VideoRemuxer" -> REMUX
            name == "VideoConvertor" -> CONVERT
            name == "Metadata" -> METADATA
            name == "EmbedThumbnail" || name == "ThumbnailsConvertor" -> THUMBNAIL
            name == "SubtitlesConvertor" -> SUBTITLES
            name == "MoveFiles" -> MOVE
            name.startsWith("Fixup") -> FIXUP
            name == "ModifyChapters" || name == "SplitChapters" -> CHAPTERS
            else -> OTHER
        }
    }
}

data class Progress(
    val stage: Stage = Stage.QUEUED,
    val step: PostStep? = null,
    /** Több sáv letöltésekor: hányadik sáv / összesen. */
    val stream: Int = 0,
    val streams: Int = 0,
    /** null = határozatlan. */
    val percent: Double? = null,
    val speed: Double? = null,
    val eta: Double? = null,
    val downloaded: Double? = null,
    val total: Double? = null,
    /** Megszakadt a kapcsolat: a letöltés szünetel, és magától újrapróbálkozik. */
    val reconnecting: Boolean = false,
)

/** A yt-dlp sablonos haladássorainak (lásd [Args]) feldolgozása. */
class ProgressTracker {
    /** format_id → [letöltve, teljes] */
    private val streams = linkedMapOf<String, DoubleArray>()

    private fun number(value: String): Double? =
        value.toDoubleOrNull()?.takeIf { !it.isNaN() && !it.isInfinite() && it >= 0 }

    /** `__YTS_REQ__` sor: a kiválasztott formátumok és méreteik (a teljes méret előre ismert). */
    fun onRequested(payload: String) {
        val parts = payload.split("|", limit = 4)
        if (parts.size < 3) return
        fun parse(text: String): JsonArray? =
            if (text == "NA" || text == "null") null else runCatching { Json.parseToJsonElement(text) as? JsonArray }.getOrNull()
        val ids = parse(parts[0]) ?: return
        val sizes = parse(parts[1])
        val approx = parse(parts[2])
        ids.forEachIndexed { i, id ->
            val size = listOfNotNull(sizes, approx).firstNotNullOfOrNull { list ->
                (list.getOrNull(i) as? JsonPrimitive)?.doubleOrNull?.takeIf { it > 0 }
            } ?: 0.0
            streams.getOrPut((id as? JsonPrimitive)?.content ?: return@forEachIndexed) { doubleArrayOf(0.0, size) }
        }
    }

    /** `__YTS_P__` sor → haladás. */
    fun onProgress(payload: String): Progress? {
        val parts = payload.split("|")
        if (parts.size < 7) return null
        val status = parts[0]
        val done = number(parts[1])
        val size = number(parts[2]) ?: number(parts[3])
        val fid = parts[6]
        val entry = streams.getOrPut(fid) { doubleArrayOf(0.0, 0.0) }
        if (done != null) entry[0] = done
        if (size != null && size > 0) entry[1] = size
        if (status == "finished" && entry[1] > 0) entry[0] = entry[1]
        val totals = streams.values.map { it[1] }
        val allKnown = totals.isNotEmpty() && totals.all { it > 0 }
        val percent = when {
            allKnown -> minOf(100.0, 100.0 * streams.values.sumOf { it[0] } / totals.sum())
            entry[1] > 0 -> minOf(100.0, 100.0 * entry[0] / entry[1])
            else -> null
        }
        return Progress(
            stage = Stage.DOWNLOADING,
            stream = streams.keys.indexOf(fid) + 1,
            streams = streams.size,
            percent = percent,
            speed = number(parts[4]),
            eta = number(parts[5]),
            downloaded = streams.values.sumOf { it[0] },
            total = if (allKnown) totals.sum() else null,
        )
    }

    companion object {
        private val FF_TIME = Regex("""time=(-?)(\d+):(\d{2}):(\d{2}(?:\.\d+)?)""")
        private val FF_SPEED = Regex("""speed=\s*([\d.]+)x""")
        private val FF_SIZE = Regex("""size=\s*(\d+)\s*(KiB|kB|MiB|MB)""")

        /** FFmpeg-állapotsor (szakaszletöltésnél) → haladás a szakasz hosszához mérten. */
        fun ffmpegProgress(line: String, clipLength: Double): Progress? {
            val m = FF_TIME.find(line) ?: return null
            val seconds = if (m.groupValues[1].isNotEmpty()) 0.0
            else m.groupValues[2].toInt() * 3600 + m.groupValues[3].toInt() * 60 + m.groupValues[4].toDouble()
            val factor = FF_SPEED.find(line)?.groupValues?.get(1)?.toDoubleOrNull()?.takeIf { it > 0 }
            val size = FF_SIZE.find(line)?.let {
                it.groupValues[1].toDouble() * if (it.groupValues[2] == "KiB" || it.groupValues[2] == "kB") 1024 else 1024 * 1024
            }
            return Progress(
                stage = Stage.DOWNLOADING,
                percent = minOf(100.0, 100 * seconds / clipLength),
                eta = factor?.let { (clipLength - seconds) / it },
                downloaded = size,
            )
        }

        fun isFfmpegStatus(line: String): Boolean {
            val t = line.trimStart()
            return "time=" in line && (t.startsWith("frame=") || t.startsWith("size="))
        }
    }
}
