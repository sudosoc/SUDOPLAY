package com.sudosoc.sudoplay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sudosoc.sudoplay.*
import com.sudosoc.sudoplay.PlayerViewModel
import com.sudosoc.sudoplay.data.Song

/** The big card on top of Home: the song you are on (or were on last), its picture and one button to carry on. */
@Composable
internal fun HomeHero(vm: PlayerViewModel, song: Song, onPlay: () -> Unit) {
    val t = LocalSudo.current
    val live = vm.current?.id == song.id
    val shape = RoundedCornerShape(30.dp)
    Box(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().height(196.dp)
            .shadow(16.dp, shape).clip(shape).clickable(onClick = onPlay)
            .border(1.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.35f), t.primary.copy(alpha = 0.25f))), shape),
    ) {
        Artwork(song, Modifier.fillMaxSize(), 720, 30.dp)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.12f), 1f to Color.Black.copy(alpha = 0.82f))))
        Text(
            if (live && vm.isPlaying) "Playing now" else "Continue listening", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(14.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.42f)).padding(horizontal = 12.dp, vertical = 5.dp),
        )
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 18.dp, end = 14.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(song.title, color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(artistLabel(song.artist), color = Color.White.copy(alpha = 0.72f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(12.dp))
                val light = lerp(t.primary, Color.White, if (t.dark) 0.12f else 0.4f)
                Box(
                    Modifier.halo(light.copy(alpha = 0.4f), 0.15f).size(54.dp).clip(CircleShape).background(light)
                        .clickable { if (live) vm.togglePlay() else onPlay() },
                    contentAlignment = Alignment.Center,
                ) {
                    val on = live && vm.isPlaying
                    Icon(if (on) I.Pause else I.PlayArrow, Tr.t(if (on) "Pause" else "Play"), tint = if (light.red * 0.3f + light.green * 0.6f + light.blue * 0.1f > 0.55f) Color.Black else Color.White, modifier = Modifier.size(30.dp))
                }
            }
            if (live) {
                val p = if (vm.duration > 0) (vm.position.toFloat() / vm.duration).coerceIn(0f, 1f) else 0f
                val wave = if (vm.waveFor == song.id) vm.wave else null
                androidx.compose.foundation.Canvas(Modifier.padding(top = 10.dp).fillMaxWidth().height(20.dp)) {
                    studioWave(p, lerp(t.primary, Color.White, 0.25f), Color.White.copy(alpha = 0.35f), song.id, wave)
                }
            }
        }
    }
}

/** A glossy square button with its name under it. */
@Composable
internal fun ActionTile(label: String, icon: ImageVector, filled: Boolean = false, onClick: () -> Unit) {
    val t = LocalSudo.current
    val shape = RoundedCornerShape(22.dp)
    Column(Modifier.width(70.dp).clip(shape).clickable(onClick = onClick).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(58.dp)
                .then(if (filled) Modifier.halo(t.primary.copy(alpha = 0.28f), 0.1f).clip(shape).background(Brush.linearGradient(listOf(lerp(t.primary, Color.White, 0.2f), t.primary, t.secondary))) else Modifier.sudoPanel(shape)),
            contentAlignment = Alignment.Center,
        ) {
            // the shine across the top half of the tile
            Box(Modifier.fillMaxSize().padding(1.dp).clip(shape).background(Brush.verticalGradient(0f to Color.White.copy(alpha = if (filled) 0.28f else 0.10f), 0.5f to Color.Transparent)))
            Icon(icon, null, tint = if (filled) t.onAccent else t.primary, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(label, color = t.text.copy(alpha = 0.85f), fontSize = 11.5.sp, lineHeight = 14.sp, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** A tall picture card with the song written over it. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun BigSongCard(song: Song, vm: PlayerViewModel, onClick: () -> Unit) {
    val t = LocalSudo.current
    var menu by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(24.dp)
    val current = vm.current?.id == song.id
    Box(
        Modifier.size(166.dp, 206.dp).shadow(8.dp, shape).clip(shape)
            .combinedClickable(onClick = onClick, onLongClick = { vm.haptics.click(); menu = true })
            .border(if (current) 2.dp else 1.dp, if (current) t.primary else Color.White.copy(alpha = 0.16f), shape),
    ) {
        Artwork(song, Modifier.fillMaxSize(), 420, 24.dp)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f))))
        Column(Modifier.align(Alignment.BottomStart).padding(14.dp)) {
            Text(song.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(artistLabel(song.artist), color = Color.White.copy(alpha = 0.7f), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    if (menu) SongSheet(vm, song, onSelect = { vm.sel.toggle(song) }, onDismiss = { menu = false })
}

/** A short chart: place, picture, name and how often it was played. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun TopChart(vm: PlayerViewModel, list: List<Song>) {
    val t = LocalSudo.current
    var menu by remember { mutableStateOf<Song?>(null) }
    val shown = list.take(5)
    Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth().sudoPanel(RoundedCornerShape(24.dp)).padding(vertical = 6.dp)) {
        shown.forEachIndexed { i, s ->
            val current = vm.current?.id == s.id
            Row(
                Modifier.fillMaxWidth().combinedClickable(onClick = { vm.play(list, i) }, onLongClick = { vm.haptics.click(); menu = s }).padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${i + 1}", color = if (i == 0) t.primary else t.text.copy(alpha = 0.45f), fontWeight = FontWeight.Black, fontSize = if (i == 0) 24.sp else 18.sp, textAlign = TextAlign.Center, modifier = Modifier.width(26.dp))
                Spacer(Modifier.width(12.dp))
                Artwork(s, Modifier.size(46.dp), 128, 12.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.title, color = if (current) t.primary else t.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(artistLabel(s.artist), color = t.text.copy(alpha = 0.6f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                val plays = vm.plays[s.id] ?: 0
                if (plays > 0) Text("$plays×", color = t.text.copy(alpha = 0.5f), fontSize = 12.sp)
            }
        }
    }
    menu?.let { s -> SongSheet(vm, s, onSelect = { vm.sel.toggle(s) }, onDismiss = { menu = null }) }
}
