package io.github.x1wer.ytdlpstudio.core

import java.util.Locale

/**
 * Nyelvkódok (pl. `hu`, `en-US`, `zh-Hans`, `es-419`, `en-orig`) megnevezése a felület
 * nyelvén. A nevek a rendszer nyelvi adataiból jönnek, így minden nyelvre helyesek.
 */
object Langs {
    private val CODE = Regex("^[A-Za-z0-9][A-Za-z0-9_-]{0,31}$")
    private val ALIASES = mapOf("iw" to "he", "in" to "id", "ji" to "yi", "jw" to "jv", "mo" to "ro")

    fun isValidCode(code: String?): Boolean = !code.isNullOrEmpty() && CODE.matches(code)

    fun baseCode(code: String?): String = code.orEmpty().replace('_', '-').substringBefore('-').lowercase()

    fun isOriginalVariant(code: String): Boolean = code.lowercase().endsWith("-orig")

    /** Nagybetűvel kezdődő név, pl. `en-US` → „Angol (Egyesült Államok)” / „English (United States)”. */
    fun name(code: String?, display: Locale, fallback: String = ""): String {
        val raw = code.orEmpty()
        if (raw.isEmpty() || raw.lowercase() in setOf("und", "none", "default")) return fallback.ifEmpty { raw }
        val tag = raw.replace('_', '-').removeSuffix("-orig").removeSuffix("-ORIG")
        val parts = tag.split('-')
        val base = parts[0].lowercase().let { ALIASES[it] ?: it }
        val locale = Locale.forLanguageTag((listOf(base) + parts.drop(1)).joinToString("-"))
        if (locale.language.isEmpty()) return fallback.ifEmpty { raw }
        val name = locale.getDisplayName(display)
        val languageOnly = locale.getDisplayLanguage(display)
        // Ismeretlen nyelvnél a rendszer magát a kódot adja vissza: ilyenkor a YouTube-tól kapott név jobb.
        if (languageOnly.isEmpty() || languageOnly.equals(base, ignoreCase = true)) return fallback.ifEmpty { raw }
        return name.replaceFirstChar { it.titlecase(display) }
    }

    /** Mondat belsejébe: magyarul kisbetűvel („angol”), angolul nagybetűvel („English”). */
    fun inSentence(code: String?, display: Locale): String {
        val value = name(code, display)
        return if (display.language == "hu") value.lowercase(display) else value
    }

    /** ISO 639-2 kód a konténer nyelvi metaadatához (pl. `hu` → `hun`). */
    fun iso639_2(code: String?): String? {
        val base = baseCode(code).let { ALIASES[it] ?: it }
        if (base.length == 3 && base.all { it.isLetter() }) return base
        return runCatching { Locale.forLanguageTag(base).isO3Language }.getOrNull()?.takeIf { it.length == 3 }
    }

    fun matchesPreference(code: String, preferred: List<String>): Boolean =
        preferred.any { baseCode(it) == baseCode(code) }

    /** „hu, en” → [hu, en] (érvénytelen elemek nélkül). */
    fun parseList(text: String?): List<String> =
        text.orEmpty().split(',', ';', ' ').map { it.trim() }.filter { isValidCode(it) }.distinct()
}
