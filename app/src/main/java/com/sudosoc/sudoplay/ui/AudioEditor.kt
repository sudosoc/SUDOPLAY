@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.sudosoc.sudoplay.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.sudosoc.sudoplay.*
import com.sudosoc.sudoplay.data.AudioFiles
import com.sudosoc.sudoplay.data.EditSpec
import com.sudosoc.sudoplay.data.EditStyle
import com.sudosoc.sudoplay.data.EqPresets
import com.sudosoc.sudoplay.data.ExternalIds
import com.sudosoc.sudoplay.data.FxState
import com.sudosoc.sudoplay.data.Ringtones
import com.sudosoc.sudoplay.playback.AudioRender
import com.sudosoc.sudoplay.playback.FxParams
import com.sudosoc.sudoplay.playback.FxProcessor
import com.sudosoc.sudoplay.playback.VocalCutProcessor
import com.sudosoc.sudoplay.playback.WaveDetail
import com.sudosoc.sudoplay.playback.DenoiseProcessor
import com.sudosoc.sudoplay.playback.Denoiser
import kotlinx.coroutines.delay
import kotlin.math.log10
import kotlin.math.roundToInt

/** Minutes, seconds and tenths, for cutting precisely. */
fun fmtFine(ms: Long): String = "%d:%02d.%d".format(ms / 60_000, ms / 1000 % 60, ms % 1000 / 100)

/** A player of its own for listening to the edit with the same processing that will be written into the file. */
private fun previewPlayer(ctx: Context, params: FxParams, vocal: java.util.concurrent.atomic.AtomicBoolean, noise: java.util.concurrent.atomic.AtomicInteger): ExoPlayer {
    val renderers = object : DefaultRenderersFactory(ctx) {
        override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
            DefaultAudioSink.Builder(context).setAudioProcessors(arrayOf<AudioProcessor>(
                DenoiseProcessor { noise.get() }, VocalCutProcessor { vocal.get() }, FxProcessor(analyse = false, params = params).also { it.fixedGain = 1f },
            )).build()
    }
    return ExoPlayer.Builder(ctx, renderers)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
        .setHandleAudioBecomingNoisy(true).build()
        // a video opened here is only listened to
        .also { it.trackSelectionParameters = it.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true).build() }
}

private enum class Tool(val title: String) { Cut("Cut"), Styles("Styles"), Speed("Speed"), Volume("Volume"), Eq("EQ"), Effects("Effects") }

@Composable
private fun Tool.icon(): ImageVector = when (this) {
    Tool.Cut -> I.ContentCut; Tool.Styles -> I.AutoAwesome; Tool.Speed -> I.Speed
    Tool.Volume -> I.TrendingUp; Tool.Eq -> I.Equalizer; Tool.Effects -> I.Tune
}

