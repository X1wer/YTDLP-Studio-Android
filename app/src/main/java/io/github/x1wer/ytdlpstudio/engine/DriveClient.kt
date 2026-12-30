package io.github.x1wer.ytdlpstudio.engine

import io.github.x1wer.ytdlpstudio.BuildConfig
import io.github.x1wer.ytdlpstudio.core.Drive
import io.github.x1wer.ytdlpstudio.core.DriveFileInfo
import io.github.x1wer.ytdlpstudio.core.DriveKind
import io.github.x1wer.ytdlpstudio.core.DriveLink
import io.github.x1wer.ytdlpstudio.core.ErrorType
import io.github.x1wer.ytdlpstudio.core.PlaylistInfo
import io.github.x1wer.ytdlpstudio.core.Progress
import io.github.x1wer.ytdlpstudio.core.Stage
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * Nyilvánosan megosztott Google Drive-fájlok közvetlen letöltése. A yt-dlp a Drive-ról csak
 * videót és hangot kezel; minden más fájl (PDF, ZIP, kép, dokumentum…) ezen keresztül jön.
 * Bejelentkezés nincs, és kapcsolat csak a Google saját HTTPS-kiszolgálóihoz készül.
 */
object DriveClient {
    private const val MAX_REDIRECTS = 8
    private const val MAX_PAGE = 20_000_000
    /** Haladás nélküli próbálkozások száma; a szünetekkel együtt kb. két és fél perc. */
    private const val MAX_STALLS = 10
    private val USER_AGENT = "YTDLPStudio-Android/${BuildConfig.VERSION_NAME}"

    /** Egy megnyitott, letöltésre kész válasz. */
    private class Remote(val connection: HttpURLConnection, val url: String, val name: String?, val mime: String, val size: Long?)

    /** A hálózat közben megszakadt: a letöltés onnan folytatható, ahol tartott. */
    private class Interrupted(cause: IOException) : IOException(cause)

    // -- kapcsolat -------------------------------------------------------------------- //

