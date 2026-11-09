package io.github.x1wer.ytdlpstudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * A magyar és az angol szövegek teljessége: minden kulcs mindkét nyelven megvan, a helyőrzők
 * egyeznek, és a kódban hivatkozott összes szöveg létezik.
 */
class StringsTest {
    private val res = File("src/main/res")

    private data class Entry(val text: String, val placeholders: List<String>)

    private fun load(folder: String): Map<String, Entry> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(res, "$folder/strings.xml"))
        val result = mutableMapOf<String, Entry>()
        val placeholder = Regex("""%(\d+\$)?[sd]""")
        fun add(key: String, text: String) {
            result[key] = Entry(text, placeholder.findAll(text).map { it.value }.sorted().toList())
        }
        val strings = doc.getElementsByTagName("string")
        for (i in 0 until strings.length) {
            val e = strings.item(i) as Element
            if (e.getAttribute("translatable") == "false") continue
            add(e.getAttribute("name"), e.textContent)
        }
        val plurals = doc.getElementsByTagName("plurals")
        for (i in 0 until plurals.length) {
            val e = plurals.item(i) as Element
            val items = e.getElementsByTagName("item")
            for (j in 0 until items.length) {
                val item = items.item(j) as Element
                add(e.getAttribute("name") + "#" + item.getAttribute("quantity"), item.textContent)
            }
        }
        return result
    }

    @Test
    fun hungarianAndEnglishHaveTheSameKeysAndPlaceholders() {
        val en = load("values")
        val hu = load("values-hu")
        assertEquals("missing Hungarian", emptySet<String>(), en.keys - hu.keys)
        assertEquals("missing English", emptySet<String>(), hu.keys - en.keys)
        for ((key, entry) in en) {
            assertEquals("placeholders differ: $key", entry.placeholders, hu.getValue(key).placeholders)
            assertTrue("empty text: $key", entry.text.isNotBlank() && hu.getValue(key).text.isNotBlank())
        }
        assertTrue(en.size > 250)
    }

    @Test
    fun everyReferencedStringExists() {
        val defined = load("values").keys.map { it.substringBefore('#') }.toSet() + setOf("app_name", "language_hu", "language_en")
        val used = mutableSetOf<String>()
        val ref = Regex("""R\.(string|plurals)\.([a-z0-9_]+)""")
        File("src/main/java").walkTopDown().filter { it.extension == "kt" }.forEach { f ->
            ref.findAll(f.readText()).forEach { used += it.groupValues[2] }
        }
        File("src/main").walkTopDown().filter { it.extension == "xml" && "values" !in it.parent }.forEach { f ->
            Regex("""@string/([a-z0-9_]+)""").findAll(f.readText()).forEach { used += it.groupValues[1] }
        }
        assertEquals("undefined strings", emptySet<String>(), used - defined)
        // Fordítatlan, a kódban sem használt szöveg se maradjon.
        assertEquals("unused strings", emptySet<String>(), defined - used - setOf("language_hu", "language_en"))
    }
}
