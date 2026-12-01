package com.sudosoc.sudoplay.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** What sits at the top of the player, between the close button and the others. The choice is kept in settings. */
object NowHeaders {
    const val DEFAULT = "bars"
    /** id → name. Drawings first, then the ones with words, then nothing at all. */
    val all = listOf(
        "bars" to "Equalizer", "mirror" to "Mirrored bars", "wave" to "Flowing wave", "ribbons" to "Two ribbons", "heartbeat" to "Heartbeat",
        "dots" to "Bouncing dots", "orbit" to "Little orbit", "rings" to "Sound rings", "reels" to "Cassette reels", "notes" to "Floating notes",
        "stars" to "Twinkling stars", "grip" to "Slim handle",
        "disc" to "Record and artist", "song" to "Song and artist", "marquee" to "Moving song name", "onair" to "On air sign",
        "count" to "Place in the queue", "next" to "Up next", "left" to "Time left", "percent" to "How far in",
        "clock" to "Clock", "brand" to "Logo and name", "text" to "Classic words", "off" to "Nothing",
    )
    fun name(id: String) = all.firstOrNull { it.first == id }?.second ?: all.first().second
}

class HeaderInfo(
    val title: String, val artist: String, val position: Long, val duration: Long, val playing: Boolean,
    val index: Int = 0, val count: Int = 0, val next: String = "",
)

private fun wave(ph: Float, turns: Int, shift: Float = 0f) = sin(2f * PI.toFloat() * (ph * turns + shift))

@Composable
private fun phase(run: Boolean): Float {
    if (!run) return 0.17f
    val tr = rememberInfiniteTransition(label = "header")
    val v by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(3600, easing = LinearEasing), RepeatMode.Restart), label = "ph")
    return v
}

