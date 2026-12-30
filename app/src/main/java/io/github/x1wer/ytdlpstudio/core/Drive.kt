package io.github.x1wer.ytdlpstudio.core

import java.net.URI
import java.net.URLDecoder
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/** Mire mutat egy Google Drive-link. Az OPEN típusú („open?id=”) link célját előbb le kell kérdezni. */
enum class DriveKind(val exports: List<String> = emptyList()) {
    FILE,
    DOCUMENT(listOf("docx", "pdf")),
    SPREADSHEET(listOf("xlsx", "pdf")),
    PRESENTATION(listOf("pptx", "pdf")),
    FOLDER,
    OPEN,
}

data class DriveLink(
    val kind: DriveKind,
    val id: String,
    /** Régebbi megosztásoknál a link része; nélküle a Drive elutasítja a kérést. */
    val resourceKey: String = "",
    /** Feltöltött Office-fájl, amelyet a Drive a saját szerkesztőjében nyit meg: az eredeti is letölthető. */
    val office: Boolean = false,
)

/** Egy letölthető Drive-fájl a letöltés előtt (név, méret, típus). */
data class DriveFileInfo(
    val url: String,
    val name: String,
    val kind: DriveKind,
    /** null = a Drive nem közli előre (Google-dokumentumok). */
    val size: Long?,
    val mime: String,
) {
    /** A mentett fájl neve: dokumentumnál a kiterjesztés a választott formátumtól függ. */
    fun nameFor(format: String): String =
        if (format.isEmpty() || kind.exports.isEmpty()) name
        else kind.exports.fold(name) { n, ext -> n.removeSuffix(".$ext") } + ".$format"
}

/**
 * Google Drive-linkek felismerése és a Drive válaszainak értelmezése. Csak a link birtokosaival
 * nyilvánosan megosztott fájlokhoz való: bejelentkezést nem kezel, és a megosztási korlátozásokat
 * nem kerüli meg. Hálózatot nem használ (lásd `engine/DriveClient`).
 */
object Drive {
    private const val ID = "[A-Za-z0-9_-]{20,}"
    private const val PREFIX = """(?:/a/[^/]+)?"""
    private const val USER = """(?:u/\d+/)?"""
    private val FILE_PATH = Regex("""$PREFIX/file/${USER}d/($ID)(?:/.*)?""")
    private val DOC_PATH = Regex("""$PREFIX/(document|spreadsheets|presentation)/${USER}d/($ID)(?:/.*)?""")
    private val FOLDER_PATH = Regex("""$PREFIX/drive/(?:mobile/)?${USER}(?:mobile/)?folders/($ID)(?:/.*)?""")
    private val ID_ONLY = Regex(ID)
    private val HOSTS = setOf("drive.google.com", "docs.google.com", "drive.usercontent.google.com")

    fun parse(url: String): DriveLink? {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return null
        if (uri.scheme?.lowercase() !in setOf("http", "https") || uri.host?.lowercase() !in HOSTS) return null
        val query = Urls.parseQuery(uri.rawQuery)
        val key = query["resourcekey"].orEmpty().takeIf { it.matches(Regex("[A-Za-z0-9_-]{1,100}")) }.orEmpty()
        val path = uri.path.orEmpty()
        FILE_PATH.matchEntire(path)?.let { return DriveLink(DriveKind.FILE, it.groupValues[1], key) }
        FOLDER_PATH.matchEntire(path)?.let { return DriveLink(DriveKind.FOLDER, it.groupValues[1], key) }
        DOC_PATH.matchEntire(path)?.let {
            val kind = when (it.groupValues[1]) {
                "document" -> DriveKind.DOCUMENT
                "spreadsheets" -> DriveKind.SPREADSHEET
                else -> DriveKind.PRESENTATION
            }
            return DriveLink(kind, it.groupValues[2], key, office = query["rtpof"] == "true")
        }
        val id = query["id"].orEmpty().takeIf { ID_ONLY.matches(it) } ?: return null
        return when (path.removePrefix("/a/").substringAfterLast('/')) {
            "uc", "download" -> DriveLink(DriveKind.FILE, id, key)
            "folderview", "embeddedfolderview" -> DriveLink(DriveKind.FOLDER, id, key)
            "open" -> DriveLink(DriveKind.OPEN, id, key)
            else -> null
        }
    }

    // -- címek ----------------------------------------------------------------------- //

    private fun DriveLink.keyParam() = if (resourceKey.isEmpty()) "" else "&resourcekey=$resourceKey"

    fun openUrl(link: DriveLink) = "https://drive.google.com/open?id=${link.id}${link.keyParam()}"

    fun folderUrl(link: DriveLink) = "https://drive.google.com/embeddedfolderview?id=${link.id}${link.keyParam()}"

