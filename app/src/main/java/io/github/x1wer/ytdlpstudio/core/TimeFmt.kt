package io.github.x1wer.ytdlpstudio.core

import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Időpontok és méretek formázása, illetve beolvasása. */
object TimeFmt {
    /** ÓÓ:PP:MM(.mmm), PP:MM vagy másodperc. Üres érték = nincs megadva (null). */
    fun parse(text: String?): Double? {
        val value = text.orEmpty().trim().replace(',', '.')
        if (value.isEmpty()) return null
        val parts = value.split(':')
        if (parts.size !in 1..3) throw ValidationException(ValidationError.TIME_FORMAT)
        val nums = parts.map {
            it.toDoubleOrNull()?.takeIf { n -> !n.isNaN() && !n.isInfinite() }
                ?: throw ValidationException(ValidationError.TIME_CHARS)
        }
        if (nums.any { it < 0 || it > 1e7 }) throw ValidationException(ValidationError.TIME_NEGATIVE)
        if (nums.size > 1 && nums.drop(1).any { it >= 60 }) throw ValidationException(ValidationError.TIME_RANGE)
        return nums.reversed().withIndex().sumOf { (i, n) -> n * Math.pow(60.0, i.toDouble()) }
    }

    /** 00:01:02 vagy 00:01:02.5 (ezredmásodperc csak ha van). */
    fun format(seconds: Double?): String {
        if (seconds == null) return ""
        val total = max(0.0, seconds)
        var whole = total.toLong()
        var frac = ((total - whole) * 1000).roundToInt()
        if (frac >= 1000) {
            whole += 1
            frac = 0
        }
        var text = "%02d:%02d:%02d".format(Locale.ROOT, whole / 3600, whole / 60 % 60, whole % 60)
        if (frac > 0) text += ".%03d".format(Locale.ROOT, frac).trimEnd('0')
        return text
    }

    /** Rövid hossz: 3:07 vagy 1:02:03; null, ha ismeretlen. */
    fun duration(seconds: Double?): String? {
        if (seconds == null || seconds <= 0) return null
        val whole = seconds.roundToLong()
        val h = whole / 3600
        val m = whole % 3600 / 60
        val s = whole % 60
        return if (h > 0) "%d:%02d:%02d".format(Locale.ROOT, h, m, s) else "%d:%02d".format(Locale.ROOT, m, s)
    }

    /** 1,5 MB (magyar) / 1.5 MB (angol); „–”, ha ismeretlen. */
    fun size(bytes: Double?, locale: Locale): String {
        if (bytes == null || bytes <= 0) return "–"
        var num: Double = bytes
        for (unit in listOf("B", "KB", "MB", "GB")) {
            if (num < 1024 || unit == "GB") {
                return if (unit == "B" || unit == "KB") "%.0f %s".format(locale, num, unit)
                else "%.1f %s".format(locale, num, unit)
            }
            num /= 1024
        }
        return "–"
    }

    /** Sebesség: 2,4 MB/s. */
    fun speed(bytesPerSecond: Double?, locale: Locale): String? {
        if (bytesPerSecond == null || bytesPerSecond <= 0) return null
        return size(bytesPerSecond, locale) + "/s"
    }

    /** A vágott fájl nevébe kerülő időbélyeg: 00.01.30 (kettőspont nélkül, minden rendszeren érvényes). */
    fun fileStamp(seconds: Double): String = format(seconds).replace('.', ',').replace(':', '.')
}
