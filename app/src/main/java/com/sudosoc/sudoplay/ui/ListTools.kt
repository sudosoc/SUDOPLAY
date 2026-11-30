package com.sudosoc.sudoplay.ui

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sudosoc.sudoplay.PlayerViewModel
import com.sudosoc.sudoplay.addToQueue
import com.sudosoc.sudoplay.checkPlaylist
import com.sudosoc.sudoplay.playNext
import com.sudosoc.sudoplay.data.ExternalIds
import com.sudosoc.sudoplay.data.Song
import com.sudosoc.sudoplay.data.SubStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What swiping a song in a list can do. */
object RowSwipe {
    val all = listOf("next" to "Play next", "queue" to "Add to queue", "fav" to "Favorite", "playlist" to "Add to playlist", "none" to "Nothing")
    fun label(id: String) = all.firstOrNull { it.first == id }?.second ?: "Nothing"

    fun run(vm: PlayerViewModel, ctx: android.content.Context, action: String, song: Song) {
        when (action) {
            "next" -> { vm.playNext(song); toastText(ctx, "Plays next") }
            "queue" -> { vm.addToQueue(song); toastText(ctx, "Added to queue") }
            "fav" -> if (!ExternalIds.matches(song.id)) {
                val was = vm.store.isFav(song.id)
                vm.store.toggleFav(song.id); toastText(ctx, if (was) "Removed from favorites" else "Added to favorites")
            }
            "playlist" -> if (!ExternalIds.matches(song.id)) vm.playlistTarget = song
        }
    }
}

/** A row that can be pulled sideways to do something. Directions are physical: "right" is the same finger movement in Arabic and English. */
@Composable
fun SwipeableSong(vm: PlayerViewModel, song: Song, enabled: Boolean, content: @Composable () -> Unit) {
    val right = vm.settings.rowSwipeRight.value
    val left = vm.settings.rowSwipeLeft.value
    if (!enabled || (right == "none" && left == "none")) { content(); return }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var dx by remember(song.id) { mutableFloatStateOf(0f) }
    var width by remember { mutableFloatStateOf(1f) }
    var armed by remember { mutableStateOf(false) }
    val threshold = with(LocalDensity.current) { 72.dp.toPx() }
    val state = rememberDraggableState { d ->
        // a side with no action does not move
        dx = (dx + d).coerceIn(if (left == "none") 0f else -width * 0.5f, if (right == "none") 0f else width * 0.5f)
        val now = kotlin.math.abs(dx) >= threshold
        if (now != armed) { armed = now; if (now) vm.haptics.click() }
    }
    Box(
        Modifier.onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }.draggable(
            state, Orientation.Horizontal,
            onDragStopped = {
                if (armed) RowSwipe.run(vm, ctx, if (dx > 0) right else left, song)
                armed = false
                scope.launch { animate(dx, 0f, animationSpec = spring(stiffness = 500f)) { v, _ -> dx = v } }
            },
        )
    ) {
        if (dx != 0f) SwipeHint(
            if (dx > 0) right else left, armed,
            Modifier.matchParentSize().padding(horizontal = 14.dp, vertical = 4.dp), if (dx > 0) AbsoluteAlignment.CenterLeft else AbsoluteAlignment.CenterRight,
        )
        Box(Modifier.graphicsLayer { translationX = dx }) { content() }
    }
}

@Composable
private fun SwipeHint(action: String, armed: Boolean, modifier: Modifier, side: Alignment) {
    val t = LocalSudo.current
    val icon: ImageVector = when (action) { "next" -> I.SkipNext; "queue" -> I.QueueMusic; "fav" -> I.Favorite; else -> I.PlaylistAdd }
    Box(modifier.clip(RoundedCornerShape(14.dp)).background(t.primary.copy(alpha = if (armed) 0.32f else 0.14f)), contentAlignment = side) {
        Column(Modifier.padding(horizontal = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, tint = if (armed) t.primary else t.text.copy(alpha = 0.6f))
            Text(RowSwipe.label(action), color = t.text.copy(alpha = if (armed) 0.9f else 0.55f), fontSize = 10.sp, maxLines = 1)
        }
    }
}

/** "Now playing" button: shows while the playing song is somewhere off screen in this list. [index] = its row, or -1. */
@Composable
fun BoxScope.JumpToPlaying(state: LazyListState, index: Int) {
    if (index < 0) return
    val t = LocalSudo.current
    val scope = rememberCoroutineScope()
    val away by remember(state, index) {
        derivedStateOf { state.layoutInfo.visibleItemsInfo.let { v -> v.isNotEmpty() && v.none { it.index == index } } }
    }
    if (!away) return
    Row(
        Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp).clip(RoundedCornerShape(50)).background(t.primary)
            .clickable { scope.launch { jumpTo(state, (index - 2).coerceAtLeast(0)) } }.padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(I.MusicNote, null, tint = t.onAccent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text("Playing song", color = t.onAccent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}

/** Far away rows are jumped to first, so the animation does not run through thousands of songs. */
private suspend fun jumpTo(state: LazyListState, target: Int) {
    val from = state.firstVisibleItemIndex
    if (kotlin.math.abs(target - from) > 60) state.scrollToItem(if (target > from) target - 20 else target + 20)
    state.animateScrollToItem(target)
}

/** Pull down to read the library again (and, on a followed playlist, to look for new songs). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RefreshBox(vm: PlayerViewModel, playlistId: String? = null, content: @Composable () -> Unit) {
    val t = LocalSudo.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    val state = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = refreshing, state = state, modifier = Modifier.fillMaxSize(),
        onRefresh = {
            refreshing = true
            vm.haptics.tick()
            var checking = playlistId != null && SubStore.shared(ctx).get(playlistId) != null
            if (checking) vm.checkPlaylist(playlistId!!) { checking = false }
            vm.refreshLibrary()
            // long enough to be seen, and until the work is done
            scope.launch { delay(600); while (vm.loading || checking) delay(150); refreshing = false }
        },
        indicator = { PullToRefreshDefaults.Indicator(state = state, isRefreshing = refreshing, containerColor = t.surface, color = t.primary, modifier = Modifier.align(Alignment.TopCenter)) },
    ) { content() }
}
