package com.sudosoc.sudoplay.ui

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sudosoc.sudoplay.playback.FxBus
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** The flat page colour raised pieces are cut from. */
internal fun AppTheme.page(): Color = lerp(bgTop, bgBottom, 0.5f)

// ============================================================================ backgrounds

@Composable
internal fun LayoutBackground(layout: PLayout, pic: Bitmap?, animated: Boolean, content: @Composable BoxScope.() -> Unit) {
    val t = LocalSudo.current
    val deep = t.bgBottom
    fun DrawScope.light(color: Color, x: Float, y: Float, r: Float) {
        val c = Offset(size.width * x, size.height * y)
        val rr = size.width * r
        drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), c, rr), rr, c)
    }
    when (layout) {
        PLayout.Neu -> Box(Modifier.fillMaxSize().background(t.page()), content = content)
        PLayout.Frost -> Box(Modifier.fillMaxSize().background(t.page())) {
            SoftArt(pic, Modifier.fillMaxSize(), if (t.dark) 0.62f else 0.5f, animated)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                if (t.dark) listOf(t.bgTop.copy(alpha = 0.35f), t.bgTop.copy(alpha = 0.55f), deep.copy(alpha = 0.88f))
                else listOf(t.bgTop.copy(alpha = 0.45f), t.bgTop.copy(alpha = 0.7f), deep.copy(alpha = 0.92f)),
            )))
            content()
        }
        PLayout.Ring -> Box(
            Modifier.fillMaxSize().background(Brush.verticalGradient(0f to lerp(t.surface, t.primary, 0.12f), 0.55f to deep, 1f to lerp(deep, Color.Black, if (t.dark) 0.5f else 0f))),
            content = content,
        )
        PLayout.Orbit -> Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(t.bgTop, deep))).drawBehind {
            light(t.primary.copy(alpha = 0.16f), 0.5f, 0.28f, 0.85f)
        }, content = content)
        PLayout.Eclipse -> Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(lerp(t.bgTop, t.surface, 0.5f), deep))), content = content)
        PLayout.Wave -> Box(Modifier.fillMaxSize().background(deep).drawBehind {
            light(t.primary.copy(alpha = 0.42f), 0.5f, 0.1f, 1.15f)
            light(t.secondary.copy(alpha = 0.20f), 0.15f, 0.55f, 0.8f)
        }, content = content)
        PLayout.Tall -> Box(Modifier.fillMaxSize().background(deep).drawBehind { light(t.primary.copy(alpha = 0.10f), 0.5f, 0.88f, 0.8f) }, content = content)
        PLayout.Cinema -> Box(Modifier.fillMaxSize().background(deep).drawBehind { light(t.primary.copy(alpha = 0.14f), 0.5f, 0.32f, 1.0f) }, content = content)
        PLayout.Edge -> Box(Modifier.fillMaxSize().background(deep).drawBehind { light(t.primary.copy(alpha = 0.15f), 1f, 0.75f, 0.9f) }, content = content)
        PLayout.Block -> Box(Modifier.fillMaxSize().background(deep).drawBehind {
            // slanted accent stripes behind the middle of the page
            val top = size.height * 0.30f
            val bottom = size.height * 0.56f
            val w = size.width * 0.12f
            var x = -w
            while (x < size.width + w) {
                drawPath(Path().apply { moveTo(x, top); lineTo(x + w * 0.5f, top); lineTo(x + w * 1.25f, bottom); lineTo(x + w * 0.75f, bottom); close() }, t.secondary.copy(alpha = 0.16f))
                x += w
            }
            light(t.primary.copy(alpha = 0.13f), 0.5f, 0.1f, 0.9f)
        }, content = content)
        PLayout.Quiet -> Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(t.bgTop, deep))), content = content)
        PLayout.Stack -> Box(Modifier.fillMaxSize()) { AppBackdrop(); content() }
    }
}

// ============================================================================ surfaces

