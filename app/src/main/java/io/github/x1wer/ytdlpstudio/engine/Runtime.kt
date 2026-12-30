package io.github.x1wer.ytdlpstudio.engine

import android.content.Context
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import io.github.x1wer.ytdlpstudio.core.Args
import io.github.x1wer.ytdlpstudio.core.ErrorType
import io.github.x1wer.ytdlpstudio.core.Explained
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

/** Hiba a felhasználónak: besorolt típus + technikai részletek a naplóhoz. */
class EngineException(val explained: Explained, val details: String = "") : Exception(explained.type.name + ": " + details.take(200)) {
    constructor(type: ErrorType, details: String = "") : this(Explained(type), details)
}

class CancelledException : Exception("cancelled")

/**
 * A telefonon futó eszközök helye. A youtubedl-android csomag a Pythont, az FFmpeg-et és a
 * QuickJS-t natív könyvtárként telepíti (nativeLibraryDir), a Python-könyvtárakat és a
 * yt-dlp-t pedig az alkalmazás saját, biztonsági mentésből kizárt mappájába csomagolja ki.
 */
class EnginePaths(context: Context) {
    val nativeDir = File(context.applicationInfo.nativeLibraryDir)
    val base = File(context.noBackupFilesDir, "youtubedl-android")
    val python = File(nativeDir, "libpython.so")
    val ffmpeg = File(nativeDir, "libffmpeg.so")
    val ffprobe = File(nativeDir, "libffprobe.so")
    val quickJs = File(nativeDir, "libqjs.so")
    val ytdlp = File(base, "yt-dlp/yt-dlp")
    val ytdlpBackup = File(base, "yt-dlp/yt-dlp.bak")
    private val pythonHome = File(base, "packages/python/usr")
    val cache = File(context.cacheDir, "yt-dlp")
    val info = File(context.cacheDir, "info")
    val jobs = File(context.cacheDir, "jobs")
    private val tmp = context.cacheDir

    fun environment(): Map<String, String> = mapOf(
        "LD_LIBRARY_PATH" to listOf("python", "ffmpeg", "aria2c").joinToString(":") { File(base, "packages/$it/usr/lib").path },
        "SSL_CERT_FILE" to File(pythonHome, "etc/tls/cert.pem").path,
        "PATH" to (System.getenv("PATH") ?: "/system/bin") + ":" + nativeDir.path,
        "PYTHONHOME" to pythonHome.path,
        "HOME" to pythonHome.path,
        "TMPDIR" to tmp.path,
        "PYTHONUTF8" to "1",
        "PYTHONIOENCODING" to "utf-8",
    )

    fun tools() = Args.Tools(ffmpeg = ffmpeg.path, quickJs = quickJs.path, cacheDir = cache.path)

    fun ytdlpCommand(script: File = ytdlp): List<String> = listOf(python.path, script.path)
}

/** A yt-dlp-környezet egyszeri előkészítése (első indításkor néhány másodperc). */
object YtRuntime {
    enum class State { IDLE, PREPARING, READY, FAILED }

    private val _state = MutableStateFlow(State.IDLE)
    val state: StateFlow<State> = _state
    @Volatile var failure: Throwable? = null
        private set
    @Volatile private var _paths: EnginePaths? = null
    val paths: EnginePaths get() = _paths ?: error("engine not initialised")

    @Synchronized
    fun prepare(context: Context) {
        if (_state.value == State.READY || _state.value == State.PREPARING) return
        _state.value = State.PREPARING
        try {
            val app = context.applicationContext
            YoutubeDL.getInstance().init(app)
            FFmpeg.getInstance().init(app)
            _paths = EnginePaths(app).also {
                it.cache.mkdirs()
                it.info.mkdirs()
                it.jobs.mkdirs()
            }
            failure = null
            _state.value = State.READY
            AppLog.i("Engine ready")
        } catch (e: Throwable) {
            failure = e
            AppLog.i("Engine initialisation failed: ${e.stackTraceToString().take(3000)}")
            _state.value = State.FAILED
        }
    }

    /** Megvárja az előkészítést; hibánál [EngineException]. */
    suspend fun ready(): EnginePaths {
        val result = _state.first { it == State.READY || it == State.FAILED }
        if (result == State.FAILED) throw EngineException(ErrorType.ENGINE_UNAVAILABLE, failure?.toString().orEmpty())
        return paths
    }
}

/** Megszakítás: jelző + az éppen futó folyamat leállítása vagy a hálózati kapcsolat bontása. */
class CancelToken {
    @Volatile var cancelled = false
        private set
    private val current = AtomicReference<EngineProcess?>(null)
    private val connection = AtomicReference<HttpURLConnection?>(null)

    fun cancel() {
        cancelled = true
        current.get()?.kill()
        // A kapcsolat bontása hálózati művelet, a fő szálon nem megengedett.
        connection.get()?.let { conn -> Thread { runCatching { conn.disconnect() } }.start() }
    }

