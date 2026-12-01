package com.sudosoc.sudoplay.ui

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

/**
 * Dragging rows of a LazyColumn by a handle. [header] is how many fixed items sit above the movable rows;
 * [move] swaps rows in the caller's own list while the finger moves, [drop] saves the result.
 */
class DragReorder(val list: LazyListState) {
    var header = 0
    var move: (Int, Int) -> Unit = { _, _ -> }
    var drop: () -> Unit = {}
    /** A small tick each time the row takes a new place. */
    var moved: () -> Unit = {}
    var key by mutableStateOf<Any?>(null); private set
    var dy by mutableFloatStateOf(0f); private set
    private var expected: Int? = null

    fun start(k: Any) { key = k; dy = 0f; expected = null }
    fun end() { if (key == null) return; key = null; dy = 0f; drop() }

    fun drag(d: Float) {
        dy += d
        val visible = list.layoutInfo.visibleItemsInfo
        val me = visible.firstOrNull { it.key == key } ?: return
        // wait until the list has laid out the previous move
        expected?.let { if (me.index != it) return else expected = null }
        val centre = (me.offset + me.size / 2 + dy).toInt()
        val other = visible.firstOrNull { it.key != key && it.index >= header && centre in it.offset..(it.offset + it.size) } ?: return
        // moving the first visible row would make the list scroll along with it
        if (me.index == list.firstVisibleItemIndex || other.index == list.firstVisibleItemIndex)
            list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        val newOffset = if (other.index > me.index) other.offset + other.size - me.size else other.offset
        expected = other.index
        moved()
        dy += me.offset - newOffset
        move(me.index - header, other.index - header)
    }

    /** How fast the list should scroll because the dragged row is near an edge. */
    internal fun edgeSpeed(edge: Float): Float {
        val info = list.layoutInfo
        val me = info.visibleItemsInfo.firstOrNull { it.key == key } ?: return 0f
        val top = me.offset + dy
        val bottom = top + me.size
        return when {
            top < info.viewportStartOffset + edge && dy < 0 -> -((info.viewportStartOffset + edge - top) / edge).coerceIn(0f, 1f)
            bottom > info.viewportEndOffset - edge && dy > 0 -> ((bottom - (info.viewportEndOffset - edge)) / edge).coerceIn(0f, 1f)
            else -> 0f
        }
    }
    internal fun scrolled(px: Float) { dy += px; drag(0f) }
}

@Composable
fun rememberDragReorder(list: LazyListState, header: Int, move: (Int, Int) -> Unit, drop: () -> Unit): DragReorder {
    val r = remember(list) { DragReorder(list) }
    r.header = header; r.move = move; r.drop = drop
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    r.moved = { haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove) }
    val density = LocalDensity.current
    LaunchedEffect(r.key) {
        if (r.key == null) return@LaunchedEffect
        val edge = with(density) { 64.dp.toPx() }
        val step = with(density) { 12.dp.toPx() }
        while (r.key != null) {
            withFrameNanos { }
            val s = r.edgeSpeed(edge)
            if (s != 0f) { val used = list.scrollBy(s * step); if (used != 0f) r.scrolled(used) }
        }
    }
    return r
}

/** Put on the whole row: the row being dragged floats above the others and follows the finger. */
fun Modifier.dragged(r: DragReorder, key: Any): Modifier =
    if (r.key == key) zIndex(1f).graphicsLayer { translationY = r.dy; scaleX = 1.02f; scaleY = 1.02f; shadowElevation = 8f } else this

@Composable
fun DragHandle(r: DragReorder, key: Any) {
    val t = LocalSudo.current
    Box(
        Modifier.size(48.dp).pointerInput(r, key) {
            detectDragGestures(
                onDragStart = { r.start(key) }, onDragEnd = { r.end() }, onDragCancel = { r.end() },
            ) { change, amount -> change.consume(); r.drag(amount.y) }
        },
        contentAlignment = Alignment.Center,
    ) { Icon(I.DragHandle, Tr.t("Drag to reorder"), tint = t.text.copy(alpha = 0.55f)) }
}

/** Hold anywhere on a row, then move it: for rows that have no other use for a long press. */
@Composable
fun Modifier.holdToDrag(r: DragReorder, key: Any, enabled: Boolean = true): Modifier {
    if (!enabled) return this
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    return pointerInput(r, key) {
        detectDragGesturesAfterLongPress(
            onDragStart = { r.start(key); haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress) },
            onDragEnd = { r.end() }, onDragCancel = { r.end() },
        ) { change, amount -> change.consume(); r.drag(amount.y) }
    }
}

/** Puts the new order of the shown rows back into the full list, leaving hidden entries (missing files) where they were. */
fun <T> mergeOrder(all: List<T>, shown: List<T>): List<T> {
    val set = shown.toHashSet()
    if (all.count { it in set } != shown.size) return all
    val next = shown.iterator()
    return all.map { if (it in set) next.next() else it }
}
