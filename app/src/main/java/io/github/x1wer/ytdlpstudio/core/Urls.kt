package io.github.x1wer.ytdlpstudio.core

import java.net.URI

/** Linkek ellenőrzése és kiemelése megosztott szövegből. */
object Urls {
    private val URL_IN_TEXT = Regex("""https?://[^\s<>"']+""")
    private val BARE_YOUTUBE = Regex("""(www\.|m\.)?(youtube\.com|youtu\.be)/\S+""")

    /** Ellenőrzi a linket; hibánál [ValidationException]-t dob. */
    fun validate(url: String): String {
        val value = url.trim()
        if (value.length > 4096) throw ValidationException(ValidationError.URL_TOO_LONG)
        if (value.any { it == '\n' || it == '\r' || it == '\t' || it == '\u0000' || it == ' ' }) {
            throw ValidationException(ValidationError.URL_WHITESPACE)
        }
        val uri = try {
            URI(value)
        } catch (_: Exception) {
            throw ValidationException(ValidationError.URL_INVALID)
        }
        val scheme = uri.scheme?.lowercase()
        if ((scheme != "https" && scheme != "http") || uri.host.isNullOrEmpty()) {
            throw ValidationException(ValidationError.URL_INVALID)
        }
        if (uri.rawUserInfo != null) throw ValidationException(ValidationError.URL_CREDENTIALS)
        return value
    }

    fun isValid(url: String): Boolean = runCatching { validate(url) }.isSuccess

    /** Megosztott vagy beillesztett szövegből az első link (pl. „Nézd meg: https://…”). */
    fun extract(text: String?): String {
        val value = text?.trim().orEmpty()
        URL_IN_TEXT.find(value)?.let { return it.value.trimEnd(')', '.', ',', ';', ']') }
        if (BARE_YOUTUBE.matches(value)) return "https://$value"
        return value
    }

    /** (videóazonosító van benne, lista-azonosító van benne) YouTube-linkeknél. */
    fun youtubeContext(url: String): Pair<Boolean, Boolean> {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false to false
        val host = uri.host?.lowercase() ?: return false to false
        if (!(host.endsWith("youtube.com") || host == "youtu.be")) return false to false
        val query = parseQuery(uri.rawQuery)
        val path = uri.path.orEmpty()
        val hasVideo = "v" in query || host == "youtu.be" || "/shorts/" in path || "/live/" in path
        return hasVideo to ("list" in query)
    }

    /** YouTube-link (a YouTube korlátozása csak ezeket érinti). */
    fun isYoutube(url: String): Boolean {
        val host = runCatching { URI(url).host?.lowercase() }.getOrNull() ?: return false
        return host == "youtu.be" || host.endsWith("youtube.com") || host.endsWith("youtube-nocookie.com")
    }

    /** A korlátozás egysége: „youtube” a YouTube minden címére, egyébként a gépnév. */
    fun siteKey(url: String): String {
        if (isYoutube(url)) return "youtube"
        return runCatching { URI(url).host?.lowercase()?.removePrefix("www.") }.getOrNull().orEmpty()
    }

    fun parseQuery(raw: String?): Map<String, String> {
        if (raw.isNullOrEmpty()) return emptyMap()
        return raw.split('&').mapNotNull { part ->
            if (part.isEmpty()) return@mapNotNull null
            val key = part.substringBefore('=')
            val value = part.substringAfter('=', "")
            runCatching {
                java.net.URLDecoder.decode(key, "UTF-8") to java.net.URLDecoder.decode(value, "UTF-8")
            }.getOrNull()
        }.toMap()
    }

    fun queryOf(url: String): Map<String, String> =
        parseQuery(runCatching { URI(url).rawQuery }.getOrNull())
}