/** A surface that rises out of the page: light from the top left, shade to the bottom right. */
internal fun Modifier.raised(shape: Shape, page: Color, dark: Boolean, depth: Dp = 7.dp): Modifier = this
    .drawBehind {
        if (Build.VERSION.SDK_INT >= 28) {
            val d = depth.toPx()
            val outline = shape.createOutline(size, layoutDirection, this)
            val path = Path().apply {
                when (outline) {
                    is androidx.compose.ui.graphics.Outline.Rectangle -> addRect(outline.rect)
                    is androidx.compose.ui.graphics.Outline.Rounded -> addRoundRect(outline.roundRect)
                    is androidx.compose.ui.graphics.Outline.Generic -> addPath(outline.path)
                }
            }
            drawIntoCanvas { canvas ->
                val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    maskFilter = BlurMaskFilter(d * 1.5f, BlurMaskFilter.Blur.NORMAL)
                }
                fun shade(color: Color, dx: Float, dy: Float) {
                    paint.color = color.toArgb()
                    canvas.nativeCanvas.save()
                    canvas.nativeCanvas.translate(dx, dy)
                    canvas.nativeCanvas.drawPath((path as androidx.compose.ui.graphics.AndroidPath).internalPath, paint)
                    canvas.nativeCanvas.restore()
                }
                shade(Color.White.copy(alpha = if (dark) 0.075f else 0.95f), -d * 0.75f, -d * 0.75f)
                shade(lerp(page, Color.Black, if (dark) 0.8f else 0.35f).copy(alpha = if (dark) 0.75f else 0.38f), d * 0.85f, d * 0.95f)
            }
        }
    }
    .clip(shape)
    .background(Brush.linearGradient(listOf(lerp(page, Color.White, if (dark) 0.06f else 0.55f), lerp(page, Color.Black, if (dark) 0.14f else 0.025f))))
    .border(1.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = if (dark) 0.10f else 0.9f), Color.Transparent)), shape)

/** Frosted glass: a pale sheet with a bright top edge. */
internal fun Modifier.glass(shape: Shape, dark: Boolean): Modifier = this
    .clip(shape)
    .background(Brush.verticalGradient(
        if (dark) listOf(Color.White.copy(alpha = 0.17f), Color.White.copy(alpha = 0.07f))
        else listOf(Color.White.copy(alpha = 0.75f), Color.White.copy(alpha = 0.45f)),
    ))
    .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = if (dark) 0.45f else 1f), Color.White.copy(alpha = if (dark) 0.08f else 0.4f))), shape)

/** A soft light around the thing, in [color]. */
internal fun Modifier.halo(color: Color, spread: Float = 0.55f): Modifier = drawBehind {
    val r = size.maxDimension * (0.5f + spread)
    drawCircle(Brush.radialGradient(0f to color, 0.45f to color.copy(alpha = color.alpha * 0.55f), 1f to Color.Transparent, center = center, radius = r), r, center)
}

internal val BlockShape = CutCornerShape(topStart = 0.dp, topEnd = 18.dp, bottomEnd = 0.dp, bottomStart = 18.dp)

@Composable
internal fun RoundButton(
    onClick: () -> Unit, size: Dp, modifier: Modifier = Modifier, label: String? = null, content: @Composable BoxScope.() -> Unit,
) {
    Box(
        Modifier.size(size).then(modifier).clip(CircleShape).clickable(onClickLabel = label, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center, content = content,
    )
}

@Composable
internal fun Glyph(icon: ImageVector, label: String?, tint: Color, size: Dp = 24.dp) =
    androidx.compose.material3.Icon(icon, label?.let { Tr.t(it) }, tint = tint, modifier = Modifier.size(size))

// ============================================================================ covers

@Composable
internal fun Cover(art: Bitmap?, modifier: Modifier) {
    val t = LocalSudo.current
    val pic = art ?: rememberThemeArt(t.art, small = false)
    Box(modifier.background(Brush.linearGradient(listOf(t.primary.copy(alpha = 0.55f), t.secondary.copy(alpha = 0.55f)))), contentAlignment = Alignment.Center) {
        if (pic != null) Image(pic.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else androidx.compose.material3.Icon(I.MusicNote, null, tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.fillMaxSize(0.4f))
    }
}

/** A round cover inside a progress ring. The ring starts at [from] degrees and covers [sweep]. */
@Composable
internal fun RingCover(art: Bitmap?, side: Dp, progress: Float, from: Float, sweep: Float, ticks: Boolean) {
    val t = LocalSudo.current
    Box(Modifier.size(side), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val s = size.minDimension
            val ringR = s * 0.43f
            val arcSize = Size(ringR * 2, ringR * 2)
            val topLeft = Offset(center.x - ringR, center.y - ringR)
            if (ticks) {
                val n = 90
                for (i in 0..n) {
                    val a = ((from + sweep * i / n) * PI / 180).toFloat()
                    val r = s * 0.487f
                    drawCircle(if (i <= progress * n) t.primary.copy(alpha = 0.9f) else t.text.copy(alpha = 0.18f), 1.1f.dp.toPx(), center + Offset(cos(a) * r, sin(a) * r))
                }
            }
            drawCircle(Brush.radialGradient(0.7f to t.primary.copy(alpha = 0.22f), 1f to Color.Transparent, center = center, radius = s * 0.5f), s * 0.5f)
            drawArc(t.text.copy(alpha = 0.14f), from, sweep, false, topLeft, arcSize, style = Stroke(3.5f.dp.toPx(), cap = StrokeCap.Round))
            val done = sweep * progress
            if (done > 0.5f) {
                for (i in 3 downTo 1) drawArc(t.primary.copy(alpha = 0.09f), from, done, false, topLeft, arcSize, style = Stroke((3 + i * 4).dp.toPx(), cap = StrokeCap.Round))
                rotate(from - 4f) {
                    drawArc(Brush.sweepGradient(0f to t.secondary, (done / 360f).coerceIn(0.01f, 1f) to t.primary, 1f to t.secondary, center = center), 4f, done, false, topLeft, arcSize, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round))
                }
            }
            val a = ((from + done) * PI / 180).toFloat()
            val knob = center + Offset(cos(a) * ringR, sin(a) * ringR)
            drawCircle(t.primary.copy(alpha = 0.35f), 12.dp.toPx(), knob)
            drawCircle(lerp(t.primary, Color.White, 0.5f), 6.dp.toPx(), knob)
        }
        Cover(art, Modifier.size(side * 0.76f).shadow(18.dp, CircleShape).clip(CircleShape).border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape))
    }
}

