package com.sudosoc.sudoplay.ui

import com.sudosoc.sudoplay.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sudosoc.sudoplay.PlayerViewModel
import com.sudosoc.sudoplay.data.EqPresets
import com.sudosoc.sudoplay.data.FxScenes
import com.sudosoc.sudoplay.data.FxSection
import com.sudosoc.sudoplay.data.FxSections
import com.sudosoc.sudoplay.data.FxState
import com.sudosoc.sudoplay.playback.FxBus
import androidx.compose.ui.graphics.Color
import com.sudosoc.sudoplay.data.Biquad
import com.sudosoc.sudoplay.data.ParamPresets
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow

@Composable
private fun sliderColors(): SliderColors {
    val t = LocalSudo.current
    return SliderDefaults.colors(thumbColor = t.primary, activeTrackColor = t.primary, inactiveTrackColor = t.text.copy(alpha = 0.2f))
}

private val STUDIO_TABS = listOf("Scenes", "EQ", "Tone", "Space", "Dynamics", "Output")

/** Full-screen sound studio. The graph on top is always the live view; the tabs below hold every control, grouped by what they do. */
@Composable
fun EqStudio(vm: PlayerViewModel, onClose: () -> Unit) {
    val t = LocalSudo.current
    val fx = vm.fx
    var saving by remember { mutableStateOf(false) }
    var tab by rememberSaveable { mutableIntStateOf(1) }
    var sel by rememberSaveable { mutableIntStateOf(5) }
    BackHandler(onBack = onClose)

    SudoBackground(vm.current) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClose) { Icon(I.KeyboardArrowDown, null, tint = t.text, modifier = Modifier.size(30.dp)) }
                Column(Modifier.weight(1f)) {
                    Text("Sound studio", color = t.text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(if (fx.preset.isNotEmpty()) fx.preset else "Custom", color = t.text.copy(alpha = 0.6f), style = MaterialTheme.typography.labelMedium)
                }
                Switch(fx.enabled, { vm.toggleFx() }, colors = SwitchDefaults.colors(checkedTrackColor = t.primary, checkedThumbColor = t.onAccent))
                Spacer(Modifier.width(8.dp))
            }

            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AnalyzerPanel(vm, sel) { sel = it }

                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    STUDIO_TABS.forEachIndexed { i, n -> Pill(n, tab == i) { tab = i } }
                }

                when (tab) {
                    0 -> ScenesTab(vm) { saving = true }
                    1 -> EqTab(vm, sel) { sel = it }
                    2 -> ToneTab(vm)
                    3 -> SpaceTab(vm)
                    4 -> DynamicsTab(vm)
                    else -> OutputTab(vm)
                }
                Hint("Your sound stays exactly like this for every song until you change it.")
            }
        }
    }
    if (saving) NameDialog("Save scene", { saving = false }, confirm = "Save") { vm.saveScene(it); saving = false }
}

// ---------------------------------------------------------------------------------------------- sections
/** A section of the sound engine: its own switch, ready presets, the user's presets and a Save button, then the controls. */
@Composable
private fun SectionCard(
    vm: PlayerViewModel, section: FxSection, title: String, icon: ImageVector, hint: String? = null,
    builtIn: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit,
) {
    var saving by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<String?>(null) }
    val fx = vm.fx
    val mine = vm.sectionPresets[section].orEmpty()
    FxCard(title, icon, section.isOn(fx), { on -> vm.toggleSection(section, on) }, hint) {
        Label("Ready presets")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (builtIn != null) builtIn()
            else FxSections.builtIn(section).forEach { p ->
                val st = p.patch(fx)
                Pill(p.name, section.matches(fx, st)) { vm.applySection(section, st) }
            }
        }
        Label("My presets")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            mine.forEach { (n, st) -> Pill("★ $n", section.matches(fx, st), onLong = { menuFor = n }) { vm.applySection(section, st) } }
            Pill("+ Save current", false) { saving = true }
        }
        if (mine.isNotEmpty()) Hint("Long-press one of yours to update or delete it.")
        content()
    }
    if (saving) NameDialog("Save preset", { saving = false }, confirm = "Save") { vm.saveSectionPreset(section, it); saving = false }
    menuFor?.let { n ->
        SudoSheet({ menuFor = null }, title = n) { close ->
            SheetAction(I.Edit, "Update with current values") { vm.saveSectionPreset(section, n); close() }
            SheetAction(I.Delete, "Delete preset", danger = true) { vm.deleteSectionPreset(section, n); close() }
        }
    }
}

