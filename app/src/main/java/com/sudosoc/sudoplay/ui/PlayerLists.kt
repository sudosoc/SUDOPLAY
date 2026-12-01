package com.sudosoc.sudoplay.ui

import com.sudosoc.sudoplay.*
import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.sudosoc.sudoplay.PlayerViewModel
import com.sudosoc.sudoplay.online.DownloadCenter
import com.sudosoc.sudoplay.data.AppSettings
import com.sudosoc.sudoplay.data.Song
import com.sudosoc.sudoplay.playback.FxBus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sign
import kotlin.math.sin

// ============================================================================ lyrics / queue
@Composable
internal fun LyricsView(vm: PlayerViewModel) {
    val t = LocalSudo.current
    val l = vm.lyrics
    val shape = RoundedCornerShape(24.dp)
    if (l == null) {
        Box(Modifier.fillMaxSize().sudoPanel(shape), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                Text(
                    "No lyrics found\nEmbedded in the MP3, or a .lrc file next to the song",
                    color = t.text.copy(alpha = 0.65f), textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                Text(
                    if (vm.lyricsBusy) "Searching…" else "Find lyrics online", color = t.onAccent, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Brush.horizontalGradient(listOf(t.primary, t.secondary)))
                        .clickable(enabled = !vm.lyricsBusy) { vm.findLyricsOnline() }.padding(horizontal = 22.dp, vertical = 10.dp),
                )
                Text("Sends only the title, artist and length to lrclib.net", color = t.text.copy(alpha = 0.45f), fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
            }
        }
        return
    }
    val idx = if (l.synced) l.lines.indexOfLast { it.timeMs <= vm.position }.coerceAtLeast(0) else -1
    val state = rememberLazyListState()
    LaunchedEffect(idx, l) { if (idx >= 0) state.animateScrollToItem((idx - 2).coerceAtLeast(0)) }
    LazyColumn(
        Modifier.fillMaxSize().sudoPanel(shape), state = state,
        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        itemsIndexed(l.lines) { i, line ->
            val cur = i == idx
            Text(
                line.text.ifBlank { "♪" },
                color = if (cur || !l.synced) (if (l.synced) t.primary else t.text) else t.text.copy(alpha = 0.55f),
                fontSize = if (cur) 22.sp else 18.sp,
                fontWeight = if (cur) FontWeight.Bold else FontWeight.Medium,
                modifier = Modifier.clickable(enabled = l.synced) { vm.seekTo(line.timeMs) },
            )
        }
    }
}

private data class QueueRow(val key: String, val index: Int, val song: Song)