@Composable
fun NowHeader(id: String, info: HeaderInfo, animated: Boolean, modifier: Modifier = Modifier) {
    val t = LocalSudo.current
    Box(modifier.height(44.dp), contentAlignment = Alignment.Center) {
        when (id) {
            "off" -> {}
            "text" -> Line("Now playing", t.text.copy(alpha = 0.8f), 16)
            "song" -> Two(info.title, artistLabel(info.artist))
            "disc" -> Row(verticalAlignment = Alignment.CenterVertically) {
                val ph = phase(animated && info.playing)
                Canvas(Modifier.size(32.dp)) {
                    val r = size.minDimension / 2
                    drawCircle(Color(0xFF0E0E14), r); drawCircle(Color.White.copy(alpha = 0.16f), r * 0.76f, style = Stroke(1f))
                    drawCircle(t.primary, r * 0.40f)
                    val a = ph * 2f * PI.toFloat() * 2f
                    drawCircle(t.onAccent, r * 0.09f, center + Offset(cos(a), sin(a)) * (r * 0.24f))
                    drawArc(Color.White.copy(alpha = 0.35f), ph * 720f, 50f, false, Offset(r * 0.12f, r * 0.12f), Size(r * 1.76f, r * 1.76f), style = Stroke(r * 0.08f, cap = StrokeCap.Round))
                }
                Spacer(Modifier.width(8.dp))
                Line(artistLabel(info.artist), t.text.copy(alpha = 0.85f), 14, Modifier.weight(1f, fill = false))
            }
            "marquee" -> {
                @OptIn(ExperimentalFoundationApi::class)
                val m = if (animated && info.playing) Modifier.basicMarquee(iterations = Int.MAX_VALUE) else Modifier
                Text("${info.title}   •   ${artistLabel(info.artist)}", m.fillMaxWidth(), color = t.text.copy(alpha = 0.85f), fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
            }
            "onair" -> {
                val ph = phase(animated && info.playing)
                val on = info.playing
                val red = Color(0xFFFF3B5C)
                Row(
                    Modifier.clip(RoundedCornerShape(10.dp)).background(if (on) red.copy(alpha = 0.18f) else t.text.copy(alpha = 0.08f))
                        .border(1.5.dp, if (on) red.copy(alpha = 0.65f + 0.35f * wave(ph, 3)) else t.text.copy(alpha = 0.3f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Canvas(Modifier.size(8.dp)) { drawCircle(if (on) red else t.text.copy(alpha = 0.4f)) }
                    Spacer(Modifier.width(7.dp))
                    Line(if (on) "On air" else "Paused", if (on) t.text else t.text.copy(alpha = 0.6f), 13)
                }
            }
            "count" -> if (info.count > 0) Chip("${info.index + 1} / ${info.count}") else Chip("1 / 1")
            "next" -> Two(info.next.ifBlank { Tr.t("End of the queue") }, Tr.t("Up next"), swap = true)
            "left" -> Chip("−" + fmt((info.duration - info.position).coerceAtLeast(0L)))
            "percent" -> Row(verticalAlignment = Alignment.CenterVertically) {
                val p = if (info.duration > 0) (info.position.toFloat() / info.duration).coerceIn(0f, 1f) else 0f
                Canvas(Modifier.size(26.dp)) {
                    val w = 3.5.dp.toPx()
                    drawCircle(t.text.copy(alpha = 0.18f), size.minDimension / 2 - w / 2, style = Stroke(w))
                    drawArc(t.primary, -90f, 360f * p, false, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round))
                }
                Spacer(Modifier.width(8.dp))
                Line("${(p * 100).toInt()}%", t.text, 15)
            }
            "clock" -> {
                val ctx = LocalContext.current
                val minute = System.currentTimeMillis() / 60_000
                // the position moves on while playing, so the clock is looked at again every second
                val now = remember(minute, info.position / 1000) { android.text.format.DateFormat.getTimeFormat(ctx).format(java.util.Date()) }
                Line(now, t.text, 18)
            }
            "brand" -> Row(verticalAlignment = Alignment.CenterVertically) {
                val ctx = LocalContext.current
                val logo = remember { Logos.chosen(ctx) }
                LogoImage(logo, 28.dp)
                Spacer(Modifier.width(8.dp))
                Wordmark("SUDO", "PLAY", 16.sp, t.text)
            }
            else -> {
                val ph = phase(animated && info.playing)
                val calm = if (info.playing) 1f else 0.25f
                Canvas(Modifier.width(112.dp).height(30.dp).clipToBounds()) { drawHeader(id, ph, calm, t.primary, t.secondary, t.text) }
            }
        }
    }
}

@Composable
private fun Line(text: String, color: Color, size: Int, modifier: Modifier = Modifier) =
    Text(text, modifier, color = color, fontSize = size.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)

@Composable
private fun Two(top: String, bottom: String, swap: Boolean = false) {
    val t = LocalSudo.current
    val strong: @Composable () -> Unit = { Text(top, color = t.text, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) }
    val weak: @Composable () -> Unit = { Text(bottom, color = t.text.copy(alpha = 0.6f), fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) }
    Column { if (swap) { weak(); strong() } else { strong(); weak() } }
}

@Composable
private fun Chip(text: String) {
    val t = LocalSudo.current
    Box(Modifier.clip(RoundedCornerShape(50)).background(t.text.copy(alpha = 0.10f)).padding(horizontal = 14.dp, vertical = 5.dp)) { Line(text, t.text, 14) }
}

/** The wordless designs. [ph] runs from 0 to 1 and joins up with itself; [calm] shrinks the movement while paused. */
private fun DrawScope.drawHeader(id: String, ph: Float, calm: Float, a: Color, b: Color, ink: Color) {
    val w = size.width; val h = size.height; val mid = h / 2
    fun mix(f: Float) = androidx.compose.ui.graphics.lerp(a, b, f.coerceIn(0f, 1f))
    when (id) {
        "bars", "mirror" -> {
            val n = if (id == "bars") 7 else 17
            val span = if (id == "bars") w * 0.50f else w
            val step = span / n; val bar = step * 0.58f; val left = (w - span) / 2
            for (i in 0 until n) {
                val v = (0.5f + 0.30f * wave(ph, 3 + i % 3, i * 0.17f) + 0.20f * wave(ph, 7, i * 0.41f)).coerceIn(0.05f, 1f)
                val fall = if (id == "mirror") 1f - abs(i - (n - 1) / 2f) / n else 1f
                val tall = (h * 0.16f + h * 0.84f * v * calm) * fall
                val top = if (id == "bars") h - tall else mid - tall / 2
                drawRoundRect(mix(i / (n - 1f)), Offset(left + i * step + (step - bar) / 2, top), Size(bar, tall), CornerRadius(bar / 2))
            }
        }
        "wave", "ribbons" -> {
            val lines = if (id == "wave") 1 else 2
            for (k in 0 until lines) {
                val p = Path()
                for (i in 0..48) {
                    val x = i / 48f
                    val env = sin(PI.toFloat() * x)
                    val y = mid + h * 0.40f * calm * env * wave(ph, 2, x * (1.6f + k * 0.5f) + k * 0.3f)
                    if (i == 0) p.moveTo(0f, y) else p.lineTo(x * w, y)
                }
                drawPath(p, if (k == 0) a else b.copy(alpha = 0.85f), style = Stroke(h * (if (id == "wave") 0.13f else 0.09f), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        "heartbeat" -> {
            val shape = floatArrayOf(0f, 0f, 0.30f, 0f, 0.37f, -0.20f, 0.43f, 0.28f, 0.50f, -0.92f, 0.57f, 0.62f, 0.63f, 0f, 0.74f, -0.24f, 0.82f, 0f, 1f, 0f)
            val p = Path()
            for (i in shape.indices step 2) { val x = shape[i] * w; val y = mid + shape[i + 1] * mid * 0.92f * (0.35f + 0.65f * calm); if (i == 0) p.moveTo(x, y) else p.lineTo(x, y) }
            val s = Stroke(h * 0.08f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawPath(p, a.copy(alpha = 0.28f), style = s)
            val head = ((ph * 2f) % 1f) * 1.35f
            clipRect(left = (head - 0.35f) * w, right = head * w) { drawPath(p, b, style = s) }
        }
        "dots" -> for (i in 0 until 5) {
            val up = abs(wave(ph, 2, i * 0.11f)) * calm
            drawCircle(mix(i / 4f), h * 0.11f, Offset(w * (0.22f + i * 0.14f), h * 0.80f - h * 0.58f * up))
        }
        "orbit" -> {
            val c = Offset(w / 2, mid)
            drawOval(ink.copy(alpha = 0.20f), Offset(w / 2 - h * 1.15f, mid - h * 0.36f), Size(h * 2.3f, h * 0.72f), style = Stroke(h * 0.035f))
            drawCircle(a, h * 0.24f, c)
            for (k in 0..1) {
                val t = 2f * PI.toFloat() * (ph * (k + 1) + k * 0.5f)
                drawCircle(if (k == 0) b else ink, h * (0.12f - k * 0.04f), c + Offset(cos(t) * h * 1.15f, sin(t) * h * 0.36f))
            }
        }
        "rings" -> {
            val c = Offset(w / 2, mid)
            for (k in 0 until 3) {
                val f = (ph * 2f + k / 3f) % 1f
                val r = h * 0.18f + h * 0.34f * f
                for (start in listOf(-40f, 140f)) drawArc(mix(f).copy(alpha = (1f - f) * (0.35f + 0.65f * calm)), start, 80f, false, c - Offset(r, r), Size(r * 2, r * 2), style = Stroke(h * 0.09f, cap = StrokeCap.Round))
            }
            drawCircle(a, h * 0.17f, c)
        }
        "reels" -> {
            drawRoundRect(ink.copy(alpha = 0.10f), Offset(w * 0.16f, 0f), Size(w * 0.68f, h), CornerRadius(h * 0.22f))
            drawLine(ink.copy(alpha = 0.45f), Offset(w * 0.32f, h * 0.82f), Offset(w * 0.68f, h * 0.82f), h * 0.05f)
            for ((x, col) in listOf(w * 0.32f to a, w * 0.68f to b)) {
                val c = Offset(x, mid)
                drawCircle(col, h * 0.34f, c, style = Stroke(h * 0.09f))
                for (k in 0 until 3) { val t = 2f * PI.toFloat() * (ph * 2f + k / 3f); drawLine(col, c, c + Offset(cos(t), sin(t)) * (h * 0.30f), h * 0.08f, StrokeCap.Round) }
            }
        }
        "notes" -> for (i in 0 until 4) {
            val f = (ph + i * 0.25f) % 1f
            val x = w * (0.12f + i * 0.24f) + w * 0.05f * wave(f, 1)
            val y = h * 0.88f - h * 0.55f * f * calm
            val col = mix(i / 3f).copy(alpha = 0.35f + 0.65f * sin(PI.toFloat() * f))
            val r = h * 0.12f
            drawOval(col, Offset(x - r * 1.2f, y - r * 0.8f), Size(r * 2.2f, r * 1.6f))
            drawLine(col, Offset(x + r * 0.85f, y), Offset(x + r * 0.85f, y - r * 3.4f), r * 0.38f, StrokeCap.Round)
            drawLine(col, Offset(x + r * 0.85f, y - r * 3.4f), Offset(x + r * 2.1f, y - r * 2.4f), r * 0.55f, StrokeCap.Round)
        }
        "stars" -> {
            val spots = floatArrayOf(0.10f, 0.62f, 0.27f, 0.30f, 0.48f, 0.55f, 0.68f, 0.24f, 0.88f, 0.60f)
            for (i in 0 until 5) {
                val tw = 0.55f + 0.45f * wave(ph, 2, i * 0.23f) * calm
                val c = Offset(spots[i * 2] * w, spots[i * 2 + 1] * h); val r = h * (if (i == 2) 0.40f else 0.27f) * tw
                val p = Path().apply {
                    moveTo(c.x, c.y - r); quadraticTo(c.x, c.y, c.x + r, c.y); quadraticTo(c.x, c.y, c.x, c.y + r)
                    quadraticTo(c.x, c.y, c.x - r, c.y); quadraticTo(c.x, c.y, c.x, c.y - r); close()
                }
                drawPath(p, mix(i / 4f))
            }
        }
        else -> { // grip
            val len = w * (0.34f + 0.05f * wave(ph, 1) * calm)
            drawRoundRect(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(a, b), (w - len) / 2, (w + len) / 2), Offset((w - len) / 2, mid - h * 0.09f), Size(len, h * 0.18f), CornerRadius(h * 0.09f))
        }
    }
}

/** Every header design with a live preview; used by the settings page and by the sheet opened from the player. */
@Composable
fun NowHeaderChoice(id: String, info: HeaderInfo, selected: Boolean, onPick: () -> Unit) {
    val t = LocalSudo.current
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().sudoPanel(RoundedCornerShape(18.dp))
            .then(if (selected) Modifier.border(2.dp, t.primary, RoundedCornerShape(18.dp)) else Modifier)
            .clickable(onClick = onPick).padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(NowHeaders.name(id), Modifier.weight(1f), color = if (selected) t.primary else t.text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        NowHeader(id, info, animated = true, modifier = Modifier.width(150.dp))
    }
}
