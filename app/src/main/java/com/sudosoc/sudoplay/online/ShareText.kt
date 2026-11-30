package com.sudosoc.sudoplay.online

/** What was shared: one song's link, a whole playlist's link (a YouTube video inside a list has both), or only words. */
class Shared(val single: String?, val playlist: String?, val words: String) {
    val isEmpty get() = single == null && playlist == null && words.isBlank()
}

object ShareText {
    private val link = Regex("""https?://[^\s<>"'،]+""", RegexOption.IGNORE_CASE)

    fun parse(text: String): Shared {
        val found = link.findAll(text).map { it.value.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '}', '”', '’', '…') }.toList()
        // apps often put their own store link after the song's link: prefer one we recognise
        val url = found.firstOrNull { known(it) } ?: found.firstOrNull()
            ?: return Shared(null, null, text.replace(Regex("\\s+"), " ").trim().take(120))
        if (PlaylistImport.isPlaylistLink(url)) return Shared(null, url, "")
        val l = url.lowercase()
        if (l.contains("youtube.com") || l.contains("youtu.be")) {
            val list = YtPlaylist.idOf(url)
            // "RD…" lists are endless mixes made for each listener: they cannot be read as a playlist
            if (list != null && !list.startsWith("RD")) return Shared(url, "https://www.youtube.com/playlist?list=$list", "")
        }
        // Spotify and Deezer give no audio for a single song: look it up by the words that came with the link
        if (l.contains("spotify.") || l.contains("deezer.")) return Shared(null, null, link.replace(text, " ").replace(Regex("\\s+"), " ").trim().take(120))
        return Shared(url, null, "")
    }

    private fun known(u: String): Boolean {
        val l = u.lowercase()
        return listOf("youtube.com", "youtu.be", "soundcloud.com", "spotify.", "deezer.", "audius.co", "archive.org").any { it in l }
    }
}
