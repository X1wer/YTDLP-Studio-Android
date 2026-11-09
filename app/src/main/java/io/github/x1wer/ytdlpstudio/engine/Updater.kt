package io.github.x1wer.ytdlpstudio.engine

import io.github.x1wer.ytdlpstudio.BuildConfig
import io.github.x1wer.ytdlpstudio.core.Versions
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * A yt-dlp frissítése a hivatalos GitHub-kiadásból (Stable vagy Nightly), SHA-256-ellenőrzéssel
 * és visszaállítható előző verzióval. Hálózati kérés csak a felhasználó kérésére történik.
 */
object Updater {
    enum class Channel(val repo: String) { STABLE("yt-dlp/yt-dlp"), NIGHTLY("yt-dlp/yt-dlp-nightly-builds") }

    data class Release(val channel: Channel, val tag: String, val date: String, val url: String, val sha256: String?,
                       val sumsUrl: String?, val size: Long, val page: String)

    class UpdateException(message: String) : IOException(message)

    enum class Phase { DOWNLOADING, TESTING }

    private const val ASSET = "yt-dlp"
    private const val MAX_BINARY = 60L * 1024 * 1024
    private val USER_AGENT = "YTDLPStudio-Android/${BuildConfig.VERSION_NAME}"

    private fun open(url: String): HttpURLConnection {
        if (!url.startsWith("https://")) throw UpdateException("only HTTPS is allowed")
        return (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/vnd.github+json")
        }
    }