@Composable
fun AudioEditor(vm: PlayerViewModel, edit: AudioEdit) {
    val t = LocalSudo.current
    val ctx = LocalContext.current
    val spec = edit.spec
    val params = remember(edit) { FxParams() }
    val vocal = remember(edit) { java.util.concurrent.atomic.AtomicBoolean(false) }
    val noise = remember(edit) { java.util.concurrent.atomic.AtomicInteger(0) }
    val player = remember(edit) { previewPlayer(ctx, params, vocal, noise) }
    var playing by remember { mutableStateOf(false) }
    var head by remember(edit) { mutableLongStateOf(spec.startMs) }        // position in the original song
    var loaded by remember(edit) { mutableStateOf<List<Pair<Long, Long>>>(emptyList()) }
    var tool by rememberSaveable { mutableStateOf(Tool.Cut) }
    var loop by rememberSaveable { mutableStateOf(false) }
    var original by remember { mutableStateOf(false) }          // listening to the untouched sound for comparison
    var saving by rememberSaveable { mutableStateOf(false) }
    var toning by rememberSaveable { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    val view = remember(edit) { WaveView(edit.durationMs) }

    LaunchedEffect(edit) { vm.readWaveform(edit) }
    // a step for undo is remembered once the finger rests
    LaunchedEffect(spec) { delay(600); edit.commit() }
    DisposableEffect(player) { onDispose { player.release() } }
    androidx.lifecycle.compose.LifecycleStartEffect(player) { onStopOrDispose { runCatching { player.pause() } } }

    val sound = if (original) spec.plainSound() else spec
    fun parts(): List<Pair<Long, Long>> = edit.spec.segments()

    /** Puts the play position at [ms] of the song, or at the next kept moment after it. */
    fun seekSource(ms: Long) {
        val i = loaded.indexOfFirst { ms < it.second }.let { if (it < 0) loaded.lastIndex else it }
        if (i >= 0) player.seekTo(i, (ms - loaded[i].first).coerceIn(0, loaded[i].second - loaded[i].first))
    }
    fun load(from: Long) {
        val list = parts()
        if (list.isEmpty()) { player.stop(); player.clearMediaItems(); loaded = list; return }
        player.setMediaItems(list.map { (a, b) ->
            MediaItem.Builder().setUri(edit.song.uri).setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder().setStartPositionMs(a).setEndPositionMs(b).build()
            ).build()
        })
        loaded = list
        seekSource(from)
        player.prepare()
    }
    fun playFrom(ms: Long?) {
        if (parts().isEmpty()) return
        val target = ms ?: head.takeIf { h -> parts().any { h >= it.first && h < it.second - 200 } } ?: parts().first().first
        if (loaded != parts() || player.playbackState == Player.STATE_IDLE) load(target) else seekSource(target)
        player.play()
    }
    fun togglePreview() {
        if (player.isPlaying) { player.pause(); return }
        playFrom(if (player.playbackState == Player.STATE_ENDED && loaded == parts()) parts().firstOrNull()?.first else null)
    }
    fun scrub(ms: Long) {
        head = ms
        if (loaded == parts() && loaded.any { ms >= it.first && ms < it.second }) seekSource(ms) else player.pause()
    }
    // everything follows the controls while it plays
    LaunchedEffect(sound.fx, sound.vocalCut, sound.denoise) { params.set(sound.fx); vocal.set(sound.vocalCut); noise.set(sound.denoise) }
    LaunchedEffect(sound.speed, sound.pitchSemi, sound.vinyl) { player.playbackParameters = PlaybackParameters(sound.speed, sound.pitchRatio()) }
    LaunchedEffect(loop) { player.repeatMode = if (loop) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF }
    // the cut moved: carry on from the new beginning
    LaunchedEffect(spec.startMs, spec.endMs, spec.cutOut) {
        delay(350)
        if (player.playWhenReady && player.playbackState != Player.STATE_ENDED && loaded != parts()) load(parts().firstOrNull()?.first ?: 0)
    }
    val current by rememberUpdatedState(sound)
    LaunchedEffect(player) {
        while (true) {
            val s = current
            playing = player.isPlaying
            val part = loaded.getOrNull(player.currentMediaItemIndex)
            var done = 0L
            if (part != null) {
                for (i in 0 until player.currentMediaItemIndex) done += loaded[i].second - loaded[i].first
                if (player.isPlaying || player.playbackState == Player.STATE_BUFFERING) { head = part.first + player.currentPosition; view.follow(head) }
                done += (head - part.first).coerceIn(0, part.second - part.first)
            }
            val level = if (s.normalize) edit.peakOfSelection(s).let { if (it > 0) AudioRender.normalizeGain(it) else 1f } else 1f
            params.outGain = s.gain() * level * s.fade((done / s.speed).toLong())
            delay(40)
        }
    }
    fun leave() { if (edit.spec != edit.initial) leaving = true else vm.closeEditor() }
    BackHandler { leave() }
    val nothingLeft = spec.segments().isEmpty()

    Column(Modifier.fillMaxSize().background(t.bgTop).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) {}.systemBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ leave() }) { Icon(I.Close, Tr.t("Close"), tint = t.text) }
            Column(Modifier.weight(1f)) {
                Text(if (edit.ringtone) "Make a tone" else "Audio editor", color = t.text, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1)
                Text(edit.song.title, color = t.text.copy(alpha = 0.6f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton({ edit.undo() }, enabled = edit.canUndo) { Icon(I.Undo, Tr.t("Undo"), tint = t.text.copy(alpha = if (edit.canUndo) 1f else 0.3f)) }
            IconButton({ edit.redo() }, enabled = edit.canRedo) { Icon(I.Redo, Tr.t("Redo"), tint = t.text.copy(alpha = if (edit.canRedo) 1f else 0.3f)) }
            Button(
                { player.pause(); if (edit.ringtone) toning = true else saving = true }, enabled = !nothingLeft,
                colors = ButtonDefaults.buttonColors(containerColor = t.primary, contentColor = t.onAccent), contentPadding = PaddingValues(horizontal = 16.dp),
            ) { Text(if (edit.ringtone) "Set" else "Save") }
            Spacer(Modifier.width(6.dp))
        }

        // time always runs left to right, in Arabic too
        Column(Modifier.padding(horizontal = 10.dp).fillMaxWidth().sudoPanel(RoundedCornerShape(22.dp)).padding(horizontal = 10.dp, vertical = 8.dp)) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                // shorter on small screens, so the tools below keep some room
                val tall = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp >= 720
                Waveform(edit, view, head, Modifier.fillMaxWidth().height(if (tall) 150.dp else 104.dp)) { scrub(it) }
                if (view.zoomed) WaveMap(edit, view, head, Modifier.padding(top = 6.dp).fillMaxWidth().height(24.dp))
                if (edit.peaksRead < 1f) LinearProgressIndicator(progress = { edit.peaksRead }, color = t.primary, modifier = Modifier.padding(top = 4.dp).fillMaxWidth().height(2.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(fmtFine(head), color = t.secondary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Spacer(Modifier.weight(1f))
                    val focus = if (head in view.start..view.start + view.length) head else view.start + view.length / 2
                    IconButton({ view.zoom(0.5f, focus) }, enabled = view.zoomed) { Icon(I.ZoomOut, Tr.t("Zoom out"), tint = t.text.copy(alpha = if (view.zoomed) 0.9f else 0.3f)) }
                    IconButton({ view.zoom(2f, focus) }) { Icon(I.ZoomIn, Tr.t("Zoom in"), tint = t.text) }
                    IconButton({ if (view.zoomed) view.showAll() else view.show(spec.startMs, spec.endMs) }) { Icon(I.FitScreen, Tr.t("Fit"), tint = t.text) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ loop = !loop }) { Icon(I.Repeat, Tr.t("Repeat"), tint = if (loop) t.primary else t.text.copy(alpha = 0.55f)) }
                    IconButton({ scrub((head - 5_000).coerceAtLeast(0)) }) { Icon(I.Replay5, Tr.t("Back 5 seconds"), tint = t.text) }
                    FilledIconButton({ togglePreview() }, colors = IconButtonDefaults.filledIconButtonColors(containerColor = t.primary, contentColor = t.onAccent), modifier = Modifier.size(54.dp)) {
                        Icon(if (playing) I.Pause else I.PlayArrow, Tr.t(if (playing) "Pause" else "Play"), modifier = Modifier.size(30.dp))
                    }
                    IconButton({ scrub((head + 5_000).coerceAtMost(edit.durationMs)) }) { Icon(I.Forward5, Tr.t("Forward 5 seconds"), tint = t.text) }
                    // hear how it ends: the last three seconds
                    IconButton({ parts().lastOrNull()?.let { playFrom(maxOf(it.first, it.second - 3_000)) } }) { Icon(I.KeyboardTab, Tr.t("Hear the ending"), tint = t.text) }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (nothingLeft) "Nothing is left to save" else "Selected ${fmtFine(spec.selectionMs)} • result ${fmtFine(spec.outputMs())}",
                color = if (nothingLeft) MaterialTheme.colorScheme.error else t.text.copy(alpha = 0.65f), fontSize = 12.sp, modifier = Modifier.weight(1f),
            )
            if (!spec.unchangedSound()) EditChip(if (original) "Hearing the original" else "Compare", original) { original = !original }
        }

        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            HintCard(vm.settings, Hints.EDITOR, "The original file stays untouched until you press Save. Play to hear every change first.", Modifier.layout { m, c ->
                // line up with the page, which already has side padding
                val p = m.measure(c.copy(minWidth = c.maxWidth + 32.dp.roundToPx(), maxWidth = c.maxWidth + 32.dp.roundToPx()))
                layout(c.maxWidth, p.height) { p.place(-16.dp.roundToPx(), 0) }
            })
            when (tool) {
                Tool.Cut -> CutPage(edit, head) { edit.commit() }
                Tool.Styles -> StylesPage(spec) { edit.commit(); edit.spec = it; edit.commit(); original = false }
                Tool.Speed -> SpeedPage(spec) { edit.spec = it }
                Tool.Volume -> VolumePage(edit) { edit.spec = it }
                Tool.Eq -> EqPage(spec.fx) { edit.spec = spec.copy(fx = it) }
                Tool.Effects -> {
                    Text("Noise removal", color = t.text, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        Denoiser.LEVELS.forEachIndexed { i, name -> EditChip(name, spec.denoise == i) { edit.spec = spec.copy(denoise = i) } }
                    }
                    if (spec.denoise > 0) Hint("For recordings and voice notes: lowers a steady fan, hiss or hum. On music it can eat soft notes.")
                    EditSwitch("Remove vocals (karaoke)", spec.vocalCut) { edit.spec = spec.copy(vocalCut = it) }
                    if (spec.vocalCut) Hint("Works on stereo songs where the singer is in the middle. How well it works differs from song to song.")
                    EditSwitch("Play backwards", spec.reverse) { edit.spec = spec.copy(reverse = it) }
                    if (spec.reverse) Hint("The preview plays forwards; the saved file is backwards.")
                    EffectsPage(spec.fx) { edit.spec = spec.copy(fx = it) }
                }
            }
        }

        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp).sudoPanel(RoundedCornerShape(22.dp)).padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceAround) {
            (if (edit.ringtone) listOf(Tool.Cut, Tool.Volume, Tool.Styles) else Tool.entries.toList()).forEach { item ->
                val on = tool == item
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(if (on) t.primary.copy(alpha = 0.18f) else androidx.compose.ui.graphics.Color.Transparent)
                        .clickable { tool = item; vm.haptics.tick() }.padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(item.icon(), null, tint = if (on) t.primary else t.text.copy(alpha = 0.65f))
                    Text(item.title, color = if (on) t.primary else t.text.copy(alpha = 0.65f), fontSize = 10.sp, maxLines = 1, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
    }

    edit.progress?.let { p ->
        AlertDialog(
            onDismissRequest = {}, title = { Text("Making the file…") },
            text = { Column { LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth()); Spacer(Modifier.height(8.dp)); Text("${(p * 100).toInt()}%") } },
            confirmButton = { TextButton({ vm.cancelRender() }) { Text("Cancel") } },
        )
    }
    if (saving) SaveDialog(vm, edit) { saving = false }
    if (toning) ToneDialog(vm, edit) { toning = false }
    if (leaving) AlertDialog(
        onDismissRequest = { leaving = false }, title = { Text("Leave without saving?") },
        confirmButton = { TextButton({ vm.closeEditor() }) { Text("Leave") } },
        dismissButton = { TextButton({ leaving = false }) { Text("Stay") } },
    )
}

