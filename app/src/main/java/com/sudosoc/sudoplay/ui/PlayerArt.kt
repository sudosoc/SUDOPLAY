package com.sudosoc.sudoplay.ui

import com.sudosoc.sudoplay.*
import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.sudosoc.sudoplay.PlayerViewModel
import com.sudosoc.sudoplay.online.DownloadCenter
import com.sudosoc.sudoplay.data.AppSettings
import com.sudosoc.sudoplay.data.Song
import com.sudosoc.sudoplay.playback.FxBus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sign
import kotlin.math.sin

// ============================================================================ background
@Composable
fun rememberPhase(animated: Boolean, ms: Int = 4000): State<Float> =
    if (animated) rememberInfiniteTransition(label = "phase").animateFloat(0f, 1f, infiniteRepeatable(tween(ms, easing = LinearEasing), RepeatMode.Restart), label = "p")
    else remember { mutableFloatStateOf(0.35f) }

internal fun hashF(i: Int, k: Int): Float {
    var x = i * 73856093 xor k * 19349663
    x = (x xor (x ushr 13)) * 1274126177
    return ((x xor (x ushr 16)) and 0xFFFF) / 65535f
}

/** Soft, cheap "blur": a tiny copy of the artwork stretched up with smoothing. Real blur is added on Android 12+. */
@Composable
internal fun SoftArt(art: Bitmap?, modifier: Modifier, alpha: Float, realBlur: Boolean) {
    val small = remember(art) { art?.let { Bitmap.createScaledBitmap(it, 48, 48, true) } }
    small?.let {
        val m = if (realBlur && Build.VERSION.SDK_INT >= 31) modifier.blur(28.dp) else modifier
        Image(it.asImageBitmap(), null, m.alpha(alpha), contentScale = ContentScale.Crop, filterQuality = FilterQuality.Medium)
    }
}

@Composable
fun PlayerBackground(pt: PlayerTheme, art: Bitmap?, animated: Boolean, content: @Composable BoxScope.() -> Unit) {
    val t = LocalSudo.current
    // a song without a cover is painted with the theme's artwork
    val pic = art ?: rememberThemeArt(t.art, small = false)
    when (pt.bg) {
        PBg.ArtGradient -> {
            val pal = remember(pic) { pic?.let(::computePalette) }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(pal?.first ?: t.bgTop, pal?.second ?: t.bgBottom))), content = content)
        }
        PBg.ArtBlur -> Box(Modifier.fillMaxSize().background(Color.Black)) {
            SoftArt(pic, Modifier.fillMaxSize(), 0.85f, animated)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.25f), Color.Black.copy(alpha = 0.65f)))))
            content()
        }
        PBg.FullBleed -> Box(Modifier.fillMaxSize().background(Color.Black)) {
            pic?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent, Color.Black.copy(alpha = 0.92f)))))
            content()
        }
        PBg.App -> LayoutBackground(layoutOf(pt, t), pic, animated, content)
    }
}

@Composable
internal fun rememberPalette(art: Bitmap?): Pair<Color, Color>? = remember(art) { art?.let(::computePalette) }

fun computePalette(b: Bitmap): Pair<Color, Color> {
    val sm = Bitmap.createScaledBitmap(b, 2, 2, true)
    val px = intArrayOf(sm.getPixel(0, 0), sm.getPixel(1, 0), sm.getPixel(0, 1), sm.getPixel(1, 1))
    val hsv = FloatArray(3)
    val best = px.maxBy { android.graphics.Color.colorToHSV(it, hsv); hsv[1] * hsv[2] }
    android.graphics.Color.colorToHSV(best, hsv)
    hsv[2] = hsv[2].coerceIn(0.30f, 0.62f)
    val c1 = android.graphics.Color.HSVToColor(hsv)
    hsv[2] *= 0.35f
    val c2 = android.graphics.Color.HSVToColor(hsv)
    return Color(c1) to Color(c2)
}
