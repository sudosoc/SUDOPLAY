package com.sudosoc.sudoplay.playback

/** How long the rest of the queue lasts. */
object QueueClock {
    class Left(val songs: Int, val ms: Long, val exact: Boolean)

    /**
     * [upcoming] = lengths of the songs after the current one, in the order they will play (0 = unknown, e.g. a radio).
     * [exact] is false when any length is unknown, so no end time can be promised.
     */
    fun left(currentMs: Long, positionMs: Long, upcoming: List<Long>, speed: Float): Left {
        val rest = (currentMs - positionMs).coerceAtLeast(0)
        val total = rest + upcoming.sumOf { it.coerceAtLeast(0) }
        val rate = if (speed > 0f) speed else 1f
        return Left(upcoming.size, (total / rate).toLong(), currentMs > 0 && upcoming.all { it > 0 })
    }
}
