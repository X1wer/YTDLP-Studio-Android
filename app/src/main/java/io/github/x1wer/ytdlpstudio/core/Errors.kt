package io.github.x1wer.ytdlpstudio.core

/**
 * A yt-dlp / FFmpeg technikai hibaüzeneteinek besorolása. A felület a típushoz tartozó
 * érthető címet és magyarázatot írja ki a saját nyelvén.
 */
enum class ErrorKind { NONE, RATE_LIMIT, BOT_CHECK, LOGIN, UPDATE }

enum class ErrorType(val retryable: Boolean = true, val kind: ErrorKind = ErrorKind.NONE) {
    UNSUPPORTED_URL(false),
    DRM(false),
    PRIVATE(false),
    UNAVAILABLE(false),
    GEO(false),
    AGE(kind = ErrorKind.LOGIN),
    BOT_CHECK(kind = ErrorKind.BOT_CHECK),
    MEMBERS_ONLY(false),
    UPCOMING,
    RATE_LIMIT(kind = ErrorKind.RATE_LIMIT),
    FORBIDDEN(kind = ErrorKind.UPDATE),
    NOT_FOUND,
    SERVER,
    FORMAT_UNAVAILABLE,
    NO_INTERNET,
    CONNECTION,
    SSL,
    NO_SPACE,
    PERMISSION,
    POSTPROCESS,
    LIVE,
    JS_CHALLENGE(kind = ErrorKind.UPDATE),
    BAD_RESPONSE(kind = ErrorKind.UPDATE),
    EMPTY_PLAYLIST(false),
    NO_OUTPUT,
    SUBTITLES_RATE_LIMITED(kind = ErrorKind.RATE_LIMIT),
    TRANSLATED_UNAVAILABLE(false),
    SUBTITLES_FAILED,
    NO_CUES_IN_CLIP(false),
    ENGINE_UNAVAILABLE(false),
    SAVE_FAILED,
    /** A Drive-fájl nincs a link birtokosaival megosztva, nem tölthető le, vagy már nem létezik. */
    DRIVE_NO_ACCESS,
    DRIVE_QUOTA,
    DRIVE_EMPTY(false),
    UNKNOWN,
    ;

    /** Túl sok kérés / robotellenőrzés: a sor szünetel, majd újrapróbálkozik. */
    val throttled: Boolean get() = kind == ErrorKind.RATE_LIMIT || kind == ErrorKind.BOT_CHECK
}

/** Besorolt hiba: típus + (ismeretlen hibánál) a technikai üzenet első sora. */
data class Explained(val type: ErrorType, val summary: String = "")

object Errors {
    private val RULES: List<Pair<Regex, ErrorType>> = listOf(
        "Unsupported URL" to ErrorType.UNSUPPORTED_URL,
        "DRM|drm protected|This video is DRM" to ErrorType.DRM,
        "Private video|This video is private" to ErrorType.PRIVATE,
        "Video unavailable|This video is unavailable|has been removed|account associated with this video has been terminated" to ErrorType.UNAVAILABLE,
        "not available in your country|geo.?restrict|blocked it in your country" to ErrorType.GEO,
        "Sign in to confirm your age|age.?restricted|inappropriate for some users" to ErrorType.AGE,
        "Sign in to confirm you.?re not a bot|confirm you are not a robot|LOGIN_REQUIRED" to ErrorType.BOT_CHECK,
        "members.?only|Join this channel" to ErrorType.MEMBERS_ONLY,
        "Premieres in|This live event will begin|is_upcoming|will begin in" to ErrorType.UPCOMING,
        "HTTP Error 429|Too Many Requests" to ErrorType.RATE_LIMIT,
        "HTTP Error 403|Forbidden" to ErrorType.FORBIDDEN,
        "HTTP Error 404" to ErrorType.NOT_FOUND,
        "HTTP Error 5\\d\\d" to ErrorType.SERVER,
        "Requested format is not available|No video formats found" to ErrorType.FORMAT_UNAVAILABLE,
        "getaddrinfo failed|Name or service not known|No address associated|Failed to resolve|" +
            "Temporary failure in name resolution|nodename nor servname|Network is unreachable|Errno 101\\b" to ErrorType.NO_INTERNET,
        "timed out|Read timed out|Connection reset|RemoteDisconnected|IncompleteRead|" +
            "ConnectionResetError|Connection aborted|Connection refused|Software caused connection abort" to ErrorType.CONNECTION,
        "CERTIFICATE_VERIFY_FAILED|SSLError|\\[SSL" to ErrorType.SSL,
        "No space left on device|Errno 28|There is not enough space" to ErrorType.NO_SPACE,
        "Permission denied|Errno 13|Access is denied" to ErrorType.PERMISSION,
        "Postprocessing: Conversion failed|Error opening output|Invalid data found" to ErrorType.POSTPROCESS,
        "is_live|live event|live stream" to ErrorType.LIVE,
        "JavaScript runtime|js.?runtime|jsc:|n challenge|nsig|Signature extraction failed" to ErrorType.JS_CHALLENGE,
    ).map { (pattern, type) -> Regex(pattern, RegexOption.IGNORE_CASE) to type }

    private val PREFIX = Regex("""^ERROR:\s*(\[[^]]+]\s*)?([\w-]+:\s*)?""")

    private const val GOT_ERROR = "[download] Got error: "

    /** A yt-dlp vagy az FFmpeg újracsatlakozik (a letöltés közben áll). */
    fun isRetryLine(line: String): Boolean = (line.startsWith(GOT_ERROR) && "Retrying" in line) || "Will reconnect at" in line

    /**
     * A yt-dlp kimenetének hibasora, vagy null. A végső hálózati hibát „ERROR: \r[download] Got error: …
     * Giving up after N retries” alakban írja; a \r miatt ez két sorként érkezik, és az első üres.
     */
    fun errorLine(line: String): String? = when {
        line.startsWith("ERROR:") -> line.takeIf { it.removePrefix("ERROR:").isNotBlank() }
        line.startsWith(GOT_ERROR) && "Giving up" in line -> "ERROR: " + line.removePrefix(GOT_ERROR)
        // Az FFmpeg saját HTTP-hibái (pl. 429) is számítanak a hiba okánál.
        line.startsWith("[http") && "error" in line.lowercase() -> line
        else -> null
    }

    fun explain(technical: String?): Explained {
        val text = technical.orEmpty()
        RULES.firstOrNull { it.first.containsMatchIn(text) }?.let { return Explained(it.second) }
        val first = text.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().replace(PREFIX, "").trim()
        return Explained(ErrorType.UNKNOWN, if (first.length > 300) first.take(300) + "…" else first)
    }

    /** A mentett elemzés linkje lejárt vagy már nem érvényes (friss lekérés szükséges). */
    fun isStaleSource(details: String): Boolean =
        Regex("HTTP Error (403|404|410)|expired|Requested format is not available", RegexOption.IGNORE_CASE).containsMatchIn(details)
}