/** A grooved record with the cover as its label, wrapped in slow rings that swell with the music. */
@Composable
internal fun EclipseDisc(art: Bitmap?, side: Dp, playing: Boolean, animated: Boolean) {
    val t = LocalSudo.current
    val spin by rememberPhase(animated && playing, 16000)
    val drift by rememberPhase(animated, 7000)
    Box(Modifier.size(side), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val s = size.minDimension
            val bass = if (playing && android.os.SystemClock.elapsedRealtime() - FxBus.lastUpdate < 350) FxBus.levels.take(4).average().toFloat() else 0.25f
            val tau = (2 * PI).toFloat()
            for (k in 0 until 4) {
                val path = Path()
                val n = 120
                for (i in 0..n) {
                    val a = tau * i / n
                    val wob = sin(a * (3 + k) + drift * tau * (if (k % 2 == 0) 1 else -1) + k) * 0.6f + sin(a * (5 + k) - drift * tau + k * 2) * 0.4f
                    val r = s * (0.435f + wob * (0.012f + 0.022f * bass))
                    val p = center + Offset(cos(a) * r, sin(a) * r)
                    if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
                }
                drawPath(path, t.primary.copy(alpha = 0.34f - k * 0.06f), style = Stroke(1.2f.dp.toPx()))
            }
        }
        Box(Modifier.size(side * 0.80f).shadow(22.dp, CircleShape).graphicsLayer { rotationZ = spin * 360f }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension / 2
                drawCircle(Color(0xFF08080A), r)
                var g = r * 0.62f
                while (g < r * 0.97f) { drawCircle(Color.White.copy(alpha = 0.055f), g, style = Stroke(0.8f.dp.toPx())); g += r * 0.027f }
                drawCircle(Brush.sweepGradient(0f to Color.Transparent, 0.12f to Color.White.copy(alpha = 0.16f), 0.25f to Color.Transparent, 0.5f to Color.Transparent, 0.62f to Color.White.copy(alpha = 0.12f), 0.75f to Color.Transparent, 1f to Color.Transparent, center = center), r)
                drawCircle(t.primary.copy(alpha = 0.55f), r - 1.dp.toPx(), style = Stroke(1.2f.dp.toPx()))
            }
            Cover(art, Modifier.fillMaxSize(0.56f).clip(CircleShape).border(2.dp, t.primary.copy(alpha = 0.8f), CircleShape))
            Box(Modifier.size(side * 0.035f).clip(CircleShape).background(Color(0xFF08080A)).border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape))
        }
    }
}

/** The cover as a card with slim slices of the neighbours peeking in from the sides. */
@Composable
internal fun CinemaCover(art: Bitmap?, w: Dp, h: Dp) {
    val side = min((w * 0.84f).value, h.value).dp
    Box(Modifier.size(w, side), contentAlignment = Alignment.Center) {
        listOf(Alignment.CenterStart, Alignment.CenterEnd).forEach { edge ->
            Cover(art, Modifier.align(edge).size((w - side) / 2 - 8.dp, side * 0.78f).clip(RoundedCornerShape(18.dp)).graphicsLayer { alpha = 0.35f })
        }
        Cover(art, Modifier.size(side).shadow(24.dp, RoundedCornerShape(30.dp)).clip(RoundedCornerShape(30.dp)).border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(30.dp)))
    }
}
