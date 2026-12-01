package com.sudosoc.sudoplay.ui

import com.sudosoc.sudoplay.*
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sudosoc.sudoplay.PlayerViewModel
import com.sudosoc.sudoplay.data.CoverStore
import com.sudosoc.sudoplay.data.Song
import com.sudosoc.sudoplay.playback.ArtLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

fun fmt(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

@Composable
fun rememberArt(song: Song?, size: Int): State<Bitmap?> {
    val ctx = LocalContext.current
    val ver = CoverStore.version
    return produceState<Bitmap?>(null, song?.id, size, ver, ArtLoader.epoch) {
        value = if (song == null) null else withContext(Dispatchers.IO) { ArtLoader.load(ctx, song.artUrl?.let { android.net.Uri.parse(it) } ?: song.uri, size) }
        // an online cover that did not arrive is asked for once more while it is still on screen
        if (value == null && song?.artUrl != null) {
            kotlinx.coroutines.delay(61_000)
            value = withContext(Dispatchers.IO) { ArtLoader.load(ctx, android.net.Uri.parse(song.artUrl), size) }
        }
    }
}

@Composable
fun Artwork(song: Song?, modifier: Modifier = Modifier, size: Int = 256, corner: Dp = 12.dp, shape: Shape? = null) {
    val bmp by rememberArt(song, size)
    ArtImage(bmp, modifier, corner, shape, song?.id)
}

@Composable
fun ArtImage(bmp: Bitmap?, modifier: Modifier = Modifier, corner: Dp = 12.dp, shape: Shape? = null, seed: Long? = null) {
    val t = LocalSudo.current
    val fallback = if (bmp == null) rememberThemeArt(songArt(t, seed), small = true) else null
    Box(
        modifier
            .clip(shape ?: RoundedCornerShape(corner))
            .background(Brush.linearGradient(listOf(t.primary.copy(alpha = 0.55f), t.secondary.copy(alpha = 0.55f)))),
        contentAlignment = Alignment.Center,
    ) {
        val b = bmp ?: fallback
        if (b != null) Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(I.MusicNote, null, tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.fillMaxSize(0.45f))
    }
}

/** Surface look depends on the active theme style: solid fill, frosted glass, or dark scrim over artwork. */
@Composable
fun Modifier.sudoPanel(shape: Shape = RoundedCornerShape(20.dp)): Modifier {
    val t = LocalSudo.current
    val base = this.clip(shape)
    return if (t.style == Style.Basic) base.background(t.surface)
    else base
        .background(Brush.verticalGradient(
            if (t.dark) listOf(lerp(t.surface, Color.White, 0.04f).copy(alpha = 0.88f), t.surface.copy(alpha = 0.66f))
            else listOf(Color.White.copy(alpha = 0.78f), Color.White.copy(alpha = 0.52f)),
        ))
        .border(1.dp, Brush.verticalGradient(
            if (t.dark) listOf(Color.White.copy(alpha = 0.14f), t.primary.copy(alpha = 0.10f)) else listOf(Color.White, t.primary.copy(alpha = 0.14f)),
        ), shape)
}

@Composable
fun SudoBackground(content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxSize()) {
        AppBackdrop()
        content()
    }
}

/** The themed app background: a deep gradient with two soft lights in the theme's accent colours. */
@Composable
fun AppBackdrop() {
    val t = LocalSudo.current
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(t.bgTop, t.bgBottom)))) {
        if (t.style != Style.Basic) Box(Modifier.fillMaxSize().drawBehind {
            fun light(color: Color, x: Float, y: Float, r: Float) = drawCircle(
                Brush.radialGradient(listOf(color, Color.Transparent), center = Offset(x, y), radius = r), radius = r, center = Offset(x, y),
            )
            val strength = if (t.dark) 1f else 0.6f
            light(t.primary.copy(alpha = 0.20f * strength), size.width * 0.92f, 0f, size.width * 0.95f)
            light(t.secondary.copy(alpha = 0.10f * strength), 0f, size.height * 0.82f, size.width * 0.9f)
        })
    }
}