/** "5 songs left • 18 min • ends 23:40", following the real play order (shuffle included) and the speed. */
@Composable
private fun QueueTimeLine(vm: PlayerViewModel) {
    val t = LocalSudo.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    if (vm.queue.isEmpty()) return
    if (vm.repeatMode != androidx.media3.common.Player.REPEAT_MODE_OFF) {
        Text(if (vm.repeatMode == androidx.media3.common.Player.REPEAT_MODE_ONE) "Repeating this song" else "The queue is on repeat",
            color = t.text.copy(alpha = 0.55f), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp))
        return
    }
    val upcoming = remember(vm.queue, vm.queueIndex, vm.shuffle) { vm.upcomingLengths() }
    val left = com.sudosoc.sudoplay.playback.QueueClock.left(vm.duration, vm.position, upcoming, vm.speed)
    if (left.ms <= 0) return
    val minutes = (left.ms + 59_999) / 60_000
    val length = if (minutes >= 60) "${minutes / 60} h ${minutes % 60} min" else "$minutes min"
    val songs = if (left.songs == 0) "Last song" else if (left.songs == 1) "1 song after this" else "${left.songs} songs after this"
    val end = if (left.exact) android.text.format.DateFormat.getTimeFormat(ctx).format(java.util.Date(System.currentTimeMillis() + left.ms)) else null
    Row(Modifier.padding(horizontal = 14.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(songs, color = t.text.copy(alpha = 0.55f), style = MaterialTheme.typography.bodySmall)
        Text("•", color = t.text.copy(alpha = 0.55f), style = MaterialTheme.typography.bodySmall)
        Text(if (left.exact) "$length left" else "$length or more", color = t.text.copy(alpha = 0.55f), style = MaterialTheme.typography.bodySmall)
        if (end != null) {
            Text("•", color = t.text.copy(alpha = 0.55f), style = MaterialTheme.typography.bodySmall)
            Text("ends $end", color = t.primary, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun QueueList(vm: PlayerViewModel) {
    val t = LocalSudo.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val state = rememberLazyListState(initialFirstVisibleItemIndex = (vm.queueIndex - 2).coerceAtLeast(0))
    var menuFor by remember { mutableStateOf<Int?>(null) }
    // the same song can be in the queue twice, so a row is named by the song and which copy it is
    val base = remember(vm.queue) {
        val seen = HashMap<Long, Int>()
        vm.queue.mapIndexed { i, s -> val n = seen.getOrDefault(s.id, 0); seen[s.id] = n + 1; QueueRow("q${s.id}_$n", i, s) }
    }
    var rows by remember(base) { mutableStateOf(base) }
    val reorder = rememberDragReorder(
        state, 1,
        move = { from, to -> if (from in rows.indices && to in rows.indices) rows = rows.toMutableList().also { it.add(to, it.removeAt(from)) } },
        drop = {
            val moved = rows.withIndex().filter { it.value.index != it.index }
            // one row was carried somewhere: it is the one that travelled furthest
            moved.maxByOrNull { abs(it.value.index - it.index) }?.let { vm.moveInQueue(it.value.index, it.index) }
            rows = base
        },
    )
    Box(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize().sudoPanel(RoundedCornerShape(24.dp)), state = state) {
        item("queue_head") {
            Column {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${vm.queue.size} in queue", color = t.text.copy(alpha = 0.7f), modifier = Modifier.weight(1f))
                TextButton({ toastText(ctx, "Saved as “${vm.saveQueueAsPlaylist()}”") }, enabled = vm.queue.isNotEmpty()) { Text("Save as playlist") }
                TextButton({ vm.clearQueueKeepCurrent() }, enabled = vm.queue.size > 1) { Text("Clear") }
            }
            QueueTimeLine(vm)
            if (vm.queue.size > 2) HintCard(vm.settings, Hints.QUEUE, "Drag the handle, or hold a song, to move it. Tap a song to jump to it.")
            }
        }
        itemsIndexed(rows, key = { _, r -> r.key }) { i, r ->
            val s = r.song
            val cur = r.index == vm.queueIndex
            Row(
                Modifier.fillMaxWidth().dragged(reorder, r.key).then(if (reorder.key == r.key) Modifier.background(t.bgTop) else Modifier)
                    .holdToDrag(reorder, r.key, rows.size > 1).clickable { vm.jumpTo(r.index) }.padding(start = 4.dp, top = 6.dp, bottom = 6.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (rows.size > 1) DragHandle(reorder, r.key) else Spacer(Modifier.width(10.dp))
                Artwork(s, Modifier.size(42.dp), 96, 10.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.title, color = if (cur) t.primary else t.text, fontWeight = if (cur) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(artistLabel(s.artist), color = t.text.copy(alpha = 0.6f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { menuFor = r.index }) { Icon(I.MoreVert, "More options", tint = t.text.copy(alpha = 0.7f)) }
            }
        }
    }
    Box(Modifier.align(Alignment.BottomCenter)) { UndoHost(vm.undo) }
    }
    menuFor?.let { i ->
        val s = vm.queue.getOrNull(i)
        if (s == null) menuFor = null
        else SudoSheet({ menuFor = null }, title = s.title, subtitle = artistLabel(s.artist), header = { Artwork(s, Modifier.size(52.dp), 128, 12.dp) }) { close ->
            SheetAction(I.PlayArrow, "Play now") { vm.jumpTo(i); close() }
            SheetAction(I.SkipNext, "Play next", enabled = i != vm.queueIndex) { vm.queueItemNext(i); close() }
            SheetAction(I.KeyboardArrowUp, "Move up", enabled = i > 0) { vm.moveInQueue(i, i - 1); close() }
            SheetAction(I.KeyboardArrowDown, "Move down", enabled = i < vm.queue.lastIndex) { vm.moveInQueue(i, i + 1); close() }
            SheetAction(I.PlaylistAdd, "Add to playlist…") { close(); vm.playlistTarget = s }
            SheetAction(I.Close, "Remove from queue", danger = true, enabled = vm.queue.size > 1) { vm.removeFromQueue(i); close() }
        }
    }
}
