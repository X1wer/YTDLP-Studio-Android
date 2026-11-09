package io.github.x1wer.ytdlpstudio.engine

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/** Részletes napló a Beállítások → Napló képernyőhöz (csak a telefonon marad). */
object AppLog {
    private const val MAX_LINES = 4000
    private val lines = ArrayDeque<String>()
    private val stamp = SimpleDateFormat("HH:mm:ss", Locale.ROOT)
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version

    fun i(text: String) {
        val clean = text.trimEnd()
        if (clean.isEmpty()) return
        Log.i("YTDLPStudio", clean)
        synchronized(lines) {
            lines.addLast("${stamp.format(Date())}  $clean")
            while (lines.size > MAX_LINES) lines.removeFirst()
        }
        _version.value += 1
    }

    fun snapshot(): String = synchronized(lines) { lines.joinToString("\n") }

    fun clear() {
        synchronized(lines) { lines.clear() }
        _version.value += 1
    }
}
