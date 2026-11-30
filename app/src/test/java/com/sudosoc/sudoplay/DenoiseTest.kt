package com.sudosoc.sudoplay

import com.sudosoc.sudoplay.playback.Denoiser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class DenoiseTest {
    private val rate = 44_100
    private fun db(a: ShortArray, from: Int, to: Int): Double {
        var sum = 0.0
        for (i in from until to) sum += a[i].toDouble() * a[i]
        return 10 * log10(sum / (to - from) + 1e-9)
    }

    /** A tone that comes and goes (like words) over steady hiss: one second of each, ten seconds. */
    private fun signal(noise: Int): ShortArray {
        val r = Random(7)
        return ShortArray(rate * 10) { i ->
            val voiced = (i / (rate / 2)) % 2 == 1
            val tone = if (voiced) 8000 * sin(2 * PI * 440 * i / rate) else 0.0
            (tone + if (noise > 0) r.nextInt(-noise, noise) else 0).toInt().toShort()
        }
    }

    private fun run(input: ShortArray, level: Int, channels: Int = 1, block: Int = 1000): ShortArray {
        val d = Denoiser(rate, channels, level)
        val out = ArrayList<Short>(input.size)
        var i = 0
        while (i < input.size) {
            val n = minOf(block * channels, input.size - i)
            d.process(input.copyOfRange(i, i + n)).forEach { out.add(it) }
            i += n
        }
        d.flush().forEach { out.add(it) }
        return out.toShortArray()
    }

    @Test fun hissDropsAndTheToneStays() {
        val input = signal(600)
        val output = run(input, 2)
        assertEquals(input.size, output.size)
        // the middle of a quiet half second and of a loud one, late enough for the estimate to settle
        val half = rate / 2
        val quiet = 12 * half + half / 4 to 12 * half + half * 3 / 4
        val loud = 13 * half + half / 4 to 13 * half + half * 3 / 4
        val cut = db(input, quiet.first, quiet.second) - db(output, quiet.first, quiet.second)
        val toneChange = db(output, loud.first, loud.second) - db(input, loud.first, loud.second)
        println("noise cut $cut dB, tone change $toneChange dB")
        assertTrue("noise cut only $cut dB", cut >= 10)
        assertTrue("tone changed $toneChange dB", kotlin.math.abs(toneChange) < 2)
    }

    @Test fun strongerCutsMore() {
        val input = signal(600)
        val from = 6 * rate + rate / 8; val to = from + rate / 4
        val left = (1..3).map { db(run(input, it), from, to) }
        println(left)
        assertTrue(left[0] > left[1] && left[1] > left[2])
    }

    @Test fun cleanSoundComesOutInStepAndAlmostUnchanged() {
        val input = signal(0)
        val output = run(input, 2, block = 777)
        assertEquals(input.size, output.size)
        var error = 0.0; var all = 0.0
        for (i in input.indices) { val e = (input[i] - output[i]).toDouble(); error += e * e; all += input[i].toDouble() * input[i] }
        val relative = sqrt(error / all)
        println("relative error $relative")
        assertTrue(relative < 0.1)
    }

    @Test fun lengthIsKeptForStereoAndTinyBlocks() {
        for (size in listOf(0, 2, 100, 2048, 5002)) {
            val input = ShortArray(size) { (it % 300).toShort() }
            assertEquals(size, run(input, 3, channels = 2, block = 3).size)
        }
    }
}