    /** Szabványos link, amelyből a letöltés később is indítható (és a yt-dlp is ismeri). */
    fun pageUrl(link: DriveLink): String {
        val path = when (link.kind) {
            DriveKind.FILE -> "https://drive.google.com/file/d/${link.id}/view"
            DriveKind.DOCUMENT -> "https://docs.google.com/document/d/${link.id}/edit"
            DriveKind.SPREADSHEET -> "https://docs.google.com/spreadsheets/d/${link.id}/edit"
            DriveKind.PRESENTATION -> "https://docs.google.com/presentation/d/${link.id}/edit"
            DriveKind.FOLDER -> "https://drive.google.com/drive/folders/${link.id}"
            DriveKind.OPEN -> return openUrl(link)
        }
        val params = listOfNotNull(
            link.resourceKey.ifEmpty { null }?.let { "resourcekey=$it" },
            if (link.office) "rtpof=true" else null,
        )
        return if (params.isEmpty()) path else path + "?" + params.joinToString("&")
    }

    /**
     * A letöltési címek a kipróbálás sorrendjében. Google-dokumentumnál a választott formátum
     * exportja; ha ez nem megy (feltöltött Office-fájlnál előfordul), az eredeti fájl.
     */
    fun downloadUrls(link: DriveLink, format: String = ""): List<String> {
        val direct = "https://drive.usercontent.google.com/download?id=${link.id}&export=download&confirm=t${link.keyParam()}"
        if (link.kind.exports.isEmpty()) return listOf(direct)
        val fmt = format.takeIf { it in link.kind.exports } ?: link.kind.exports.first()
        val export = when (link.kind) {
            DriveKind.DOCUMENT -> "https://docs.google.com/document/d/${link.id}/export?format=$fmt"
            DriveKind.SPREADSHEET -> "https://docs.google.com/spreadsheets/d/${link.id}/export?format=$fmt"
            else -> "https://docs.google.com/presentation/d/${link.id}/export/$fmt"
        } + if (link.resourceKey.isEmpty()) "" else (if (link.kind == DriveKind.PRESENTATION) "?" else "&") + "resourcekey=${link.resourceKey}"
        return when {
            fmt != link.kind.exports.first() -> listOf(export)
            link.office -> listOf(direct, export)
            else -> listOf(export, direct)
        }
    }

