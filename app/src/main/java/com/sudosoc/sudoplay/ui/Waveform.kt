package com.sudosoc.sudoplay.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sudosoc.sudoplay.AudioEdit
import com.sudosoc.sudoplay.data.EditSpec
import kotlin.math.abs
import kotlin.math.sqrt

/** Which part of the song the waveform is showing. */
class WaveView(private val duration: Long, start: Long = 0, length: Long = duration) {
    private val shortest = minOf(2_000L, duration)
    var length by mutableLongStateOf(length.coerceIn(shortest, duration)); private set
    var start by mutableLongStateOf(start.coerceIn(0, duration - this.length)); private set
    val zoomed get() = length < duration

    /** Zooms by [factor] (above 1 = closer) keeping [focusMs] where it is on screen. */
    fun zoom(factor: Float, focusMs: Long) {
        if (factor <= 0f) return
        val newLength = (length / factor).toLong().coerceIn(shortest, duration)
        val where = (focusMs - start).toFloat() / length
        length = newLength
        moveTo(focusMs - (where * newLength).toLong())
    }
    fun moveTo(ms: Long) { start = ms.coerceIn(0, duration - length) }
    fun pan(ms: Long) = moveTo(start + ms)
    fun showAll() { length = duration; start = 0 }
    /** Fills the screen with a part, with a little room on both sides. */
    fun show(from: Long, to: Long) { length = ((to - from) * 5 / 4).coerceIn(shortest, duration); moveTo((from + to) / 2 - length / 2) }
    /** Keeps the play position on screen. */
    fun follow(ms: Long) { if (zoomed && (ms < start || ms > start + length * 9 / 10)) moveTo(ms - length / 10) }
}

private val RULER_STEPS = longArrayOf(250, 500, 1_000, 2_000, 5_000, 10_000, 15_000, 30_000, 60_000, 120_000, 300_000, 600_000, 1_800_000)

/**
 * The big waveform. Drag a handle to move the start or the end, pinch to zoom, drag elsewhere to move
 * along a zoomed song (or to move the play position), tap to place the play position.
 */
