package com.sudosoc.sudoplay.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.remember
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/** The collections themes are grouped in; it also decides how surfaces (cards, mini player, bars) are drawn. */
enum class Style(val label: String) { Signature("Signature"), Premium("Premium"), Basic("Basics") }

/** The shape of the Now Playing page. */
enum class PLayout { Stack, Neu, Ring, Orbit, Frost, Eclipse, Wave, Tall, Cinema, Edge, Block, Quiet }

@Immutable
data class AppTheme(
    val id: String,
    val name: String,
    val dark: Boolean,
    val style: Style,
    val bgTop: Color,
    val bgBottom: Color,
    val surface: Color,
    val primary: Color,
    val secondary: Color,
    val text: Color,
    val dynamic: Boolean = false,
    /** The theme's artwork (a drawable), or 0. */
    val art: Int = 0,
    val layout: PLayout = PLayout.Frost,
)

private fun c(hex: Long) = Color(hex or 0xFF000000)

object Themes {
    /** A theme from its three colours: background, raised surface and accent. */
    internal fun look(
        id: String, name: String, style: Style, bg: Long, surface: Long, accent: Long, accent2: Long?, art: Int, layout: PLayout,
    ): AppTheme {
        val b = c(bg); val s = c(surface); val a = c(accent)
        val dark = b.luminance() < 0.4f
        return if (dark) AppTheme(
            id, name, true, style, bgTop = lerp(b, s, 0.7f), bgBottom = b, surface = s, primary = a,
            secondary = accent2?.let(::c) ?: lerp(a, Color.White, 0.35f), text = lerp(Color.White, a, 0.05f), art = art, layout = layout,
        ) else AppTheme(
            id, name, false, style, bgTop = b, bgBottom = lerp(b, s, 0.75f), surface = lerp(b, Color.White, 0.55f), primary = a,
            secondary = accent2?.let(::c) ?: lerp(a, Color.Black, 0.2f), text = lerp(a, Color.Black, 0.72f), art = art, layout = layout,
        )
    }

    private fun basic(
        id: String, name: String, dark: Boolean, top: Long, bottom: Long, surface: Long, primary: Long, secondary: Long, text: Long,
        dynamic: Boolean = false,
    ) = AppTheme(id, name, dark, Style.Basic, c(top), c(bottom), c(surface), c(primary), c(secondary), c(text), dynamic, layout = PLayout.Stack)

    val all: List<AppTheme> by lazy {
        Looks.signature + Looks.premium + listOf(
            basic("wallpaper", "Material You (wallpaper)", true, 0x101014, 0x1B1B22, 0x24242C, 0x9FC2FF, 0xCFBCFF, 0xE6E6EE, dynamic = true),
            basic("black", "Pure Black", true, 0x000000, 0x000000, 0x111113, 0x00E5A8, 0x00B8FF, 0xFFFFFF),
            basic("paper", "Paper", false, 0xF7F5F0, 0xEDE9E0, 0xFFFFFF, 0x2B5CFF, 0xFF8A3D, 0x1B1B1F),
            basic("nord", "Nord", true, 0x2E3440, 0x3B4252, 0x434C5E, 0x88C0D0, 0x81A1C1, 0xECEFF4),
            basic("dracula", "Dracula", true, 0x282A36, 0x1E1F29, 0x343746, 0xBD93F9, 0xFF79C6, 0xF8F8F2),
            basic("tokyo", "Tokyo Night", true, 0x1A1B26, 0x16161E, 0x24283B, 0x7AA2F7, 0xBB9AF7, 0xC0CAF5),
        )
    }

    /** Themes grouped by collection, in display order. */
    val groups: List<Pair<Style, List<AppTheme>>> by lazy { Style.entries.map { st -> st to all.filter { it.style == st } } }

    fun byId(id: String) = all.firstOrNull { it.id == id } ?: all[0]
}

/** Icon/text colour that stays readable on a primary→secondary gradient fill. */
val AppTheme.onAccent: Color
    get() = if ((primary.luminance() + secondary.luminance()) / 2f > 0.45f) Color.Black.copy(alpha = 0.85f) else Color.White