    /** A letöltés csak a Google saját, titkosított kiszolgálóira mehet (átirányításnál is). */
    fun isTrustedUrl(url: String): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val host = uri.host?.lowercase() ?: return false
        return uri.scheme?.lowercase() == "https" && uri.rawUserInfo == null &&
            (host == "google.com" || host.endsWith(".google.com") || host.endsWith(".googleusercontent.com"))
    }

    /** Bejelentkezési oldalra irányítás: a fájl nincs nyilvánosan megosztva. */
    fun isLoginUrl(url: String): Boolean =
        runCatching { URI(url).host?.lowercase() }.getOrNull() == "accounts.google.com"

    // -- válaszok -------------------------------------------------------------------- //

    private val NAME_EXTENDED = Regex("""filename\*\s*=\s*UTF-8''([^;]+)""", RegexOption.IGNORE_CASE)
    private val NAME_QUOTED = Regex("""filename\s*=\s*"((?:[^"\\]|\\.)*)"""", RegexOption.IGNORE_CASE)
    private val NAME_PLAIN = Regex("""filename\s*=\s*([^;"]+)""", RegexOption.IGNORE_CASE)

    /** A fájl neve a `Content-Disposition` fejlécből (a pontos, UTF-8-as alak elsőbbségével). */
    fun fileName(disposition: String?): String? {
        val value = disposition ?: return null
        NAME_EXTENDED.find(value)?.let { m ->
            // Az URLDecoder a „+” jelet szóköznek venné; itt ez a név része.
            runCatching { URLDecoder.decode(m.groupValues[1].trim().replace("+", "%2B"), "UTF-8") }
                .getOrNull()?.takeIf { it.isNotBlank() }?.let { return it }
        }
        NAME_QUOTED.find(value)?.let { return utf8(it.groupValues[1].replace(Regex("""\\(.)"""), "$1")).ifBlank { null } }
        return NAME_PLAIN.find(value)?.let { utf8(it.groupValues[1].trim()).ifBlank { null } }
    }

    /** Latin-1-ként beolvasott UTF-8-as fejléc helyreállítása (más szöveget nem módosít). */
    private fun utf8(text: String): String {
        if (text.none { it.code in 0x80..0xFF } || text.any { it.code > 0xFF }) return text
        val decoder = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
        return runCatching { decoder.decode(ByteBuffer.wrap(text.toByteArray(Charsets.ISO_8859_1))).toString() }.getOrDefault(text)
    }

    /**
     * Biztonságos fájlnév: mappaelválasztó és vezérlőkarakter nélkül, a fájlrendszer 255 bájtos
     * korlátja alatt, a kiterjesztés megtartásával.
     */
    fun safeFileName(name: String, fallback: String = "download", maxBytes: Int = 200): String {
        val clean = name.replace(Regex("""[<>:"/\\|?*\x00-\x1f\x7f\u202a-\u202e\u2066-\u2069]"""), "_")
            .replace(Regex("""\s+"""), " ").trim().trimEnd('.', ' ')
        if (clean.isEmpty() || clean.all { it == '.' || it == '_' }) return fallback
        if (clean.toByteArray().size <= maxBytes) return clean
        val ext = clean.substringAfterLast('.', "").takeIf { it.length in 1..12 && ' ' !in it }?.let { ".$it" }.orEmpty()
        var stem = clean.removeSuffix(ext)
        while (stem.isNotEmpty() && (stem + ext).toByteArray().size > maxBytes) {
            stem = stem.dropLast(if (stem.length > 1 && stem.last().isLowSurrogate()) 2 else 1)
        }
        return stem.trimEnd('.', ' ') + ext
    }

    /** Videó vagy hang: ezt a yt-dlp is kezeli (minőségválasztás, hangkivonás). */
    fun isMedia(mime: String, name: String): Boolean {
        val type = mime.substringBefore(';').trim().lowercase()
        if (type.startsWith("video/") || type.startsWith("audio/")) return true
        return name.substringAfterLast('.', "").lowercase() in MEDIA_EXT
    }

    private val MEDIA_EXT = setOf(
        "mp4", "m4v", "mkv", "webm", "mov", "avi", "wmv", "flv", "mpg", "mpeg", "3gp", "m2ts", "mts",
        "mp3", "m4a", "aac", "opus", "ogg", "oga", "flac", "wav", "wma",
    )

    /** A Drive hibaoldala letöltési korlátot jelez („Quota exceeded” / „Too many users have viewed…”). */
    fun isQuotaPage(html: String): Boolean =
        Regex("quota exceeded|too many users have (viewed|downloaded)|download quota", RegexOption.IGNORE_CASE).containsMatchIn(html)

    /** Nagy fájlnál a „nem vizsgálható vírusokra” oldal űrlapjának letöltési címe. */
    fun confirmUrl(html: String): String? {
        val form = Regex("""<form[^>]*id="download-form"[^>]*>.*?</form>""", RegexOption.DOT_MATCHES_ALL).find(html)?.value ?: return null
        val action = Regex("""action="([^"]+)"""").find(form)?.groupValues?.get(1)?.let(::unescapeHtml) ?: return null
        val params = Regex("""<input[^>]*type="hidden"[^>]*>""").findAll(form).mapNotNull { input ->
            val name = Regex("""name="([^"]*)"""").find(input.value)?.groupValues?.get(1) ?: return@mapNotNull null
            val value = Regex("""value="([^"]*)"""").find(input.value)?.groupValues?.get(1).orEmpty()
            java.net.URLEncoder.encode(unescapeHtml(name), "UTF-8") + "=" + java.net.URLEncoder.encode(unescapeHtml(value), "UTF-8")
        }.joinToString("&")
        val url = if (params.isEmpty()) action else action + (if ('?' in action) "&" else "?") + params
        return url.takeIf(::isTrustedUrl)
    }

    // -- mappa ----------------------------------------------------------------------- //

    private val ENTRY_LINK = Regex("""<a href="([^"]+)"""")
    private val ENTRY_TITLE = Regex("""class="flip-entry-title">([^<]*)<""")

    /** A beágyazható mappanézet tartalma. Az almappák is szerepelnek (megnyithatók), a nem letölthető elemek jelölve. */
    fun parseFolder(html: String, url: String): PlaylistInfo {
        val title = Regex("""<title>([^<]*)</title>""").find(html)?.groupValues?.get(1)?.let(::unescapeHtml)?.trim().orEmpty()
        val entries = html.split("""<div class="flip-entry"""" + " ").drop(1).mapIndexedNotNull { i, block ->
            val name = ENTRY_TITLE.find(block)?.groupValues?.get(1)?.let(::unescapeHtml)?.trim().orEmpty()
            val link = ENTRY_LINK.find(block)?.groupValues?.get(1)?.let(::unescapeHtml)?.let(::parse)
            if (name.isEmpty() && link == null) return@mapIndexedNotNull null
            PlaylistEntry(
                index = i + 1, videoId = link?.id.orEmpty(), url = link?.let(::pageUrl).orEmpty(), title = name.ifEmpty { link!!.id },
                duration = null, available = link != null && link.kind != DriveKind.FOLDER, folder = link?.kind == DriveKind.FOLDER,
            )
        }
        return PlaylistInfo(url, title, "", entries, drive = true)
    }

    fun unescapeHtml(text: String): String {
        if ('&' !in text) return text
        return Regex("""&(#x[0-9a-fA-F]{1,6}|#\d{1,7}|[a-zA-Z]{2,6});""").replace(text) { m ->
            val code = m.groupValues[1]
            val point = when {
                code.startsWith("#x") -> code.drop(2).toInt(16)
                code.startsWith("#") -> code.drop(1).toInt()
                else -> return@replace when (code) {
                    "amp" -> "&"
                    "lt" -> "<"
                    "gt" -> ">"
                    "quot" -> "\""
                    "apos" -> "'"
                    "nbsp" -> " "
                    else -> m.value
                }
            }
            if (Character.isValidCodePoint(point)) String(Character.toChars(point)) else m.value
        }
    }
}