/** One slider that edits the sound live and switches its section on. */
@Composable
private fun SectionSlider(vm: PlayerViewModel, section: FxSection, label: String, shown: String, value: Int, range: ClosedFloatingPointRange<Float>, hint: String, set: (FxState, Int) -> FxState) {
    FxSlider(label, shown, value.toFloat(), range, hint, { v -> vm.fxEdit(false) { section.switch(set(it, v.toInt()), true) } }) { vm.fxSave() }
}

// ---------------------------------------------------------------------------------------------- tabs
@Composable
private fun ScenesTab(vm: PlayerViewModel, onSave: () -> Unit) {
    val fx = vm.fx
    var menuFor by remember { mutableStateOf<String?>(null) }
    FxCard("Scenes", I.Album, null, {}, "A scene sets the whole sound at once (every section). To change only one part, use the presets inside its own tab.") {
        Label("Ready scenes")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FxScenes.builtIn.forEach { sc -> Pill(sc.name, fx.preset == sc.name) { vm.applyScene(sc) } }
        }
        Label("My scenes")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            vm.userScenes.forEach { (n, st) -> Pill("★ $n", fx.preset == n, onLong = { menuFor = n }) { vm.applyUserScene(n, st) } }
            Pill("+ Save current", false, onClick = onSave)
        }
        if (vm.userScenes.isNotEmpty()) Hint("Long-press one of yours to update or delete it.")
    }
    menuFor?.let { n ->
        SudoSheet({ menuFor = null }, title = n) { close ->
            SheetAction(I.Edit, "Update with current values") { vm.saveScene(n); close() }
            SheetAction(I.Delete, "Delete scene", danger = true) { vm.deleteScene(n); close() }
        }
    }
    Pill("Reset everything", false) { vm.resetFx() }
    Hint("Turns off every effect and flattens the EQ. Your saved presets and scenes are kept.")
}

@Composable
private fun EqTab(vm: PlayerViewModel, sel: Int, onSel: (Int) -> Unit) {
    val fx = vm.fx
    var showBands by rememberSaveable { mutableStateOf(false) }
    SectionCard(vm, FxSection.Param, "Parametric EQ", I.Tune,
        "10 bands you can place anywhere. Drag a dot on the graph: sideways = frequency, up / down = boost or cut. Double-tap a dot to flatten it.",
        builtIn = { ParamPresets.all.forEach { p -> val st = p.apply(fx); Pill(p.name, FxSection.Param.matches(fx, st)) { vm.applySection(FxSection.Param, st) } } },
    ) {
        Pill(if (showBands) "Hide band controls" else "Edit bands", showBands) { showBands = !showBands }
        if (showBands) BandEditor(vm, sel, onSel)
        val boost = Biquad.peakBoostDb(fx)
        SubToggle("Auto headroom", fx.pAuto, "Lowers the volume by the biggest boost (now ${"%.1f".format(boost)} dB) so boosting never distorts. Turn off for max loudness.") { on -> vm.fxEdit { it.copy(pAuto = on) } }
        Pill("Flatten all bands", false) { vm.fxEdit { it.copy(pg = FxState.DEFAULT_PG, pt = FxState.DEFAULT_PT, pf = FxState.DEFAULT_PF, pq = FxState.DEFAULT_PQ, pe = FxState.DEFAULT_PE, preset = "") } }
    }
    SectionCard(vm, FxSection.Device, "Device graphic EQ", I.Tune,
        "The phone's own built-in equalizer, a few fixed bands. It runs together with the parametric EQ — keep one of them flat or off.",
        builtIn = {
            if (vm.eqBands == 0) Hint("This phone has no built-in equalizer.")
            else EqPresets.curves.keys.forEach { n ->
                Pill(n, fx.devOn && fx.levels == EqPresets.levels(n, vm.eqBands, vm.eqMax)) { vm.applyCurve(n) }
            }
        },
    ) { if (vm.eqBands > 0) Spectrum(vm) }
}

