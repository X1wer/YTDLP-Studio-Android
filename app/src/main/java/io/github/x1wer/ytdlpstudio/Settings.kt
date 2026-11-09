package io.github.x1wer.ytdlpstudio

import android.content.Context
import io.github.x1wer.ytdlpstudio.core.Choices
import io.github.x1wer.ytdlpstudio.core.Mode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

/** A felhasználó beállításai és utolsó választásai (csak a telefonon tárolva). */
data class SettingsState(
    val theme: String = "system",
    val dynamicColor: Boolean = false,
    /** Egyéni mentési mappa (SAF tree URI); üres = Letöltések/YTDLP Studio. */
    val saveTree: String = "",
    val playlistSubfolder: Boolean = true,
    val playlistNumbering: Boolean = true,
    val subLangs: String = "",
    val updateChannel: String = "stable",
    val wifiOnly: Boolean = false,
    val mode: Mode = Mode.VIDEO,
    val container: String = "mp4",
    val quality: String = "best",
    val videoCodec: String = "auto",
    val audioFormat: String = "mp3",
    val audioQuality: String = "best",
    val subtitleFormat: String = "srt",
    val embedSubtitles: Boolean = false,
    val embedThumbnail: Boolean = true,
    val embedMetadata: Boolean = true,
    val accurateCut: Boolean = false,
)

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    val state: StateFlow<SettingsState> = _state
    val value: SettingsState get() = _state.value

    fun update(block: (SettingsState) -> SettingsState) {
        val new = block(_state.value)
        if (new == _state.value) return
        write(new)
        _state.value = new
    }

    private fun defaultSubLangs(): String =
        if (Locale.getDefault().language == "hu") "hu, en" else Locale.getDefault().language.let { if (it == "en") "en" else "$it, en" }

    private fun String.oneOf(choices: List<String>, fallback: String) = if (this in choices) this else fallback

    private fun read(): SettingsState {
        val d = SettingsState()
        return SettingsState(
            theme = (prefs.getString("theme", d.theme) ?: d.theme).oneOf(listOf("system", "light", "dark"), d.theme),
            dynamicColor = prefs.getBoolean("dynamicColor", d.dynamicColor),
            saveTree = prefs.getString("saveTree", "").orEmpty(),
            playlistSubfolder = prefs.getBoolean("playlistSubfolder", d.playlistSubfolder),
            playlistNumbering = prefs.getBoolean("playlistNumbering", d.playlistNumbering),
            subLangs = prefs.getString("subLangs", null) ?: defaultSubLangs(),
            updateChannel = (prefs.getString("updateChannel", d.updateChannel) ?: d.updateChannel).oneOf(listOf("stable", "nightly"), d.updateChannel),
            wifiOnly = prefs.getBoolean("wifiOnly", d.wifiOnly),
            mode = runCatching { Mode.valueOf(prefs.getString("mode", d.mode.name)!!) }.getOrDefault(d.mode),
            container = (prefs.getString("container", d.container) ?: d.container).oneOf(Choices.CONTAINERS, d.container),
            quality = prefs.getString("quality", d.quality) ?: d.quality,
            videoCodec = (prefs.getString("videoCodec", d.videoCodec) ?: d.videoCodec).oneOf(Choices.VIDEO_CODECS, d.videoCodec),
            audioFormat = (prefs.getString("audioFormat", d.audioFormat) ?: d.audioFormat).oneOf(Choices.AUDIO_FORMATS, d.audioFormat),
            audioQuality = (prefs.getString("audioQuality", d.audioQuality) ?: d.audioQuality).oneOf(Choices.AUDIO_QUALITIES, d.audioQuality),
            subtitleFormat = (prefs.getString("subtitleFormat", d.subtitleFormat) ?: d.subtitleFormat).oneOf(Choices.SUBTITLE_FORMATS, d.subtitleFormat),
            embedSubtitles = prefs.getBoolean("embedSubtitles", d.embedSubtitles),
            embedThumbnail = prefs.getBoolean("embedThumbnail", d.embedThumbnail),
            embedMetadata = prefs.getBoolean("embedMetadata", d.embedMetadata),
            accurateCut = prefs.getBoolean("accurateCut", d.accurateCut),
        )
    }

    private fun write(s: SettingsState) {
        prefs.edit()
            .putString("theme", s.theme)
            .putBoolean("dynamicColor", s.dynamicColor)
            .putString("saveTree", s.saveTree)
            .putBoolean("playlistSubfolder", s.playlistSubfolder)
            .putBoolean("playlistNumbering", s.playlistNumbering)
            .putString("subLangs", s.subLangs)
            .putString("updateChannel", s.updateChannel)
            .putBoolean("wifiOnly", s.wifiOnly)
            .putString("mode", s.mode.name)
            .putString("container", s.container)
            .putString("quality", s.quality)
            .putString("videoCodec", s.videoCodec)
            .putString("audioFormat", s.audioFormat)
            .putString("audioQuality", s.audioQuality)
            .putString("subtitleFormat", s.subtitleFormat)
            .putBoolean("embedSubtitles", s.embedSubtitles)
            .putBoolean("embedThumbnail", s.embedThumbnail)
            .putBoolean("embedMetadata", s.embedMetadata)
            .putBoolean("accurateCut", s.accurateCut)
            .apply()
    }
}
