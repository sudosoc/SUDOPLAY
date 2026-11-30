package com.sudosoc.sudoplay

import com.sudosoc.sudoplay.data.LyricsLoader
import com.sudosoc.sudoplay.data.SavedQueueItem
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class RegressionTest {
    /**
     * Android compiles regular expressions with ICU, which rejects a lone `}` that the desktop JVM accepts. That crashed
     * the app on every search result in 0.16–0.17, and an ordinary unit test cannot see it, so check the source text.
     */
    @Test fun regexClosingBracesAreEscaped() {
        val literal = Regex("Regex\\(\\s*(\"\"\"(.*?)\"\"\"|\"((?:[^\"\\\\]|\\\\.)*)\")")
        val bad = ArrayList<String>()
        File("src/main/java").walk().filter { it.extension == "kt" }.forEach { f ->
            literal.findAll(f.readText()).forEach { m ->
                val raw = m.groups[2]?.value
                val pattern = raw ?: m.groups[3]!!.value.replace("\\\\", "\\")
                if (hasLoneBrace(pattern)) bad += "${f.name}: $pattern"
            }
        }
        assertEquals(emptyList<String>(), bad)
    }

    private fun hasLoneBrace(p: String): Boolean {
        // drop escapes and well-formed {n,m} / \p{..} groups; any brace left over is a literal one
        val rest = p.replace(Regex("\\\\[pP]\\{[^}]*\\}"), "").replace(Regex("\\\\."), "").replace(Regex("\\{\\d+(,\\d*)?\\}"), "")
        return '}' in rest
    }

    @Test fun lrcIdForInternalAndSdCardSongs() {
        assertEquals("primary:Music/a.b/song.lrc", LyricsLoader.lrcDocumentId("/storage/emulated/0/Music/a.b/song.mp3"))
        assertEquals("1A2B-3C4D:Quran/001.lrc", LyricsLoader.lrcDocumentId("/storage/1A2B-3C4D/Quran/001.m4a"))
        assertNull(LyricsLoader.lrcDocumentId("/data/x/song.mp3"))
        assertNull(LyricsLoader.lrcDocumentId("/storage/emulated/0/Music/noextension"))
    }

    @Test fun savedQueueKeepsOrder() {
        val back = SavedQueueItem.decode(SavedQueueItem.encode(listOf(SavedQueueItem(5, null), SavedQueueItem(-9, null))))!!
        assertEquals(listOf(5L, -9L), back.map { it.id })
        assertNull(SavedQueueItem.decode("not json"))
    }
}
