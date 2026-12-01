package com.sudosoc.sudoplay.ui

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.painterResource
import com.sudosoc.sudoplay.R

/**
 * The logo pack: 1..20 are the new logos ([Logos.MAIN] is SUDOPLAY's own), 0 = the original icon. The chosen one is the launcher icon,
 * the icon other apps show under "Share" and "Open with", and the shape in the status bar.
 */
object Logos {
    val names = listOf(
        "Classic", "Play mark", "Equalizer tile", "Neon ring", "Nebula", "Sound wave", "Note play", "Vinyl", "Spectrum", "Headphones", "White wave",
        "Crystal", "Vortex", "Big note", "SUDOPLAY", "Hexagon", "Bars circle", "Play bars", "Orb", "Triangle note", "Headphone bars",
        "Obsidian Gold", "Liquid Chrome", "Frosted Glass", "Neon Sign", "Gold Label Vinyl", "Arabesque", "Paper Layers", "Holo Foil", "Porcelain", "Walnut & Brass", "Pixel Arcade", "Retro Sunset", "Emerald Cut", "Ink & Seal", "Ringed Planet", "Carbon Red", "Rose Monogram", "Soft Clay", "Aurora Bars", "Mixtape", "Swiss Mono", "Bauhaus", "Stitched Leather", "Arctic Crystal",
    )
    private val res = listOf(
        0, R.drawable.logo_01, R.drawable.logo_02, R.drawable.logo_03, R.drawable.logo_04, R.drawable.logo_05, R.drawable.logo_06, R.drawable.logo_07,
        R.drawable.logo_08, R.drawable.logo_09, R.drawable.logo_10, R.drawable.logo_11, R.drawable.logo_12, R.drawable.logo_13, R.drawable.logo_14,
        R.drawable.logo_15, R.drawable.logo_16, R.drawable.logo_17, R.drawable.logo_18, R.drawable.logo_19, R.drawable.logo_20,
        R.drawable.logo_21, R.drawable.logo_22, R.drawable.logo_23, R.drawable.logo_24, R.drawable.logo_25, R.drawable.logo_26, R.drawable.logo_27, R.drawable.logo_28, R.drawable.logo_29, R.drawable.logo_30, R.drawable.logo_31, R.drawable.logo_32, R.drawable.logo_33, R.drawable.logo_34, R.drawable.logo_35, R.drawable.logo_36, R.drawable.logo_37, R.drawable.logo_38, R.drawable.logo_39, R.drawable.logo_40, R.drawable.logo_41, R.drawable.logo_42, R.drawable.logo_43, R.drawable.logo_44,
    )
    val count get() = res.size - 1
    const val MAIN = 14
    fun drawable(n: Int) = res.getOrElse(n) { R.drawable.logo_14 }.takeIf { it != 0 } ?: R.drawable.logo_14
    /** The order they are offered in: SUDOPLAY's own first, the original icon last. */
    val shownOrder get() = listOf(MAIN) + (21..count) + (1..20).filter { it != MAIN } + 0

