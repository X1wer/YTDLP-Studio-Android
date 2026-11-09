package io.github.x1wer.ytdlpstudio

import io.github.x1wer.ytdlpstudio.core.Finalize
import org.junit.Assert.assertEquals
import org.junit.Test

class FinalizeTest {
    @Test
    fun videoAndSubtitlesAreGroupedAndRenamedTogether() {
        val media = listOf("Cím [abc].mp4")
        val subs = listOf("Cím [abc].hu.srt", "Cím [abc].en.auto.srt", "Másik [x].de.vtt")
        val groups = Finalize.groups(media, subs, listOf("hu", "en", "de"))
        assertEquals(listOf("Cím [abc].mp4", "Cím [abc].hu.srt", "Cím [abc].en.auto.srt"), groups[0].members)
        assertEquals("Másik [x]", groups[1].base)
        // Ha a videó már létezik, a feliratok is ugyanazt a „(2)” utótagot kapják.
        val existing = setOf("Cím [abc].mp4", "Cím [abc] (2).hu.srt")
        val names = Finalize.freeNames(groups[0]) { it in existing }.map { it.second }
        assertEquals(listOf("Cím [abc] (3).mp4", "Cím [abc] (3).hu.srt", "Cím [abc] (3).en.auto.srt"), names)
        assertEquals("Cím [abc].mp4", Finalize.freeNames(groups[0]) { false }.first().second)
    }

    @Test
    fun languagesFoldersAndMimeTypes() {
        assertEquals("zh-Hans", Finalize.languageOf("A [x].zh-Hans.srt", listOf("zh", "zh-Hans")))
        assertEquals("Lista_ _best_ _ 2024_", Finalize.safeFolder("Lista: \"best\" / 2024?", "Playlist"))
        assertEquals("CON_", Finalize.safeFolder("CON", "Playlist"))
        assertEquals("Playlist", Finalize.safeFolder("  ..  ", "Playlist"))
        assertEquals("video/mp4", Finalize.mimeOf("a.MP4"))
        assertEquals("audio/mpeg", Finalize.mimeOf("a.mp3"))
        assertEquals("application/x-subrip", Finalize.mimeOf("a.hu.srt"))
        assertEquals("application/octet-stream", Finalize.mimeOf("a.xyz"))
    }
}