@Composable
private fun CutPage(edit: AudioEdit, head: Long, commit: () -> Unit) {
    val spec = edit.spec
    val ctx = LocalContext.current
    if (!edit.ringtone) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        EditChip("Keep the selection", !spec.cutOut) { commit(); edit.spec = spec.copy(cutOut = false); commit() }
        EditChip("Remove the selection", spec.cutOut) { commit(); edit.spec = spec.copy(cutOut = true); commit() }
    }
    CutRow("Start", spec.startMs, { d -> edit.select(spec.startMs + d, spec.endMs) }) { edit.select(head, maxOf(spec.endMs, head + EditSpec.MIN_MS)) }
    CutRow("End", spec.endMs, { d -> edit.select(spec.startMs, spec.endMs + d) }) { edit.select(minOf(spec.startMs, head - EditSpec.MIN_MS), head) }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (edit.ringtone) listOf(15, 30, 45).forEach { sec -> EditChip("$sec s", spec.selectionMs == sec * 1000L) { edit.select(spec.startMs, spec.startMs + sec * 1000L); commit() } }
        else EditChip("Trim silence", false) {
            if (edit.peaksRead < 1f) toastText(ctx, "Still reading the song…")
            else {
                val r = WaveDetail.soundRange(edit.peaks, edit.durationMs)
                if (r == null) toastText(ctx, "No silence at the start or the end")
                else { commit(); edit.spec = edit.spec.copy(cutOut = false); edit.select(r.first, r.second); commit() }
            }
        }
        EditChip("Select the whole song", false) { commit(); edit.select(0, edit.durationMs); commit() }
    }
    Hint("Drag the two handles on the waveform, or play and press “Here” at the right moment. Pinch to zoom.")
}

