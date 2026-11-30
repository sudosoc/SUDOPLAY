package com.sudosoc.sudoplay.online

import com.sudosoc.sudoplay.data.Song
import com.sudosoc.sudoplay.lyricArtist
import com.sudosoc.sudoplay.lyricTitle

/** "Is this online song already on the phone?": the same title, an artist that fits and about the same length. */
class LibraryMatch(songs: List<Song>) {
    private val byTitle = HashMap<String, MutableList<Song>>().also { m -> songs.forEach { m.getOrPut(TitleKey.of(it.title)) { ArrayList() }.add(it) } }

    fun find(title: String, artistLine: String, durationSec: Long): Song? {
        val artist = lyricArtist(artistLine.substringBefore(" • "))
        val key = TitleKey.of(lyricTitle(title, artist))
        if (key.length < 3) return null
        val wanted = OnlineMatch.tokens(artist)
        return byTitle[key]?.firstOrNull { c ->
            val theirs = OnlineMatch.tokens(c.artist)
            val artistOk = wanted.isEmpty() || c.artist.isBlank() || c.artist.equals("<unknown>", true) || theirs.any { it in wanted }
            val lengthOk = durationSec <= 0 || c.durationMs <= 0 || kotlin.math.abs(c.durationMs / 1000 - durationSec) <= 6
            artistOk && lengthOk
        }
    }
}
