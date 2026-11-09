package io.github.x1wer.ytdlpstudio

import io.github.x1wer.ytdlpstudio.core.ProgressTracker
import io.github.x1wer.ytdlpstudio.core.Stage
import io.github.x1wer.ytdlpstudio.core.SubtitleTrim
import io.github.x1wer.ytdlpstudio.core.Versions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.LocalDate

class SubtitleTrimTest {
    private val srt = "1\n00:00:01,000 --> 00:00:04,000\nElső\n\n2\n00:00:10,000 --> 00:00:12,500\nMásodik\nsor\n\n" +
        "3\n00:01:00,000 --> 00:01:02,000\nHarmadik\n"

    @Test
    fun srtIsCutAndShifted() {
        val out = SubtitleTrim.trimText(srt, start = 9.0, end = 61.0)
        assertEquals(
            "1\n00:00:01,000 --> 00:00:03,500\nMásodik\nsor\n\n2\n00:00:51,000 --> 00:00:52,000\nHarmadik\n",
            out,
        )
    }

    @Test
    fun vttKeepsHeaderAndInlineStamps() {
        val vtt = "WEBVTT\nKind: captions\n\nSTYLE\n::cue { color: yellow }\n\n" +
            "00:00:05.000 --> 00:00:07.000 align:start\n<00:00:05.500><c>szó</c>\n\n00:00:20.000 --> 00:00:21.000\nkint\n"
        val out = SubtitleTrim.trimText(vtt, start = 4.0, end = 10.0, vtt = true, offset = 0.25)
        assertTrue(out.startsWith("WEBVTT\nKind: captions\n\nSTYLE"))
        assertTrue("00:00:01.250 --> 00:00:03.250 align:start" in out)
        assertTrue("<00:00:01.750>" in out)
        assertFalse("kint" in out)
    }

    @Test
    fun emptyResultAndFile() {
        assertEquals("", SubtitleTrim.trimText(srt, start = 200.0))
        val dir = Files.createTempDirectory("yts").toFile()
        val file = File(dir, "a.hu.srt").apply { writeText("﻿" + srt.replace("\n", "\r\r\n")) }
        assertEquals(2, SubtitleTrim.trimFile(file, 9.0, 61.0))
        assertFalse(file.readText().contains('\r'))
        dir.deleteRecursively()
    }
}

class ProgressTest {
    @Test
    fun multiStreamProgressUsesRequestedSizes() {
        val t = ProgressTracker()
        t.onRequested("[\"137\", \"140\"]|[1000, null]|[null, 500]|NA")
        val p = t.onProgress("downloading|500|1000|NA|2048.5|3|137")!!
        assertEquals(Stage.DOWNLOADING, p.stage)
        assertEquals(100.0 * 500 / 1500, p.percent!!, 0.001)
        assertEquals(1, p.stream)
        assertEquals(2, p.streams)
        assertEquals(1500.0, p.total!!, 0.0)
        val done = t.onProgress("finished|1000|1000|NA|NA|NA|137")!!
        assertEquals(100.0 * 1000 / 1500, done.percent!!, 0.001)
        assertNull(done.speed)
        assertNull(t.onProgress("garbage"))
    }

    @Test
    fun ffmpegSectionProgress() {
        val line = "frame=  250 fps=50 q=-1.0 size=    2048KiB time=00:00:10.00 bitrate= 1677.7kbits/s speed=2.0x"
        assertTrue(ProgressTracker.isFfmpegStatus(line))
        val p = ProgressTracker.ffmpegProgress(line, 40.0)!!
        assertEquals(25.0, p.percent!!, 0.001)
        assertEquals(15.0, p.eta!!, 0.001)
        assertEquals(2048.0 * 1024, p.downloaded!!, 0.0)
    }
}

class VersionsTest {
    @Test
    fun versionsAndChecksums() {
        assertTrue(Versions.isNewer("2025.11.12", "2025.10.22"))
        assertTrue(Versions.isNewer("2025.11.12.232345", "2025.11.12"))
        assertFalse(Versions.isNewer("2025.11.12", "2025.11.12"))
        assertTrue(Versions.isNewer("2025.01.01", null))
        assertEquals(30L, Versions.ageDays("2026.10.10", LocalDate.of(2026, 11, 9)))
        assertNull(Versions.ageDays("unknown"))
        val sums = "${"a".repeat(64)}  yt-dlp.exe\n${"B".repeat(64)}  yt-dlp\n"
        assertEquals("b".repeat(64), Versions.checksumFor(sums, "yt-dlp"))
        assertNull(Versions.checksumFor(sums, "yt-dlp_linux"))
        assertEquals("c".repeat(64), Versions.digest("sha256:" + "C".repeat(64)))
        assertNull(Versions.digest("md5:abc"))
    }
}