@Composable
private fun StylesPage(spec: EditSpec, set: (EditSpec) -> Unit) {
    val t = LocalSudo.current
    EditStyle.entries.chunked(2).forEach { pair ->
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            pair.forEach { style ->
                val on = style.apply(spec) == spec
                val shape = RoundedCornerShape(18.dp)
                Column(
                    Modifier.weight(1f).fillMaxHeight().clip(shape).sudoPanel(shape).border(if (on) 2.dp else 0.dp, if (on) t.primary else androidx.compose.ui.graphics.Color.Transparent, shape)
                        .clickable { set(style.apply(spec)) }.padding(12.dp),
                ) {
                    Text(style.title, color = if (on) t.primary else t.text, fontWeight = FontWeight.Bold)
                    Text(style.about, color = t.text.copy(alpha = 0.6f), fontSize = 11.sp, lineHeight = 15.sp)
                }
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun SpeedPage(spec: EditSpec, set: (EditSpec) -> Unit) {
    EditSlider("Speed", "×%.2f".format(spec.speed), spec.speed, 0.5f..2f) { set(spec.copy(speed = (it * 20).roundToInt() / 20f)) }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0.75f, 0.85f, 1f, 1.15f, 1.25f, 1.5f).forEach { v -> EditChip("×$v".removeSuffix(".0"), spec.speed == v) { set(spec.copy(speed = v)) } }
        }
    }
    EditSwitch("Pitch follows speed", spec.vinyl) { set(spec.copy(vinyl = it)) }
    EditSlider("Pitch", (if (spec.pitchSemi > 0) "+" else "") + spec.pitchSemi, spec.pitchSemi.toFloat(), -12f..12f) { set(spec.copy(pitchSemi = it.roundToInt())) }
    TextButton({ set(spec.copy(speed = 1f, pitchSemi = 0, vinyl = false)) }) { Text("Reset") }
}

