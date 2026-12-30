package io.github.x1wer.ytdlpstudio.engine

import io.github.x1wer.ytdlpstudio.core.Args
import io.github.x1wer.ytdlpstudio.core.Drive
import io.github.x1wer.ytdlpstudio.core.DriveFileInfo
import io.github.x1wer.ytdlpstudio.core.DriveKind
import io.github.x1wer.ytdlpstudio.core.DriveLink
import io.github.x1wer.ytdlpstudio.core.ErrorType
import io.github.x1wer.ytdlpstudio.core.Errors
import io.github.x1wer.ytdlpstudio.core.PlaylistInfo
import io.github.x1wer.ytdlpstudio.core.VideoInfo
import io.github.x1wer.ytdlpstudio.core.str
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File

sealed interface Analysis {
    data class Video(val info: VideoInfo) : Analysis
    data class Playlist(val info: PlaylistInfo) : Analysis
    data class DriveFile(val info: DriveFileInfo) : Analysis
}

/** Videó vagy lejátszási lista elemzése (`yt-dlp --dump-single-json`). */
object Analyzer {
    private const val INFO_MAX_AGE_MS = 12 * 3600 * 1000L
    private const val REUSE_MARGIN_S = 30 * 60L
    private val EXPIRE = Regex("""[?&/]expire[=/](\d{9,11})""")

    fun analyze(url: String, paths: EnginePaths, token: CancelToken, allowPlaylist: Boolean = true, depth: Int = 0): Analysis {
        token.check()
        if (depth == 0) Drive.parse(url)?.let { return drive(it, paths, token) }
        val command = paths.ytdlpCommand() + Args.metadata(url, paths.tools(), allowPlaylist)
        AppLog.i("Analyse: $url")
        val process = EngineProcess.start(command, paths.environment(), paths.cache, mergeStderr = false)
        val (code, out, err) = token.run(process) { p ->
            val stdout = p.readStdout()
            Triple(p.waitFor(), stdout, p.stderrText())
        }
        token.check()
        err.lineSequence().filter { it.isNotBlank() }.forEach { AppLog.i(it) }
        if (code != 0) {
            val details = err.trim().ifEmpty { out.takeLast(2000).trim() }
            throw EngineException(Errors.explain(details), details)
        }
        val data = runCatching { Json.parseToJsonElement(out) as? JsonObject }.getOrNull()
            ?: throw EngineException(ErrorType.BAD_RESPONSE, err.trim())
        val type = data.str("_type")
        val entries = data["entries"] as? JsonArray
        if (type == "playlist" || type == "multi_video" || entries != null) {
            val items = entries.orEmpty().mapNotNull { it as? JsonObject }
            if (items.size == 1 && items[0]["formats"] != null) return video(items[0], url, paths)
            val first = items.firstOrNull()
            if (first != null && allowPlaylist && depth == 0 && items.all { it.str("ie_key") == "YoutubeTab" } &&
                first.str("url").startsWith("https://")
            ) {
                // Csatornalink: a fülek (Videók, Shorts, Élő) közül a Videók listáját nyitja meg.
                AppLog.i("Channel: opening the Videos tab")
                return analyze(first.str("url"), paths, token, allowPlaylist = true, depth = 1)
            }
            val playlist = PlaylistInfo.fromJson(data, url)
            if (playlist.entries.isEmpty()) throw EngineException(ErrorType.EMPTY_PLAYLIST)
            return Analysis.Playlist(playlist)
        }
        return video(data, url, paths)
    }

    /**
     * Google Drive: a mappa listaként, a videó és a hang a yt-dlp-vel (minőségválasztás), minden más
     * fájl közvetlenül. Ha a yt-dlp egy videóval nem boldogul, az eredeti fájl attól még letölthető.
     */
    private fun drive(link: DriveLink, paths: EnginePaths, token: CancelToken): Analysis {
        AppLog.i("Analyse (Google Drive): ${link.kind}")
        val target = DriveClient.resolve(link, token)
        if (target.kind == DriveKind.FOLDER) return Analysis.Playlist(DriveClient.folder(target, token))
        val file = try {
            DriveClient.probe(target, token)
        } catch (e: EngineException) {
            // Letöltési korlátnál a videó a lejátszó adataiból a yt-dlp-vel még elérhető lehet.
            if (target.kind != DriveKind.FILE || e.explained.type !in setOf(ErrorType.DRIVE_NO_ACCESS, ErrorType.DRIVE_QUOTA)) throw e
            return try {
                analyze(Drive.pageUrl(target), paths, token, allowPlaylist = false, depth = 1)
            } catch (_: EngineException) {
                throw e
            }
        }
        if (target.kind == DriveKind.FILE && Drive.isMedia(file.mime, file.name)) {
            try {
                return analyze(file.url, paths, token, allowPlaylist = false, depth = 1)
            } catch (e: EngineException) {
                AppLog.i("yt-dlp cannot read this Drive video (${e.explained.type}), offering the original file")
            }
        }
        return Analysis.DriveFile(file)
    }

    private fun video(data: JsonObject, url: String, paths: EnginePaths): Analysis.Video {
        var info = VideoInfo.fromJson(data, url)
        if (info.hasDrm) throw EngineException(ErrorType.DRM)
        info = store(info, data, paths)
        return Analysis.Video(info)
    }

    /**
     * Elmenti az elemzést, hogy a letöltés ne kérje le újra a videóoldalt: így egy letöltés
     * egyetlen YouTube-lekérdezésbe kerül, ami csökkenti a robotellenőrzés esélyét. A letöltési
     * linkek lejárnak (YouTube: kb. 6 óra), ezért a lejárat is eltárolódik.
     */
    private fun store(info: VideoInfo, data: JsonObject, paths: EnginePaths): VideoInfo {
        val now = System.currentTimeMillis()
        return try {
            paths.info.mkdirs()
            paths.info.listFiles()?.filter { now - it.lastModified() > INFO_MAX_AGE_MS }?.forEach { it.delete() }
            val safeId = info.videoId.replace(Regex("[^A-Za-z0-9_-]"), "_").take(64).ifEmpty { "video" }
            val file = File(paths.info, "$safeId-${now / 1000}.json")
            file.writeText(data.toString(), Charsets.UTF_8)
            val expires = (data["formats"] as? JsonArray).orEmpty().mapNotNull { f ->
                val link = ((f as? JsonObject)?.get("url") as? JsonPrimitive)?.content ?: return@mapNotNull null
                EXPIRE.find(link)?.groupValues?.get(1)?.toLongOrNull()
            }
            info.copy(infoJson = file.path, infoExpires = expires.minOrNull() ?: (now / 1000 + 3600))
        } catch (e: Exception) {
            AppLog.i("Could not cache analysis: $e")
            info
        }
    }

    /** Az elemzés JSON-ja, ha a benne lévő linkek még legalább fél óráig érvényesek. */
    fun reusableInfoJson(info: VideoInfo): String {
        if (info.infoJson.isEmpty() || !File(info.infoJson).isFile) return ""
        return if (System.currentTimeMillis() / 1000 < info.infoExpires - REUSE_MARGIN_S) info.infoJson else ""
    }
}

private fun JsonArray?.orEmpty(): List<kotlinx.serialization.json.JsonElement> = this ?: emptyList()
