package com.sudosoc.sudoplay.data

/** A playlist as a standard .m3u8 text file: phone songs by their path, online songs by their page address. */
object M3u {
    class Line(val title: String, val artist: String, val durationMs: Long, val location: String)

    fun write(name: String, lines: List<Line>): String = buildString {
        append("#EXTM3U\n")
        append("#PLAYLIST:").append(clean(name)).append('\n')
        lines.filter { it.location.isNotBlank() }.forEach { l ->
            val artist = l.artist.takeUnless { it.isBlank() || it.equals("<unknown>", true) || it == "Unknown artist" }
            append("#EXTINF:").append(if (l.durationMs > 0) l.durationMs / 1000 else -1L).append(',')
            if (artist != null) append(clean(artist)).append(" - ")
            append(clean(l.title)).append('\n')
            append(clean(l.location)).append('\n')
        }
    }

    private fun clean(s: String) = s.replace('\n', ' ').replace('\r', ' ').trim()
}