@Composable
private fun VolumePage(edit: AudioEdit, set: (EditSpec) -> Unit) {
    val spec = edit.spec
    EditSwitch("Make it as loud as possible without distortion", spec.normalize) { set(spec.copy(normalize = it)) }
    if (spec.normalize) {
        val peak = edit.peakOfSelection()
        Hint(if (peak > 0) "Level change: ${"%+.1f".format(20 * log10(AudioRender.normalizeGain(peak)))} dB" else "Still reading the song…")
    }
    EditSlider("Volume", "%+d dB".format(spec.volumeDb.roundToInt()), spec.volumeDb, -18f..12f) { set(spec.copy(volumeDb = it.roundToInt().toFloat())) }
    EditSlider("Fade in", "%.1f s".format(spec.fadeInMs / 1000f), spec.fadeInMs / 1000f, 0f..10f) { set(spec.copy(fadeInMs = (it * 2).roundToInt() * 500L)) }
    EditSlider("Fade out", "%.1f s".format(spec.fadeOutMs / 1000f), spec.fadeOutMs / 1000f, 0f..10f) { set(spec.copy(fadeOutMs = (it * 2).roundToInt() * 500L)) }
}

@Composable
private fun Hint(text: String) { Text(text, color = LocalSudo.current.text.copy(alpha = 0.6f), fontSize = 12.sp, lineHeight = 17.sp) }