@Composable
private fun ToneTab(vm: PlayerViewModel) {
    val fx = vm.fx
    SectionCard(vm, FxSection.Preamp, "Preamp (headroom)", I.Tune, "Turns everything down before the effects. Lower it if loud songs sound crunchy.") {
        SectionSlider(vm, FxSection.Preamp, "Level", "${fx.preamp / 10f} dB", fx.preamp, -120f..0f, "0 dB leaves the volume as it is.") { s, v -> s.copy(preamp = v) }
    }
    SectionCard(vm, FxSection.Bass, "Bass boost", I.Tune, "Hardware bass enhancer. Adds weight to the low end.") {
        SectionSlider(vm, FxSection.Bass, "Strength", "${fx.bass / 10}%", fx.bass, 0f..1000f, "0% = no change.") { s, v -> s.copy(bass = v) }
    }
    SectionCard(vm, FxSection.Loud, "Loudness", I.Tune, "Makes quiet music sound fuller without touching the volume key.") {
        SectionSlider(vm, FxSection.Loud, "Boost", "${fx.loud / 10}%", fx.loud, 0f..1000f, "0% = no change.") { s, v -> s.copy(loud = v) }
    }
    FxCard("Pitch", I.Tune, null, {}) {
        val semi = vm.settings.pitchSemi.value
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(-4, -2, -1, 0, 1, 2, 4).forEach { v -> Pill(if (v == 0) "Original" else if (v > 0) "+$v" else "$v", semi == v) { vm.changePitch(v) } }
        }
        FxSlider("Key shift", (if (semi > 0) "+" else "") + "$semi semitones", semi.toFloat(), -6f..6f, "Raises or lowers the key without changing the speed.", { v -> vm.changePitch(v.toInt()) }) {}
    }
}

@Composable
private fun SpaceTab(vm: PlayerViewModel) {
    val fx = vm.fx
    SectionCard(vm, FxSection.Surround, "Virtual surround", I.Explore, "Widens the sound around you. Best on headphones. Not every phone supports it.") {
        SectionSlider(vm, FxSection.Surround, "Strength", "${fx.virt / 10}%", fx.virt, 0f..1000f, "How strong the surround effect is.") { s, v -> s.copy(virt = v) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Auto", "Headphones", "Speakers").forEachIndexed { i, n -> Pill(n, fx.virtMode == i) { vm.fxEdit { FxSection.Surround.switch(it.copy(virtMode = i), true) } } }
        }
        Hint("Auto picks the right mode for what is connected.")
    }
    SectionCard(vm, FxSection.Width, "Stereo width", I.Explore, "Makes the left and right channels wider or narrower.") {
        SectionSlider(vm, FxSection.Width, "Width", "${fx.width}%", fx.width, 0f..200f, "0% = mono, 100% = original, 200% = extra wide.") { s, v -> s.copy(width = v) }
    }
    SectionCard(vm, FxSection.Reverb, "Reverb", I.Album, "Adds the sense of a room around the music.") {
        SectionSlider(vm, FxSection.Reverb, "Room size", "${fx.room}%", fx.room, 0f..100f, "Bigger = longer tail.") { s, v -> s.copy(room = v) }
        SectionSlider(vm, FxSection.Reverb, "Damping", "${fx.damp}%", fx.damp, 0f..100f, "Higher = softer, darker echoes (like a carpeted room).") { s, v -> s.copy(damp = v) }
        SectionSlider(vm, FxSection.Reverb, "Mix", "${fx.reverbMix}%", fx.reverbMix, 0f..100f, "How much of the room you hear against the dry sound.") { s, v -> s.copy(reverbMix = v) }
    }
    SectionCard(vm, FxSection.Echo, "Echo", I.Repeat, "Repeats the sound after a short delay.") {
        SectionSlider(vm, FxSection.Echo, "Delay", "${fx.echoMs} ms", fx.echoMs, 40f..1000f, "Time between the sound and its repeat.") { s, v -> s.copy(echoMs = v) }
        SectionSlider(vm, FxSection.Echo, "Feedback", "${fx.echoFb}%", fx.echoFb, 0f..85f, "How many times it repeats before fading.") { s, v -> s.copy(echoFb = v) }
        SectionSlider(vm, FxSection.Echo, "Mix", "${fx.echoMix}%", fx.echoMix, 0f..100f, "Volume of the repeats.") { s, v -> s.copy(echoMix = v) }
    }
}

@Composable
private fun DynamicsTab(vm: PlayerViewModel) {
    val fx = vm.fx
    SectionCard(vm, FxSection.Comp, "Night mode", I.Tune, "A compressor: quiets explosions and lifts whispers, so you can listen low without missing words.") {
        SectionSlider(vm, FxSection.Comp, "Squash loud parts", "${fx.compAmt}%", fx.compAmt, 0f..100f, "Higher = flatter volume, less dynamic.") { s, v -> s.copy(compAmt = v) }
    }
    FxCard("Songs & loudness", I.Tune, null, {}) {
        val xf = vm.settings.crossfade.value
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0, 2, 4, 6, 8, 12).forEach { v -> Pill(if (v == 0) "Off" else "$v s", xf == v) { vm.settings.crossfade.set(v); vm.applyMisc() } }
        }
        FxSlider("Fade between songs", if (xf == 0) "Off" else "$xf s", xf.toFloat(), 0f..12f, "The end of a song keeps playing, fading out, while the next one fades in over it.", { v -> vm.settings.crossfade.set(v.toInt()) }) { vm.applyMisc() }
        SubToggle("Even out loudness (ReplayGain)", vm.settings.replayGain.value, "Brings every song to a similar volume, so you stop reaching for the volume key.") { on -> vm.settings.replayGain.set(on); vm.applyMisc() }
    }
    FxCard("Soft limiter", I.Tune, fx.limiter, { on -> vm.fxEdit { it.copy(limiter = on) } }, "Rounds off peaks that would otherwise crackle. Leave on unless you want the raw signal.") {}
}

