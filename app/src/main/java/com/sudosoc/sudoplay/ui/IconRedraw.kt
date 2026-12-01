package com.sudosoc.sudoplay.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.PathData
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import kotlin.math.max
import kotlin.math.min

/*
 * Families that draw each icon again from its shape (LED dots, pixels, hand drawn, crystal…) instead of only changing
 * the line weight. The glyph is measured once, rebuilt in the new language and cached by [restyle].
 */

private val INK = SolidColor(androidx.compose.ui.graphics.Color.Black)
private const val RES = 96

internal val REDRAWN = setOf(IconStyle.Dots, IconStyle.Bits, IconStyle.Diamonds, IconStyle.Halftone, IconStyle.Stripes, IconStyle.Equal,
    IconStyle.Sketch, IconStyle.Crystal, IconStyle.Neon, IconStyle.Beaded, IconStyle.Stencil, IconStyle.Badge)

private fun leaves(g: VectorGroup, out: MutableList<VectorPath>) {
    for (n in g) when (n) { is VectorGroup -> leaves(n, out); is VectorPath -> out += n }
}

private fun shapeOf(p: VectorPath): android.graphics.Path {
    val path = PathParser().addPathNodes(p.pathData).toPath()
    path.fillType = p.pathFillType
    return path.asAndroidPath()
}

/** How much of each cell of an n×n grid the glyph covers (0..1), row by row. */
private fun coverage(paths: List<VectorPath>, vw: Float, vh: Float, n: Int): FloatArray {
    val bmp = Bitmap.createBitmap(RES, RES, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp); c.scale(RES / vw, RES / vh)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.BLACK }
    paths.forEach { c.drawPath(shapeOf(it), paint) }
    val px = IntArray(RES * RES); bmp.getPixels(px, 0, RES, 0, 0, RES, RES); bmp.recycle()
    val sum = FloatArray(n * n); val count = IntArray(n * n)
    for (y in 0 until RES) for (x in 0 until RES) {
        val k = (y * n / RES) * n + x * n / RES
        sum[k] += (px[y * RES + x] ushr 24) / 255f; count[k]++
    }
    return FloatArray(n * n) { sum[it] / max(1, count[it]) }
}

private class Pt(val x: Float, val y: Float)

/** Each outline of the glyph as points [step] apart. */
private fun outlines(paths: List<VectorPath>, step: Float): List<List<Pt>> {
    val out = ArrayList<List<Pt>>()
    val pos = FloatArray(2)
    for (p in paths) {
        val m = android.graphics.PathMeasure(shapeOf(p), false)
        do {
            val len = m.length
            if (len > 0.6f) {
                val n = max(3, (len / step).toInt())
                out += (0 until n).map { i -> m.getPosTan(len * i / n, pos, null); Pt(pos[0], pos[1]) }
            }
        } while (m.nextContour())
    }
    return out
}

private fun PathBuilder.dot(cx: Float, cy: Float, r: Float) {
    moveTo(cx - r, cy); arcToRelative(r, r, 0f, true, true, 2 * r, 0f); arcToRelative(r, r, 0f, true, true, -2 * r, 0f); close()
}

private fun PathBuilder.capsule(x0: Float, y0: Float, x1: Float, y1: Float) {
    val r = min(x1 - x0, y1 - y0) / 2f
    moveTo(x0 + r, y0); lineTo(x1 - r, y0); arcTo(r, r, 0f, false, true, x1, y0 + r); lineTo(x1, y1 - r); arcTo(r, r, 0f, false, true, x1 - r, y1)
    lineTo(x0 + r, y1); arcTo(r, r, 0f, false, true, x0, y1 - r); lineTo(x0, y0 + r); arcTo(r, r, 0f, false, true, x0 + r, y0); close()
}

private fun ImageVector.Builder.fill(alpha: Float = 1f, type: PathFillType = PathFillType.NonZero, data: PathBuilder.() -> Unit) {
    val nodes: List<PathNode> = PathData(data)
    if (nodes.isNotEmpty()) addPath(nodes, type, "", INK, alpha, null, 1f, 0f, StrokeCap.Round, StrokeJoin.Round, 4f)
}

private fun ImageVector.Builder.line(width: Float, alpha: Float = 1f, join: StrokeJoin = StrokeJoin.Round, data: PathBuilder.() -> Unit) {
    val nodes: List<PathNode> = PathData(data)
    if (nodes.isNotEmpty()) addPath(nodes, PathFillType.NonZero, "", null, 1f, INK, alpha, width, StrokeCap.Round, join, 4f)
}

