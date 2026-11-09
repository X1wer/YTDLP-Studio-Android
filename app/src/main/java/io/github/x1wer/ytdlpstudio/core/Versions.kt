package io.github.x1wer.ytdlpstudio.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** yt-dlp verziók (dátum alapúak, pl. 2025.11.12 vagy 2025.11.12.232345) és ellenőrzőösszegek. */
object Versions {
    private fun parts(version: String): List<Long> =
        Regex("""\d+""").findAll(version).map { it.value.toLongOrNull() ?: 0 }.toList()

    fun isNewer(candidate: String, current: String?): Boolean {
        if (current.isNullOrBlank()) return true
        val a = parts(candidate)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** A verzió kora napokban (null, ha nem dátum alapú). */
    fun ageDays(version: String?, today: LocalDate = LocalDate.now()): Long? {
        val p = parts(version.orEmpty())
        if (p.size < 3 || p[0] < 2000) return null
        val date = runCatching { LocalDate.of(p[0].toInt(), p[1].toInt(), p[2].toInt()) }.getOrNull() ?: return null
        return ChronoUnit.DAYS.between(date, today)
    }

    /** SHA2-256SUMS fájlból az adott névhez tartozó kivonat (kisbetűsen). */
    fun checksumFor(sums: String, name: String): String? = sums.lineSequence()
        .map { it.trim().split(Regex("\\s+"), limit = 2) }
        .firstOrNull { it.size == 2 && it[1].removePrefix("*") == name && Regex("[0-9a-fA-F]{64}").matches(it[0]) }
        ?.get(0)?.lowercase()

    /** A GitHub-eszköz „digest” mezője („sha256:…”) → kivonat. */
    fun digest(value: String?): String? =
        value?.takeIf { Regex("sha256:[0-9a-fA-F]{64}").matches(it) }?.substring(7)?.lowercase()
}