@Composable
private fun EditChip(label: String, on: Boolean, onClick: () -> Unit) {
    val t = LocalSudo.current
    Text(
        label, color = if (on) t.onAccent else t.text, fontWeight = FontWeight.SemiBold, maxLines = 1, fontSize = 13.sp,
        modifier = Modifier.clip(RoundedCornerShape(50))
            .then(if (on) Modifier.background(t.primary) else Modifier.border(1.dp, t.text.copy(alpha = 0.3f), RoundedCornerShape(50)))
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
private fun CutRow(label: String, ms: Long, nudge: (Long) -> Unit, here: () -> Unit) {
    val t = LocalSudo.current
    Column {
        Text("$label  ${fmtFine(ms)}", color = t.text, fontWeight = FontWeight.SemiBold)
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(-1000L to "−1s", -100L to "−0.1", 100L to "+0.1", 1000L to "+1s").forEach { (d, n) -> EditChip(n, false) { nudge(d) } }
                EditChip("Here", false, here)
            }
        }
    }
}

@Composable
private fun EditSlider(label: String, value: String, v: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    val t = LocalSudo.current
    Column {
        Row { Text(label, color = t.text, modifier = Modifier.weight(1f)); Text(value, color = t.primary, fontWeight = FontWeight.Bold) }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Slider(v, onChange, valueRange = range, colors = SliderDefaults.colors(thumbColor = t.primary, activeTrackColor = t.primary))
        }
    }
}

@Composable
private fun EditSwitch(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    val t = LocalSudo.current
    Row(Modifier.fillMaxWidth().clickable { onChange(!on) }, verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = t.text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Switch(on, onChange)
    }
}

/** The editor's ten-band equaliser curve for one of the app's presets. */
fun editorPreset(fx: FxState, name: String): FxState {
    val gains = EqPresets.levels(name, FxState.BANDS, 120)
    return fx.copy(pg = gains, pf = FxState.DEFAULT_PF, pq = FxState.DEFAULT_PQ, pt = FxState.DEFAULT_PT, pe = FxState.DEFAULT_PE, pOn = gains.any { it != 0 }, preset = name)
}

@Composable
private fun EqPage(fx: FxState, set: (FxState) -> Unit) {
    val t = LocalSudo.current
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        EqPresets.curves.keys.forEach { n -> EditChip(n, fx.preset == n || (fx.preset == "" && !fx.pOn && n == "Flat")) { set(editorPreset(fx, n)) } }
    }
    for (i in 0 until FxState.BANDS) {
        val f = fx.pf[i]
        val label = if (f >= 1000) "${f / 1000} kHz" else "$f Hz"
        EditSlider(label, "%+.1f dB".format(fx.pg[i] / 10f), fx.pg[i] / 10f, -12f..12f) { v ->
            val g = (v * 2).roundToInt() * 5
            val gains = fx.pg.toMutableList().also { it[i] = g }
            set(fx.copy(pg = gains, pOn = gains.any { it != 0 }, preset = ""))
        }
    }
    Text("The level is lowered automatically by the biggest boost, so the result does not distort.", color = t.text.copy(alpha = 0.6f), fontSize = 12.sp)
}