    private fun getText(url: String, limit: Int): String {
        val conn = open(url)
        try {
            if (conn.responseCode !in 200..299) throw UpdateException("HTTP ${conn.responseCode} ($url)")
            val bytes = conn.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16384)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    if (out.size() + n > limit) throw UpdateException("response too large")
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
            return String(bytes, Charsets.UTF_8)
        } finally {
            conn.disconnect()
        }
    }

    private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()

    fun latest(channel: Channel): Release {
        val raw = Json.parseToJsonElement(getText("https://api.github.com/repos/${channel.repo}/releases/latest", 3_000_000)) as JsonObject
        val assets = (raw["assets"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        val exe = assets.firstOrNull { it.text("name") == ASSET } ?: throw UpdateException("release has no $ASSET asset")
        val url = exe.text("browser_download_url")
        if (!url.startsWith("https://github.com/${channel.repo}/releases/download/")) {
            throw UpdateException("download link does not point to the official release page")
        }
        val sums = assets.firstOrNull { it.text("name") in setOf("SHA2-256SUMS", "SHA2-256SUMS.txt") }?.text("browser_download_url")
        return Release(
            channel = channel, tag = raw.text("tag_name"), date = raw.text("published_at").take(10), url = url,
            sha256 = Versions.digest(exe.text("digest")), sumsUrl = sums,
            size = (exe["size"] as? JsonPrimitive)?.longOrNull ?: 0, page = raw.text("html_url"),
        )
    }

    /** A telepített yt-dlp verziója (`yt-dlp --version`), vagy null. */
    fun installedVersion(paths: EnginePaths, script: File = paths.ytdlp): String? {
        if (!script.isFile) return null
        return runCatching {
            val p = EngineProcess.start(paths.ytdlpCommand(script) + "--version", paths.environment(), paths.cache, mergeStderr = false)
            val out = p.readStdout(10_000).trim()
            if (p.waitFor() == 0 && Regex("""^\d{4}\.\d{2}\.\d{2}(\.\d+)?$""").matches(out)) out else null
        }.getOrNull()
    }

    fun backupVersion(paths: EnginePaths): String? =
        File(paths.ytdlpBackup.path + ".version").takeIf { paths.ytdlpBackup.isFile && it.isFile }?.readText()?.trim()

    /** Letöltés, ellenőrzés (SHA-256 a hivatalos SHA2-256SUMS-ból és a GitHub-kivonatból), próbafuttatás, csere. */
    fun install(paths: EnginePaths, release: Release, notify: (Phase) -> Unit): String {
        // Két hivatalos forrás: a kiadás SHA2-256SUMS fájlja és a GitHub által számolt kivonat.
        // Ha a SUMS-fájl épp nem érhető el, a GitHub-kivonat elég; ellenőrzés nélkül nincs telepítés.
        val expected = release.sumsUrl?.let { url ->
            runCatching { Versions.checksumFor(getText(url, 200_000), ASSET) }
                .onFailure { AppLog.i("SHA2-256SUMS not available ($it), using the GitHub digest") }.getOrNull()
        }
        if (expected == null && release.sha256 == null) throw UpdateException("no official checksum available")
        if (expected != null && release.sha256 != null && expected != release.sha256) throw UpdateException("checksums disagree")
        val dir = paths.ytdlp.parentFile!!.apply { mkdirs() }
        val temp = File(dir, "yt-dlp.new")
        notify(Phase.DOWNLOADING)
        val digest = MessageDigest.getInstance("SHA-256")
        val conn = open(release.url)
        try {
            if (conn.responseCode !in 200..299) throw UpdateException("HTTP ${conn.responseCode}")
            conn.inputStream.use { input ->
                temp.outputStream().use { out ->
                    val buf = ByteArray(65536)
                    var total = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > MAX_BINARY) throw UpdateException("file too large")
                        digest.update(buf, 0, n)
                        out.write(buf, 0, n)
                    }
                }
            }
        } catch (e: Exception) {
            temp.delete()
            throw e
        } finally {
            conn.disconnect()
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        if (actual != (expected ?: release.sha256)) {
            temp.delete()
            throw UpdateException("SHA-256 mismatch – the file was not installed")
        }
        notify(Phase.TESTING)
        val version = installedVersion(paths, temp)
        if (version == null) {
            temp.delete()
            throw UpdateException("the new yt-dlp does not run on this device – the previous version was kept")
        }
        val current = installedVersion(paths)
        if (paths.ytdlp.isFile) {
            paths.ytdlp.copyTo(paths.ytdlpBackup, overwrite = true)
            File(paths.ytdlpBackup.path + ".version").writeText(current ?: "unknown")
        }
        if (!temp.renameTo(paths.ytdlp)) {
            paths.ytdlp.delete()
            if (!temp.renameTo(paths.ytdlp)) throw UpdateException("cannot replace yt-dlp")
        }
        AppLog.i("yt-dlp updated: ${current ?: "?"} → $version (SHA-256 $actual)")
        return version
    }

    /** Az előző (mentett) verzió visszaállítása; a jelenlegi lesz az új mentés. */
    fun restore(paths: EnginePaths): String? {
        if (!paths.ytdlpBackup.isFile) throw UpdateException("no saved version")
        val current = installedVersion(paths)
        val old = backupVersion(paths)
        val swap = File(paths.ytdlp.parentFile, "yt-dlp.swap")
        paths.ytdlpBackup.copyTo(swap, overwrite = true)
        if (paths.ytdlp.isFile) {
            paths.ytdlp.copyTo(paths.ytdlpBackup, overwrite = true)
            File(paths.ytdlpBackup.path + ".version").writeText(current ?: "unknown")
        }
        if (!swap.renameTo(paths.ytdlp)) {
            paths.ytdlp.delete()
            swap.renameTo(paths.ytdlp)
        }
        val version = installedVersion(paths)
        AppLog.i("yt-dlp restored: ${version ?: old}")
        return version ?: old
    }

    /** A YTDLP Studio saját legújabb kiadása (verzió, oldal) a GitHubon – csak kérésre. */
    fun latestApp(): Pair<String, String> {
        val repo = BuildConfig.APP_REPO
        val raw = Json.parseToJsonElement(getText("https://api.github.com/repos/$repo/releases/latest", 3_000_000)) as JsonObject
        val page = raw.text("html_url").takeIf { it.startsWith("https://github.com/$repo/") } ?: "https://github.com/$repo/releases"
        return raw.text("tag_name").removePrefix("v") to page
    }
}

private fun JsonArray?.orEmpty(): List<kotlinx.serialization.json.JsonElement> = this ?: emptyList()
