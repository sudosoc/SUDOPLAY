package com.sudosoc.sudoplay.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sudosoc.sudoplay.QuickPlayModel

/** The card of the small "open with" player, at the bottom of the screen over the other app. */
@Composable
fun QuickPlayCard(
    model: QuickPlayModel, onClose: () -> Unit, onOpenApp: () -> Unit, onEdit: () -> Unit, onRingtone: () -> Unit, onShare: () -> Unit, onKeep: () -> Unit,
    onHide: () -> Unit = onClose,
) {
    val t = LocalSudo.current
    var drag by remember { mutableStateOf<Float?>(null) }
    // touching anywhere outside the card puts it away: a playing file goes on in the background
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))
            .clickable(remember { MutableInteractionSource() }, null, onClick = onHide),
        contentAlignment = Alignment.BottomCenter,
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides if (Tr.ar) LayoutDirection.Rtl else LayoutDirection.Ltr) {
            val shape = RoundedCornerShape(28.dp)
            Column(
                Modifier.navigationBarsPadding().statusBarsPadding().padding(10.dp).widthIn(max = 520.dp).fillMaxWidth()
                    .clip(shape).background(t.bgTop).clickable(remember { MutableInteractionSource() }, null) {}
                    .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)).background(t.primary.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
                        val art = model.art
                        if (art != null) Image(art.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        else Icon(I.MusicNote, null, tint = t.primary)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        androidx.compose.material3.Text(model.song?.title ?: model.fileName ?: "…", color = t.text, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (model.failed) "Couldn't play this file" else model.song?.artist?.takeUnless { it == "Unknown artist" } ?: "SUDOPLAY",
                            color = if (model.failed) MaterialTheme.colorScheme.error else t.text.copy(alpha = 0.6f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClose) { Icon(I.Close, Tr.t("Close"), tint = t.text) }
                }
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    val dur = model.duration.coerceAtLeast(1)
                    val progress = drag ?: (model.position.toFloat() / dur).coerceIn(0f, 1f)
                    val picture = model.peaks
                    val can = !model.failed && model.duration > 0
                    if (picture != null) SeekWave(picture, progress, can, { drag = it }) { model.seekTo((it * dur).toLong()); drag = null }
                    else Slider(
                        progress, { drag = it },
                        onValueChangeFinished = { drag?.let { model.seekTo((it * dur).toLong()) }; drag = null },
                        enabled = can, colors = SliderDefaults.colors(thumbColor = t.primary, activeTrackColor = t.primary),
                    )
                    Row(Modifier.fillMaxWidth()) {
                        Text(fmt(drag?.let { (it * dur).toLong() } ?: model.position), color = t.text.copy(alpha = 0.7f), fontSize = 12.sp)
                        Spacer(Modifier.weight(1f))
                        Text(if (model.duration > 0) fmt(model.duration) else "--:--", color = t.text.copy(alpha = 0.7f), fontSize = 12.sp)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        TextButton({ model.nextSpeed() }, Modifier.width(64.dp)) {
                            Text("%.2f".format(java.util.Locale.US, model.speed).trimEnd('0').trimEnd('.') + "x", color = if (model.speed == 1f) t.text else t.primary, fontWeight = FontWeight.Bold)
                        }
                        val short = model.stepMs == 5_000L
                        IconButton({ model.skip(-model.stepMs) }) { Icon(if (short) I.Replay5 else I.Replay10, Tr.t(if (short) "Back 5 seconds" else "Back 10 seconds"), tint = t.text, modifier = Modifier.size(30.dp)) }
                        FilledIconButton({ model.toggle() }, enabled = !model.failed, colors = IconButtonDefaults.filledIconButtonColors(containerColor = t.primary, contentColor = t.onAccent), modifier = Modifier.size(60.dp)) {
                            Icon(if (model.playing) I.Pause else I.PlayArrow, Tr.t(if (model.playing) "Pause" else "Play"), modifier = Modifier.size(34.dp))
                        }
                        IconButton({ model.skip(model.stepMs) }) { Icon(if (short) I.Forward5 else I.Forward10, Tr.t(if (short) "Forward 5 seconds" else "Forward 10 seconds"), tint = t.text, modifier = Modifier.size(30.dp)) }
                        // jumps over the quiet gaps of a voice note
                        Column(Modifier.width(64.dp).clip(RoundedCornerShape(12.dp)).clickable { model.toggleSkipSilence() }.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(I.FastForward, null, tint = if (model.skipSilence) t.primary else t.text.copy(alpha = 0.6f))
                            Text("No gaps", color = if (model.skipSilence) t.primary else t.text.copy(alpha = 0.6f), fontSize = 9.sp, maxLines = 1)
                        }
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = t.text.copy(alpha = 0.12f))
                Row(Modifier.fillMaxWidth()) {
                    val ok = !model.failed && model.song != null
                    QuickAction(I.SaveAlt, if (model.saved) "Saved" else "Save", ok && !model.saved && !model.saving, onKeep)
                    QuickAction(I.ContentCut, "Edit", ok, onEdit)
                    QuickAction(I.Notifications, "Ringtone", ok, onRingtone)
                    QuickAction(I.Share, "Share", ok, onShare)
                    QuickAction(I.OpenInNew, "Open app", ok, onOpenApp)
                }
            }
        }
    }
}

