package com.sudosoc.sudoplay.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sudosoc.sudoplay.*
import com.sudosoc.sudoplay.PlayerViewModel
import com.sudosoc.sudoplay.data.Biquad
import com.sudosoc.sudoplay.data.FxState

/** Ten tall sliders, one per band, like a mixing desk. Drag up or down; double-tap puts a band back to zero. */
@Composable
internal fun EqFaders(vm: PlayerViewModel, sel: Int, range: Int, onSel: (Int) -> Unit) {
    val t = LocalSudo.current
    val fx = vm.fx
    var tapAt by remember { mutableLongStateOf(0L) }
    var tapBand by remember { mutableIntStateOf(-1) }
    // frequencies run left to right in every language
    androidx.compose.runtime.CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(Modifier.fillMaxWidth().height(240.dp).sudoPanel(RoundedCornerShape(24.dp)).padding(horizontal = 6.dp, vertical = 10.dp)) {
            for (i in 0 until FxState.BANDS) {
                val usable = Biquad.usesGain(fx.pt[i])
                val on = fx.enabled && fx.pOn && fx.pe[i] && usable
                val gain = if (usable) fx.pg[i] / 10f else 0f
                val hz = fx.pf[i]
                val name = if (hz >= 1000) "${(hz / 100) / 10f}".removeSuffix(".0") + "k" else "$hz"
                Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        if (!usable) "–" else if (kotlin.math.abs(gain) < 0.5f) "0" else "%+.0f".format(java.util.Locale.US, gain), fontSize = 10.sp, maxLines = 1,
                        color = if (i == sel) t.primary else t.text.copy(alpha = 0.7f), fontWeight = FontWeight.Bold,
                    )
                    Canvas(
                        Modifier.weight(1f).fillMaxWidth().padding(vertical = 4.dp)
                            .semantics {
                                contentDescription = "$name Hz"
                                progressBarRangeInfo = ProgressBarRangeInfo(gain, -range.toFloat()..range.toFloat())
                                if (usable) setProgress { v -> vm.fxEdit { it.band(i, g = (v * 10).toInt().coerceIn(-150, 150), e = true) }; true }
                            }
                            .pointerInput(i, range, usable) {
                                awaitEachGesture {
                                    val down = awaitFirstDown()
                                    down.consume(); onSel(i)
                                    if (!usable) return@awaitEachGesture
                                    val knob = 9.dp.toPx()
                                    var moved = false
                                    while (true) {
                                        val ch = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                        if (!ch.pressed) break
                                        if (kotlin.math.abs(ch.position.y - down.position.y) > viewConfiguration.touchSlop) moved = true
                                        if (moved) {
                                            ch.consume()
                                            val f = 1f - ((ch.position.y - knob) / (size.height - 2 * knob)).coerceIn(0f, 1f)
                                            val g = ((f * 2 - 1) * range * 10).toInt().coerceIn(-150, 150)
                                            vm.fxEdit(false) { it.band(i, g = g, e = true).copy(enabled = true, pOn = true) }
                                        }
                                    }
                                    if (!moved) {
                                        val now = android.os.SystemClock.elapsedRealtime()
                                        if (tapBand == i && now - tapAt < 350) vm.fxEdit(false) { it.band(i, g = 0) }
                                        tapBand = i; tapAt = now
                                    }
                                    vm.fxSave()
                                }
                            },
                    ) {
                        val x = size.width / 2
                        val knob = 9.dp.toPx()
                        val h = size.height - 2 * knob
                        val y = knob + h * (1f - (gain / range + 1f) / 2f).coerceIn(0f, 1f)
                        val mid = knob + h / 2
                        val th = 5.dp.toPx()
                        drawRoundRect(Color.Black.copy(alpha = if (t.dark) 0.35f else 0.10f), Offset(x - th / 2, knob), Size(th, h), CornerRadius(th / 2))
                        drawLine(t.text.copy(alpha = 0.25f), Offset(x - 7.dp.toPx(), mid), Offset(x + 7.dp.toPx(), mid), 1.dp.toPx())
                        val a = if (on) 1f else 0.35f
                        // light from the middle line to the knob
                        for (k in 3 downTo 1) drawLine(t.primary.copy(alpha = 0.10f * a), Offset(x, mid), Offset(x, y), th + k * 4.dp.toPx(), StrokeCap.Round)
                        drawLine(Brush.verticalGradient(listOf(t.primary.copy(alpha = a), t.secondary.copy(alpha = a)), minOf(y, mid), maxOf(y, mid) + 1f), Offset(x, mid), Offset(x, y), th, StrokeCap.Round)
                        if (i == sel) drawCircle(t.primary.copy(alpha = 0.28f), knob * 1.7f, Offset(x, y))
                        drawCircle(Color.Black.copy(alpha = 0.3f), knob, Offset(x, y + 2.dp.toPx()))
                        drawCircle(Brush.verticalGradient(listOf(Color.White, lerp(Color.White, t.primary, 0.3f)), y - knob, y + knob), knob * a.coerceAtLeast(0.75f), Offset(x, y))
                        drawCircle(t.primary.copy(alpha = a), 2.5.dp.toPx(), Offset(x, y))
                    }
                    Text(name, color = t.text.copy(alpha = 0.55f), fontSize = 9.5.sp, maxLines = 1)
                }
            }
        }
    }
}

