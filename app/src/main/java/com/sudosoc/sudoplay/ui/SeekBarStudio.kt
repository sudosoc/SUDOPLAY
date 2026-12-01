package com.sudosoc.sudoplay.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sin

/** How loud bar [i] of [n] is: the song's real envelope when it is known, a steady pattern per song until then. */
private fun loudness(i: Int, n: Int, seed: Long, wave: FloatArray?): Float {
    if (wave != null && wave.isNotEmpty()) {
        val a = (i * wave.size / n).coerceIn(0, wave.size - 1)
        val b = ((i + 1) * wave.size / n).coerceIn(a + 1, wave.size)
        var m = 0f
        for (k in a until b) m = max(m, wave[k])
        return m
    }
    var x = (i * 374761393L + seed * 668265263L) xor 0x5bd1e995L
    x = (x xor (x shr 13)) * 1274126177L
    val r = (((x xor (x shr 16)) and 0xFFFF).toInt()) / 65535f
    // neighbouring bars swell together, so it reads as sound rather than noise
    return (0.25f + 0.75f * r) * (0.55f + 0.45f * abs(sin(i * 0.19f + (seed % 7))))
}

/** Tall slim bars mirrored around the middle; played ones in the accent, the rest light. */
internal fun DrawScope.studioWave(p: Float, on: Color, rest: Color, seed: Long, wave: FloatArray?) {
    val step = 5.2f.dp.toPx()
    val n = (size.width / step).toInt().coerceAtLeast(8)
    val bw = 2.6f.dp.toPx()
    val gap = size.width / n
    for (i in 0 until n) {
        val v = loudness(i, n, seed, wave)
        val h = max(4.dp.toPx(), size.height * (0.08f + 0.9f * v * v.let { 0.4f + 0.6f * it }))
        val x = i * gap + (gap - bw) / 2
        drawRoundRect(
            if ((i + 0.5f) / n <= p) on else rest.copy(alpha = rest.alpha * 0.85f),
            Offset(x, (size.height - h) / 2), Size(bw, h), CornerRadius(bw / 2),
        )
    }
}

/** A glowing line that jumps with the music up to where the song is, then lies flat. */
internal fun DrawScope.neonWave(p: Float, phase: Float, on: Color, second: Color, off: Color, seed: Long, wave: FloatArray?) {
    val mid = size.height / 2
    val head = size.width * p
    val tau = (2 * PI).toFloat()
    val n = 90
    val path = Path().apply {
        moveTo(0f, mid)
        var px = 0f
        var py = mid
        for (i in 1..n) {
            val f = i / n.toFloat()
            val x = head * f
            // quiet at both ends, lively in the middle
            val envelope = sin(f * PI.toFloat()).coerceAtLeast(0f)
            val v = loudness((f * p * 60).toInt(), 60, seed, wave)
            val y = mid + sin(f * p * 95f + phase * tau) * (mid - 5.dp.toPx()) * envelope * v
            quadraticTo(px, py, (px + x) / 2, (py + y) / 2)
            px = x
            py = y
        }
        lineTo(head, mid)
    }
    drawLine(off, Offset(head, mid), Offset(size.width, mid), 2.5.dp.toPx(), StrokeCap.Round)
    if (head > 1f) {
        for (i in 4 downTo 1) drawPath(path, on.copy(alpha = 0.075f), style = Stroke((2 + i * 3).dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(path, Brush.horizontalGradient(listOf(second, on), 0f, head), style = Stroke(2.2f.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    drawCircle(on.copy(alpha = 0.3f), 12.dp.toPx(), Offset(head, mid))
    drawCircle(Color.White, 6.5f.dp.toPx(), Offset(head, mid))
}

/** A groove pressed into the page with a raised round knob. */
internal fun DrawScope.porcelainSlider(p: Float, on: Color, second: Color, dark: Boolean, page: Color) {
    val th = 9.dp.toPx()
    val r = 12.dp.toPx()
    val mid = size.height / 2
    val x = (size.width * p).coerceIn(r, size.width - r)
    val groove = lerp(page, Color.Black, if (dark) 0.35f else 0.07f)
    drawRoundRect(groove, Offset(0f, mid - th / 2), Size(size.width, th), CornerRadius(th / 2))
    drawRoundRect(Color.White.copy(alpha = if (dark) 0.07f else 0.9f), Offset(th / 2, mid + th / 2 - 1.dp.toPx()), Size(size.width - th, 1.2f.dp.toPx()))
    clipRect(0f, 0f, x, size.height) {
        drawRoundRect(Brush.horizontalGradient(listOf(lerp(second, page, 0.25f), on), 0f, max(1f, x)), Offset(0f, mid - th / 2), Size(size.width, th), CornerRadius(th / 2))
    }
    drawCircle(Brush.radialGradient(listOf(Color.Black.copy(alpha = if (dark) 0.55f else 0.2f), Color.Transparent), Offset(x, mid + 4.dp.toPx()), r * 1.7f), r * 1.7f, Offset(x, mid + 4.dp.toPx()))
    val face = lerp(page, Color.White, if (dark) 0.14f else 0.85f)
    drawCircle(Brush.linearGradient(listOf(lerp(face, Color.White, if (dark) 0.14f else 1f), lerp(face, Color.Black, if (dark) 0.2f else 0.06f)), Offset(x - r, mid - r), Offset(x + r, mid + r)), r, Offset(x, mid))
    drawCircle(on, 3.dp.toPx(), Offset(x, mid))
}
