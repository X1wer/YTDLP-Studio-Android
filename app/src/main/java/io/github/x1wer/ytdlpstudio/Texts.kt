package io.github.x1wer.ytdlpstudio

import android.content.Context
import io.github.x1wer.ytdlpstudio.core.AudioKind
import io.github.x1wer.ytdlpstudio.core.AudioTrack
import io.github.x1wer.ytdlpstudio.core.DownloadOptions
import io.github.x1wer.ytdlpstudio.core.ErrorType
import io.github.x1wer.ytdlpstudio.core.Explained
import io.github.x1wer.ytdlpstudio.core.Langs
import io.github.x1wer.ytdlpstudio.core.Mode
import io.github.x1wer.ytdlpstudio.core.PostStep
import io.github.x1wer.ytdlpstudio.core.Progress
import io.github.x1wer.ytdlpstudio.core.Stage
import io.github.x1wer.ytdlpstudio.core.SubKind
import io.github.x1wer.ytdlpstudio.core.Subtitle
import io.github.x1wer.ytdlpstudio.core.TimeFmt
import io.github.x1wer.ytdlpstudio.core.ValidationError
import io.github.x1wer.ytdlpstudio.engine.JobWarning
import java.util.Locale

/** A modellek felhasználói szövegei az alkalmazás aktuális nyelvén. */
object Texts {
    fun locale(context: Context): Locale = context.resources.configuration.locales[0] ?: Locale.getDefault()

    fun clock(seconds: Long): String {
        val s = maxOf(0, seconds)
        return if (s >= 3600) "%d:%02d:%02d".format(Locale.ROOT, s / 3600, s / 60 % 60, s % 60)
        else "%d:%02d".format(Locale.ROOT, s / 60, s % 60)
    }

    fun language(context: Context, code: String, fallback: String = ""): String = Langs.name(code, locale(context), fallback)

    // -- hangsávok és feliratok ---------------------------------------------------- //

    fun audioTrackLabel(context: Context, track: AudioTrack): String {
        val name = if (track.language.isEmpty()) context.getString(R.string.default_audio)
        else language(context, track.language, context.getString(R.string.default_audio))
        val kind = when (track.kind) {
            AudioKind.ORIGINAL -> R.string.audio_kind_original
            AudioKind.DUBBED -> R.string.audio_kind_dubbed
            AudioKind.DUBBED_AUTO -> R.string.audio_kind_dubbed_auto
            AudioKind.DESCRIPTIVE -> R.string.audio_kind_descriptive
            AudioKind.DEFAULT -> null
        }
        return if (kind == null) name else "$name – ${context.getString(kind)}"
    }

    fun audioTrackDetail(context: Context, track: AudioTrack): String {
        val parts = track.codecs.toMutableList()
        if (track.abr > 0) parts += context.getString(R.string.max_kbps, "%.0f".format(Locale.ROOT, track.abr))
        return parts.joinToString(" · ")
    }

    fun subtitleLabel(context: Context, sub: Subtitle): String {
        val name = language(context, sub.language.removeSuffix("-orig"), sub.name.ifEmpty { sub.language })
        var kind = when (sub.kind) {
            SubKind.MANUAL -> context.getString(R.string.sub_kind_manual)
            SubKind.AUTO -> context.getString(if (Langs.isOriginalVariant(sub.language)) R.string.sub_kind_auto_orig else R.string.sub_kind_auto)
            SubKind.TRANSLATED -> context.getString(R.string.sub_kind_translated)
        }
        if (sub.kind == SubKind.TRANSLATED && sub.source.isNotEmpty()) {
            kind += " " + context.getString(R.string.sub_from_source, Langs.inSentence(sub.source, locale(context)))
        }
        return "$name – $kind"
    }

    fun subtitleTitle(context: Context, sub: Subtitle?, lang: String): String =
        if (sub != null) subtitleLabel(context, sub) else language(context, lang, lang)

    // -- hibák --------------------------------------------------------------------- //