/** The studio's parts as one bar of icons; the open one is lit. */
@Composable
internal fun StudioTabs(selected: Int, onPick: (Int) -> Unit) {
    val t = LocalSudo.current
    val items = listOf("Scenes" to I.Album, "EQ" to I.Equalizer, "Tone" to I.Tune, "Space" to I.Explore, "Dynamics" to I.Speed, "Output" to I.PhoneAndroid)
    Row(Modifier.fillMaxWidth().sudoPanel(RoundedCornerShape(22.dp)).padding(5.dp)) {
        items.forEachIndexed { i, (name, icon) ->
            val on = selected == i
            val tint = if (on) t.onAccent else t.text.copy(alpha = 0.7f)
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
                    .then(if (on) Modifier.background(Brush.verticalGradient(listOf(lerp(t.primary, Color.White, 0.12f), t.primary))) else Modifier)
                    .clickable { onPick(i) }.padding(vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(icon, null, tint = tint, modifier = Modifier.size(19.dp))
                Spacer(Modifier.height(2.dp))
                Text(name, color = tint, fontSize = 10.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        }
    }
}

/** A slider with a lit track and a round white knob. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GlowSlider(value: Float, onChange: (Float) -> Unit, range: ClosedFloatingPointRange<Float>, onDone: () -> Unit) {
    val t = LocalSudo.current
    Slider(
        value, onChange, valueRange = range, onValueChangeFinished = onDone,
        thumb = {
            Canvas(Modifier.size(24.dp)) {
                drawCircle(t.primary.copy(alpha = 0.3f), size.minDimension / 2)
                drawCircle(Color.White, size.minDimension * 0.33f)
                drawCircle(t.primary, size.minDimension * 0.11f)
            }
        },
        track = { state ->
            val f = ((state.value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
            val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
            Canvas(Modifier.fillMaxWidth().height(14.dp)) {
                val th = 6.dp.toPx(); val mid = size.height / 2; val w = size.width * f
                drawRoundRect(Color.Black.copy(alpha = if (t.dark) 0.35f else 0.10f), Offset(0f, mid - th / 2), Size(size.width, th), CornerRadius(th / 2))
                val x0 = if (rtl) size.width - w else 0f
                drawRoundRect(t.primary.copy(alpha = 0.22f), Offset(x0, mid - th), Size(w, th * 2), CornerRadius(th))
                drawRoundRect(Brush.horizontalGradient(if (rtl) listOf(t.primary, t.secondary) else listOf(t.secondary, t.primary)), Offset(x0, mid - th / 2), Size(w, th), CornerRadius(th / 2))
            }
        },
    )
}
