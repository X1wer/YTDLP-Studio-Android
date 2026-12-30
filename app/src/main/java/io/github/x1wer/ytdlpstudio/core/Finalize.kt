package io.github.x1wer.ytdlpstudio.core

/**
 * A kész fájlok csoportosítása és ütközésmentes elnevezése. A videó és a hozzá tartozó
 * feliratfájlok egységesen kapnak „(2)”, „(3)” … utótagot, így a lejátszók továbbra is
 * automatikusan felismerik a feliratokat.
 */
object Finalize {
    data class Group(val base: String, val members: List<String>)

    private fun stem(name: String): String = name.substringBeforeLast('.', name)
    private fun ext(name: String): String = if ('.' in name) name.substringAfterLast('.') else ""

    /** A feliratfájl nyelvkódja (pl. „Cím [id].hu.srt” → „hu”). */
    fun languageOf(name: String, langs: List<String>): String {
        val s = stem(name)
        langs.sortedByDescending { it.length }.firstOrNull { s.endsWith(".$it") }?.let { return it }
        return if ('.' in s) s.substringAfterLast('.') else ""
    }

    fun groups(media: List<String>, subs: List<String>, langs: List<String>): List<Group> {
        val groups = mutableListOf<Pair<String, MutableList<String>>>()
        val used = mutableSetOf<String>()
        for (path in media) {
            val base = stem(path)
            val members = mutableListOf(path)
            subs.filter { it.startsWith("$base.") && it !in used }.forEach { members += it }
            used += members
            groups += base to members
        }
        for (sub in subs) {
            if (sub in used) continue
            val lang = languageOf(sub, langs)
            val s = stem(sub)
            var base = if (lang.isNotEmpty() && s.endsWith(".$lang")) s.dropLast(lang.length + 1) else s
            base = base.removeSuffix(".auto")
            val existing = groups.firstOrNull { it.first == base }
            if (existing != null) existing.second += sub else groups += base to mutableListOf(sub)
            used += sub
        }
        return groups.map { Group(it.first, it.second) }
    }

    /** Az első olyan alapnév („Cím”, „Cím (2)” …), amelynél egyik tag sem ütközik. */
    fun freeNames(group: Group, exists: (String) -> Boolean): List<Pair<String, String>> {
        var n = 1
        while (true) {
            val base = if (n == 1) group.base else "${group.base} ($n)"
            val targets = group.members.map { it to base + it.substring(group.base.length) }
            if (targets.none { exists(it.second) } || n > 999) return targets
            n++
        }
    }

    const val UNKNOWN_MIME = "application/octet-stream"

    private val MIME = mapOf(
        "mp4" to "video/mp4", "m4v" to "video/mp4", "mkv" to "video/x-matroska", "webm" to "video/webm",
        "mov" to "video/quicktime", "mp3" to "audio/mpeg", "m4a" to "audio/mp4", "aac" to "audio/aac",
        "opus" to "audio/ogg", "ogg" to "audio/ogg", "flac" to "audio/flac", "wav" to "audio/x-wav",
        "srt" to "application/x-subrip", "vtt" to "text/vtt", "jpg" to "image/jpeg",
    )

    fun mimeOf(name: String): String = MIME[ext(name).lowercase()] ?: UNKNOWN_MIME

    /** Mappanév lejátszási listához (minden rendszeren érvényes). */
    fun safeFolder(name: String, fallback: String, limit: Int = 120): String {
        val reserved = setOf("CON", "PRN", "AUX", "NUL") + (1..9).flatMap { listOf("COM$it", "LPT$it") }
        var value = name.replace(Regex("""[<>:"/\\|?*\x00-\x1f]"""), "_").trim().trimEnd('.', ' ')
        value = value.replace(Regex("""\s+"""), " ").take(limit).trimEnd('.', ' ')
        if (value.isEmpty()) return fallback
        if (value.uppercase().substringBefore('.') in reserved) value += "_"
        return value
    }
}
