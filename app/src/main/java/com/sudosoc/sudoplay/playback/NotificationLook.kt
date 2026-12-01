package com.sudosoc.sudoplay.playback

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import com.sudosoc.sudoplay.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** One of the extra buttons the user can put on the notification and the lock screen. */
enum class NotifButton(val id: String, val label: String, val icon: Int) {
    Favorite("fav", "Favorite", R.drawable.ic_n_fav_border),
    Shuffle("shuffle", "Shuffle", R.drawable.ic_n_shuffle),
    Repeat("repeat", "Repeat", R.drawable.ic_n_repeat),
    Back("back", "Back 10 seconds", R.drawable.ic_n_back10),
    Forward("forward", "Forward 10 seconds", R.drawable.ic_n_fwd10),
    Sleep("sleep", "Stop after this song", R.drawable.ic_n_sleep),
    None("none", "Nothing", 0);

    val command get() = if (this == Favorite) PlaybackService.CMD_FAV else "sudoplay.button.$id"

    companion object {
        const val KEY_FIRST = "notif_button_1"
        const val KEY_SECOND = "notif_button_2"
        fun of(id: String?, fallback: NotifButton) = entries.firstOrNull { it.id == id } ?: fallback
        /** The two chosen buttons, without "nothing" and without the same one twice. */
        fun chosen(first: String?, second: String?): List<NotifButton> =
            listOf(of(first, Favorite), of(second, Shuffle)).filter { it != None }.distinct()
    }
}

/**
 * The picture the notification, the lock screen and the car show. Android 13 and newer draw the controls themselves and
 * stretch this picture behind them (cutting its top and bottom), so every design keeps its subject in the middle.
 */
object NotifArt {
    const val KEY = "notif_art"
    const val DEFAULT = "aura"
    val styles: List<Pair<String, String>> = listOf(
        "aura" to "Aura", "ring" to "Ring of light", "vinyl" to "Vinyl record", "neon" to "Neon rings",
        "wave" to "Sound wave", "duotone" to "Two colours", "cover" to "Just the cover",
    )

    /** Two lively colours taken from the cover (or the app's own when there is none). */
    fun colors(src: Bitmap?): Pair<Int, Int> {
        if (src == null) return 0xFF7C5CFF.toInt() to 0xFF2DE0C8.toInt()
        val small = Bitmap.createScaledBitmap(src, 8, 8, true)
        val hsv = FloatArray(3)
        val all = ArrayList<FloatArray>()
        for (x in 0 until 8) for (y in 0 until 8) { Color.colorToHSV(small.getPixel(x, y), hsv); all.add(hsv.copyOf()) }
        val a = all.maxBy { it[1] * it[2] }
        // a second colour far enough from the first one on the colour wheel
        fun far(h: Float) = min(abs(h - a[0]), 360f - abs(h - a[0]))
        val b = all.filter { far(it[0]) > 40f && it[1] > 0.25f && it[2] > 0.25f }.maxByOrNull { it[1] * it[2] }
        fun lively(h: Float, s: Float) = Color.HSVToColor(floatArrayOf(h, s.coerceIn(0.55f, 0.9f), 0.95f))
        // a grey cover stays grey-blue rather than turning red
        if (a[1] < 0.12f) return 0xFFB8C4E0.toInt() to 0xFF6F7FA8.toInt()
        return lively(a[0], a[1]) to lively(b?.get(0) ?: ((a[0] + 55f) % 360f), b?.get(1) ?: a[1])
    }