    private fun errorStrings(type: ErrorType): Pair<Int, Int> = when (type) {
        ErrorType.UNSUPPORTED_URL -> R.string.err_unsupported_url_t to R.string.err_unsupported_url_m
        ErrorType.DRM -> R.string.err_drm_t to R.string.err_drm_m
        ErrorType.PRIVATE -> R.string.err_private_t to R.string.err_private_m
        ErrorType.UNAVAILABLE -> R.string.err_unavailable_t to R.string.err_unavailable_m
        ErrorType.GEO -> R.string.err_geo_t to R.string.err_geo_m
        ErrorType.AGE -> R.string.err_age_t to R.string.err_age_m
        ErrorType.BOT_CHECK -> R.string.err_bot_check_t to R.string.err_bot_check_m
        ErrorType.MEMBERS_ONLY -> R.string.err_members_t to R.string.err_members_m
        ErrorType.UPCOMING -> R.string.err_upcoming_t to R.string.err_upcoming_m
        ErrorType.RATE_LIMIT -> R.string.err_rate_limit_t to R.string.err_rate_limit_m
        ErrorType.FORBIDDEN -> R.string.err_forbidden_t to R.string.err_forbidden_m
        ErrorType.NOT_FOUND -> R.string.err_not_found_t to R.string.err_not_found_m
        ErrorType.SERVER -> R.string.err_server_t to R.string.err_server_m
        ErrorType.FORMAT_UNAVAILABLE -> R.string.err_format_t to R.string.err_format_m
        ErrorType.NO_INTERNET -> R.string.err_no_internet_t to R.string.err_no_internet_m
        ErrorType.CONNECTION -> R.string.err_connection_t to R.string.err_connection_m
        ErrorType.SSL -> R.string.err_ssl_t to R.string.err_ssl_m
        ErrorType.NO_SPACE -> R.string.err_no_space_t to R.string.err_no_space_m
        ErrorType.PERMISSION -> R.string.err_permission_t to R.string.err_permission_m
        ErrorType.POSTPROCESS -> R.string.err_postprocess_t to R.string.err_postprocess_m
        ErrorType.LIVE -> R.string.err_live_t to R.string.err_live_m
        ErrorType.JS_CHALLENGE -> R.string.err_js_t to R.string.err_js_m
        ErrorType.BAD_RESPONSE -> R.string.err_bad_response_t to R.string.err_bad_response_m
        ErrorType.EMPTY_PLAYLIST -> R.string.err_empty_playlist_t to R.string.err_empty_playlist_m
        ErrorType.NO_OUTPUT -> R.string.err_no_output_t to R.string.err_no_output_m
        ErrorType.SUBTITLES_RATE_LIMITED -> R.string.err_subs_rate_t to R.string.err_subs_rate_m
        ErrorType.TRANSLATED_UNAVAILABLE -> R.string.err_translated_t to R.string.err_translated_m
        ErrorType.SUBTITLES_FAILED -> R.string.err_subs_failed_t to R.string.err_subs_failed_m
        ErrorType.NO_CUES_IN_CLIP -> R.string.err_no_cues_t to R.string.err_no_cues_m
        ErrorType.ENGINE_UNAVAILABLE -> R.string.err_engine_t to R.string.err_engine_m
        ErrorType.SAVE_FAILED -> R.string.err_save_t to R.string.err_save_m
        ErrorType.DRIVE_NO_ACCESS -> R.string.err_drive_access_t to R.string.err_drive_access_m
        ErrorType.DRIVE_QUOTA -> R.string.err_drive_quota_t to R.string.err_drive_quota_m
        ErrorType.DRIVE_EMPTY -> R.string.err_drive_empty_t to R.string.err_drive_empty_m
        ErrorType.UNKNOWN -> R.string.err_unknown_t to R.string.err_unknown_m
    }

    fun errorTitle(context: Context, error: Explained): String = context.getString(errorStrings(error.type).first)

    fun errorMessage(context: Context, error: Explained): String =
        if (error.type == ErrorType.UNKNOWN && error.summary.isNotEmpty()) error.summary
        else context.getString(errorStrings(error.type).second)

    fun validation(context: Context, error: ValidationError): String = context.getString(
        when (error) {
            ValidationError.URL_INVALID -> R.string.val_url_invalid
            ValidationError.URL_WHITESPACE -> R.string.val_url_whitespace
            ValidationError.URL_CREDENTIALS -> R.string.val_url_credentials
            ValidationError.URL_TOO_LONG -> R.string.val_url_too_long
            ValidationError.TIME_FORMAT -> R.string.val_time_format
            ValidationError.TIME_CHARS -> R.string.val_time_chars
            ValidationError.TIME_NEGATIVE -> R.string.val_time_negative
            ValidationError.TIME_RANGE -> R.string.val_time_range
            ValidationError.BAD_OPTION -> R.string.val_bad_option
            ValidationError.START_NEGATIVE -> R.string.val_start_negative
            ValidationError.END_NOT_POSITIVE -> R.string.val_end_not_positive
            ValidationError.CLIP_TOO_SHORT -> R.string.val_clip_short
            ValidationError.START_BEYOND_END -> R.string.val_start_beyond
            ValidationError.NO_SUBTITLE_SELECTED -> R.string.val_no_subtitle
            ValidationError.BAD_LANGUAGE -> R.string.val_bad_language
            ValidationError.BAD_AUDIO_TRACK -> R.string.val_bad_audio
            ValidationError.INFO_EXPIRED -> R.string.val_info_expired
        },
    )