@Composable
private fun OutputTab(vm: PlayerViewModel) {
    val fx = vm.fx
    SectionCard(vm, FxSection.Balance, "Balance & channels", I.Tune) {
        SectionSlider(vm, FxSection.Balance, "Balance", when { fx.balance < 0 -> "L ${-fx.balance}%"; fx.balance > 0 -> "R ${fx.balance}%"; else -> "Center" }, fx.balance, -100f..100f, "Shift the sound toward one ear. Useful if one side is weaker.") { s, v -> s.copy(balance = v) }
        SubToggle("Swap left / right", fx.swapCh, "Flips the two channels.") { on -> vm.fxEdit { FxSection.Balance.switch(it.copy(swapCh = on), true) } }
    }
    FxCard("One sound per output", I.Tune, vm.settings.deviceEq.value, { vm.settings.deviceEq.set(it) },
        "Off: one sound everywhere. On: the speaker and each headphones remember their own sound (now: ${vm.outputName}).") {}
}

// ---------------------------------------------------------------------------------------------- parametric graph
private val BAND_COLORS = List(FxState.BANDS) { Color.hsv((it * 34f) % 360f, 0.55f, 1f) }
private fun fPos(f: Double) = (ln(f / 20.0) / ln(1000.0)).coerceIn(0.0, 1.0)
private fun fAt(x: Double) = 20.0 * 1000.0.pow(x.coerceIn(0.0, 1.0))
private fun hzText(hz: Int) = if (hz >= 1000) "%.2f kHz".format(hz / 1000f).replace(".00", "") else "$hz Hz"

