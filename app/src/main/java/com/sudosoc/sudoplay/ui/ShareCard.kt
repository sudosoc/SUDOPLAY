package com.sudosoc.sudoplay.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sudosoc.sudoplay.ShareModel
import com.sudosoc.sudoplay.data.FAV_ID
import com.sudosoc.sudoplay.data.PlaylistStore
import com.sudosoc.sudoplay.online.Online
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The card of the "Share → SUDOPLAY" window, at the bottom of the screen over the app that shared. */
@Composable
fun ShareCard(
    model: ShareModel, onClose: () -> Unit, onOpenPlayer: () -> Unit, onOpenLink: (String) -> Unit,
    onPreviewList: (String) -> Unit, onOpenPlaylist: (String) -> Unit,
) {
    val t = LocalSudo.current
    var picking by remember { mutableStateOf(false) }
    val direction = if (Tr.ar) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)).clickable(remember { MutableInteractionSource() }, null, onClick = onClose), contentAlignment = Alignment.BottomCenter) {
            Column(
                Modifier.navigationBarsPadding().statusBarsPadding().padding(10.dp).widthIn(max = 520.dp).fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp)).background(t.surface)
                    // taps on the card stay on the card
                    .clickable(remember { MutableInteractionSource() }, null) {}
                    .verticalScroll(rememberScrollState()).padding(16.dp),
            ) {
                val shared = model.shared
                val item = model.item
                val list = model.list
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Cover(if (model.wholeList) list?.tracks?.firstOrNull()?.thumb else item?.thumb)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        val title = when {
                            model.wholeList -> list?.name ?: "Playlist"
                            shared.single != null -> item?.title ?: "SUDOPLAY"
                            else -> shared.words.ifBlank { "SUDOPLAY" }
                        }
                        androidx.compose.material3.Text(title, color = t.text, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val sub = when {
                            model.loading -> "Reading the link…"
                            model.wholeList -> list?.let { "${it.tracks.size} songs" } ?: ""
                            item != null -> listOf(item.subtitle, if (item.durationSec > 0) fmt(item.durationSec * 1000) else "").filter { it.isNotBlank() }.joinToString(" • ")
                            shared.single == null && shared.playlist == null -> "Search in SUDOPLAY"
                            else -> ""
                        }
                        if (sub.isNotBlank()) Text(sub, color = t.text.copy(alpha = 0.6f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClose) { Icon(I.Close, Tr.t("Close"), tint = t.text) }
                }
                // a video that belongs to a playlist: either one
                if (shared.single != null && shared.playlist != null) Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton("This song", I.MusicNote, filled = !model.wholeList) { model.showWholeList(false) }
                    PillButton("Whole playlist", I.QueueMusic, filled = model.wholeList) { model.showWholeList(true) }
                }
                if (model.loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp), color = t.primary)
                model.error?.let { msg ->
                    Text(msg, color = MaterialTheme.colorScheme.error, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
                    if (!model.loading && (if (model.wholeList) list == null else item == null)) TextButton({ model.read() }) { Text("Try again") }
                }
                model.note?.let { Text(it, color = t.secondary, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp)) }

                when {
                    model.wholeList && list != null -> ListActions(model, onPreviewList, onOpenPlaylist)
                    !model.wholeList && item != null -> {
                        Spacer(Modifier.height(12.dp))
                        Button(
                            { model.playOrPause() }, Modifier.fillMaxWidth().height(50.dp), enabled = model.busy == null,
                            colors = ButtonDefaults.buttonColors(containerColor = t.primary, contentColor = t.onAccent),
                        ) {
                            if (model.busy == "play") CircularProgressIndicator(Modifier.size(20.dp), color = t.primary, strokeWidth = 2.dp)
                            else Icon(if (model.started && model.playing) I.Pause else I.PlayArrow, null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (model.busy == "play") "Loading…" else if (!model.started) "Play" else if (model.playing) "Pause" else "Play", fontWeight = FontWeight.Bold)
                        }
                        if (model.started) Text("It keeps playing when you close this window", color = t.text.copy(alpha = 0.55f), fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                        val live = item.kind == com.sudosoc.sudoplay.online.OnlineKind.Radio
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                            QuickAction(I.SkipNext, "Play next", model.busy == null) { model.queue(true) }
                            QuickAction(I.QueueMusic, "Queue", model.busy == null) { model.queue(false) }
                            QuickAction(I.PlaylistAdd, "Playlist", true) { picking = true }
                        }
                        Row(Modifier.fillMaxWidth()) {
                            QuickAction(I.Download, "Download", !live) { model.download() }
                            QuickAction(I.Tune, if (model.busy == "quality") "Loading…" else "Quality", !live && model.busy == null) { model.chooseQuality() }
                            QuickAction(I.OpenInNew, "Open app", true) { if (model.started) onOpenPlayer() else onOpenLink(item.url.ifBlank { shared.single.orEmpty() }) }
                        }
                        model.qualities?.let { options ->
                            HorizontalDivider(Modifier.padding(vertical = 6.dp), color = t.text.copy(alpha = 0.12f))
                            options.take(8).forEach { o -> SheetAction(I.Download, o.label) { model.download(o) } }
                        }
                    }
                    shared.single == null && shared.playlist == null -> {
                        Spacer(Modifier.height(12.dp))
                        Button(
                            { onOpenLink(shared.words) }, Modifier.fillMaxWidth(), enabled = shared.words.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = t.primary, contentColor = t.onAccent),
                        ) { Icon(I.Search, null); Spacer(Modifier.width(8.dp)); Text("Search for this", fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
        if (picking) {
            val ctx = LocalContext.current
            val store = remember { PlaylistStore.shared(ctx) }
            var naming by remember { mutableStateOf(false) }
            if (!naming) SudoSheet({ picking = false }, title = "Add to playlist") { close ->
                SheetAction(I.Add, "New playlist") { naming = true }
                store.items.forEach { p -> SheetAction(if (p.id == FAV_ID) I.Favorite else I.QueueMusic, p.name) { model.addTo(p.id); close() } }
            } else NameDialog("New playlist", onDismiss = { picking = false }) { model.addTo(null, it); picking = false }
        }
    }
}

@Composable
private fun ListActions(model: ShareModel, onPreviewList: (String) -> Unit, onOpenPlaylist: (String) -> Unit) {
    val t = LocalSudo.current
    var follow by remember { mutableStateOf(true) }
    var download by remember { mutableStateOf(false) }
    val link = model.shared.playlist ?: return
    Spacer(Modifier.height(8.dp))
    val made = model.added
    if (made == null) {
        Check("Add new songs automatically", follow) { follow = it }
        Check("Download the songs", download) { download = it }
        Button(
            { model.addList(follow, download) }, Modifier.fillMaxWidth().height(50.dp),
            colors = ButtonDefaults.buttonColors(containerColor = t.primary, contentColor = t.onAccent),
        ) { Icon(I.PlaylistAdd, null); Spacer(Modifier.width(8.dp)); Text("Add to my playlists", fontWeight = FontWeight.Bold) }
        TextButton({ onPreviewList(link) }, Modifier.fillMaxWidth()) { Text("See the songs first") }
    } else Button(
        { onOpenPlaylist(made) }, Modifier.fillMaxWidth().height(50.dp),
        colors = ButtonDefaults.buttonColors(containerColor = t.primary, contentColor = t.onAccent),
    ) { Icon(I.OpenInNew, null); Spacer(Modifier.width(8.dp)); Text("Open the playlist", fontWeight = FontWeight.Bold) }
}

@Composable
private fun Check(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    val t = LocalSudo.current
    Row(Modifier.fillMaxWidth().clickable { onChange(!value) }, verticalAlignment = Alignment.CenterVertically) {
        Checkbox(value, onChange)
        Text(label, color = t.text, fontSize = 14.sp)
    }
}

@Composable
private fun Cover(url: String?) {
    val t = LocalSudo.current
    var image by remember(url) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(url) {
        image = url?.let { u -> withContext(Dispatchers.IO) { Online.fetchBytes(u)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } } }
    }
    Box(Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)).background(t.primary.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
        image?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } ?: Icon(I.MusicNote, null, tint = t.primary)
    }
}
