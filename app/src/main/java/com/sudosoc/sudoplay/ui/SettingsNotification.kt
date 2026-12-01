package com.sudosoc.sudoplay.ui

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sudosoc.sudoplay.*
import com.sudosoc.sudoplay.playback.ArtLoader
import com.sudosoc.sudoplay.playback.NotifArt
import com.sudosoc.sudoplay.playback.NotifButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** How the player looks in the notification shade and on the lock screen: its picture and its two extra buttons. */
@Composable
internal fun NotificationPage(vm: PlayerViewModel, onBack: () -> Unit) {
    val t = LocalSudo.current
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("sudoplay", Context.MODE_PRIVATE) }
    var style by remember { mutableStateOf(prefs.getString(NotifArt.KEY, null) ?: NotifArt.DEFAULT) }
    var first by remember { mutableStateOf(NotifButton.of(prefs.getString(NotifButton.KEY_FIRST, null), NotifButton.Favorite)) }
    var second by remember { mutableStateOf(NotifButton.of(prefs.getString(NotifButton.KEY_SECOND, null), NotifButton.Shuffle)) }
    // the preview uses the song playing now, or the first one with a picture
    val song = vm.current ?: vm.rawSongs.firstOrNull()
    val cover by produceState<android.graphics.Bitmap?>(null, song?.id) {
        value = withContext(Dispatchers.IO) { song?.let { runCatching { ArtLoader.load(ctx, it.uri, 512) }.getOrNull() } }
    }
    val shown = cover ?: rememberThemeArt(t.art, small = false)
    val pictures by produceState<Map<String, android.graphics.Bitmap>>(emptyMap(), shown) {
        value = withContext(Dispatchers.Default) { NotifArt.styles.associate { it.first to NotifArt.render(it.first, shown, 288) } }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        SubHeader("Notification & lock screen", onBack)
        // ---- a sample of the card ----
        val shape = RoundedCornerShape(28.dp)
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).height(188.dp).clip(shape).background(Color(0xFF14141C))) {
            pictures[style]?.let { Image(it.asImageBitmap(), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Black.copy(alpha = 0.10f), Color.Black.copy(alpha = 0.80f)))))
            Column(Modifier.matchParentSize().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LogoImage(vm.settings.appLogo.value, 22.dp)
                    Spacer(Modifier.width(8.dp))
                    androidx.compose.material3.Text("SUDOPLAY", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.weight(1f))
                androidx.compose.material3.Text(song?.title ?: Tr.t("Song title"), color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                androidx.compose.material3.Text(song?.artist ?: Tr.t("Artist"), color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Box(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.3f))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(0.42f).background(Color.White))
                }
                // media controls always run left to right
                CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        SampleButton(first)
                        Icon(I.SkipPrevious, null, tint = Color.White)
                        Box(Modifier.size(40.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) { Icon(I.PlayArrow, null, tint = Color.Black) }
                        Icon(I.SkipNext, null, tint = Color.White)
                        SampleButton(second)
                    }
                }
            }
        }
        HintLine("Android 13 and newer lay out this card themselves, so its exact shape differs between phones. The picture and the two extra buttons are yours.")

        SectionLabel("Picture")
        NotifArt.styles.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (id, name) ->
                    val on = id == style
                    val tile = RoundedCornerShape(16.dp)
                    Column(Modifier.weight(1f).clickable { style = id; prefs.edit().putString(NotifArt.KEY, id).apply() }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(tile).background(t.text.copy(alpha = 0.08f)).border(if (on) 3.dp else 1.dp, if (on) t.primary else t.text.copy(alpha = 0.15f), tile)) {
                            pictures[id]?.let { Image(it.asImageBitmap(), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
                            if (on) Icon(I.CheckCircle, "Chosen", tint = t.primary, modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).size(20.dp).background(Color.Black.copy(alpha = 0.5f), CircleShape))
                        }
                        Text(name, color = if (on) t.primary else t.text.copy(alpha = 0.75f), fontSize = 11.sp, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
        HintLine("A new picture shows from the next song.")

        SectionLabel("First button")
        ButtonChoice(first, second) { first = it; prefs.edit().putString(NotifButton.KEY_FIRST, it.id).apply() }
        SectionLabel("Second button")
        ButtonChoice(second, first) { second = it; prefs.edit().putString(NotifButton.KEY_SECOND, it.id).apply() }
        HintLine("The favorite button shows for songs saved on this phone.")
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SampleButton(b: NotifButton) {
    if (b == NotifButton.None) Spacer(Modifier.size(24.dp)) else Icon(painterResource(b.icon), null, tint = Color.White, modifier = Modifier.size(24.dp))
}

@Composable
private fun ButtonChoice(chosen: NotifButton, taken: NotifButton, set: (NotifButton) -> Unit) {
    val t = LocalSudo.current
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NotifButton.entries.filter { it == NotifButton.None || it != taken }.forEach { b ->
            val on = b == chosen
            Column(
                Modifier.width(84.dp).clip(RoundedCornerShape(16.dp)).background(if (on) t.primary else t.text.copy(alpha = 0.07f)).clickable { set(b) }.padding(vertical = 10.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (b == NotifButton.None) Icon(I.Close, null, tint = if (on) t.onAccent else t.text, modifier = Modifier.size(22.dp))
                else Icon(painterResource(b.icon), null, tint = if (on) t.onAccent else t.text, modifier = Modifier.size(22.dp))
                Text(b.label, color = if (on) t.onAccent else t.text.copy(alpha = 0.8f), fontSize = 11.sp, textAlign = TextAlign.Center, maxLines = 2, minLines = 2, lineHeight = 13.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}