/** "<unknown>" and empty artists read as plain words. */
fun artistLabel(a: String) = if (a.isBlank() || a.equals("<unknown>", true)) "Unknown artist" else a

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun SongRow(
    song: Song, vm: PlayerViewModel, onClick: () -> Unit, badge: Boolean = false,
    pool: List<Song>? = null, subtitle: String? = null, extraMenu: (@Composable ColumnScope.(close: () -> Unit) -> Unit)? = null,
) {
    val t = LocalSudo.current
    val isCur = vm.current?.id == song.id
    var menu by remember { mutableStateOf(false) }
    val selecting = vm.sel.active
    val picked = vm.sel.has(song.id)
    val unavailable = song.online && vm.offline
    SwipeableSong(vm, song, enabled = !selecting && !unavailable) {
    Row(
        Modifier.fillMaxWidth().graphicsLayer { alpha = if (unavailable) 0.4f else 1f }
            .background(if (picked) t.primary.copy(alpha = 0.14f) else androidx.compose.ui.graphics.Color.Transparent)
            .combinedClickable(
                onClick = { if (selecting) { vm.haptics.tick(); vm.sel.toggle(song, pool) } else onClick() },
                onLongClick = { vm.haptics.click(); vm.sel.toggle(song, pool) },
            )
            .padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selecting) { SelectDot(picked); Spacer(Modifier.width(12.dp)) }
        Artwork(song, Modifier.size(50.dp), 128, 12.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                song.title, color = if (isCur) t.primary else t.text,
                fontWeight = if (isCur) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (badge) { SourceBadge(song.online); Spacer(Modifier.width(6.dp)) }
                Text(
                    (subtitle ?: artistLabel(song.artist)).let { if (song.durationMs > 0) "$it  •  ${fmt(song.durationMs)}" else it }, color = t.text.copy(alpha = 0.6f),
                    style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!selecting) {
            if (vm.store.isFav(song.id)) Icon(I.Favorite, "favorite", tint = t.primary.copy(alpha = 0.8f), modifier = Modifier.padding(end = 4.dp).size(16.dp))
            if (isCur && vm.isPlaying) Icon(I.Equalizer, null, tint = t.primary, modifier = Modifier.padding(end = 4.dp))
            IconButton(onClick = { menu = true }) { Icon(I.MoreVert, "More options", tint = t.text.copy(alpha = 0.7f)) }
        }
    }
    }
    if (menu) SongSheet(vm, song, onSelect = { vm.sel.toggle(song, pool) }, onDismiss = { menu = false }, extra = extraMenu)
}

/** Just an icon: a phone = the file is on this phone, a cloud = it plays from the internet. */
@Composable
fun SourceBadge(online: Boolean) {
    val t = LocalSudo.current
    Icon(
        if (online) I.CloudQueue else I.PhoneAndroid, if (online) "online" else "on this phone",
        tint = if (online) t.text.copy(alpha = 0.5f) else t.primary, modifier = Modifier.size(15.dp),
    )
}

@Composable
fun MiniPlayer(vm: PlayerViewModel, sheet: SheetState) {
    val t = LocalSudo.current
    val song = vm.current ?: return
    val density = LocalDensity.current
    var hx by remember { mutableFloatStateOf(0f) }
    val vState = rememberDraggableState { dy -> sheet.dragBy(dy) }
    val hState = rememberDraggableState { dx -> hx += dx }
    Column(
        Modifier.padding(horizontal = 10.dp, vertical = 6.dp).fillMaxWidth()
            .graphicsLayer { translationX = hx * 0.35f; alpha = 1f - (kotlin.math.abs(hx) / 900f).coerceIn(0f, 0.4f) }
            .sudoPanel(RoundedCornerShape(22.dp))
            .clickable { sheet.open() }
            .draggable(vState, Orientation.Vertical, onDragStarted = { sheet.dragStart() }, onDragStopped = { v -> sheet.settle(v) })
            .draggable(
                hState, Orientation.Horizontal,
                onDragStopped = {
                    val thr = with(density) { 80.dp.toPx() }
                    if (hx < -thr) { vm.next(); vm.haptics.click() } else if (hx > thr) { vm.previous(); vm.haptics.click() }
                    hx = 0f
                },
            )
    ) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Artwork(song, Modifier.size(44.dp), 128, 12.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(song.title, color = t.text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(artistLabel(song.artist), color = t.text.copy(alpha = 0.65f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = { vm.haptics.click(); vm.togglePlay() }) {
                if (vm.onlineBusy != null) CircularProgressIndicator(Modifier.size(24.dp), color = t.primary, strokeWidth = 2.dp)
                else Icon(if (vm.isPlaying) I.Pause else I.PlayArrow, Tr.t(if (vm.isPlaying) "Pause" else "Play"), tint = t.text, modifier = Modifier.size(30.dp))
            }
            IconButton(onClick = { vm.haptics.click(); vm.next() }) { Icon(I.SkipNext, Tr.t("Next"), tint = t.text) }
        }
        // the song's own waveform, filling as it plays
        val p = if (vm.duration > 0) (vm.position.toFloat() / vm.duration).coerceIn(0f, 1f) else 0f
        val wave = if (vm.waveFor == song.id) vm.wave else null
        androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 7.dp).height(16.dp)) {
            studioWave(p, t.primary, t.text.copy(alpha = 0.28f), song.id, wave)
        }
    }
}

@Composable
fun CircleIcon(onClick: () -> Unit, size: Dp = 64.dp, content: @Composable () -> Unit) {
    val t = LocalSudo.current
    Box(
        Modifier.size(size).clip(CircleShape)
            .background(Brush.linearGradient(listOf(t.primary, t.secondary)))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

fun shareSong(ctx: android.content.Context, song: Song) {
    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "audio/*"
        putExtra(android.content.Intent.EXTRA_STREAM, song.uri)
        putExtra(android.content.Intent.EXTRA_TITLE, song.title)
        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching { ctx.startActivity(android.content.Intent.createChooser(send, "Share ${song.title}").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