    /** The one-colour shape of logo [n] for the status bar (Android draws these in a single colour). */
    private val small = intArrayOf(
        R.drawable.ic_w_note, R.drawable.ic_stat_01, R.drawable.ic_stat_02, R.drawable.ic_stat_03, R.drawable.ic_stat_04, R.drawable.ic_stat_05,
        R.drawable.ic_stat_06, R.drawable.ic_stat_07, R.drawable.ic_stat_08, R.drawable.ic_stat_09, R.drawable.ic_stat_10, R.drawable.ic_stat_11,
        R.drawable.ic_stat_12, R.drawable.ic_stat_13, R.drawable.ic_stat_14, R.drawable.ic_stat_15, R.drawable.ic_stat_16, R.drawable.ic_stat_17,
        R.drawable.ic_stat_18, R.drawable.ic_stat_19, R.drawable.ic_stat_20,
        R.drawable.ic_stat_14, R.drawable.ic_stat_14, R.drawable.ic_stat_14, R.drawable.ic_stat_14, R.drawable.ic_stat_14, R.drawable.ic_stat_14, R.drawable.ic_stat_14, R.drawable.ic_stat_14, R.drawable.ic_stat_14, R.drawable.ic_stat_14, R.drawable.ic_stat_14, R.drawable.ic_stat_14, R.drawable.ic_stat_14, R.drawable.ic_stat_14, R.drawable.ic_stat_14, R.drawable.ic_stat_14, R.drawable.ic_stat_14, R.drawable.ic_stat_14, R.drawable.ic_stat_14, R.drawable.ic_stat_14, R.drawable.ic_stat_14, R.drawable.ic_stat_14, R.drawable.ic_stat_14, R.drawable.ic_stat_14,
    )
    fun smallIcon(ctx: Context): Int = small[chosen(ctx)]
    fun chosen(ctx: Context): Int = com.sudosoc.sudoplay.data.AppSettings(ctx.getSharedPreferences("sudoplay", Context.MODE_PRIVATE)).appLogo.value.coerceIn(0, count)

    internal fun launcher(n: Int) = if (n == 0) "Classic" else "Logo%02d".format(n)
    /** The three kinds of entry that carry an icon: the launcher, "Open with" and "Share". */
    private val entries: List<(Int) -> String> = listOf(::launcher, { n -> "Open%02d".format(n) }, { n -> "Share%02d".format(n) })

    /** Makes the entries of logo [n] the enabled ones. Does nothing when they already are. */
    fun applyLauncher(ctx: Context, n: Int) {
        val pm = ctx.packageManager
        val want = n.coerceIn(0, count)
        // the wanted one is switched on before the others go off, so the app never has no entry at all
        for (i in listOf(want) + (0..count).filter { it != want }) for (name in entries) {
            val cn = ComponentName(ctx.packageName, "com.sudosoc.sudoplay." + name(i))
            runCatching {
                val now = pm.getComponentEnabledSetting(cn)
                val enabled = now == PackageManager.COMPONENT_ENABLED_STATE_ENABLED || (now == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && i == MAIN)
                if (enabled != (i == want)) pm.setComponentEnabledSetting(
                    cn, if (i == want) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP,
                )
            }
        }
        AppShortcuts.publish(ctx, want)
    }

    val brand = Brush.horizontalGradient(listOf(Color(0xFF38BDF8), Color(0xFF6C63FF), Color(0xFFB44CFF)))
}

/** The chosen logo as a rounded picture. */
@Composable
fun LogoImage(n: Int, size: Dp, modifier: Modifier = Modifier) {
    if (n == 0) {
        androidx.compose.foundation.layout.Box(
            modifier.size(size).clip(RoundedCornerShape(size / 4)).androidxBg(),
            contentAlignment = androidx.compose.ui.Alignment.Center,
        ) { androidx.compose.material3.Icon(I.LibraryMusic, null, tint = LocalSudo.current.onAccent, modifier = Modifier.size(size * 0.55f)) }
    } else Image(painterResource(Logos.drawable(n)), null, modifier.size(size).clip(RoundedCornerShape(size / 4)))
}

@Composable
private fun Modifier.androidxBg(): Modifier {
    val t = LocalSudo.current
    return this.then(Modifier.background(Brush.linearGradient(listOf(t.primary, t.secondary))))
}

/** "SUDO" in white + the second word in the brand gradient — the same look as the logo sheet. */
@Composable
fun Wordmark(first: String, second: String, size: TextUnit = 28.sp, firstColor: Color = Color(0xFFEDEFF7)) {
    val fam = Fonts.byKey("poppins").family
    // a name is written left to right in every language: mirrored, it read "PLAYSUDO"
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
        Row {
            Text(first, style = TextStyle(fontFamily = fam, fontWeight = FontWeight.Bold, fontSize = size, color = firstColor))
            Text(second, style = TextStyle(fontFamily = fam, fontWeight = FontWeight.Bold, fontSize = size, brush = Logos.brand))
        }
    }
}