    /** Kapcsolódás az átirányítások követésével; minden lépés címe ellenőrzött. */
    private fun connect(start: String, token: CancelToken, offset: Long = 0): Pair<HttpURLConnection, String> {
        var url = start
        repeat(MAX_REDIRECTS) {
            token.check()
            if (Drive.isLoginUrl(url)) throw EngineException(ErrorType.DRIVE_NO_ACCESS, "sign-in required")
            if (!Drive.isTrustedUrl(url)) throw EngineException(ErrorType.BAD_RESPONSE, "unexpected redirect target")
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 60_000
                instanceFollowRedirects = false
                useCaches = false
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept-Language", "en")
                setRequestProperty("Accept-Encoding", "identity")
                if (offset > 0) setRequestProperty("Range", "bytes=$offset-")
            }
            token.attach(conn)
            val code = conn.responseCode
            if (code !in 300..399) return conn to url
            val location = conn.getHeaderField("Location")
            token.detach(conn)
            conn.disconnect()
            url = URL(URL(url), location ?: throw EngineException(ErrorType.BAD_RESPONSE, "redirect without target")).toString()
        }
        throw EngineException(ErrorType.BAD_RESPONSE, "too many redirects")
    }

    private fun HttpURLConnection.page(): String {
        val stream = (if (responseCode in 200..299) inputStream else errorStream) ?: return ""
        return stream.use { String(it.readBytesLimited(MAX_PAGE), Charsets.UTF_8) }
    }

    private fun failure(code: Int, page: String): EngineException {
        val details = "HTTP $code" + Regex("<title>([^<]*)</title>").find(page)?.groupValues?.get(1)?.let { " – ${Drive.unescapeHtml(it)}" }.orEmpty()
        val type = when {
            Drive.isQuotaPage(page) || code == 429 -> ErrorType.DRIVE_QUOTA
            code >= 500 -> ErrorType.SERVER
            else -> ErrorType.DRIVE_NO_ACCESS
        }
        return EngineException(type, details)
    }

    /** A hálózati kivételek érthető hibává alakítása (a megszakítás nem hiba). */
    private inline fun <T> network(token: CancelToken, block: () -> T): T {
        try {
            return block()
        } catch (e: IOException) {
            if (token.cancelled) throw CancelledException()
            val type = when (e) {
                is UnknownHostException -> ErrorType.NO_INTERNET
                is SSLException -> ErrorType.SSL
                else -> ErrorType.CONNECTION
            }
            throw EngineException(type, e.toString())
        }
    }

    /** Az első olyan cím megnyitása, amelyik fájlt ad vissza. */
    private fun open(link: DriveLink, format: String, token: CancelToken): Remote {
        var error: EngineException? = null
        for (url in Drive.downloadUrls(link, format)) {
            try {
                return openFile(url, token, allowConfirm = true)
            } catch (e: EngineException) {
                if (e.explained.type != ErrorType.DRIVE_NO_ACCESS) throw e
                if (error == null) error = e
            }
        }
        throw error ?: EngineException(ErrorType.BAD_RESPONSE)
    }

    private fun openFile(url: String, token: CancelToken, allowConfirm: Boolean): Remote {
        val (conn, _) = connect(url, token)
        val disposition = conn.getHeaderField("Content-Disposition")
        if (conn.responseCode in 200..299 && disposition != null) {
            return Remote(
                conn, url, Drive.fileName(disposition), conn.contentType?.substringBefore(';')?.trim().orEmpty(),
                conn.contentLengthLong.takeIf { it >= 0 },
            )
        }
        val code = conn.responseCode
        val page = try {
            conn.page()
        } finally {
            token.detach(conn)
            conn.disconnect()
        }
        if (allowConfirm && code in 200..299) Drive.confirmUrl(page)?.let { return openFile(it, token, allowConfirm = false) }
        throw failure(code, page)
    }

    // -- elemzés ---------------------------------------------------------------------- //

    /** Az „open?id=” link valódi célja (fájl, dokumentum vagy mappa). */
    fun resolve(link: DriveLink, token: CancelToken): DriveLink {
        if (link.kind != DriveKind.OPEN) return link
        return network(token) {
            var url = Drive.openUrl(link)
            repeat(MAX_REDIRECTS) {
                Drive.parse(url)?.takeIf { it.kind != DriveKind.OPEN }?.let { target ->
                    return target.copy(resourceKey = target.resourceKey.ifEmpty { link.resourceKey })
                }
                token.check()
                if (Drive.isLoginUrl(url)) throw EngineException(ErrorType.DRIVE_NO_ACCESS, "sign-in required")
                if (!Drive.isTrustedUrl(url)) throw EngineException(ErrorType.BAD_RESPONSE, "unexpected redirect target")
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", USER_AGENT)
                }
                token.attach(conn)
                try {
                    val location = conn.getHeaderField("Location")
                    if (conn.responseCode !in 300..399 || location == null) throw failure(conn.responseCode, conn.page())
                    url = URL(URL(url), location).toString()
                } finally {
                    token.detach(conn)
                    conn.disconnect()
                }
            }
            throw EngineException(ErrorType.BAD_RESPONSE, "too many redirects")
        }
    }

    /** Név, méret és típus a tartalom letöltése nélkül. */
    fun probe(link: DriveLink, token: CancelToken): DriveFileInfo = network(token) {
        val remote = open(link, "", token)
        token.detach(remote.connection)
        remote.connection.disconnect()
        DriveFileInfo(
            url = Drive.pageUrl(link), name = Drive.safeFileName(remote.name ?: link.id), kind = link.kind,
            size = remote.size, mime = remote.mime,
        )
    }

    fun folder(link: DriveLink, token: CancelToken): PlaylistInfo = network(token) {
        val (conn, _) = connect(Drive.folderUrl(link), token)
        val code = conn.responseCode
        val page = try {
            conn.page()
        } finally {
            token.detach(conn)
            conn.disconnect()
        }
        if (code !in 200..299) throw failure(code, page)
        Drive.parseFolder(page, Drive.pageUrl(link)).also {
            if (it.entries.isEmpty()) throw EngineException(ErrorType.DRIVE_EMPTY)
        }
    }

    // -- letöltés --------------------------------------------------------------------- //

    /**
     * A fájl letöltése a munkamappába. Megszakadt kapcsolatnál onnan folytatja, ahol tartott;
     * a kész fájl méretét összeveti a Drive által közölttel.
     */
    fun download(link: DriveLink, format: String, prefix: String, dir: File, spaceFactor: Int, token: CancelToken, onProgress: (Progress) -> Unit): File =
        network(token) {
            var remote = open(link, format, token)
            val name = Drive.safeFileName(prefix + (remote.name ?: link.id))
            val total = remote.size
            if (total != null && total * spaceFactor > dir.usableSpace) {
                token.detach(remote.connection)
                remote.connection.disconnect()
                throw EngineException(ErrorType.NO_SPACE, "needed: ${total * spaceFactor}, free: ${dir.usableSpace}")
            }
            AppLog.i("Drive file: $name (${total ?: "?"} bytes, ${remote.mime})")
            val part = File(dir, "drive.part")
            val meter = Meter(total, onProgress)
            var done = 0L
            var stalls = 0
            while (true) {
                val before = done
                try {
                    done = transfer(remote, part, done, total, token, meter)
                    if (total == null || done == total) break
                    if (done > total) throw EngineException(ErrorType.BAD_RESPONSE, "received $done bytes instead of $total")
                    throw Interrupted(IOException("connection closed at $done of $total bytes"))
                } catch (e: Interrupted) {
                    if (token.cancelled) throw CancelledException()
                    done = part.length()
                    stalls = if (done > before) 1 else stalls + 1
                    // Ismeretlen méretnél (dokumentumexport) nem folytatható: elölről indul.
                    if (stalls > MAX_STALLS) throw e.cause as IOException
                    if (total == null) done = 0
                    AppLog.i("Drive connection lost at $done bytes, retrying (${e.cause})")
                    meter.waiting(done)
                    pause(token, backoff(stalls))
                } finally {
                    token.detach(remote.connection)
                    remote.connection.disconnect()
                }
                remote = reopen(link, format, remote, done, token) { if (stalls++ < MAX_STALLS) backoff(stalls) else null }
                meter.resumed(done)
            }
            val file = File(dir, name)
            if (!part.renameTo(file)) throw EngineException(ErrorType.SAVE_FAILED, "cannot rename ${part.name}")
            file
        }

    /** Szünet az újrapróbálás előtt: 2, 4, 8, 16, majd 20 másodperc. */
    private fun backoff(attempt: Int): Long = minOf(20_000L, 1000L shl attempt.coerceIn(1, 5))

    /** Újracsatlakozás; amíg nincs hálózat, a [next] szerinti szünetekkel próbálkozik (null = feladja). */
    private fun reopen(link: DriveLink, format: String, last: Remote, offset: Long, token: CancelToken, next: () -> Long?): Remote {
        while (true) {
            try {
                if (offset == 0L) return open(link, format, token)
                val (conn, url) = connect(last.url, token, offset)
                if (conn.responseCode == HttpURLConnection.HTTP_PARTIAL) return Remote(conn, last.url, last.name, last.mime, last.size)
                token.detach(conn)
                conn.disconnect()
                throw EngineException(ErrorType.CONNECTION, "resume refused: HTTP ${conn.responseCode} (${URL(url).host})")
            } catch (e: IOException) {
                if (token.cancelled) throw CancelledException()
                pause(token, next() ?: throw e)
            }
        }
    }

    private fun transfer(remote: Remote, part: File, offset: Long, total: Long?, token: CancelToken, meter: Meter): Long {
        var done = offset
        val input = try {
            remote.connection.inputStream
        } catch (e: IOException) {
            throw Interrupted(e)
        }
        input.use { source ->
            val sink = try {
                FileOutputStream(part, offset > 0)
            } catch (e: IOException) {
                throw writeError(e)
            }
            sink.use { out ->
                val buf = ByteArray(1 shl 16)
                while (true) {
                    token.check()
                    val n = try {
                        source.read(buf)
                    } catch (e: IOException) {
                        throw Interrupted(e)
                    }
                    if (n < 0) break
                    try {
                        out.write(buf, 0, n)
                    } catch (e: IOException) {
                        throw writeError(e)
                    }
                    done += n
                    if (total != null && done > total) break
                    meter.update(done)
                }
            }
        }
        return done
    }

    private fun writeError(e: IOException) = EngineException(
        if ("ENOSPC" in e.toString() || "No space" in e.toString()) ErrorType.NO_SPACE else ErrorType.SAVE_FAILED, e.toString(),
    )

    private fun pause(token: CancelToken, ms: Long) {
        val until = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < until) {
            token.check()
            Thread.sleep(100)
        }
    }

    /** Haladás, simított sebesség és hátralévő idő. */
    private class Meter(private val total: Long?, private val onProgress: (Progress) -> Unit) {
        private var lastTime = System.nanoTime()
        private var lastBytes = 0L
        private var speed: Double? = null

        fun waiting(done: Long) {
            speed = null
            onProgress(progress(done, null).copy(reconnecting = true))
        }

        /** Az állásidő ne számítson bele a sebességbe. */
        fun resumed(done: Long) {
            lastTime = System.nanoTime()
            lastBytes = done
        }

        fun update(done: Long) {
            val now = System.nanoTime()
            val seconds = (now - lastTime) / 1e9
            if (done < lastBytes) lastBytes = done
            if (seconds < 0.25) return
            val current = (done - lastBytes) / seconds
            speed = speed?.let { it * 0.7 + current * 0.3 } ?: current
            lastTime = now
            lastBytes = done
            val rate = speed?.takeIf { it > 0 }
            onProgress(progress(done, rate))
        }

        private fun progress(done: Long, rate: Double?) = Progress(
            stage = Stage.DOWNLOADING, stream = 1, streams = 1,
            percent = total?.takeIf { it > 0 }?.let { minOf(100.0, 100.0 * done / it) },
            speed = rate, eta = if (total != null && rate != null) (total - done) / rate else null,
            downloaded = done.toDouble(), total = total?.toDouble(),
        )
    }
}