    fun render(style: String, src: Bitmap?, side: Int = 512): Bitmap {
        if (style == "cover" && src != null) return src
        val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val (one, two) = colors(src)
        val cover = src?.let(::square) ?: placeholder(one, two, side)
        val s = side.toFloat(); val mid = s / 2f
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun fill(shader: Shader) { p.shader = shader; c.drawRect(0f, 0f, s, s, p); p.shader = null }
        /** a very small copy stretched up: soft colours without a blur filter */
        fun backdrop(dim: Int) {
            c.drawBitmap(Bitmap.createScaledBitmap(cover, 14, 14, true), null, RectF(-s * 0.1f, -s * 0.1f, s * 1.1f, s * 1.1f), p)
            fill(LinearGradient(0f, 0f, s, s, with(one, dim), with(two, dim), Shader.TileMode.CLAMP))
        }
        fun picture(r: RectF, corner: Float) {
            val shader = android.graphics.BitmapShader(cover, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            shader.setLocalMatrix(Matrix().apply { setRectToRect(RectF(0f, 0f, cover.width.toFloat(), cover.height.toFloat()), r, Matrix.ScaleToFit.FILL) })
            // opaque: a see-through colour left from the shadow would fade the picture
            p.color = Color.BLACK; p.shader = shader; c.drawRoundRect(r, corner, corner, p); p.shader = null
        }
        fun glow(r: RectF, corner: Float, color: Int, width: Float) {
            p.color = color; p.maskFilter = BlurMaskFilter(width, BlurMaskFilter.Blur.NORMAL)
            c.drawRoundRect(RectF(r).apply { inset(-width * 0.2f, -width * 0.2f) }, corner, corner, p)
            p.maskFilter = null
        }
        fun box(half: Float, dx: Float = 0f) = RectF(mid - half + dx, mid - half, mid + half + dx, mid + half)
        fun ring(radius: Float, width: Float, color: Int, shader: Shader? = null) {
            p.style = Paint.Style.STROKE; p.strokeWidth = width; p.color = color; p.shader = shader
            c.drawCircle(mid, mid, radius, p)
            p.shader = null; p.style = Paint.Style.FILL
        }
        when (style) {
            "vinyl" -> {
                backdrop(0xB0)
                val cx = mid + s * 0.17f; val r = s * 0.31f
                p.color = 0xFF0B0B0F.toInt(); c.drawCircle(cx, mid, r, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = s * 0.003f; p.color = 0x30FFFFFF
                for (i in 1..9) c.drawCircle(cx, mid, r * (0.42f + i * 0.058f), p)
                p.style = Paint.Style.FILL
                p.shader = SweepGradient(cx, mid, intArrayOf(0, 0x38FFFFFF, 0, 0, 0x38FFFFFF, 0), null); c.drawCircle(cx, mid, r, p); p.shader = null
                p.color = one; c.drawCircle(cx, mid, r * 0.34f, p); p.color = 0xFF0B0B0F.toInt(); c.drawCircle(cx, mid, r * 0.05f, p)
                val sleeve = box(s * 0.28f, -s * 0.15f)
                glow(sleeve, s * 0.04f, 0xAA000000.toInt(), s * 0.05f); picture(sleeve, s * 0.04f)
            }
            "neon" -> {
                fill(RadialGradient(mid, mid, s * 0.7f, with(one, 0x66), 0xFF05050A.toInt(), Shader.TileMode.CLAMP).also { c.drawColor(0xFF05050A.toInt()) })
                val r = s * 0.24f
                listOf(r + s * 0.045f to one, r + s * 0.11f to two, r + s * 0.18f to one).forEachIndexed { i, (radius, color) ->
                    p.maskFilter = BlurMaskFilter(s * 0.025f, BlurMaskFilter.Blur.NORMAL); ring(radius, s * 0.022f, with(color, 0xDD - i * 0x44)); p.maskFilter = null
                    ring(radius, s * 0.006f, with(color, 0xFF - i * 0x44))
                }
                picture(box(r), r)
            }
            "wave" -> {
                c.drawColor(0xFF080A14.toInt())
                fill(LinearGradient(0f, 0f, s, s, with(one, 0x50), with(two, 0x50), Shader.TileMode.CLAMP))
                p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = s * 0.018f
                p.shader = LinearGradient(0f, 0f, s, 0f, one, two, Shader.TileMode.CLAMP)
                val n = 30
                for (i in 0 until n) {
                    val x = s * (i + 0.5f) / n
                    val h = s * (0.05f + 0.20f * abs(sin(i * 0.61f) * cos(i * 0.23f + 1f)))
                    c.drawLine(x, mid - h, x, mid + h, p)
                }
                p.shader = null
                val r = box(s * 0.22f)
                glow(r, s * 0.07f, 0xCC000000.toInt(), s * 0.06f); picture(r, s * 0.07f)
            }
            "ring" -> {
                backdrop(0xD0)
                val r = s * 0.235f
                p.shader = RadialGradient(mid, mid, s * 0.46f, intArrayOf(with(one, 0x70), with(one, 0x30), with(one, 0)), floatArrayOf(0.45f, 0.7f, 1f), Shader.TileMode.CLAMP)
                c.drawCircle(mid, mid, s * 0.46f, p); p.shader = null
                val track = r + s * 0.055f
                ring(track, s * 0.008f, 0x30FFFFFF)
                val oval = RectF(mid - track, mid - track, mid + track, mid + track)
                p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = s * 0.012f
                p.color = Color.BLACK; p.shader = SweepGradient(mid, mid, intArrayOf(two, one, two), null)
                c.save(); c.rotate(-90f, mid, mid); c.drawArc(oval, 6f, 256f, false, p); c.restore()
                p.shader = null; p.style = Paint.Style.FILL
                val a = (172.0 * PI / 180.0).toFloat()
                p.color = Color.WHITE; c.drawCircle(mid + cos(a) * track, mid + sin(a) * track, s * 0.018f, p)
                picture(box(r), r)
            }
            "duotone" -> {
                // the picture's light and shade, repainted between a deep shade of one colour and the other colour
                val dark = intArrayOf(Color.red(two) / 5, Color.green(two) / 5, Color.blue(two) / 4)
                val light = intArrayOf(Color.red(one), Color.green(one), Color.blue(one))
                val m = FloatArray(20)
                for (row in 0..2) {
                    val k = 1.5f * (light[row] - dark[row]) / 255f
                    m[row * 5] = 0.299f * k; m[row * 5 + 1] = 0.587f * k; m[row * 5 + 2] = 0.114f * k
                    m[row * 5 + 4] = dark[row] - 0.2f * (light[row] - dark[row])
                }
                m[18] = 1f
                p.color = Color.BLACK; p.colorFilter = android.graphics.ColorMatrixColorFilter(m)
                c.drawBitmap(cover, null, RectF(0f, 0f, s, s), p); p.colorFilter = null
            }
            else -> { // aura (and "just the cover" for a song without one)
                backdrop(0x88)
                fill(RadialGradient(mid, mid, s * 0.62f, 0, 0xB0000000.toInt(), Shader.TileMode.CLAMP))
                val r = box(s * 0.30f)
                glow(r, s * 0.07f, with(one, 0xE0), s * 0.09f); picture(r, s * 0.07f)
                p.style = Paint.Style.STROKE; p.strokeWidth = s * 0.006f; p.color = 0x66FFFFFF
                c.drawRoundRect(r, s * 0.07f, s * 0.07f, p); p.style = Paint.Style.FILL
            }
        }
        return out
    }

    private fun with(color: Int, alpha: Int) = (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)

    private fun square(b: Bitmap): Bitmap {
        val side = min(b.width, b.height)
        return if (b.width == b.height) b else Bitmap.createBitmap(b, (b.width - side) / 2, (b.height - side) / 2, side, side)
    }

    /** Stands in for a song that has no picture: a gradient with a music note. */
    private fun placeholder(one: Int, two: Int, side: Int): Bitmap {
        val b = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); val s = side.toFloat()
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, s, s, one, two, Shader.TileMode.CLAMP); c.drawRect(0f, 0f, s, s, p); p.shader = null
        p.color = 0xF0FFFFFF.toInt()
        c.drawOval(RectF(s * 0.28f, s * 0.58f, s * 0.48f, s * 0.73f), p)
        c.drawRect(s * 0.445f, s * 0.27f, s * 0.48f, s * 0.66f, p)
        c.drawPath(Path().apply { moveTo(s * 0.48f, s * 0.27f); quadTo(s * 0.72f, s * 0.32f, s * 0.68f, s * 0.52f); quadTo(s * 0.64f, s * 0.40f, s * 0.48f, s * 0.39f); close() }, p)
        return b
    }
}
