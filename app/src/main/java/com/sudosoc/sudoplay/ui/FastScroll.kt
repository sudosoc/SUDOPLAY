package com.sudosoc.sudoplay.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** The letter shown while dragging: the first letter or digit of the name, upper case, alef forms unified. */
fun indexLetter(s: String): String = foldForSearch(s).firstOrNull { it.isLetterOrDigit() }?.let { if (it.isDigit()) "#" else it.uppercase() } ?: "#"

/**
 * A thumb on the side of a long list: it appears while scrolling and can be dragged to jump anywhere.
 * [label] gives the text of the bubble for a row, or null when letters make no sense for the order.
 */
@Composable
fun BoxScope.FastScroller(state: LazyListState, count: Int, label: ((Int) -> String)?) {
    if (count < 30) return
    val t = LocalSudo.current
    var dragging by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(false) }
    var drag by remember { mutableFloatStateOf(0f) }
    var target by remember { mutableIntStateOf(0) }
    LaunchedEffect(state.isScrollInProgress, dragging) {
        if (state.isScrollInProgress || dragging) visible = true else { delay(1500); visible = false }
    }
    LaunchedEffect(target, dragging) { if (dragging) state.scrollToItem(target.coerceIn(0, count - 1)) }
    val alpha by animateFloatAsState(if (visible) 1f else 0f, label = "thumb")
    BoxWithConstraints(Modifier.matchParentSize()) {
        val density = LocalDensity.current
        val thumb = 52.dp
        val track = with(density) { (maxHeight - thumb).toPx() }.coerceAtLeast(1f)
        val resting by remember(state, count) { derivedStateOf { (state.firstVisibleItemIndex.toFloat() / (count - state.layoutInfo.visibleItemsInfo.size).coerceAtLeast(1)).coerceIn(0f, 1f) } }
        // read while placing, so scrolling only moves the thumb instead of rebuilding it
        fun y() = ((if (dragging) drag / track else resting) * track).roundToInt()
        // only the thumb takes touches, and only while it is visible, so the rows' menu buttons keep working
        if (visible || dragging) Box(
            Modifier.align(Alignment.TopEnd).offset { IntOffset(0, y()) }.size(28.dp, thumb).alpha(alpha)
                .pointerInput(count, track) {
                    detectVerticalDragGestures(
                        onDragStart = { drag = (state.firstVisibleItemIndex.toFloat() / (count - state.layoutInfo.visibleItemsInfo.size).coerceAtLeast(1)).coerceIn(0f, 1f) * track; dragging = true },
                        onDragEnd = { dragging = false }, onDragCancel = { dragging = false },
                    ) { change, dy ->
                        change.consume()
                        drag = (drag + dy).coerceIn(0f, track)
                        target = (drag / track * (count - 1)).roundToInt()
                    }
                },
            contentAlignment = Alignment.CenterEnd,
        ) { Box(Modifier.padding(end = 3.dp).size(7.dp, thumb).clip(RoundedCornerShape(50)).background(t.primary)) }
        if (dragging && label != null) Box(
            Modifier.align(Alignment.TopEnd).offset { IntOffset(0, y()) }.padding(end = 44.dp).size(56.dp).clip(CircleShape).background(t.primary),
            contentAlignment = Alignment.Center,
        ) { Text(label(target.coerceIn(0, count - 1)), color = t.onAccent, fontSize = 26.sp, fontWeight = FontWeight.Bold) }
    }
}
