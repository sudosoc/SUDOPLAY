package com.sudosoc.sudoplay.ui

import com.sudosoc.sudoplay.R
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * The two theme collections. Every theme has its own three colours, its own rendered artwork (used as the cover of
 * songs that have none) and the player design that suits it.
 */
internal object Looks {
    private fun l(
        id: String, name: String, style: Style, bg: Long, surface: Long, accent: Long, accent2: Long?, art: Int, layout: PLayout,
    ) = Themes.look(id, name, style, bg, surface, accent, accent2, art, layout)

    val signature: List<AppTheme> get() = listOf(
        l("amoled", "AMOLED Black", Style.Signature, 0x050505, 0x171717, 0xA78BFA, null, R.drawable.art_amoled, PLayout.Cinema),
        l("midnight", "Midnight Blue", Style.Signature, 0x081426, 0x142849, 0x3882F6, null, R.drawable.art_midnight, PLayout.Orbit),
        l("haze", "Purple Haze", Style.Signature, 0x160F25, 0x30204A, 0xB78CFF, null, R.drawable.art_haze, PLayout.Frost),
        l("emerald", "Emerald Night", Style.Signature, 0x071A15, 0x123728, 0x34D399, null, R.drawable.art_emerald, PLayout.Tall),
        l("gold", "Obsidian Gold", Style.Signature, 0x111111, 0x28251E, 0xD6B66A, null, R.drawable.art_gold, PLayout.Ring),
        l("ivory", "Ivory Minimal", Style.Signature, 0xF5F0E6, 0xE6DED0, 0x34312D, null, R.drawable.art_ivory, PLayout.Neu),
        l("burgundy", "Burgundy Luxe", Style.Signature, 0x260E1A, 0x4A1C30, 0xD88AA5, null, R.drawable.art_burgundy, PLayout.Ring),
        l("graphite", "Graphite Metal", Style.Signature, 0x202328, 0x343A42, 0xC5C6D0, null, R.drawable.art_graphite, PLayout.Eclipse),
        l("frost", "Arctic Frost", Style.Signature, 0xF2F8FC, 0xDCEBF4, 0x159CC4, null, R.drawable.art_frost, PLayout.Neu),
        l("ocean", "Ocean Deep", Style.Signature, 0x062A32, 0x0D4650, 0x42D6C5, null, R.drawable.art_ocean, PLayout.Orbit),
        l("cyber", "Cyber Neon", Style.Signature, 0x090A12, 0x202033, 0x00F5FF, 0xFF3CAC, R.drawable.art_cyber, PLayout.Block),
        l("glass", "Glassmorphism", Style.Signature, 0x17263D, 0x283B56, 0xB8CCFF, null, R.drawable.art_glass, PLayout.Frost),
        l("synth", "Synthwave", Style.Signature, 0x1A1038, 0x462C91, 0xFF66BA, 0xFFAA55, R.drawable.art_synth, PLayout.Wave),
        l("aurora", "Aurora", Style.Signature, 0x071A23, 0x12383A, 0x51E8B2, 0x8B83FF, R.drawable.art_aurora, PLayout.Frost),
        l("coral", "Sunset Coral", Style.Signature, 0x2A1822, 0x56303A, 0xFF8068, 0xFFC09F, R.drawable.art_coral, PLayout.Wave),
        l("you", "Material You", Style.Signature, 0xF1EAF8, 0xD9C9EC, 0x7051BF, 0xC48BD8, R.drawable.art_you, PLayout.Frost),
        l("cassette", "Retro Cassette", Style.Signature, 0xF0E2C8, 0xD6A36A, 0x6B452D, null, R.drawable.art_cassette, PLayout.Edge),
        l("sakura", "Sakura", Style.Signature, 0xFFF1F5, 0xF5D2E0, 0xBA4D78, null, R.drawable.art_sakura, PLayout.Neu),
        l("calm", "Forest Calm", Style.Signature, 0xE8EFE4, 0xC6D5BF, 0x315A45, null, R.drawable.art_calm, PLayout.Quiet),
        l("mono", "Monochrome Studio", Style.Signature, 0x101114, 0x292B30, 0xF2F2F2, null, R.drawable.art_mono, PLayout.Cinema),
    )