@Composable
private fun ParamGraph(vm: PlayerViewModel, sel: Int, range: Int, onSel: (Int) -> Unit) {
    val t = LocalSudo.current
    var frame by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { while (true) { withFrameNanos { frame = it } } }
    val shape = RoundedCornerShape(24.dp)
    var lastTapAt by remember { mutableLongStateOf(0L) }
    var lastTapBand by remember { mutableIntStateOf(-1) }

    Canvas(
        Modifier.fillMaxWidth().height(240.dp).sudoPanel(shape).pointerInput(range) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val pad = 16.dp.toPx(); val w = size.width - 2 * pad; val h = size.height.toFloat()
                val st0 = vm.fx
                fun yOf(i: Int, s: FxState) = if (Biquad.usesGain(s.pt[i])) h / 2 - (s.pg[i] / 10f) / range * (h / 2) else h / 2
                var best = -1; var bd = 52.dp.toPx()
                for (i in 0 until FxState.BANDS) {
                    val d = Offset(pad + (w * fPos(st0.pf[i].toDouble())).toFloat(), yOf(i, st0)).minus(down.position).getDistance()
                    if (d < bd) { bd = d; best = i }
                }
                if (best < 0) return@awaitEachGesture
                down.consume(); onSel(best)
                if (!vm.fx.enabled) vm.fxEdit(false) { it.copy(enabled = true) }
                var moved = false
                while (true) {
                    val ev = awaitPointerEvent()
                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                    if (!ch.pressed) break
                    if ((ch.position - down.position).getDistance() > 8.dp.toPx()) moved = true
                    if (moved) {
                        ch.consume()
                        val hz = fAt(((ch.position.x - pad) / w).toDouble()).toInt()
                        val g = (((h / 2 - ch.position.y) / (h / 2)) * range * 10f).toInt().coerceIn(-150, 150)
                        vm.fxEdit(false) { s -> s.band(best, f = hz, g = if (Biquad.usesGain(s.pt[best])) g else null, e = true) }
                    }
                }
                if (!moved) {
                    val now = android.os.SystemClock.elapsedRealtime()
                    if (lastTapBand == best && now - lastTapAt < 350) vm.fxEdit(false) { it.band(best, g = 0) }
                    lastTapBand = best; lastTapAt = now
                }
                vm.fxSave()
            }
        },
    ) {
        @Suppress("UNUSED_EXPRESSION") frame
        val st = vm.fx
        val pad = 16.dp.toPx(); val w = size.width - 2 * pad; val h = size.height
        val mid = h / 2
        fun xOf(f: Double) = pad + (w * fPos(f)).toFloat()
        // grid
        for (f in listOf(50.0, 100.0, 200.0, 500.0, 1000.0, 2000.0, 5000.0, 10000.0)) drawLine(t.text.copy(alpha = 0.08f), Offset(xOf(f), 0f), Offset(xOf(f), h), 1.dp.toPx())
        for (d in -range..range step (if (range <= 6) 3 else 6)) {
            val y = mid - d.toFloat() / range * mid
            drawLine(t.text.copy(alpha = if (d == 0) 0.28f else 0.08f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
        }
        // live spectrum behind the curve
        val fresh = android.os.SystemClock.elapsedRealtime() - FxBus.lastUpdate < 350
        val n = FxBus.BANDS
        for (b in 0 until n) {
            val f0 = 40.0 * (400.0).pow(b / n.toDouble()); val f1 = 40.0 * (400.0).pow((b + 1) / n.toDouble())
            val x0 = xOf(f0); val x1 = xOf(f1)
            val v = if (fresh) FxBus.levels[b] else 0f
            val bh = max(2.dp.toPx(), v * h * 0.8f)
            drawRoundRect(t.primary.copy(alpha = if (st.enabled) 0.22f else 0.1f), Offset(x0 + 1f, h - bh), Size(max(1f, x1 - x0 - 2f), bh), CornerRadius(3.dp.toPx()))
        }
        // combined response
        val path = Path(); val fill = Path()
        var x = 0f
        var first = true
        while (x <= w) {
            val db = Biquad.totalDb(st, fAt((x / w).toDouble())).toFloat().coerceIn(-range.toFloat(), range.toFloat())
            val y = mid - db / range * mid
            if (first) { path.moveTo(pad + x, y); fill.moveTo(pad + x, mid); fill.lineTo(pad + x, y); first = false } else { path.lineTo(pad + x, y); fill.lineTo(pad + x, y) }
            x += 3f
        }
        fill.lineTo(pad + w, mid); fill.close()
        val on = st.enabled && st.pOn
        drawPath(fill, Brush.verticalGradient(listOf(t.primary.copy(alpha = if (on) 0.30f else 0.10f), Color.Transparent), 0f, h))
        drawPath(path, t.text.copy(alpha = if (on) 0.95f else 0.4f), style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
        // nodes
        for (i in 0 until FxState.BANDS) {
            val act = Biquad.active(st.pt[i], st.pe[i], st.pg[i])
            val cx = xOf(st.pf[i].toDouble())
            val cy = if (Biquad.usesGain(st.pt[i])) (mid - (st.pg[i] / 10f) / range * mid).coerceIn(10f, h - 10f) else mid
            val col = BAND_COLORS[i]
            if (i == sel) { drawCircle(col.copy(alpha = 0.25f), 20.dp.toPx(), Offset(cx, cy)); drawCircle(col, 13.dp.toPx(), Offset(cx, cy), style = Stroke(2.dp.toPx())) }
            drawCircle(if (act || i == sel) col else col.copy(alpha = 0.35f), 7.dp.toPx(), Offset(cx, cy))
            drawCircle(Color.Black.copy(alpha = 0.55f), 2.5.dp.toPx(), Offset(cx, cy))
        }
        // labels
        val paint = android.graphics.Paint().apply { isAntiAlias = true; textSize = 10.sp.toPx(); color = android.graphics.Color.argb(150, (t.text.red * 255).toInt(), (t.text.green * 255).toInt(), (t.text.blue * 255).toInt()) }
        for ((f, lbl) in listOf(50.0 to "50", 100.0 to "100", 200.0 to "200", 500.0 to "500", 1000.0 to "1k", 2000.0 to "2k", 5000.0 to "5k", 10000.0 to "10k"))
            drawContext.canvas.nativeCanvas.drawText(lbl, xOf(f) + 3.dp.toPx(), h - 4.dp.toPx(), paint)
        for (d in listOf(range, 0, -range)) drawContext.canvas.nativeCanvas.drawText((if (d > 0) "+" else "") + "$d", 4.dp.toPx(), mid - d.toFloat() / range * mid + (if (d == range) 12.dp.toPx() else if (d == -range) -4.dp.toPx() else -4.dp.toPx()), paint)
    }
}

@Composable
private fun BandEditor(vm: PlayerViewModel, i: Int, onSel: (Int) -> Unit) {
    val t = LocalSudo.current
    val fx = vm.fx
    Label("Band ${i + 1} of ${FxState.BANDS}")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (b in 0 until FxState.BANDS) {
            val act = Biquad.active(fx.pt[b], fx.pe[b], fx.pg[b])
            Box(
                Modifier.size(38.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (b == i) BAND_COLORS[b] else BAND_COLORS[b].copy(alpha = if (act) 0.35f else 0.12f))
                    .clickable { onSel(b) },
                contentAlignment = Alignment.Center,
            ) { Text("${b + 1}", color = if (b == i) Color.Black.copy(alpha = 0.85f) else t.text, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
        }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Biquad.typeNames.forEachIndexed { k, n -> Pill(n, fx.pt[i] == k) { vm.fxEdit { it.band(i, t = k, e = true) } } }
    }
    Hint(when (fx.pt[i]) {
        Biquad.PEAK -> "Bell: lifts or cuts a region around the frequency."
        Biquad.LOW_SHELF -> "Low shelf: lifts or cuts everything below the frequency."
        Biquad.HIGH_SHELF -> "High shelf: lifts or cuts everything above the frequency."
        Biquad.HIGH_PASS -> "High-pass: removes everything below the frequency (rumble, wind)."
        Biquad.LOW_PASS -> "Low-pass: removes everything above the frequency (hiss, harshness)."
        else -> "Notch: a deep narrow cut — kills one annoying tone or hum."
    })
    SubToggle("Band on", fx.pe[i], "Switch this band off without losing its settings.") { on -> vm.fxEdit { it.band(i, e = on) } }
    val hz = fx.pf[i]
    FxSlider("Frequency", hzText(hz), Math.log10(hz.toDouble()).toFloat(), 1.301f..4.301f, "Where the band acts. Fine steps below move it by a twelfth of an octave.",
        { v -> vm.fxEdit(false) { it.band(i, f = Math.pow(10.0, v.toDouble()).toInt()) } }) { vm.fxSave() }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pill("◄ lower", false) { vm.fxEdit { it.band(i, f = (hz / 1.05946).toInt()) } }
        Pill("higher ►", false) { vm.fxEdit { it.band(i, f = (hz * 1.05946).toInt() + 1) } }
    }
    if (Biquad.usesGain(fx.pt[i])) {
        FxSlider("Gain", "%+.1f dB".format(fx.pg[i] / 10f), fx.pg[i].toFloat(), -150f..150f, "Boost (+) or cut (−) at this band.",
            { v -> vm.fxEdit(false) { it.band(i, g = v.toInt()) } }) { vm.fxSave() }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("−0.1 dB", false) { vm.fxEdit { it.band(i, g = fx.pg[i] - 1) } }
            Pill("+0.1 dB", false) { vm.fxEdit { it.band(i, g = fx.pg[i] + 1) } }
            Pill("0", false) { vm.fxEdit { it.band(i, g = 0) } }
        }
    }
    val q = fx.pq[i] / 10.0
    FxSlider("Width (Q)", "%.2f".format(q), Math.log10(q).toFloat(), -0.523f..1.301f, "Low Q = wide and gentle, high Q = narrow and surgical.",
        { v -> vm.fxEdit(false) { it.band(i, q = (Math.pow(10.0, v.toDouble()) * 10).toInt()) } }) { vm.fxSave() }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pill("wider", false) { vm.fxEdit { it.band(i, q = fx.pq[i] - 1) } }
        Pill("narrower", false) { vm.fxEdit { it.band(i, q = fx.pq[i] + 1) } }
    }
}