private fun wobble(i: Int, k: Int) = hashF(i, k) - 0.5f

internal fun redraw(src: ImageVector, style: IconStyle): ImageVector {
    val b = ImageVector.Builder(src.name + "_" + style.name, src.defaultWidth, src.defaultHeight, src.viewportWidth, src.viewportHeight,
        src.tintColor, src.tintBlendMode, src.autoMirror)
    val paths = ArrayList<VectorPath>().also { leaves(src.root, it) }
    val vw = src.viewportWidth; val vh = src.viewportHeight; val u = vw / 24f

    /** cells of the grid that belong to the glyph; thin shapes keep a lower bar so nothing disappears */
    fun grid(n: Int, threshold: Float, each: (x: Int, y: Int, cover: Float, cell: Float) -> Unit) {
        val cv = coverage(paths, vw, vh, n)
        val bar = min(threshold, (cv.maxOrNull() ?: 0f) * 0.7f)
        for (y in 0 until n) for (x in 0 until n) if (cv[y * n + x] > max(0.08f, bar)) each(x, y, cv[y * n + x], vw / n)
    }

    when (style) {
        IconStyle.Dots -> b.fill { grid(11, 0.36f) { x, y, _, c -> dot((x + 0.5f) * c, (y + 0.5f) * c, c * 0.54f) } }
        IconStyle.Bits -> {
            // pixels, with a half-shade where the shape only partly covers one
            val full = ArrayList<Pt>(); val half = ArrayList<Pt>(); var cell = 2f * u
            grid(12, 0.22f) { x, y, v, c -> cell = c; (if (v > 0.55f) full else half) += Pt(x * c, y * c) }
            b.fill { full.forEach { moveTo(it.x, it.y); lineTo(it.x + cell, it.y); lineTo(it.x + cell, it.y + cell); lineTo(it.x, it.y + cell); close() } }
            b.fill(0.5f) { half.forEach { moveTo(it.x, it.y); lineTo(it.x + cell, it.y); lineTo(it.x + cell, it.y + cell); lineTo(it.x, it.y + cell); close() } }
        }
        IconStyle.Diamonds -> b.fill {
            grid(10, 0.34f) { x, y, _, c ->
                val cx = (x + 0.5f) * c; val cy = (y + 0.5f) * c; val r = c * 0.70f
                moveTo(cx, cy - r); lineTo(cx + r, cy); lineTo(cx, cy + r); lineTo(cx - r, cy); close()
            }
        }
        IconStyle.Halftone -> b.fill { grid(13, 0.12f) { x, y, v, c -> dot((x + 0.5f) * c, (y + 0.5f) * c, c * (0.28f + 0.36f * v)) } }
        IconStyle.Stripes, IconStyle.Equal -> {
            val across = style == IconStyle.Stripes
            val fine = 48; val bands = 8
            val cv = coverage(paths, vw, vh, fine)
            b.fill {
                for (band in 0 until bands) {
                    val first = band * fine / bands; val last = (band + 1) * fine / bands
                    /** how much of this band is covered at position i along it, so thin lines are not lost between bands */
                    fun covered(i: Int): Float { var s = 0f; for (l in first until last) s += if (across) cv[l * fine + i] else cv[i * fine + l]; return s / (last - first) }
                    val line = (first + last) / 2f
                    var start = -1
                    for (i in 0..fine) {
                        val on = i < fine && covered(i) > 0.24f
                        if (on && start < 0) start = i
                        if (!on && start >= 0) {
                            val a = start * vw / fine; val z = max(i * vw / fine, a + 1.6f * u)
                            val c = line * vw / fine; val half = vw / bands * 0.36f
                            if (across) capsule(a, c - half, z, c + half) else capsule(c - half, a, c + half, z)
                            start = -1
                        }
                    }
                }
            }
        }
        IconStyle.Sketch -> {
            val lines = outlines(paths, 2.2f * u)
            // two passes of a pen that never lands in exactly the same place
            for (pass in 0..1) b.line((if (pass == 0) 1.25f else 0.7f) * u, if (pass == 0) 1f else 0.65f) {
                lines.forEachIndexed { li, l ->
                    fun at(i: Int) = l[i % l.size].let { Pt(it.x + wobble(li * 97 + i % l.size, pass * 2 + 1) * 1.15f * u, it.y + wobble(li * 97 + i % l.size, pass * 2 + 2) * 1.15f * u) }
                    val first = at(0); moveTo(first.x, first.y)
                    for (i in 1..l.size + 1) { val p = at(i); val q = at(i + 1); quadTo(p.x, p.y, (p.x + q.x) / 2, (p.y + q.y) / 2) }
                }
            }
        }
        IconStyle.Crystal -> {
            val lines = outlines(paths, 4.6f * u)
            b.fill(0.30f, paths.firstOrNull()?.pathFillType ?: PathFillType.NonZero) {
                lines.forEach { l -> moveTo(l[0].x, l[0].y); l.drop(1).forEach { lineTo(it.x, it.y) }; close() }
            }
            // one bright facet cut from every outline
            b.fill(0.55f) { lines.forEach { l -> if (l.size >= 4) { moveTo(l[0].x, l[0].y); lineTo(l[1].x, l[1].y); lineTo(l[l.size / 2].x, l[l.size / 2].y); close() } } }
            b.line(0.9f * u, join = StrokeJoin.Miter) { lines.forEach { l -> moveTo(l[0].x, l[0].y); l.drop(1).forEach { lineTo(it.x, it.y) }; close() } }
            b.fill { lines.forEach { l -> l.forEachIndexed { i, p -> if (i % 2 == 0) dot(p.x, p.y, 0.75f * u) } } }
        }
        IconStyle.Neon -> {
            for ((width, alpha) in listOf(4.4f to 0.14f, 2.6f to 0.28f, 0.8f to 1f))
                paths.forEach { b.addPath(it.pathData, it.pathFillType, "", null, 1f, INK, alpha, width * u, StrokeCap.Round, StrokeJoin.Round, 4f) }
        }
        IconStyle.Beaded -> {
            paths.forEach { b.addPath(it.pathData, it.pathFillType, "", INK, 0.20f, null, 1f, 0f, StrokeCap.Round, StrokeJoin.Round, 4f) }
            b.fill { outlines(paths, 2.15f * u).forEach { l -> l.forEach { dot(it.x, it.y, 0.88f * u) } } }
        }
        IconStyle.Stencil -> {
            // slanted bands cut out of the shape
            val cut = PathData {
                var s = -vh
                while (s < vw) { moveTo(s, vh); lineTo(s + vh, 0f); lineTo(s + vh + 4.2f * u, 0f); lineTo(s + 4.2f * u, vh); close(); s += 5.6f * u }
            }
            b.addGroup("cut", clipPathData = cut)
            paths.forEach { b.addPath(it.pathData, it.pathFillType, "", INK, 1f, INK, 1f, 0.5f * u, StrokeCap.Butt, StrokeJoin.Miter, 4f) }
            b.clearGroup()
            paths.forEach { b.addPath(it.pathData, it.pathFillType, "", INK, 0.22f, null, 1f, 0f, StrokeCap.Butt, StrokeJoin.Miter, 4f) }
        }
        IconStyle.Badge -> {
            b.fill(0.22f) { capsuleSquare(0f, 0f, vw, vh, vw * 0.34f) }
            b.addGroup("glyph", pivotX = vw / 2, pivotY = vh / 2, scaleX = 0.70f, scaleY = 0.70f)
            paths.forEach { b.addPath(it.pathData, it.pathFillType, "", INK, 1f, INK, 1f, 0.5f * u, StrokeCap.Round, StrokeJoin.Round, 4f) }
            b.clearGroup()
        }
        else -> paths.forEach { b.addPath(it.pathData, it.pathFillType, it.name, it.fill, it.fillAlpha, it.stroke, it.strokeAlpha, it.strokeLineWidth, it.strokeLineCap, it.strokeLineJoin, it.strokeLineMiter) }
    }
    return b.build()
}

private fun PathBuilder.capsuleSquare(x0: Float, y0: Float, x1: Float, y1: Float, r: Float) {
    moveTo(x0 + r, y0); lineTo(x1 - r, y0); quadTo(x1, y0, x1, y0 + r); lineTo(x1, y1 - r); quadTo(x1, y1, x1 - r, y1)
    lineTo(x0 + r, y1); quadTo(x0, y1, x0, y1 - r); lineTo(x0, y0 + r); quadTo(x0, y0, x0 + r, y0); close()
}
