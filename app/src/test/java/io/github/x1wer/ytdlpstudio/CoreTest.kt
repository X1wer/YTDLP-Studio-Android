package io.github.x1wer.ytdlpstudio

import io.github.x1wer.ytdlpstudio.core.Args
import io.github.x1wer.ytdlpstudio.core.AudioKind
import io.github.x1wer.ytdlpstudio.core.DownloadOptions
import io.github.x1wer.ytdlpstudio.core.ErrorKind
import io.github.x1wer.ytdlpstudio.core.ErrorType
import io.github.x1wer.ytdlpstudio.core.Errors
import io.github.x1wer.ytdlpstudio.core.Estimate
import io.github.x1wer.ytdlpstudio.core.Langs
import io.github.x1wer.ytdlpstudio.core.Mode
import io.github.x1wer.ytdlpstudio.core.PlaylistInfo
import io.github.x1wer.ytdlpstudio.core.SubKind
import io.github.x1wer.ytdlpstudio.core.Subtitle
import io.github.x1wer.ytdlpstudio.core.TimeFmt
import io.github.x1wer.ytdlpstudio.core.Urls
import io.github.x1wer.ytdlpstudio.core.ValidationError
import io.github.x1wer.ytdlpstudio.core.ValidationException
import io.github.x1wer.ytdlpstudio.core.VideoInfo
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Locale

const val URL = "https://www.youtube.com/watch?v=0e3GPea1Tyg"
val HU: Locale = Locale.forLanguageTag("hu")

fun fixture(name: String): JsonObject {
    val text = TimeAndUrlTest::class.java.getResource("/fixtures/$name")!!.readText()
    return Json.parseToJsonElement(text).jsonObject
}

