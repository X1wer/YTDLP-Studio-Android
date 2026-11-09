package io.github.x1wer.ytdlpstudio.core

/** Felhasználói bevitel hibái; a felület a saját nyelvén írja ki őket. */
enum class ValidationError {
    URL_INVALID,
    URL_WHITESPACE,
    URL_CREDENTIALS,
    URL_TOO_LONG,
    TIME_FORMAT,
    TIME_CHARS,
    TIME_NEGATIVE,
    TIME_RANGE,
    BAD_OPTION,
    START_NEGATIVE,
    END_NOT_POSITIVE,
    CLIP_TOO_SHORT,
    START_BEYOND_END,
    NO_SUBTITLE_SELECTED,
    BAD_LANGUAGE,
    BAD_AUDIO_TRACK,
    INFO_EXPIRED,
}

class ValidationException(val error: ValidationError) : IllegalArgumentException(error.name)