@Composable
fun Waveform(edit: AudioEdit, view: WaveView, head: Long, modifier: Modifier = Modifier, onScrub: (Long) -> Unit) {
    val t = LocalSudo.current
    val dur = edit.durationMs
    val scrub by rememberUpdatedState(onScrub)
    val text = rememberTextMeasurer()
    val peaks = edit.peaks
    val loudest = remember(peaks) { (peaks.maxOrNull() ?: 0).coerceAtLeast(1) }
    Canvas(
        modifier.pointerInput(edit, view) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                fun timeAt(x: Float) = (view.start + (x / size.width * view.length).toLong()).coerceIn(0, dur)
                fun xOf(ms: Long) = (ms - view.start).toFloat() / view.length * size.width
                val s = edit.spec
                val ds = abs(down.position.x - xOf(s.startMs))
                val de = abs(down.position.x - xOf(s.endMs))
                var handle = if (minOf(ds, de) > 28.dp.toPx()) 0 else if (ds < de) 1 else 2
                // the finger keeps its distance from the edge it grabbed, so the handle does not jump
                val grab = if (handle == 1) s.startMs - timeAt(down.position.x) else if (handle == 2) s.endMs - timeAt(down.position.x) else 0L
                var moved = false
                var pinched = false
                var lastX = down.position.x
                while (true) {
                    val event = awaitPointerEvent()
                    val down2 = event.changes.count { it.pressed }
                    if (down2 >= 2) {
                        pinched = true; handle = 0
                        val z = event.calculateZoom()
                        val c = event.calculateCentroid()
                        if (z != 1f && c != Offset.Unspecified) view.zoom(z, timeAt(c.x))
                        event.changes.forEach { it.consume() }
                        continue
                    }
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) {
                        if (!moved && !pinched) scrub(timeAt(change.position.x))
                        change.consume(); break
                    }
                    if (pinched) { change.consume(); continue }
                    if (!moved && abs(change.position.x - down.position.x) > viewConfiguration.touchSlop) moved = true
                    if (moved && change.positionChanged()) {
                        val x = change.position.x
                        val now = edit.spec
                        if (handle != 0) {
                            // near a side of a zoomed view, the view moves along
                            val edge = 24.dp.toPx()
                            if (x < edge && x < lastX) view.pan(-view.length / 60) else if (x > size.width - edge && x > lastX) view.pan(view.length / 60)
                            val ms = timeAt(x) + grab
                            if (handle == 1) edit.select(minOf(ms, now.endMs - EditSpec.MIN_MS), now.endMs)
                            else edit.select(now.startMs, maxOf(ms, now.startMs + EditSpec.MIN_MS))
                        } else if (view.zoomed) view.pan(((lastX - x) / size.width * view.length).toLong())
                        else scrub(timeAt(x))
                        lastX = x
                        change.consume()
                    }
                }
            }
        }
    ) {
        val s = edit.spec
        val ruler = 16.dp.toPx()
        val body = size.height - ruler
        fun xOf(ms: Long) = (ms - view.start).toFloat() / view.length * size.width
        val a = xOf(s.startMs)
        val b = xOf(s.endMs)
        val mark = if (s.cutOut) Color(0xFFE5484D) else t.primary
        val left = a.coerceIn(0f, size.width)
        val right = b.coerceIn(0f, size.width)
        if (right > left) drawRect(mark.copy(alpha = 0.16f), Offset(left, ruler), Size(right - left, body))

        // time marks
        val step = RULER_STEPS.firstOrNull { view.length / it <= 6 } ?: RULER_STEPS.last()
        var tick = (view.start / step) * step
        while (tick <= view.start + view.length) {
            val x = xOf(tick)
            if (x >= 0f && x < size.width - 26.dp.toPx()) {
                drawLine(t.text.copy(alpha = 0.25f), Offset(x, ruler - 5.dp.toPx()), Offset(x, ruler), 1.dp.toPx())
                drawText(text, if (step < 1000) fmtFine(tick) else fmt(tick), Offset(x + 2.dp.toPx(), 0f), TextStyle(color = t.text.copy(alpha = 0.55f), fontSize = 9.sp))
            }
            tick += step
        }

        val slot = 3.dp.toPx()
        val bars = (size.width / slot).toInt().coerceAtLeast(1)
        for (i in 0 until bars) {
            val from = view.start + view.length * i / bars
            val to = view.start + view.length * (i + 1) / bars
            var v = 0.04f
            if (peaks.isNotEmpty()) {
                var best = 0
                for (k in (from * peaks.size / dur).toInt().coerceIn(0, peaks.size - 1)..((to * peaks.size - 1) / dur).toInt().coerceIn(0, peaks.size - 1)) if (peaks[k] > best) best = peaks[k]
                v = sqrt(best.toFloat() / loudest)
            }
            val h = (body * 0.92f * v).coerceAtLeast(1.5.dp.toPx())
            val mid = (from + to) / 2
            val inside = mid in s.startMs..s.endMs
            val used = inside != s.cutOut
            drawRoundRect(
                if (used) t.primary else if (inside) mark.copy(alpha = 0.55f) else t.text.copy(alpha = 0.28f),
                Offset(i * slot, ruler + (body - h) / 2), Size(slot * 0.66f, h), CornerRadius(slot),
            )
        }

        for ((edge, isStart) in listOf(a to true, b to false)) {
            if (edge < -2f || edge > size.width + 2f) continue
            drawRect(t.text, Offset(edge - 1.dp.toPx(), ruler), Size(2.dp.toPx(), body))
            val w = 14.dp.toPx()
            val h = 26.dp.toPx()
            val x = if (isStart) edge else edge - w
            drawRoundRect(t.text, Offset(x, if (isStart) ruler else size.height - h), Size(w, h), CornerRadius(5.dp.toPx()))
            drawLine(t.bgTop, Offset(x + w / 2, (if (isStart) ruler else size.height - h) + 7.dp.toPx()), Offset(x + w / 2, (if (isStart) ruler else size.height - h) + h - 7.dp.toPx()), 2.dp.toPx())
        }
        val hx = xOf(head)
        if (hx in 0f..size.width) {
            drawRect(t.secondary, Offset(hx - 1.dp.toPx(), ruler), Size(2.dp.toPx(), body))
            drawCircle(t.secondary, 4.dp.toPx(), Offset(hx, ruler))
        }
    }
}

/** The whole song in a thin strip, showing where the zoomed view is; touch to move it. */
@Composable
fun WaveMap(edit: AudioEdit, view: WaveView, head: Long, modifier: Modifier = Modifier) {
    val t = LocalSudo.current
    val dur = edit.durationMs
    val peaks = edit.peaks
    val loudest = remember(peaks) { (peaks.maxOrNull() ?: 0).coerceAtLeast(1) }
    Canvas(
        modifier.pointerInput(edit, view) {
            awaitEachGesture {
                var change = awaitFirstDown()
                while (change.pressed) {
                    change.consume()
                    view.moveTo((change.position.x / size.width * dur).toLong() - view.length / 2)
                    change = awaitPointerEvent().changes.firstOrNull { it.id == change.id } ?: break
                }
            }
        }
    ) {
        val bars = (size.width / 3.dp.toPx()).toInt().coerceAtLeast(1)
        val slot = size.width / bars
        for (i in 0 until bars) {
            val v = if (peaks.isEmpty()) 0.2f else sqrt(peaks[(i.toLong() * peaks.size / bars).toInt()].toFloat() / loudest)
            val h = (size.height * v).coerceAtLeast(1f)
            drawRect(t.text.copy(alpha = 0.3f), Offset(i * slot, (size.height - h) / 2), Size(slot * 0.6f, h))
        }
        fun xOf(ms: Long) = ms.toFloat() / dur * size.width
        drawRect(t.primary.copy(alpha = 0.22f), Offset(xOf(edit.spec.startMs), 0f), Size(xOf(edit.spec.selectionMs), size.height))
        drawRoundRect(t.text, Offset(xOf(view.start), 0f), Size(xOf(view.length).coerceAtLeast(6.dp.toPx()), size.height), CornerRadius(5.dp.toPx()), style = Stroke(1.5.dp.toPx()))
        drawRect(t.secondary, Offset(xOf(head), 0f), Size(1.5.dp.toPx(), size.height))
    }
}