// ---------------------------------------------------------------------------------------------- analyzer views
@Composable
private fun AnalyzerPanel(vm: PlayerViewModel, sel: Int, onSel: (Int) -> Unit) {
    var mode by rememberSaveable { mutableIntStateOf(0) }
    var range by rememberSaveable { mutableIntStateOf(12) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("EQ + spectrum", "Spectrogram", "Scope").forEachIndexed { i, n -> Pill(n, mode == i) { mode = i } }
            if (mode == 0) listOf(6, 12, 18).forEach { r -> Pill("±$r dB", range == r) { range = r } }
        }
        when (mode) {
            0 -> ParamGraph(vm, sel, range, onSel)
            1 -> Spectrogram()
            else -> Scope()
        }
    }
}

// ---------------------------------------------------------------------------------------------- pieces
@Composable
private fun Label(text: String) {
    Text(text, color = LocalSudo.current.text.copy(alpha = 0.7f), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Pill(text: String, selected: Boolean, onLong: (() -> Unit)? = null, onClick: () -> Unit) {
    val t = LocalSudo.current
    val shape = RoundedCornerShape(50)
    Text(
        text, color = if (selected) t.onAccent else t.text, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, fontSize = 13.sp, maxLines = 1,
        modifier = Modifier
            .then(if (selected) Modifier.background(Brush.horizontalGradient(listOf(t.primary, t.secondary)), shape) else Modifier.sudoPanel(shape))
            .combinedClickable(onLongClick = onLong, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
private fun FxCard(title: String, icon: ImageVector, on: Boolean?, onToggle: (Boolean) -> Unit, hint: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val t = LocalSudo.current
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier.fillMaxWidth().sudoPanel(shape).then(if (on == true) Modifier.border(1.dp, t.primary.copy(alpha = 0.5f), shape) else Modifier).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = if (on == false) t.text.copy(alpha = 0.6f) else t.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(title, Modifier.weight(1f), color = t.text, fontWeight = FontWeight.Bold)
            if (on != null) Switch(on, onToggle, colors = SwitchDefaults.colors(checkedTrackColor = t.primary, checkedThumbColor = t.onAccent))
        }
        if (hint != null) Hint(hint)
        content()
    }
}

@Composable
private fun SubToggle(label: String, on: Boolean, hint: String? = null, onToggle: (Boolean) -> Unit) {
    val t = LocalSudo.current
    Row(Modifier.fillMaxWidth().clickable { onToggle(!on) }, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, color = t.text, fontWeight = FontWeight.SemiBold)
            if (hint != null) Hint(hint)
        }
        Switch(on, onToggle, colors = SwitchDefaults.colors(checkedTrackColor = t.primary, checkedThumbColor = t.onAccent))
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, color = LocalSudo.current.text.copy(alpha = 0.55f), fontSize = 11.5.sp, lineHeight = 15.sp)
}

@Composable
private fun FxSlider(label: String, shown: String, value: Float, range: ClosedFloatingPointRange<Float>, hint: String? = null, onChange: (Float) -> Unit, onDone: () -> Unit) {
    val t = LocalSudo.current
    Column {
        Row {
            Text(label, Modifier.weight(1f), color = t.text, style = MaterialTheme.typography.labelLarge)
            Text(shown, color = t.primary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        }
        Slider(value.coerceIn(range), onChange, valueRange = range, onValueChangeFinished = onDone, colors = sliderColors())
        if (hint != null) Hint(hint)
    }
}

/** Live spectrum of what is playing, with the EQ curve drawn on top; drag the curve to shape the sound. */
@Composable
private fun Spectrum(vm: PlayerViewModel) {
    val t = LocalSudo.current
    val fx = vm.fx
    var frame by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { while (true) { withFrameNanos { frame = it } } }
    val shape = RoundedCornerShape(24.dp)
    val bands = vm.eqBands
    val minMb = vm.eqMin
    val maxMb = vm.eqMax

    Column(Modifier.fillMaxWidth().sudoPanel(shape).padding(12.dp)) {
        Canvas(
            Modifier.fillMaxWidth().height(190.dp).pointerInput(bands, minMb, maxMb) {
                if (bands <= 0) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    fun apply(p: Offset) {
                        val pad = 14.dp.toPx()
                        val w = size.width - 2 * pad
                        val i = (((p.x - pad) / w) * (bands - 1)).let { Math.round(it) }.coerceIn(0, bands - 1)
                        val f = 1f - (p.y / size.height).coerceIn(0f, 1f)
                        vm.setEqLevel(i, (minMb + f * (maxMb - minMb)).toInt())
                        if (!vm.fx.enabled) vm.fxEdit(false) { it.copy(enabled = true) }
                    }
                    apply(down.position)
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        ch.consume()
                        apply(ch.position)
                        if (!ch.pressed) break
                    }
                    vm.fxSave()
                }
            },
        ) {
            @Suppress("UNUSED_EXPRESSION") frame
            val lv = FxBus.levels
            val n = FxBus.BANDS
            val gap = 3.dp.toPx(); val bw = (size.width - gap * (n - 1)) / n
            for (i in 0 until n) {
                val h = max(3.dp.toPx(), lv[i] * size.height * 0.95f)
                drawRoundRect(
                    Brush.verticalGradient(listOf(t.primary.copy(alpha = if (fx.enabled) 0.95f else 0.45f), t.secondary.copy(alpha = if (fx.enabled) 0.45f else 0.15f)), size.height - h, size.height),
                    Offset(i * (bw + gap), size.height - h), Size(bw, h), CornerRadius(bw / 2),
                )
            }
            // zero line
            val zeroY = size.height * (maxMb.toFloat() / max(1, maxMb - minMb))
            drawLine(t.text.copy(alpha = 0.2f), Offset(0f, zeroY), Offset(size.width, zeroY), 1.dp.toPx())
            if (bands > 0 && fx.levels.size == bands) {
                val pad = 14.dp.toPx(); val w = size.width - 2 * pad
                val pts = List(bands) { i -> Offset(pad + w * i / max(1, bands - 1), size.height * (1f - (fx.levels[i] - minMb).toFloat() / (maxMb - minMb))) }
                val path = Path().apply {
                    moveTo(pts[0].x, pts[0].y)
                    for (i in 1 until pts.size) {
                        val a = pts[i - 1]; val b = pts[i]; val mx = (a.x + b.x) / 2
                        cubicTo(mx, a.y, mx, b.y, b.x, b.y)
                    }
                }
                drawPath(path, t.text.copy(alpha = 0.95f), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
                pts.forEach { drawCircle(t.text, 7.dp.toPx(), it); drawCircle(t.primary, 4.5.dp.toPx(), it) }
            }
        }
        if (vm.eqFreqs.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            vm.eqFreqs.forEachIndexed { i, hz ->
                Text(
                    if (hz >= 1000) "${hz / 1000}k" else "$hz", Modifier.weight(1f), color = t.text.copy(alpha = 0.55f), fontSize = 11.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
    }
}


private const val SG_COLS = 96

/** Scrolling time-frequency heat map: new audio appears on the right and drifts left. Low frequencies at the bottom. */
@Composable
private fun Spectrogram() {
    val t = LocalSudo.current
    val hist = remember { Array(SG_COLS) { FloatArray(FxBus.BANDS) } }
    var head by remember { mutableIntStateOf(0) }
    var frame by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (now - last > 30_000_000L) {
                    last = now
                    val fresh = android.os.SystemClock.elapsedRealtime() - FxBus.lastUpdate < 350
                    val src = FxBus.levels
                    val col = hist[head]
                    for (i in col.indices) col[i] = if (fresh) src[i] else col[i] * 0.8f
                    head = (head + 1) % SG_COLS
                    frame = now
                }
            }
        }
    }
    val shape = RoundedCornerShape(24.dp)
    val cold = t.text.copy(alpha = 0.04f)
    Canvas(Modifier.fillMaxWidth().height(190.dp).sudoPanel(shape).padding(8.dp)) {
        @Suppress("UNUSED_EXPRESSION") frame
        val n = FxBus.BANDS
        val cw = size.width / SG_COLS
        val ch = size.height / n
        for (c in 0 until SG_COLS) {
            val col = hist[(head + c) % SG_COLS]
            for (b in 0 until n) {
                val v = col[b]
                if (v < 0.06f) continue
                val color = when {
                    v < 0.4f -> androidx.compose.ui.graphics.lerp(cold, t.secondary.copy(alpha = 0.8f), v / 0.4f)
                    v < 0.75f -> androidx.compose.ui.graphics.lerp(t.secondary.copy(alpha = 0.8f), t.primary, (v - 0.4f) / 0.35f)
                    else -> androidx.compose.ui.graphics.lerp(t.primary, androidx.compose.ui.graphics.Color.White, (v - 0.75f) / 0.25f)
                }
                drawRect(color, Offset(c * cw, size.height - (b + 1) * ch), Size(cw + 0.6f, ch + 0.6f))
            }
        }
    }
}

/** Oscilloscope of the audio leaving the sound engine. */
@Composable
private fun Scope() {
    val t = LocalSudo.current
    var frame by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { while (true) { withFrameNanos { frame = it } } }
    val shape = RoundedCornerShape(24.dp)
    Canvas(Modifier.fillMaxWidth().height(190.dp).sudoPanel(shape).padding(8.dp)) {
        @Suppress("UNUSED_EXPRESSION") frame
        val fresh = android.os.SystemClock.elapsedRealtime() - FxBus.lastUpdate < 350
        val s = FxBus.scope
        val mid = size.height / 2
        drawLine(t.text.copy(alpha = 0.15f), Offset(0f, mid), Offset(size.width, mid), 1.dp.toPx())
        val path = Path()
        for (i in s.indices) {
            val x = size.width * i / (s.size - 1)
            val y = mid - (if (fresh) s[i] else 0f).coerceIn(-1f, 1f) * mid * 0.95f
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, t.primary.copy(alpha = 0.25f), style = Stroke(9.dp.toPx(), cap = StrokeCap.Round))
        drawPath(path, t.primary, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
    }
}