fun json(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

private fun multi() = VideoInfo.fromJson(fixture("youtube_multi_audio.json"), URL)
private val noFiles: (String) -> Boolean = { false }
private val allFiles: (String) -> Boolean = { true }
private val tools = Args.Tools(ffmpeg = "/lib/libffmpeg.so", quickJs = "/lib/libqjs.so", cacheDir = "/cache/yt-dlp")

private fun expectInvalid(error: ValidationError? = null, block: () -> Unit) {
    try {
        block()
        fail("ValidationException expected")
    } catch (e: ValidationException) {
        if (error != null) assertEquals(error, e.error)
    }
}

class TimeAndUrlTest {
    @Test
    fun timeParsing() {
        assertEquals(6120.0, TimeFmt.parse("01:42:00")!!, 0.0)
        assertEquals(930.0, TimeFmt.parse("15:30")!!, 0.0)
        assertEquals(2.5, TimeFmt.parse("2,5")!!, 0.0)
        assertNull(TimeFmt.parse("  "))
        assertEquals("01:42:00", TimeFmt.format(6120.0))
        assertEquals("00:00:13.5", TimeFmt.format(13.5))
        for (bad in listOf("2:99", "-1", "a", "12:0:0:1", "1:-5")) expectInvalid { TimeFmt.parse(bad) }
        assertEquals("3:07", TimeFmt.duration(187.0))
        assertEquals("1:02:03", TimeFmt.duration(3723.0))
        assertEquals("1,5 MB", TimeFmt.size(1.5 * 1024 * 1024, HU))
        assertEquals("1.5 MB", TimeFmt.size(1.5 * 1024 * 1024, Locale.ENGLISH))
    }

    @Test
    fun urlValidation() {
        for (bad in listOf("file:///etc/passwd", "javascript:alert(1)", "no-url", "https://a.com\nfoo",
            "https://user:pw@a.com/x", "ftp://a.com/v", "https://a.com/x y")) {
            expectInvalid { Urls.validate(bad) }
        }
        assertEquals("https://youtu.be/abc?t=5", Urls.extract("nézd: https://youtu.be/abc?t=5 jó"))
        assertEquals("https://youtube.com/watch?v=x", Urls.extract("youtube.com/watch?v=x"))
        assertEquals("https://youtu.be/abc", Urls.extract("Check this out! https://youtu.be/abc."))
        assertEquals(true to true, Urls.youtubeContext("https://www.youtube.com/watch?v=a&list=PL1"))
        assertEquals(false to true, Urls.youtubeContext("https://www.youtube.com/playlist?list=PL1"))
        assertEquals(true to false, Urls.youtubeContext("https://www.youtube.com/shorts/mRsqfmoJb1M"))
        assertTrue(Urls.isYoutube("https://m.youtube.com/watch?v=x") && Urls.isYoutube("https://youtu.be/x"))
        assertFalse(Urls.isYoutube("https://commons.wikimedia.org/wiki/File:Big_Buck_Bunny_4K.webm"))
        assertFalse(Urls.isYoutube("https://notyoutube.example/watch"))
        assertEquals("youtube", Urls.siteKey("https://youtu.be/x"))
        assertEquals("commons.wikimedia.org", Urls.siteKey("https://commons.wikimedia.org/wiki/File:A.webm"))
        assertEquals("vimeo.com", Urls.siteKey("https://www.vimeo.com/1"))
        assertEquals(ErrorType.RATE_LIMIT, Errors.explain("[https @ 0x71] HTTP error 429 Too many requests").type)
    }

    @Test
    fun metadataArgsPlaylistHandling() {
        assertTrue("--no-playlist" in Args.metadata("https://www.youtube.com/watch?v=a&list=PL1", tools))
        val args = Args.metadata("https://www.youtube.com/playlist?list=PL1", tools)
        assertTrue("--flat-playlist" in args)
        assertEquals(listOf("--", "https://www.youtube.com/playlist?list=PL1"), args.takeLast(2))
        assertEquals("utf-8", args[args.indexOf("--encoding") + 1])
        assertEquals("quickjs:/lib/libqjs.so", args[args.indexOf("--js-runtimes") + 1])
        assertEquals("/lib/libffmpeg.so", args[args.indexOf("--ffmpeg-location") + 1])
    }

    @Test
    fun languages() {
        assertEquals("Angol (Egyesült Államok)", Langs.name("en-US", HU))
        assertEquals("English (United States)", Langs.name("en-US", Locale.ENGLISH))
        assertEquals("Magyar", Langs.name("hu", HU))
        assertEquals("Hungarian", Langs.name("hu", Locale.ENGLISH))
        assertTrue(Langs.name("zh-Hans", HU).startsWith("Kínai ("))
        assertEquals("Angol", Langs.name("en-orig", HU))
        assertEquals("Héber", Langs.name("iw", HU))
        // Ismeretlen kódnál a YouTube-tól kapott név jelenik meg.
        assertEquals("Klingon (fan)", Langs.name("qqx", HU, "Klingon (fan)"))
        assertEquals("angol", Langs.inSentence("en", HU))
        assertEquals("English", Langs.inSentence("en", Locale.ENGLISH))
        assertEquals("hun", Langs.iso639_2("hu"))
        assertEquals("deu", Langs.iso639_2("de-DE"))
        assertEquals("heb", Langs.iso639_2("iw"))
        assertEquals(listOf("hu", "en"), Langs.parseList("hu, en;;hu  x$"))
    }
}

class MetadataTest {
    @Test
    fun realMultiAudioMetadata() {
        val info = multi()
        assertEquals("\$456,000 Squid Game In Real Life!", info.title)
        assertEquals(1080, info.heights[0])
        assertEquals(7, info.chapters.size)
        val original = info.audioTracks[0]
        assertEquals("en-US" to AudioKind.ORIGINAL, original.language to original.kind)
        assertEquals("ba[language=en-US]", original.selector)
        val kinds = info.audioTracks.associate { it.language to it.kind }
        assertEquals(AudioKind.DUBBED, kinds["de"])
        // Nem állítja, hogy AI-szinkron, ha a metaadat ezt nem jelzi.
        assertFalse(AudioKind.DUBBED_AUTO in kinds.values)
        assertTrue(info.multiLanguageAudio)
        assertTrue(info.isYoutube)
    }

    @Test
    fun subtitleKindsFromRealMetadata() {
        val info = multi()
        val byKey = info.subtitles.associateBy { it.key }
        assertEquals(SubKind.MANUAL, byKey["manual:en"]!!.kind)
        assertEquals(SubKind.AUTO, byKey["auto:en-orig"]!!.kind)
        assertEquals(SubKind.TRANSLATED, byKey["auto:hu"]!!.kind)
        assertEquals("en", byKey["auto:hu"]!!.source)
        val ordered = VideoInfo.sortSubtitles(info.subtitles, listOf("hu", "en")) { it.language }
        assertEquals("hu", ordered[0].language)
    }

    @Test
    fun hlsMirrorOfManualSubtitleIsHidden() {
        val info = VideoInfo.fromJson(fixture("youtube_zoo.json"), "https://www.youtube.com/watch?v=jNQXAC9IVRw")
        assertEquals(listOf("manual:de", "manual:en"), info.subtitles.map { it.key }.sorted())
        assertEquals(1, info.audioTracks.size)
        assertEquals(AudioKind.DEFAULT, info.audioTracks[0].kind)
    }

    @Test
    fun aiDubOnlyWhenMarked() {
        val raw = json(
            """{"id":"x","title":"t","formats":[
            {"format_id":"1","vcodec":"none","acodec":"opus","language":"en","language_preference":10,"format_note":"English original (default)"},
            {"format_id":"2","vcodec":"none","acodec":"opus","language":"hu","format_note":"Hungarian (dubbed-auto)"},
            {"format_id":"3","vcodec":"none","acodec":"opus","language":"en","format_note":"English descriptive"}]}""",
        )
        val tracks = VideoInfo.fromJson(raw, URL).audioTracks.associateBy { it.key }
        assertEquals(AudioKind.DUBBED_AUTO, tracks["hu|DUBBED_AUTO"]!!.kind)
        assertTrue("[format_note*=descriptive]" in tracks["en|DESCRIPTIVE"]!!.selector)
        assertTrue("[format_note!*=descriptive]" in tracks["en|ORIGINAL"]!!.selector)
    }

    @Test
    fun playlistParsing() {
        val raw = json(
            """{"_type":"playlist","title":"Lista","uploader":"U","entries":[
            {"id":"aaaaaaaaaaa","title":"Első","duration":60,"ie_key":"Youtube","url":"https://www.youtube.com/watch?v=aaaaaaaaaaa"},
            {"id":"bbbbbbbbbbb","title":"[Private video]","ie_key":"Youtube","url":"https://www.youtube.com/watch?v=bbbbbbbbbbb"},
            {"id":"ccccccccccc","title":"Harmadik","ie_key":"Youtube"}]}""",
        )
        val pl = PlaylistInfo.fromJson(raw, "https://www.youtube.com/playlist?list=PL")
        assertEquals(listOf(true, false, true), pl.entries.map { it.available })
        assertEquals("https://www.youtube.com/watch?v=ccccccccccc", pl.entries[2].url)
        assertEquals(listOf(1, 2, 3), pl.entries.map { it.index })
    }
}

class ArgumentTest {
    @Test
    fun videoClipMultiAudio() {
        val tracks = multi().audioTracks.associateBy { it.language }
        val opts = DownloadOptions(
            url = URL, container = "mp4", quality = "1080", start = 930.0, end = 6120.5,
            audioSelectors = listOf(tracks["de"]!!.selector, tracks["es"]!!.selector), audioLanguages = listOf("de", "es"),
            accurateCut = true, duration = 7000.0,
        )
        assertEquals("mkv", opts.effectiveContainer)
        val args = Args.media(opts, "/work", tools, noFiles)
        assertTrue("*00:15:30-01:42:00.5" in args)
        assertTrue("--force-keyframes-at-cuts" in args)
        assertTrue("--audio-multistreams" in args)
        assertTrue("--no-embed-chapters" in args)
        assertEquals("mkv", args[args.indexOf("--merge-output-format") + 1])
        assertTrue(args[args.indexOf("-f") + 1].startsWith("bv[height<=1080]+ba[language=de]+ba[language=es]"))
        assertEquals("utf-8", args[args.indexOf("--encoding") + 1])
        assertTrue("--no-quiet" in args && "--progress" in args)
        assertTrue("(00.15.30–01.42.00,5)" in args[args.indexOf("-o") + 1])
        assertEquals(listOf("--", URL), args.takeLast(2))
    }

    @Test
    fun defaultVideoSelectorAndCompatibilitySort() {
        val opts = DownloadOptions(url = URL, quality = "720")
        assertEquals("bv*[height<=720]+ba", Args.videoFormat(opts).split("/")[0])
        assertTrue("lang,res,fps,hdr:12,vcodec:h264,acodec:aac" in Args.media(opts, "/w", tools, noFiles))
        val webm = DownloadOptions(url = URL, container = "webm")
        assertTrue("vcodec~=" in Args.videoFormat(webm))
        assertTrue("webm/mkv" in Args.media(webm, "/w", tools, noFiles))
        assertTrue("ba[language^=hu]" in Args.videoFormat(DownloadOptions(url = URL, preferredAudioLang = "hu")))
    }

    @Test
    fun audioModes() {
        val opts = DownloadOptions(
            url = URL, mode = Mode.AUDIO, audioFormat = "m4a",
            audioSelectors = listOf("ba[language=de]", "ba[language=es]"), audioLanguages = listOf("de", "es"),
        )
        assertEquals("ba[language=de]/b[language=de],ba[language=es]/b[language=es]", Args.audioFormat(opts))
        val args = Args.media(opts, "/w", tools, noFiles)
        assertTrue("lang,acodec:aac,res:480" in args)
        assertTrue(args[args.indexOf("-o") + 1].endsWith(".%(language|audio)s.%(ext)s"))
        assertFalse("--audio-format" in Args.media(DownloadOptions(url = URL, mode = Mode.AUDIO, audioFormat = "original"), "/w", tools, noFiles))
        val mp3 = Args.media(DownloadOptions(url = URL, mode = Mode.AUDIO, audioQuality = "192"), "/w", tools, noFiles)
        assertEquals("192K", mp3[mp3.indexOf("--audio-quality") + 1])
        assertEquals("res:480", mp3[mp3.indexOf("-S") + 1])
        assertTrue("--embed-thumbnail" in mp3)
    }

    @Test
    fun subtitlePlanAvoidsNameConflicts() {
        val subs = listOf(Subtitle("en", SubKind.MANUAL), Subtitle("en", SubKind.AUTO), Subtitle("hu", SubKind.TRANSLATED, source = "en"))
        val opts = DownloadOptions(url = URL, subtitles = subs)
        val plan = Args.subtitlePlan(opts)
        assertEquals(listOf("en", "hu"), plan[0].langs)
        assertTrue(plan[0].manual && plan[0].auto)
        assertEquals(Args.SubtitleStep(listOf("en"), manual = false, auto = true, suffix = "auto"), plan[1])
        val args = Args.subtitles(opts, "/w", tools, Args.SubtitleStep(listOf("zh-Hans"), false, true, "auto"), noFiles)
        assertEquals("zh\\-Hans", args[args.indexOf("--sub-langs") + 1])
        assertTrue("--write-auto-subs" in args && "--no-write-subs" in args)
        assertTrue(args[args.indexOf("-o") + 1].endsWith(".auto.%(ext)s"))
        assertEquals("srt", args[args.indexOf("--convert-subs") + 1])
    }

    @Test
    fun validation() {
        val bad = listOf(
            DownloadOptions(url = URL, mode = Mode.SUBTITLES),
            DownloadOptions(url = URL, start = 10.0, end = 10.2),
            DownloadOptions(url = URL, start = 100.0, duration = 50.0),
            DownloadOptions(url = URL, container = "avi"),
            DownloadOptions(url = URL, quality = "99999"),
            DownloadOptions(url = URL, audioSelectors = listOf("ba[language=x];rm"), audioLanguages = listOf("x")),
            DownloadOptions(url = URL, subtitles = listOf(Subtitle("en\$(x)", SubKind.MANUAL))),
            DownloadOptions(url = "https://a.com/\nx"),
        )
        for (opts in bad) expectInvalid { opts.validate(noFiles) }
        DownloadOptions(url = URL, start = 1.0, end = 2.0).validate(noFiles)
    }

    @Test
    fun savedAnalysisAndPoliteMode() {
        val opts = DownloadOptions(url = URL, infoJson = "/cache/info/a.json")
        val args = Args.media(opts, "/w", tools, allFiles)
        assertEquals(listOf("--load-info-json", "/cache/info/a.json"), args.takeLast(2))
        assertFalse(URL in args)
        val subs = Args.subtitles(opts.copy(subtitles = listOf(Subtitle("en", SubKind.MANUAL))), "/w", tools,
            Args.SubtitleStep(listOf("en"), true, false, ""), allFiles)
        assertTrue("--load-info-json" in subs)
        assertTrue("--sleep-requests" in Args.media(DownloadOptions(url = URL, polite = true), "/w", tools, noFiles))
        assertFalse("--sleep-requests" in Args.media(DownloadOptions(url = URL), "/w", tools, noFiles))
        expectInvalid(ValidationError.INFO_EXPIRED) { opts.validate(noFiles) }
    }

    @Test
    fun sectionOpenEnd() {
        assertEquals("*00:01:30-inf", Args.section(DownloadOptions(url = URL, start = 90.0)))
    }

    @Test
    fun sizeEstimate() {
        val info = multi()
        val full = Estimate.size(info, DownloadOptions(url = URL, quality = "1080"))!!
        val clip = Estimate.size(info, DownloadOptions(url = URL, quality = "1080", start = 0.0, end = info.duration!! / 2))!!
        val small = Estimate.size(info, DownloadOptions(url = URL, quality = "360"))!!
        val audio = Estimate.size(info, DownloadOptions(url = URL, mode = Mode.AUDIO))!!
        assertTrue(full > small)
        assertEquals(full / 2, clip, full * 0.01)
        assertTrue(audio < full)
    }
}

class ErrorTest {
    @Test
    fun rateLimitErrorsAreClassified() {
        val bot = Errors.explain("ERROR: [youtube] x: Sign in to confirm you're not a bot. Use --cookies-from-browser")
        assertEquals(ErrorType.BOT_CHECK, bot.type)
        assertTrue(bot.type.throttled)
        assertTrue(Errors.explain("HTTP Error 429: Too Many Requests").type.throttled)
        val age = Errors.explain("Sign in to confirm your age. This video may be inappropriate for some users.")
        assertEquals(ErrorKind.LOGIN, age.type.kind)
        assertFalse(age.type.throttled)
        assertEquals(ErrorKind.UPDATE, Errors.explain("HTTP Error 403: Forbidden").type.kind)
        val unknown = Errors.explain("\nERROR: [generic] abc: Something odd happened\nmore")
        assertEquals(ErrorType.UNKNOWN, unknown.type)
        assertEquals("Something odd happened", unknown.summary)
        assertTrue(Errors.isStaleSource("ERROR: unable to download video data: HTTP Error 403: Forbidden"))
    }

    @Test
    fun finalNetworkErrorIsReadFromTheSecondLine() {
        // A yt-dlp valódi kimenete megszakadt hálózatnál; az „ERROR:” után \r áll, ezért két sorként érkezik.
        val output = listOf(
            "[download] Got error: [Errno 7] No address associated with hostname. Retrying (1/10)...",
            "ERROR: ",
            "[download] Got error: [Errno 7] No address associated with hostname. Giving up after 10 retries",
        )
        assertEquals(listOf("ERROR: [Errno 7] No address associated with hostname. Giving up after 10 retries"), output.mapNotNull(Errors::errorLine))
        assertEquals(ErrorType.NO_INTERNET, Errors.explain(output.mapNotNull(Errors::errorLine).joinToString("\n")).type)
        assertEquals(listOf(true, false, false), output.map(Errors::isRetryLine))
        assertEquals(ErrorType.CONNECTION, Errors.explain("ERROR: [Errno 103] Software caused connection abort. Giving up after 10 retries").type)
        assertEquals("ERROR: x", Errors.errorLine("ERROR: x"))
        assertTrue(Errors.isRetryLine("[https @ 0x7f] Will reconnect at 123 in 3 second(s), error=Network is unreachable."))
        assertEquals(null, Errors.errorLine("[download] Destination: ERROR: film.mp4"))
    }

    @Test
    fun retriesWaitForTheNetwork() {
        val args = Args.media(DownloadOptions(url = "https://example.com/v"), "/w", Args.Tools()) { true }
        assertTrue(args.windowed(2).contains(listOf("--retry-sleep", "http:exp=1:20")))
        assertFalse("--downloader-args" in args)
        val clip = Args.media(DownloadOptions(url = "https://example.com/v", start = 1.0, end = 9.0), "/w", Args.Tools()) { true }
        assertTrue(clip.windowed(2).contains(listOf("--downloader-args", Args.FFMPEG_RECONNECT)))
    }
}