val LocalSudo = staticCompositionLocalOf<AppTheme> { Themes.all[0] }

@Composable
fun SudoPlayTheme(
    themeId: String, cover: android.graphics.Bitmap? = null,
    fontKey: String = "default", fontScalePct: Int = 100, textHex: String = "", accentHex: String = "",
    content: @Composable () -> Unit,
) {
    val ctx = LocalContext.current
    var t = Themes.byId(themeId)
    if (t.dynamic && Build.VERSION.SDK_INT >= 31) {
        val dark = isSystemInDarkTheme()
        val cs = if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        t = t.copy(
            dark = dark, bgTop = cs.background, bgBottom = cs.surfaceVariant, surface = cs.surfaceContainer,
            primary = cs.primary, secondary = cs.tertiary, text = cs.onBackground,
        )
    }
    if (cover != null) {
        val ct = remember(cover, t.id) { coverTheme(t, cover) }
        val spec = tween<Color>(700)
        t = t.copy(
            dark = true,
            bgTop = animateColorAsState(ct.bgTop, spec, label = "c1").value, bgBottom = animateColorAsState(ct.bgBottom, spec, label = "c2").value,
            surface = animateColorAsState(ct.surface, spec, label = "c3").value, primary = animateColorAsState(ct.primary, spec, label = "c4").value,
            secondary = animateColorAsState(ct.secondary, spec, label = "c5").value, text = animateColorAsState(ct.text, spec, label = "c6").value,
        )
    }
    // the user's own text / accent colors win over the theme (and over cover colors)
    Fonts.parse(textHex)?.let { t = t.copy(text = it) }
    Fonts.parse(accentHex)?.let { t = t.copy(primary = it) }
    val onPrimary = if (t.primary.luminance() > 0.5f) Color.Black else Color.White
    val scheme = (if (t.dark) darkColorScheme() else lightColorScheme()).copy(
        primary = t.primary, onPrimary = onPrimary,
        secondary = t.secondary, background = t.bgTop, onBackground = t.text,
        surface = t.surface, onSurface = t.text,
        surfaceVariant = t.surface, onSurfaceVariant = t.text.copy(alpha = 0.7f),
        surfaceContainer = t.surface, surfaceContainerHigh = t.surface, surfaceContainerHighest = t.surface,
        outline = t.text.copy(alpha = 0.3f),
    )

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            ctx.findActivity()?.window?.let { w ->
                WindowCompat.getInsetsController(w, view).apply {
                    isAppearanceLightStatusBars = !t.dark
                    isAppearanceLightNavigationBars = !t.dark
                }
            }
        }
    }
    val family = Fonts.byKey(fontKey).family
    val base = androidx.compose.material3.Typography()
    fun androidx.compose.ui.text.TextStyle.f() = if (family == null) this else copy(fontFamily = family)
    val typo = if (family == null) base else base.copy(
        displayLarge = base.displayLarge.f(), displayMedium = base.displayMedium.f(), displaySmall = base.displaySmall.f(),
        headlineLarge = base.headlineLarge.f(), headlineMedium = base.headlineMedium.f(), headlineSmall = base.headlineSmall.f(),
        titleLarge = base.titleLarge.f(), titleMedium = base.titleMedium.f(), titleSmall = base.titleSmall.f(),
        bodyLarge = base.bodyLarge.f(), bodyMedium = base.bodyMedium.f(), bodySmall = base.bodySmall.f(),
        labelLarge = base.labelLarge.f(), labelMedium = base.labelMedium.f(), labelSmall = base.labelSmall.f(),
    )
    val d = androidx.compose.ui.platform.LocalDensity.current
    val dens = if (fontScalePct == 100) d else androidx.compose.ui.unit.Density(d.density, d.fontScale * fontScalePct / 100f)
    CompositionLocalProvider(LocalSudo provides t, androidx.compose.ui.platform.LocalDensity provides dens) {
        MaterialTheme(colorScheme = scheme, typography = typo) {
            androidx.compose.material3.ProvideTextStyle(androidx.compose.material3.LocalTextStyle.current.f(), content)
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