@Composable
private fun EffectsPage(fx: FxState, set: (FxState) -> Unit) {
    EditSwitch("Reverb", fx.reverbOn) { set(fx.copy(reverbOn = it)) }
    if (fx.reverbOn) {
        EditSlider("Room size", "${fx.room}%", fx.room.toFloat(), 0f..100f) { set(fx.copy(room = it.roundToInt())) }
        EditSlider("Amount", "${fx.reverbMix}%", fx.reverbMix.toFloat(), 0f..100f) { set(fx.copy(reverbMix = it.roundToInt())) }
    }
    EditSwitch("Echo", fx.echoOn) { set(fx.copy(echoOn = it)) }
    if (fx.echoOn) {
        EditSlider("Delay", "${fx.echoMs} ms", fx.echoMs.toFloat(), 50f..900f) { set(fx.copy(echoMs = it.roundToInt() / 10 * 10)) }
        EditSlider("Repeats", "${fx.echoFb}%", fx.echoFb.toFloat(), 0f..80f) { set(fx.copy(echoFb = it.roundToInt())) }
        EditSlider("Amount", "${fx.echoMix}%", fx.echoMix.toFloat(), 0f..100f) { set(fx.copy(echoMix = it.roundToInt())) }
    }
    EditSwitch("Stereo width", fx.widthOn) { set(fx.copy(widthOn = it)) }
    if (fx.widthOn) EditSlider("Width", "${fx.width}%", fx.width.toFloat(), 0f..200f) { set(fx.copy(width = it.roundToInt())) }
    EditSwitch("Even out loud and quiet", fx.compOn) { set(fx.copy(compOn = it)) }
    if (fx.compOn) EditSlider("Strength", "${fx.compAmt}%", fx.compAmt.toFloat(), 0f..100f) { set(fx.copy(compAmt = it.roundToInt())) }
    EditSlider("Balance", if (fx.balance == 0) "Centre" else if (fx.balance < 0) "L ${-fx.balance}%" else "R ${fx.balance}%", fx.balance.toFloat(), -100f..100f) { set(fx.copy(balance = it.roundToInt() / 5 * 5, balOn = true)) }
    TextButton({ set(fx.copy(reverbOn = false, echoOn = false, widthOn = false, compOn = false, balance = 0, swapCh = false)) }) { Text("Reset effects") }
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, onClick)
        Text(label)
    }
}

/** About how big the finished file will be. */
fun estimatedBytes(outputMs: Long, wav: Boolean, kbps: Int): Long = if (wav) outputMs * 1764 / 10 else outputMs * kbps / 8

