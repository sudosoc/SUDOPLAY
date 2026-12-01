package com.sudosoc.sudoplay.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Icon
import com.sudosoc.sudoplay.MainActivity
import com.sudosoc.sudoplay.R

/**
 * The entries shown when the app's icon is held down. They are built here and not in XML so each one
 * wears the chosen logo, with a small badge saying what it does.
 */
object AppShortcuts {
    private class Entry(val id: String, val action: String, val short: Int, val long: Int, val glyph: Glyph)
    enum class Glyph { Shuffle, Resume, Car }

    private val entries = listOf(
        Entry("play_shuffle", "com.sudosoc.sudoplay.SHUFFLE_ALL", R.string.sc_shuffle, R.string.sc_shuffle_long, Glyph.Shuffle),
        Entry("play_resume", "com.sudosoc.sudoplay.RESUME", R.string.sc_resume, R.string.sc_resume_long, Glyph.Resume),
        Entry("open_car", "com.sudosoc.sudoplay.CAR", R.string.sc_car, R.string.sc_car_long, Glyph.Car),
    )

    /** Publishes the entries on the launcher entry of logo [logo] (the enabled one). Safe to call often. */
    fun publish(ctx: Context, logo: Int) {
        runCatching {
            val manager = ctx.getSystemService(ShortcutManager::class.java) ?: return
            val owner = ComponentName(ctx.packageName, "com.sudosoc.sudoplay." + Logos.launcher(logo))
            val iconRes = ctx.packageManager.getActivityInfo(owner, PackageManager.MATCH_DISABLED_COMPONENTS).iconResource
            val list = entries.mapIndexed { i, e ->
                ShortcutInfo.Builder(ctx, e.id)
                    .setActivity(owner).setRank(i)
                    .setShortLabel(ctx.getString(e.short)).setLongLabel(ctx.getString(e.long))
                    .setIcon(Icon.createWithAdaptiveBitmap(draw(ctx, iconRes, e.glyph)))
                    .setIntent(Intent(e.action).setClass(ctx, MainActivity::class.java))
                    .build()
            }
            manager.dynamicShortcuts = list
            // a shortcut the user dragged to the home screen changes its picture too
            manager.updateShortcuts(list)
        }
    }

    /** The logo exactly as the launcher draws it (both layers of the adaptive icon) plus the badge. */
    internal fun draw(ctx: Context, iconRes: Int, glyph: Glyph, size: Int = 324): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        when (val d = ctx.getDrawable(iconRes)) {
            is AdaptiveIconDrawable -> listOfNotNull(d.background, d.foreground).forEach { it.setBounds(0, 0, size, size); it.draw(c) }
            null -> c.drawColor(0xFF12142B.toInt())
            else -> { d.setBounds(0, 0, size, size); d.draw(c) }
        }
        // inside the part every launcher shape keeps
        val cx = size * 0.648f; val cy = size * 0.648f; val r = size * 0.124f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = 0x66000000; c.drawCircle(cx, cy + r * 0.10f, r * 1.12f, p)
        p.color = 0xFFFFFFFF.toInt(); c.drawCircle(cx, cy, r, p)
        glyph(c, glyph, cx, cy, r * 0.62f)
        return out
    }

    private fun glyph(c: Canvas, g: Glyph, cx: Float, cy: Float, u: Float) {
        val ink = 0xFF15172E.toInt()
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink }
        val line = Paint(fill).apply { style = Paint.Style.STROKE; strokeWidth = u * 0.24f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        fun x(v: Float) = cx + v * u
        fun y(v: Float) = cy + v * u
        fun path(vararg v: Float, close: Boolean = false, paint: Paint = line) {
            val q = Path().apply { moveTo(x(v[0]), y(v[1])); for (i in 2 until v.size step 2) lineTo(x(v[i]), y(v[i + 1])); if (close) close() }
            c.drawPath(q, paint)
        }
        when (g) {
            Glyph.Resume -> path(-0.50f, -0.76f, 0.80f, 0f, -0.50f, 0.76f, close = true, paint = fill)
            Glyph.Shuffle -> {
                path(-0.82f, -0.50f, -0.40f, -0.50f, 0.30f, 0.50f, 0.78f, 0.50f)
                path(-0.82f, 0.50f, -0.40f, 0.50f, 0.30f, -0.50f, 0.78f, -0.50f)
                path(0.52f, -0.82f, 0.86f, -0.50f, 0.52f, -0.18f)
                path(0.52f, 0.18f, 0.86f, 0.50f, 0.52f, 0.82f)
            }
            Glyph.Car -> {
                path(-0.62f, -0.06f, -0.40f, -0.62f, 0.40f, -0.62f, 0.62f, -0.06f)
                c.drawRoundRect(RectF(x(-0.86f), y(-0.08f), x(0.86f), y(0.50f)), u * 0.22f, u * 0.22f, fill)
                c.drawRect(x(-0.70f), y(0.40f), x(-0.40f), y(0.76f), fill)
                c.drawRect(x(0.40f), y(0.40f), x(0.70f), y(0.76f), fill)
                val lamp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
                c.drawCircle(x(-0.48f), y(0.20f), u * 0.14f, lamp); c.drawCircle(x(0.48f), y(0.20f), u * 0.14f, lamp)
            }
        }
    }
}