    fun check() {
        if (cancelled) throw CancelledException()
    }

    internal fun attach(process: EngineProcess) {
        current.set(process)
        if (cancelled) process.kill()
    }

    internal fun detach(process: EngineProcess) {
        current.compareAndSet(process, null)
    }

    internal fun attach(conn: HttpURLConnection) {
        connection.set(conn)
        check()
    }

    internal fun detach(conn: HttpURLConnection) {
        connection.compareAndSet(conn, null)
    }
}

/**
 * Egy külső folyamat (Python/yt-dlp vagy FFmpeg). Minden argumentum külön elem, shell nincs.
 * A folyamat és minden gyermeke (pl. a yt-dlp által indított FFmpeg) egy egyedi környezeti
 * jelölőt kap, így megszakításkor mind leállítható.
 */
class EngineProcess private constructor(private val process: Process, private val marker: String) {
    private val stderr = StringBuilder()
    private var stderrThread: Thread? = null

    companion object {
        fun start(command: List<String>, env: Map<String, String>, workDir: File? = null, mergeStderr: Boolean = true): EngineProcess {
            val marker = UUID.randomUUID().toString()
            val builder = ProcessBuilder(command).redirectErrorStream(mergeStderr)
            workDir?.let { builder.directory(it) }
            builder.environment().putAll(env)
            builder.environment()["YTS_JOB"] = marker
            val proc = EngineProcess(builder.start(), marker)
            if (!mergeStderr) proc.collectStderr()
            return proc
        }

        /** Minden olyan saját folyamat leállítása, amely a jelölőt hordozza. */
        fun killMarked(marker: String) {
            val needle = "YTS_JOB=$marker"
            val self = android.os.Process.myPid()
            File("/proc").listFiles()?.forEach { dir ->
                val pid = dir.name.toIntOrNull() ?: return@forEach
                if (pid == self) return@forEach
                val env = runCatching { File(dir, "environ").readBytes() }.getOrNull() ?: return@forEach
                if (String(env, Charsets.ISO_8859_1).split('\u0000').any { it == needle }) {
                    runCatching { android.os.Process.sendSignal(pid, 9) }
                }
            }
        }
    }

    private fun collectStderr() {
        stderrThread = Thread {
            runCatching {
                InputStreamReader(process.errorStream, Charsets.UTF_8).use { reader ->
                    val buf = CharArray(8192)
                    while (true) {
                        val n = reader.read(buf)
                        if (n < 0) break
                        synchronized(stderr) { if (stderr.length < 2_000_000) stderr.append(buf, 0, n) }
                    }
                }
            }
        }.apply {
            isDaemon = true
            start()
        }
    }

    /** A kimenet soronként; a \r is sorvégnek számít (FFmpeg és haladásjelző sorok). */
    fun forEachLine(onLine: (String) -> Unit) = readLines(process.inputStream, onLine)

    fun readStdout(limit: Int = 200_000_000): String {
        val bytes = process.inputStream.readBytesLimited(limit)
        return String(bytes, Charsets.UTF_8)
    }

    fun stderrText(): String {
        stderrThread?.join(5000)
        return synchronized(stderr) { stderr.toString() }
    }

    fun waitFor(): Int = process.waitFor()

    fun kill() {
        runCatching { killMarked(marker) }
        runCatching { process.destroyForcibly() }
    }

    private fun readLines(stream: InputStream, onLine: (String) -> Unit) {
        InputStreamReader(stream, Charsets.UTF_8).use { reader ->
            val line = StringBuilder()
            val buf = CharArray(8192)
            while (true) {
                val n = reader.read(buf)
                if (n < 0) break
                for (i in 0 until n) {
                    val c = buf[i]
                    if (c == '\n' || c == '\r') {
                        if (line.isNotEmpty()) onLine(line.toString())
                        line.setLength(0)
                    } else if (line.length < 100_000) {
                        line.append(c)
                    }
                }
            }
            if (line.isNotEmpty()) onLine(line.toString())
        }
    }
}

internal fun InputStream.readBytesLimited(limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(65536)
    while (true) {
        val n = read(buf)
        if (n < 0) break
        if (out.size() + n > limit) throw EngineException(ErrorType.BAD_RESPONSE, "response too large")
        out.write(buf, 0, n)
    }
    return out.toByteArray()
}

/** Folyamat futtatása a megszakítási jelzővel összekötve. */
internal inline fun <T> CancelToken.run(process: EngineProcess, block: (EngineProcess) -> T): T {
    attach(process)
    try {
        return block(process)
    } catch (e: java.io.IOException) {
        // Megszakításkor a leállított folyamat kimenetének olvasása is megszakad: ez nem hiba.
        if (cancelled) throw CancelledException()
        throw e
    } finally {
        detach(process)
    }
}
