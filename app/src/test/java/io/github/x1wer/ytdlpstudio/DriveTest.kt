package io.github.x1wer.ytdlpstudio

import io.github.x1wer.ytdlpstudio.core.DownloadOptions
import io.github.x1wer.ytdlpstudio.core.Drive
import io.github.x1wer.ytdlpstudio.core.DriveFileInfo
import io.github.x1wer.ytdlpstudio.core.DriveKind
import io.github.x1wer.ytdlpstudio.core.DriveLink
import io.github.x1wer.ytdlpstudio.core.Mode
import io.github.x1wer.ytdlpstudio.core.ValidationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveTest {
    private val id = "0B9P1L--7Wd2vU3VUVlFnbTgtS2c"
    private val doc = "195j9eDD3ccgjQRttHhJPymLJUCOUjs-jmwTrekvdjFE"

    @Test
    fun recognisesEveryKindOfDriveLink() {
        for (url in listOf(
            "https://drive.google.com/file/d/$id/view?usp=sharing",
            "https://drive.google.com/file/d/$id",
            "https://drive.google.com/file/u/1/d/$id/edit",
            "https://drive.google.com/a/example.com/file/d/$id/view",
            "https://docs.google.com/file/d/$id/preview",
            "https://drive.google.com/uc?export=download&id=$id",
            "https://docs.google.com/uc?id=$id",
            "https://drive.usercontent.google.com/download?id=$id&export=download",
            "https://drive.usercontent.google.com/u/0/uc?id=$id&export=download",
        )) assertEquals(url, DriveLink(DriveKind.FILE, id), Drive.parse(url))
        assertEquals(DriveKind.DOCUMENT, Drive.parse("https://docs.google.com/document/d/$doc/edit?tab=t.0")?.kind)
        assertEquals(DriveKind.SPREADSHEET, Drive.parse("https://docs.google.com/spreadsheets/u/0/d/$doc/edit#gid=0")?.kind)
        assertEquals(DriveKind.PRESENTATION, Drive.parse("https://docs.google.com/presentation/d/$doc")?.kind)
        assertTrue(Drive.parse("https://docs.google.com/document/d/$doc/edit?usp=sharing&rtpof=true")!!.office)
        for (url in listOf(
            "https://drive.google.com/drive/folders/$id?usp=drive_link",
            "https://drive.google.com/drive/u/0/folders/$id",
            "https://drive.google.com/drive/mobile/folders/$id",
            "https://drive.google.com/embeddedfolderview?id=$id#list",
        )) assertEquals(url, DriveLink(DriveKind.FOLDER, id), Drive.parse(url))
        assertEquals(DriveKind.OPEN, Drive.parse("https://drive.google.com/open?id=$id")?.kind)
        assertEquals("0-abc_D", Drive.parse("https://drive.google.com/file/d/$id/view?resourcekey=0-abc_D")?.resourceKey)
    }

    @Test
    fun otherLinksAreLeftToYtdlp() {
        for (url in listOf(
            "https://www.youtube.com/watch?v=aqz-KE-bpKQ",
            "https://drive.google.com/drive/my-drive",
            "https://drive.google.com/",
            "https://docs.google.com/document/d/e/2PACX-short/pub",
            "https://docs.google.com/forms/d/$doc/viewform",
            "https://drive.google.com.example.com/file/d/$id/view",
            "https://example.com/file/d/$id/view",
            "https://example.com/?u=https://drive.google.com/file/d/$id/view",
            "ftp://drive.google.com/file/d/$id",
            "nem link",
        )) assertNull(url, Drive.parse(url))
        // A paraméterként átvett kulcs nem törhet ki a cím többi részébe.
        assertEquals("", Drive.parse("https://drive.google.com/file/d/$id/view?resourcekey=a%26id%3Dx")?.resourceKey)
    }

    @Test
    fun buildsDownloadAddresses() {
        val file = Drive.downloadUrls(DriveLink(DriveKind.FILE, id, "0-k"))
        assertEquals(listOf("https://drive.usercontent.google.com/download?id=$id&export=download&confirm=t&resourcekey=0-k"), file)
        val direct = "https://drive.usercontent.google.com/download?id=$doc&export=download&confirm=t"
        val document = DriveLink(DriveKind.DOCUMENT, doc)
        assertEquals(listOf("https://docs.google.com/document/d/$doc/export?format=docx", direct), Drive.downloadUrls(document))
        assertEquals(listOf("https://docs.google.com/document/d/$doc/export?format=pdf"), Drive.downloadUrls(document, "pdf"))
        // Feltöltött Office-fájl: előbb az eredeti. Ismeretlen formátum helyett az alapértelmezett.
        assertEquals(direct, Drive.downloadUrls(document.copy(office = true)).first())
        assertEquals("https://docs.google.com/spreadsheets/d/$doc/export?format=xlsx", Drive.downloadUrls(DriveLink(DriveKind.SPREADSHEET, doc), "exe").first())
        assertEquals("https://docs.google.com/presentation/d/$doc/export/pdf?resourcekey=0-k",
            Drive.downloadUrls(DriveLink(DriveKind.PRESENTATION, doc, "0-k"), "pdf").single())
        for (kind in DriveKind.entries) {
            val link = DriveLink(kind, id, "0-k", office = kind == DriveKind.DOCUMENT)
            assertEquals(link, Drive.parse(Drive.pageUrl(link)))
        }
    }

    @Test
    fun onlyGoogleServersAreTrusted() {
        assertTrue(Drive.isTrustedUrl("https://doc-0g-3o-docstext.googleusercontent.com/export/x?format=docx"))
        assertTrue(Drive.isTrustedUrl("https://drive.usercontent.google.com/download?id=$id"))
        for (url in listOf("http://drive.google.com/x", "https://google.com.evil.example/x", "https://evilgoogle.com/x",
            "https://user@drive.google.com/x", "file:///etc/passwd", "https://evilgoogleusercontent.com/x")) assertFalse(url, Drive.isTrustedUrl(url))
        assertTrue(Drive.isLoginUrl("https://accounts.google.com/ServiceLogin?continue=x"))
    }

    @Test
    fun readsFileNames() {
        assertEquals("spam.txt", Drive.fileName("attachment; filename=\"spam.txt\""))
        assertEquals("Docs API Quickstart.docx",
            Drive.fileName("attachment; filename=\"DocsAPIQuickstart.docx\"; filename*=UTF-8''Docs%20API%20Quickstart.docx"))
        assertEquals("Árvíztűrő + tükörfúrógép.pdf",
            Drive.fileName("attachment; filename=\"x.pdf\"; filename*=UTF-8''%C3%81rv%C3%ADzt%C5%B1r%C5%91%20+%20t%C3%BCk%C3%B6rf%C3%BAr%C3%B3g%C3%A9p.pdf"))
        // Az UTF-8-as fejlécet a Java Latin-1-ként is beolvashatja; a helyes szöveg változatlan marad.
        val name = "Őszi túra.zip"
        assertEquals(name, Drive.fileName("attachment; filename=\"${String(name.toByteArray(), Charsets.ISO_8859_1)}\""))
        assertEquals(name, Drive.fileName("attachment; filename=\"$name\""))
        assertEquals("a \"b\".txt", Drive.fileName("attachment; filename=\"a \\\"b\\\".txt\""))
        assertNull(Drive.fileName("inline"))
        assertNull(Drive.fileName(null))
    }

    @Test
    fun fileNamesAreSafe() {
        assertEquals(".._.._etc_passwd", Drive.safeFileName("../../etc/passwd"))
        assertEquals("download", Drive.safeFileName(".."))
        assertEquals("download", Drive.safeFileName("  "))
        assertEquals("a_b_.txt", Drive.safeFileName("a\u0000b\n.txt"))
        assertEquals("kép_gpj.exe", Drive.safeFileName("kép\u202Egpj.exe"))
        assertEquals("Számla 2026. december.pdf", Drive.safeFileName("Számla 2026. december.pdf"))
        val long = Drive.safeFileName("ő".repeat(300) + ".docx")
        assertTrue(long.toByteArray().size <= 200 && long.endsWith("ő.docx"))
        val emoji = Drive.safeFileName("😀".repeat(100) + ".zip")
        assertTrue(emoji.toByteArray().size <= 200 && emoji.endsWith("😀.zip"))
    }

    @Test
    fun mediaGoesToYtdlp() {
        assertTrue(Drive.isMedia("video/mp4", "x"))
        assertTrue(Drive.isMedia("audio/mpeg", "x"))
        assertTrue(Drive.isMedia("application/octet-stream", "Film.MKV"))
        for (name in listOf("a.pdf", "b.zip", "c.jpg", "d.apk", "e", "f.txt")) assertFalse(name, Drive.isMedia("application/octet-stream", name))
        assertFalse(Drive.isMedia("image/jpeg", "a.jpg"))
    }

    @Test
    fun readsTheLargeFileWarningAndTheQuotaPage() {
        val page = """<div class="uc-main"><p class="uc-warning-caption">Google Drive can't scan this file for viruses.</p>
            <form id="download-form" action="https://drive.usercontent.google.com/download" method="get">
            <input type="submit" id="uc-download-link" value="Download anyway"/><input type="hidden" name="id" value="$id">
            <input type="hidden" name="export" value="download"><input type="hidden" name="confirm" value="t">
            <input type="hidden" name="uuid" value="3d3a0405-c6f8-4732-b5d9-fdd5037f8cb9"></form></div>"""
        assertEquals("https://drive.usercontent.google.com/download?id=$id&export=download&confirm=t&uuid=3d3a0405-c6f8-4732-b5d9-fdd5037f8cb9",
            Drive.confirmUrl(page))
        assertNull(Drive.confirmUrl(page.replace("https://drive.usercontent.google.com/", "https://example.com/")))
        assertNull(Drive.confirmUrl("<html></html>"))
        assertFalse(Drive.isQuotaPage(page))
        assertTrue(Drive.isQuotaPage("<p class=\"uc-error-subcaption\">Too many users have viewed or downloaded this file recently.</p>"))
        assertTrue(Drive.isQuotaPage("<title>Google Drive - Quota exceeded</title>"))
    }

    private fun entry(url: String, name: String) =
        """<div class="flip-entry" id="entry-x" tabindex="0" role="link"><div class="flip-entry-info"><a href="$url" target="_blank">""" +
            """<div class="flip-entry-visual"></div><div class="flip-entry-title">$name</div></a></div></div>"""

    @Test
    fun readsFolders() {
        val html = "<html><head><title>K&ouml;z&#246;s &amp; r&#xe9;gi</title></head><body><div class=\"flip-entries\">" +
            entry("https://drive.google.com/drive/folders/1oow464Z4Et95RAwtRZn6dLOFb_YYpLwL", "deep_folder") +
            entry("https://drive.google.com/file/d/$id/view?usp=drive_web&amp;resourcekey=0-k", "Tom &amp; Jerry&#39;s &lt;1&gt;.txt") +
            entry("https://docs.google.com/document/d/$doc/edit?usp=drive_web", "gdown.docx") +
            entry("https://docs.google.com/forms/d/$doc/edit", "Kérdőív") + "</div></body></html>"
        val info = Drive.parseFolder(html, "https://drive.google.com/drive/folders/x")
        assertTrue(info.drive)
        assertEquals("K&ouml;zös & régi", info.title)
        assertEquals(listOf("deep_folder", "Tom & Jerry's <1>.txt", "gdown.docx", "Kérdőív"), info.entries.map { it.title })
        assertEquals(listOf(1, 2, 3, 4), info.entries.map { it.index })
        assertEquals(listOf(false, true, true, false), info.entries.map { it.available })
        assertEquals(listOf(true, false, false, false), info.entries.map { it.folder })
        assertEquals("https://drive.google.com/file/d/$id/view?resourcekey=0-k", info.entries[1].url)
        assertEquals(DriveKind.DOCUMENT, Drive.parse(info.entries[2].url)?.kind)
        assertTrue(Drive.parseFolder("<title>Üres</title>", "x").entries.isEmpty())
    }

    @Test
    fun documentNameFollowsTheChosenFormat() {
        val info = DriveFileInfo("", "Terv v1.2.docx", DriveKind.DOCUMENT, null, "")
        assertEquals("Terv v1.2.pdf", info.nameFor("pdf"))
        assertEquals("Terv v1.2.docx", info.nameFor("docx"))
        assertEquals("Terv v1.2.pdf", info.copy(name = "Terv v1.2").nameFor("pdf"))
        assertEquals("a.tar.gz", info.copy(name = "a.tar.gz", kind = DriveKind.FILE).nameFor(""))
    }

    @Test
    fun fileModeIsOnlyForDrive() {
        DownloadOptions(url = "https://drive.google.com/file/d/$id/view", mode = Mode.FILE).validate()
        DownloadOptions(url = "https://docs.google.com/document/d/$doc/edit", mode = Mode.FILE, fileFormat = "pdf").validate()
        assertThrows(ValidationException::class.java) { DownloadOptions(url = "https://example.com/a.zip", mode = Mode.FILE).validate() }
        assertThrows(ValidationException::class.java) {
            DownloadOptions(url = "https://docs.google.com/document/d/$doc/edit", mode = Mode.FILE, fileFormat = "../x").validate()
        }
    }
}