@Composable
private fun SaveDialog(vm: PlayerViewModel, edit: AudioEdit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val suffix = if (Tr.ar) "معدّلة" else "edited"
    // a file from another app is not ours to replace
    val canReplace = !ExternalIds.matches(edit.song.id)
    var name by rememberSaveable { mutableStateOf("${edit.song.title} ($suffix)") }
    var replace by rememberSaveable { mutableStateOf(false) }
    var wav by rememberSaveable { mutableStateOf(false) }
    var kbps by rememberSaveable { mutableIntStateOf(256) }
    AlertDialog(
        onDismissRequest = onDone, title = { Text("Save") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (canReplace) {
                    Choice("Save as a new copy", !replace) { replace = false }
                    Choice("Replace the original", replace) { replace = true }
                }
                if (replace) Text("The original file is deleted after the new one is ready. This cannot be undone.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                else OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }, modifier = Modifier.fillMaxWidth())
                if (AudioFiles.musicFolder(edit.song.folder) != edit.song.folder.trim('/'))
                    Text("The new file is saved in Music/SUDOPLAY.", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                Text("File type", fontWeight = FontWeight.Bold)
                Choice("M4A — small, plays everywhere", !wav) { wav = false }
                Choice("WAV — no quality loss, large file", wav) { wav = true }
                if (!wav) {
                    Text("Quality (kbps)", fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 4.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(128, 192, 256, 320).forEach { q -> FilterChip(kbps == q, { kbps = q }, { Text("$q") }) }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("About ${"%.1f".format(java.util.Locale.US, estimatedBytes(edit.spec.outputMs(), wav, kbps) / 1_048_576.0)} MB", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton({
                onDone()
                vm.saveEdit(name, wav, kbps, replace && canReplace) { toastText(ctx, it, true) }
            }, enabled = replace || name.isNotBlank()) { Text("Save") }
        },
        dismissButton = { TextButton(onDone) { Text("Cancel") } },
    )
}

@Composable
private fun ToneDialog(vm: PlayerViewModel, edit: AudioEdit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val slots = remember { Ringtones.simSlots(ctx) }
    var name by rememberSaveable { mutableStateOf(edit.song.title) }
    var type by rememberSaveable { mutableStateOf(Ringtones.Type.Ringtone) }
    var sim by rememberSaveable { mutableIntStateOf(-1) }          // -1 = all lines
    var openPhoneSettings by rememberSaveable { mutableStateOf<String?>(null) }
    val perSim = type == Ringtones.Type.Ringtone && slots >= 2 && sim >= 0
    val direct = perSim && android.os.Build.VERSION.SDK_INT >= Ringtones.PER_SIM_API

    fun apply() {
        val wantType = type
        val wantSim = if (perSim) sim else -1
        vm.makeTone(name) { file, error ->
            if (file == null) { toastText(ctx, error ?: "Could not make the file", true); return@makeTone }
            val saved = file.name.substringBeforeLast('.')
            if (wantSim < 0) {
                if (Ringtones.setDefault(ctx, wantType, file.uri)) { toastText(ctx, "Tone set", true); vm.closeEditor() }
                else openPhoneSettings = saved
            } else {
                val line = if (android.os.Build.VERSION.SDK_INT >= Ringtones.PER_SIM_API) Ringtones.lines(ctx).getOrNull(wantSim) else null
                if (line != null && Ringtones.setForLine(ctx, file.uri, line)) { toastText(ctx, "Tone set", true); vm.closeEditor() }
                else openPhoneSettings = saved
            }
        }
    }
    // Android 8 / 9 keep the file permission separately; Android 17 needs the phone permission to list the lines
    val phonePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { apply() }
    fun afterWritePermission() { if (direct) phonePermission.launch(android.Manifest.permission.READ_PHONE_STATE) else apply() }
    val writeSettings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (Ringtones.canWrite(ctx)) afterWritePermission() else toastText(ctx, "Without that permission the tone cannot be set", true)
    }
    var explain by rememberSaveable { mutableStateOf(false) }

    val fallback = openPhoneSettings
    if (fallback != null) AlertDialog(
        onDismissRequest = { openPhoneSettings = null; onDone() }, title = { Text("One step left") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("The tone is saved in your ringtones under this name:")
                Text(fallback, fontWeight = FontWeight.Bold)
                Text("Open the phone's sound settings, choose the ringtone of the SIM you want, and pick it from the list.")
            }
        },
        confirmButton = { TextButton({ runCatching { ctx.startActivity(Ringtones.soundSettingsIntent()) }; openPhoneSettings = null; onDone(); vm.closeEditor() }) { Text("Open sound settings") } },
        dismissButton = { TextButton({ openPhoneSettings = null; onDone() }) { Text("Close") } },
    ) else if (explain) AlertDialog(
        onDismissRequest = { explain = false }, title = { Text("Allow changing the ringtone") },
        text = { Text("Android shows a screen for this: switch on “Allow modifying system settings” for SUDOPLAY, then come back.") },
        confirmButton = { TextButton({ explain = false; runCatching { writeSettings.launch(Ringtones.writeSettingsIntent(ctx)) } }) { Text("Continue") } },
        dismissButton = { TextButton({ explain = false }) { Text("Cancel") } },
    ) else AlertDialog(
        onDismissRequest = onDone, title = { Text("Set as tone") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Choice("Phone ringtone", type == Ringtones.Type.Ringtone) { type = Ringtones.Type.Ringtone }
                Choice("Notification sound", type == Ringtones.Type.Notification) { type = Ringtones.Type.Notification }
                Choice("Alarm sound", type == Ringtones.Type.Alarm) { type = Ringtones.Type.Alarm }
                if (type == Ringtones.Type.Ringtone && slots >= 2) {
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    Text("Which line?", fontWeight = FontWeight.Bold)
                    Choice("Both lines (phone default)", sim < 0) { sim = -1 }
                    for (i in 0 until slots) Choice("SIM ${i + 1}", sim == i) { sim = i }
                    Text(
                        if (sim < 0) "Some phones apply the default to SIM 1 only; if so, pick the SIM here instead."
                        else if (android.os.Build.VERSION.SDK_INT >= Ringtones.PER_SIM_API) "SUDOPLAY sets it for this line directly."
                        else "This Android version does not let apps change one SIM's ringtone: the tone is saved, then you pick it in the phone's settings.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton({
                // only saving for a manual choice needs no permission
                if (perSim && !direct) apply() else if (!Ringtones.canWrite(ctx)) explain = true else afterWritePermission()
            }, enabled = name.isNotBlank() && edit.progress == null) { Text("Set") }
        },
        dismissButton = { TextButton(onDone) { Text("Cancel") } },
    )
}
