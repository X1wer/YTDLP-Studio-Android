package io.github.x1wer.ytdlpstudio.core

import java.io.File
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/** SRT és WebVTT feliratok vágása és időeltolása a letöltött szakaszhoz. */
object SubtitleTrim {
    private val STAMP = Regex("""(?:(\d+):)?(\d{1,2}):(\d{2})[,.](\d{1,3})""")
    private val TIMELINE = Regex(
        """(?<first>(?:\d+:)?\d{1,2}:\d{2}[,.]\d{1,3})\s*-->\s*(?<last>(?:\d+:)?\d{1,2}:\d{2}[,.]\d{1,3})(?<flags>.*)""",
    )
    private val INLINE_STAMP = Regex("""<(\d+:\d{2}:\d{2}\.\d{3})>""")

    fun stampToMs(value: String): Long {
        val m = STAMP.matchEntire(value.trim()) ?: throw IllegalArgumentException("bad subtitle time: $value")
        val (hours, mins, secs, millis) = m.destructured
        val ms = (millis + "00").take(3).toLong()
        return ((hours.ifEmpty { "0" }.toLong() * 3600 + mins.toLong() * 60 + secs.toLong()) * 1000) + ms
    }

    fun msToStamp(ms: Long, vtt: Boolean): String {
        val v = max(0L, ms)
        return "%02d:%02d:%02d%s%03d".format(
            Locale.ROOT, v / 3_600_000, v % 3_600_000 / 60_000, v % 60_000 / 1000, if (vtt) "." else ",", v % 1000,
        )
    }

    /**
     * A [start, end] szakaszba eső feliratokat tartja meg, és az időket átírja (t − start + offset).
     * Az `offset` azt kompenzálja, ha a gyors (kulcskocka-alapú) vágás miatt a videó a kért kezdőpont
     * előtt kezdődik. A többsoros szöveg és a VTT-fejléc (STYLE/REGION/NOTE) megmarad.
     */
    fun trimText(content: String, start: Double = 0.0, end: Double? = null, vtt: Boolean = false, offset: Double = 0.0): String {
        val text = content.removePrefix("﻿").replace("\r\n", "\n").replace("\r", "\n")
        val blocks = text.trim().split(Regex("\n[ \t]*\n"))
        val startMs = (start * 1000).roundToLong()
        val endMs = end?.let { (it * 1000).roundToLong() }
        val shift = (offset * 1000).roundToLong() - startMs
        val output = mutableListOf<String>()
        var count = 0
        var headerDone = false
        var cuesStarted = false
        for (block in blocks) {
            val lines = block.split("\n")
            val idx = lines.indexOfFirst { TIMELINE.matches(it.trim()) }
            if (idx < 0) {
                // A fejléc és az első felirat előtti STYLE/REGION/NOTE blokkok megmaradnak.
                if (vtt && !cuesStarted) {
                    val first = lines[0].trim()
                    if (first.startsWith("WEBVTT")) {
                        output += block
                        headerDone = true
                    } else if (first.startsWith("STYLE") || first.startsWith("REGION") || first.startsWith("NOTE")) {
                        output += block
                    }
                }
                continue
            }
            if (vtt && !headerDone) {
                output.add(0, "WEBVTT")
                headerDone = true
            }
            cuesStarted = true
            val match = TIMELINE.matchEntire(lines[idx].trim())!!
            val first = stampToMs(match.groups["first"]!!.value)
            val last = stampToMs(match.groups["last"]!!.value)
            val clipStart = max(first, startMs)
            val clipEnd = if (endMs != null) min(last, endMs) else last
            if (clipEnd <= clipStart) continue
            count++
            val flags = if (vtt) match.groups["flags"]?.value.orEmpty() else ""
            val stampLine = "${msToStamp(clipStart + shift, vtt)} --> ${msToStamp(clipEnd + shift, vtt)}$flags"
            var body = lines.drop(idx + 1)
            if (vtt) {
                body = body.map { line ->
                    INLINE_STAMP.replace(line) { m -> "<" + msToStamp(stampToMs(m.groupValues[1]) + shift, true) + ">" }
                }
                output += (lines.take(idx) + stampLine + body).joinToString("\n")
            } else {
                output += (listOf(count.toString(), stampLine) + body).joinToString("\n")
            }
        }
        if (vtt && !headerDone) output.add(0, "WEBVTT")
        if (count == 0) return if (vtt) "WEBVTT\n" else ""
        return output.joinToString("\n\n") + "\n"
    }

    /** Atomikusan átírja a feliratfájlt; visszaadja a megmaradt feliratok számát. */
    fun trimFile(file: File, start: Double, end: Double?, offset: Double = 0.0): Int {
        val ext = file.extension.lowercase()
        require(ext == "srt" || ext == "vtt") { "only SRT and WebVTT can be retimed" }
        val text = String(file.readBytes(), Charsets.UTF_8).replace("\r\r\n", "\n")
        val trimmed = trimText(text, start, end, ext == "vtt", offset)
        val tmp = File(file.path + ".tmp")
        tmp.writeText(trimmed, Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
        return trimmed.lineSequence().count { TIMELINE.matches(it.trim()) }
    }
}
