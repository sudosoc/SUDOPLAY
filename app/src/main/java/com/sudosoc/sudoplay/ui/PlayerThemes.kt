package com.sudosoc.sudoplay.ui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** Where the Now Playing page gets its background from. */
enum class PBg { App, ArtBlur, ArtGradient, FullBleed }

/**
 * A design for the player page. [layout] null means "whatever suits the app theme"; colours come from the app theme,
 * except for the designs that paint the page with the cover.
 */
@Immutable
data class PlayerTheme(
    val id: String,
    val name: String,
    val layout: PLayout? = null,
    val bg: PBg = PBg.App,
    val text: Color? = null,
    val dark: Boolean? = null,
)

object PlayerThemes {
    val all: List<PlayerTheme> = listOf(
        PlayerTheme("classic", "Follow the theme"),
        PlayerTheme("neu", "Porcelain", PLayout.Neu),
        PlayerTheme("ring", "Ring and waveform", PLayout.Ring),
        PlayerTheme("orbit", "Orbit", PLayout.Orbit),
        PlayerTheme("frost", "Frosted glass", PLayout.Frost),
        PlayerTheme("eclipse", "Eclipse vinyl", PLayout.Eclipse),
        PlayerTheme("wave", "Light wave", PLayout.Wave),
        PlayerTheme("tall", "Tall portrait", PLayout.Tall),
        PlayerTheme("cinema", "Cinema", PLayout.Cinema),
        PlayerTheme("edge", "Edge to edge", PLayout.Edge),
        PlayerTheme("block", "Neon block", PLayout.Block),
        PlayerTheme("quiet", "Quiet", PLayout.Quiet),
        PlayerTheme("blur", "Cover blur", PLayout.Stack, PBg.ArtBlur, text = Color.White, dark = true),
        PlayerTheme("color-match", "Cover colours", PLayout.Stack, PBg.ArtGradient, text = Color.White, dark = true),
        PlayerTheme("full-bleed", "Full cover", PLayout.Stack, PBg.FullBleed, text = Color.White, dark = true),
    )

    fun byId(id: String) = all.firstOrNull { it.id == id } ?: all[0]
}

/** The design the page really uses. */
fun layoutOf(pt: PlayerTheme, app: AppTheme) = pt.layout ?: app.layout

/** The theme the player page really uses: the design's own text colour laid over the app theme. */
fun effectiveTheme(app: AppTheme, pt: PlayerTheme): AppTheme =
    if (pt.text == null && pt.dark == null) app else app.copy(text = pt.text ?: app.text, dark = pt.dark ?: app.dark)
