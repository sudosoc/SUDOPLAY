package com.sudosoc.sudoplay.data

import kotlin.math.pow

/** Everything the audio editor will write into a new file. */
data class EditSpec(
    val startMs: Long,
    val endMs: Long,
    val speed: Float = 1f,
    val pitchSemi: Int = 0,
    val volumeDb: Float = 0f,
    val fadeInMs: Long = 0,
    val fadeOutMs: Long = 0,
    /** Equaliser and effects; only the parts the app computes itself (the phone's own effects cannot be written into a file). */
    val fx: FxState = FxState(enabled = true),
    /** Pitch moves with the speed, like a record played slower or faster. */
    val vinyl: Boolean = false,
    /** Remove the selected part and keep what is around it. */
    val cutOut: Boolean = false,
    /** Length of the whole source, needed when cutting out. */
    val sourceMs: Long = 0,
    /** Raise the level until the loudest moment is just under full scale. */
    val normalize: Boolean = false,
    /** Lower the voice that sits in the middle of a stereo song (karaoke). */
    val vocalCut: Boolean = false,
    val reverse: Boolean = false,
    /** Steady background noise taken out: 0 off, 1 light, 2 medium, 3 strong. */
    val denoise: Int = 0,
) {
    val selectionMs: Long get() = (endMs - startMs).coerceAtLeast(0)
    fun gain(): Float = 10f.pow(volumeDb / 20f)
    fun pitchRatio(): Float = 2f.pow(pitchSemi / 12f) * if (vinyl) speed else 1f

    /** The parts of the source that go into the file, in order (milliseconds). */
    fun segments(): List<Pair<Long, Long>> =
        if (!cutOut) listOf(startMs to endMs)
        else listOf(0L to startMs, endMs to maxOf(sourceMs, endMs)).filter { it.second - it.first >= 20 }
    /** How much of the source is used. */
    val usedMs: Long get() = segments().sumOf { it.second - it.first }
    /** Extra time so an echo or a reverb can fade out naturally. */
    fun tailMs(): Long = when { fx.enabled && fx.echoOn -> (fx.echoMs * 5L).coerceIn(1_000, 3_000); fx.enabled && fx.reverbOn -> 1_500L; else -> 0L }
    fun outputMs(): Long = ((usedMs + tailMs()) / speed).toLong()

    /** Volume factor (0..1) of the fades at [atMs] of the finished file. */
    fun fade(atMs: Long): Float {
        var g = 1f
        if (fadeInMs > 0 && atMs < fadeInMs) g = atMs.toFloat() / fadeInMs
        if (fadeOutMs > 0) g = minOf(g, ((outputMs() - atMs).toFloat() / fadeOutMs).coerceIn(0f, 1f))
        return g.coerceIn(0f, 1f)
    }

    /** True when the file would be the original sound, only possibly shortened. */
    fun unchangedSound(): Boolean = !normalize && !vocalCut && !reverse && denoise == 0 && speed == 1f && pitchSemi == 0 && volumeDb == 0f && fadeInMs == 0L && fadeOutMs == 0L &&
        fx.copy(preset = "") == FxState(enabled = true)

    /** Every sound setting back to the original, the cut left as it is. */
    fun plainSound() = EditSpec(startMs, endMs, cutOut = cutOut, sourceMs = sourceMs)

    companion object {
        const val MIN_MS = 500L

        /** A selection that fits the song, at least [MIN_MS] long. */
        fun clamp(start: Long, end: Long, duration: Long): Pair<Long, Long> {
            val d = duration.coerceAtLeast(MIN_MS)
            val s = start.coerceIn(0, d - MIN_MS)
            return s to end.coerceIn(s + MIN_MS, d)
        }
    }
}

/** One-tap looks for a song. Each starts from the original sound and keeps the chosen cut. */
enum class EditStyle(val title: String, val about: String) {
    Original("Original", "No changes to the sound"),
    SlowedReverb("Slowed + reverb", "Slower, deeper, in a big room"),
    SpedUp("Sped up", "A little faster and higher"),
    Nightcore("Nightcore", "Fast and bright"),
    Deep("Deep", "Lower voice, same speed"),
    Bass("Bass boost", "Stronger low end"),
    Hall("Concert hall", "A wide, echoing space"),
    ClearVoice("Clear voice", "For recordings and voice notes"),
    Karaoke("Karaoke", "Lowers the singer's voice"),
    Radio("Old radio", "Thin and narrow");

    fun apply(to: EditSpec): EditSpec {
        val base = to.plainSound()
        fun eq(vararg gains: Int) = base.fx.copy(pOn = true, pg = gains.toList())
        return when (this) {
            Original -> base
            SlowedReverb -> base.copy(speed = 0.85f, vinyl = true, fx = base.fx.copy(reverbOn = true, room = 72, reverbMix = 30))
            SpedUp -> base.copy(speed = 1.15f, vinyl = true)
            Nightcore -> base.copy(speed = 1.25f, vinyl = true, fx = eq(0, 0, 0, 0, 0, 0, 10, 20, 30, 30))
            Deep -> base.copy(pitchSemi = -4)
            Bass -> base.copy(fx = eq(70, 60, 40, 20, 0, 0, 0, 0, 0, 0))
            Hall -> base.copy(fx = base.fx.copy(reverbOn = true, room = 85, reverbMix = 35, widthOn = true, width = 130))
            ClearVoice -> base.copy(normalize = true, denoise = 2, fx = eq(-120, -90, -40, -10, 0, 20, 40, 30, 0, -30).copy(compOn = true, compAmt = 55))
            Karaoke -> base.copy(vocalCut = true)
            Radio -> base.copy(fx = eq(-120, -120, -90, -20, 30, 50, 30, -50, -120, -120).copy(widthOn = true, width = 0))
        }
    }
}