    val premium: List<AppTheme> get() = listOf(
        l("p-gold", "Imperial Gold", Style.Premium, 0x0B0B0B, 0x1F1F1F, 0xD4AF37, 0xF7E7A3, R.drawable.art_p_gold, PLayout.Edge),
        l("p-purple", "Royal Purple", Style.Premium, 0x130B1F, 0x2A0F4F, 0xB67CFF, null, R.drawable.art_p_purple, PLayout.Ring),
        l("p-midnight", "Sapphire Night", Style.Premium, 0x0A1428, 0x102A56, 0x4DA8FF, null, R.drawable.art_p_midnight, PLayout.Orbit),
        l("p-emerald", "Emerald Luxury", Style.Premium, 0x071A14, 0x0F3D2E, 0x34D399, 0xB8FFD9, R.drawable.art_p_emerald, PLayout.Tall),
        l("p-crimson", "Crimson Elegance", Style.Premium, 0x1A0A0A, 0x3A0F0F, 0xFF604A, null, R.drawable.art_p_crimson, PLayout.Ring),
        l("p-aglass", "Aurora Glass", Style.Premium, 0x0F172A, 0x334155, 0x94A3FF, null, R.drawable.art_p_aglass, PLayout.Frost),
        l("p-platinum", "Platinum Minimal", Style.Premium, 0xF8FAFC, 0xE2E8F0, 0x64748B, 0xA9B8CC, R.drawable.art_p_platinum, PLayout.Neu),
        l("p-ocean", "Northern Waters", Style.Premium, 0x062A32, 0x0D4F5C, 0x20D5CE, 0x5B8CFF, R.drawable.art_p_ocean, PLayout.Orbit),
        l("p-sunset", "Sunset Dream", Style.Premium, 0x2A0F0F, 0x7C2D12, 0xF97316, 0xFDBA74, R.drawable.art_p_sunset, PLayout.Wave),
        l("p-neon", "Neon Nights", Style.Premium, 0x070A14, 0x1E1B4B, 0x00E5FF, 0xFF2D95, R.drawable.art_p_neon, PLayout.Block),
        l("p-sakura", "Sakura Harmony", Style.Premium, 0x2A0F1A, 0x4F172B, 0xF472B6, null, R.drawable.art_p_sakura, PLayout.Tall),
        l("p-vinyl", "Retro Vinyl", Style.Premium, 0x3E2723, 0x8D6E63, 0xD4A574, 0xF7E1B5, R.drawable.art_p_vinyl, PLayout.Eclipse),
        l("p-forest", "Misty Pines", Style.Premium, 0x183432, 0x385E3C, 0x7FAF8D, null, R.drawable.art_p_forest, PLayout.Quiet),
        l("p-lavender", "Lavender Dream", Style.Premium, 0x1B1038, 0x6B21A8, 0xC084FC, null, R.drawable.art_p_lavender, PLayout.Frost),
        l("p-steel", "Steel Gray", Style.Premium, 0x1F2937, 0x374151, 0x9CA3AF, null, R.drawable.art_p_steel, PLayout.Eclipse),
        l("p-you", "Violet You", Style.Premium, 0x6750A4, 0x8B78BA, 0xE0E7FF, 0xC3A8FF, R.drawable.art_p_you, PLayout.Frost),
        l("p-sungold", "Sunset Gold", Style.Premium, 0x151515, 0x3A2A20, 0xFACC15, 0xFF8A2A, R.drawable.art_p_sungold, PLayout.Edge),
        l("p-nebula", "Deep Purple", Style.Premium, 0x0B0223, 0x4C1D95, 0xA855F7, 0x4FC3FF, R.drawable.art_p_nebula, PLayout.Orbit),
        l("p-matrix", "Dark Matrix", Style.Premium, 0x00140A, 0x00351C, 0x00FF88, 0x00A86B, R.drawable.art_p_matrix, PLayout.Block),
        l("p-mono", "Monochrome Pro", Style.Premium, 0x111111, 0x444444, 0x9CA3AF, null, R.drawable.art_p_mono, PLayout.Quiet),
    )
}

private val family = HashMap<String, List<Int>>()

/**
 * The picture a song without a cover wears. Each song keeps its own, picked from the theme's artwork and the few
 * others closest to it in colour, so a library without covers is not one picture repeated.
 */
internal fun songArt(theme: AppTheme, songId: Long?): Int {
    if (theme.art == 0 || songId == null) return theme.art
    val near = synchronized(family) {
        family.getOrPut(theme.id + theme.primary.value) {
            fun far(o: AppTheme): Float {
                val a = theme.primary; val b = o.primary; val c = theme.surface; val d = o.surface
                return (a.red - b.red).let { it * it } + (a.green - b.green).let { it * it } + (a.blue - b.blue).let { it * it } +
                    (c.red - d.red).let { it * it } + (c.green - d.green).let { it * it } + (c.blue - d.blue).let { it * it }
            }
            val others = Themes.all.filter { it.art != 0 && it.art != theme.art && it.dark == theme.dark }.sortedBy(::far)
            // one of each scene: two colourings of the same picture would still look repeated
            (listOf(theme.art) + others.map { it.art }).distinct().take(5)
        }
    }
    return near[Math.floorMod(songId, near.size.toLong()).toInt()]
}

private val artCache = object : LruCache<Long, Bitmap>(12 * 1024) {
    override fun sizeOf(key: Long, value: Bitmap) = value.byteCount / 1024
}

/** A theme's artwork, decoded no larger than needed ([small] for list rows and cards) and kept for reuse. */
@Composable
internal fun rememberThemeArt(res: Int, small: Boolean): Bitmap? {
    val ctx = LocalContext.current
    return remember(res, small) {
        if (res == 0) null else {
            val key = res.toLong() * 2 + if (small) 1 else 0
            artCache.get(key) ?: BitmapFactory.decodeResource(
                ctx.resources, res,
                BitmapFactory.Options().apply { inScaled = false; inSampleSize = if (small) 4 else 1; if (small) inPreferredConfig = Bitmap.Config.RGB_565 },
            )?.also { artCache.put(key, it) }
        }
    }
}
