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

private fun level(i: Int, n: Int, seed: Long, wave: FloatArray?): Float {
    if (wave != null && wave.isNotEmpty()) return wave[(i * wave.size / n).coerceIn(0, wave.size - 1)]
    var x = (i * 374761393L + seed * 668265263L) xor 0x5bd1e995L
    x = (x xor (x shr 13)) * 1274126177L
    return (((x xor (x shr 16)) and 0xFFFF).toInt()) / 65535f
}

/** The second set of progress bars. False when [style] is not one of them. */
internal fun DrawScope.extraSeek(style: String, p: Float, phase: Float, seed: Long, wave: FloatArray?, on: Color, second: Color, off: Color): Boolean {
    val w = size.width; val mid = size.height / 2; val x = w * p
    val tau = (2 * PI).toFloat()
    /** the same path twice: dim all the way, bright up to where the song is */
    fun twice(path: Path, width: Float) {
        val line = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawPath(path, off, style = line)
        clipRect(0f, 0f, x, size.height) { drawPath(path, Brush.horizontalGradient(listOf(on, second), 0f, w), style = line) }
    }
    when (style) {
        "mirror" -> {
            val n = 60; val path = Path().apply {
                moveTo(0f, mid)
                for (i in 0..n) lineTo(w * i / n, mid - (2.dp.toPx() + level(i, n + 1, seed, wave) * (mid - 4.dp.toPx())))
                for (i in n downTo 0) lineTo(w * i / n, mid + (2.dp.toPx() + level(i, n + 1, seed, wave) * (mid - 4.dp.toPx()) * 0.6f))
                close()
            }
            drawPath(path, off)
            clipRect(0f, 0f, x, size.height) { drawPath(path, Brush.horizontalGradient(listOf(on, second), 0f, w)) }
        }
        "beads" -> {
            val n = 22
            for (i in 0 until n) {
                val f = (i + 0.5f) / n; val r = (3.5f + 3f * level(i, n, seed, wave)).dp.toPx()
                if (f <= p) drawCircle(lerp(on, second, f), r, Offset(w * f, mid)) else drawCircle(off, r * 0.8f, Offset(w * f, mid), style = Stroke(1.5.dp.toPx()))
            }
            drawCircle(Color.White, 4.dp.toPx(), Offset(x, mid))
        }
        "heartbeat" -> {
            val path = Path().apply {
                moveTo(0f, mid)
                val step = w / 6f
                for (i in 0 until 6) {
                    val s = i * step; val a = (0.55f + 0.45f * level(i, 6, seed, wave)) * (mid - 3.dp.toPx())
                    lineTo(s + step * 0.34f, mid); lineTo(s + step * 0.42f, mid - a * 0.35f); lineTo(s + step * 0.50f, mid + a * 0.65f)
                    lineTo(s + step * 0.58f, mid - a); lineTo(s + step * 0.66f, mid); lineTo(s + step, mid)
                }
            }
            twice(path, 2.5.dp.toPx())
            drawCircle(on.copy(alpha = 0.3f), (7f + 4f * abs(sin(phase * tau * 2))).dp.toPx(), Offset(x, mid)); drawCircle(on, 4.dp.toPx(), Offset(x, mid))
        }
        "mountain" -> {
            val n = 12; val base = size.height - 5.dp.toPx()
            val path = Path().apply {
                moveTo(0f, base)
                for (i in 0 until n) { lineTo(w * (i + 0.5f) / n, base - (0.25f + 0.75f * level(i, n, seed, wave)) * (base - 4.dp.toPx())); lineTo(w * (i + 1f) / n, base - 6.dp.toPx()) }
                lineTo(w, base); close()
            }
            drawPath(path, off)
            clipRect(0f, 0f, x, size.height) { drawPath(path, Brush.verticalGradient(listOf(on, second.copy(alpha = 0.55f)))) }
        }
        "comet" -> {
            drawLine(off, Offset(0f, mid), Offset(w, mid), 2.dp.toPx(), StrokeCap.Round)
            val from = max(0f, x - w * 0.34f)
            if (x > 1f) drawPath(
                Path().apply { moveTo(from, mid); lineTo(x, mid - 7.dp.toPx()); lineTo(x, mid + 7.dp.toPx()); close() },
                Brush.horizontalGradient(listOf(Color.Transparent, on), from, x),
            )
            drawCircle(Brush.radialGradient(listOf(Color.White, on, Color.Transparent), Offset(x, mid), 13.dp.toPx()), 13.dp.toPx(), Offset(x, mid))
        }
        "double" -> {
            val d = 5.dp.toPx()
            drawLine(off, Offset(0f, mid - d), Offset(w, mid - d), 2.dp.toPx(), StrokeCap.Round)
            drawLine(off, Offset(0f, mid + d), Offset(w, mid + d), 2.dp.toPx(), StrokeCap.Round)
            if (x > 0f) { drawLine(on, Offset(0f, mid - d), Offset(x, mid - d), 3.dp.toPx(), StrokeCap.Round); drawLine(second, Offset(0f, mid + d), Offset(x, mid + d), 3.dp.toPx(), StrokeCap.Round) }
            drawRoundRect(Color.White, Offset(x - 4.dp.toPx(), mid - 10.dp.toPx()), Size(8.dp.toPx(), 20.dp.toPx()), CornerRadius(4.dp.toPx()))
        }
        "capsule" -> {
            val th = 24.dp.toPx(); val r = CornerRadius(th / 2)
            drawRoundRect(off, Offset(0f, mid - th / 2), Size(w, th), r, style = Stroke(2.dp.toPx()))
            val inner = th - 8.dp.toPx()
            if (x > 0f) drawRoundRect(Brush.horizontalGradient(listOf(on, second)), Offset(4.dp.toPx(), mid - inner / 2), Size(max(inner, x - 8.dp.toPx()), inner), CornerRadius(inner / 2))
        }
        else -> return false
    }
    return true
}