    fun warning(context: Context, warning: JobWarning): String = when (warning) {
        is JobWarning.SubtitlesMissing -> {
            val names = if (warning.languages.isEmpty()) context.getString(R.string.warn_some_subtitles)
            else warning.languages.joinToString(", ") { language(context, it, it) }
            val reason = when (warning.reason) {
                ErrorType.TRANSLATED_UNAVAILABLE -> context.getString(R.string.err_translated_m)
                ErrorType.SUBTITLES_RATE_LIMITED -> context.getString(R.string.err_subs_rate_m)
                ErrorType.SUBTITLES_FAILED -> ""
                else -> errorMessage(context, Explained(warning.reason, warning.summary))
            }
            context.getString(R.string.warn_subtitles_missing, names) + if (reason.isNotEmpty()) " $reason" else ""
        }
        is JobWarning.EmbedFailed -> context.getString(R.string.warn_embed_failed)
        is JobWarning.NoCuesInClip -> context.getString(R.string.warn_no_cues, warning.languages.joinToString(", ") { language(context, it, it) })
    }

    // -- haladás ------------------------------------------------------------------- //

    fun stage(context: Context, p: Progress): String = when (p.stage) {
        Stage.QUEUED -> context.getString(R.string.status_queued)
        Stage.STARTING -> context.getString(R.string.status_starting)
        Stage.DOWNLOADING -> context.getString(if (p.reconnecting) R.string.status_reconnecting else R.string.status_downloading) +
            if (p.streams > 1) " (" + context.getString(R.string.status_stream, p.stream, p.streams) + ")" else ""
        Stage.SUBTITLES -> context.getString(R.string.status_subtitles)
        Stage.PROCESSING, Stage.FINISHING -> context.getString(
            when (p.step) {
                PostStep.MERGE -> R.string.step_merge
                PostStep.EXTRACT_AUDIO -> R.string.step_extract_audio
                PostStep.REMUX -> R.string.step_remux
                PostStep.CONVERT -> R.string.step_convert
                PostStep.METADATA -> R.string.step_metadata
                PostStep.THUMBNAIL -> R.string.step_thumbnail
                PostStep.SUBTITLES -> R.string.step_subtitles
                PostStep.MOVE -> R.string.step_move
                PostStep.FIXUP -> R.string.step_fixup
                PostStep.CHAPTERS -> R.string.step_chapters
                PostStep.OTHER, null -> R.string.step_other
            },
        ) + "…"
        Stage.DONE -> context.getString(R.string.status_done)
    }

    /** „Letöltés 45% · 2,1 MB/s · még 0:35” */
    fun progressLine(context: Context, p: Progress): String {
        val parts = mutableListOf(stage(context, p))
        if (p.stage == Stage.DOWNLOADING) {
            p.percent?.let { parts[0] = parts[0] + " " + "%.0f%%".format(locale(context), it) }
            TimeFmt.speed(p.speed, locale(context))?.let { parts += it }
            p.eta?.let { if (it > 0) parts += context.getString(R.string.eta, clock(it.toLong())) }
        }
        return parts.joinToString(" · ")
    }

    /** A sorkártya rövid leírása, pl. „Videó · 1080p · MP4”. */
    fun jobSummary(context: Context, opts: DownloadOptions): String {
        val parts = mutableListOf<String>()
        when (opts.mode) {
            Mode.VIDEO -> {
                parts += context.getString(R.string.mode_video)
                parts += if (opts.quality == "best") context.getString(R.string.quality_best) else "${opts.quality}p"
                parts += opts.effectiveContainer.uppercase()
            }
            Mode.AUDIO -> {
                parts += context.getString(R.string.mode_audio)
                parts += if (opts.audioFormat == "original") context.getString(R.string.audio_format_original) else opts.audioFormat.uppercase()
            }
            Mode.SUBTITLES -> {
                parts += context.getString(R.string.mode_subtitles)
                parts += opts.subtitleFormat.uppercase()
            }
            Mode.FILE -> {
                parts += "Google Drive"
                opts.fileFormat.ifEmpty { opts.title.substringAfterLast('.', "") }.takeIf { it.length in 1..5 }?.let { parts += it.uppercase() }
            }
        }
        if (opts.isClip) parts += "✂ " + TimeFmt.format(opts.start ?: 0.0) + "–" + (opts.end?.let { TimeFmt.format(it) } ?: "…")
        return parts.joinToString(" · ")
    }
}