/** The sound drawn as bars: the played part is coloured; tap or drag to move. */
@Composable
private fun SeekWave(peaks: IntArray, progress: Float, enabled: Boolean, onDrag: (Float) -> Unit, onSeek: (Float) -> Unit) {
    val t = LocalSudo.current
    val drag by rememberUpdatedState(onDrag)
    val seek by rememberUpdatedState(onSeek)
    var at by remember { mutableFloatStateOf(0f) }
    androidx.compose.foundation.Canvas(
        Modifier.fillMaxWidth().height(56.dp).padding(vertical = 4.dp)
            .pointerInput(enabled) { if (enabled) detectTapGestures { seek((it.x / size.width).coerceIn(0f, 1f)) } }
            .pointerInput(enabled) {
                if (enabled) detectHorizontalDragGestures(
                    onDragStart = { at = (it.x / size.width).coerceIn(0f, 1f); drag(at) },
                    onDragEnd = { seek(at) }, onDragCancel = { seek(at) },
                ) { change, _ -> at = (change.position.x / size.width).coerceIn(0f, 1f); change.consume(); drag(at) }
            }
    ) {
        val step = 4.dp.toPx()
        val bars = (size.width / step).toInt().coerceAtLeast(1)
        val top = (peaks.maxOrNull() ?: 0).coerceAtLeast(1)
        for (i in 0 until bars) {
            val from = i * peaks.size / bars
            val to = maxOf(from + 1, (i + 1) * peaks.size / bars).coerceAtMost(peaks.size)
            var loud = 0
            for (k in from until to) if (peaks[k] > loud) loud = peaks[k]
            val h = maxOf(2.dp.toPx(), size.height * loud / top)
            val x = i * step + step / 2
            drawLine(
                if ((i + 0.5f) / bars <= progress) t.primary else t.text.copy(alpha = 0.28f),
                androidx.compose.ui.geometry.Offset(x, (size.height - h) / 2), androidx.compose.ui.geometry.Offset(x, (size.height + h) / 2),
                strokeWidth = step * 0.6f, cap = androidx.compose.ui.graphics.StrokeCap.Round,
            )
        }
    }
}

@Composable
internal fun RowScope.QuickAction(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    val t = LocalSudo.current
    val color = t.text.copy(alpha = if (enabled) 0.9f else 0.35f)
    Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable(enabled = enabled, onClick = onClick).padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = color)
        Text(label, color = color, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
