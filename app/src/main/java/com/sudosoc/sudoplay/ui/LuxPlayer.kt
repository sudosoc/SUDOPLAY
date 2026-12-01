package com.sudosoc.sudoplay.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player

/** The progress bar each design uses when the user has not picked one. */
internal fun seekFor(layout: PLayout, chosen: String): String = if (chosen != "classic") chosen else when (layout) {
    PLayout.Neu -> "knob"
    PLayout.Ring -> "studio"
    PLayout.Orbit -> "glow"
    PLayout.Frost, PLayout.Tall, PLayout.Edge, PLayout.Stack -> "linedot"
    PLayout.Eclipse -> "bars"
    PLayout.Wave -> "neon"
    PLayout.Cinema -> "thick"
    PLayout.Block -> "segments"
    PLayout.Quiet -> "hairline"
}

/**
 * The pieces of the Now Playing page. Every design is an arrangement of the same pieces, so each one honours the
 * buttons the user chose, their order, the lyrics and queue views and the seek bar.
 */
internal class PlayerParts(
    val pt: PlayerTheme,
    val art: Bitmap?,
    val snap: PlayerSnapshot,
    val btn: PlayerButtons,
    val seekStyle: String,
    val mode: Int,
    val act: PlayerActions,
    val animated: Boolean,
    val interactive: Boolean,
    val onArtBounds: (Rect?) -> Unit,
    val middle: (@Composable BoxScope.() -> Unit)?,
    val abSlot: (@Composable () -> Unit)?,
    val extras: @Composable RowScope.() -> Unit,
    val header: String,
) {
    private val progress get() = if (snap.duration > 0) (snap.position.toFloat() / snap.duration).coerceIn(0f, 1f) else 0f

    // ------------------------------------------------------------------ top bar
    @Composable
    fun TopBar() {
        val t = LocalSudo.current
        val layout = layoutOf(pt, t)
        val round: Modifier = when (layout) {
            PLayout.Neu -> Modifier.padding(5.dp).raised(CircleShape, t.page(), t.dark, 4.dp)
            PLayout.Frost -> Modifier.padding(4.dp).glass(CircleShape, t.dark)
            else -> Modifier
        }
        @Composable
        fun button(onClick: () -> Unit, content: @Composable () -> Unit) =
            Box(Modifier.size(50.dp).then(round).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) { content() }

        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            button(act.onClose) { Glyph(I.KeyboardArrowDown, "Close player", t.text, 30.dp) }
            // the title takes whatever the buttons leave: fixed gaps squeezed it to one letter per line on narrow phones
            if (mode == 0) NowHeader(
                header, HeaderInfo(snap.title, snap.artist, snap.position, snap.duration, snap.playing, snap.index, snap.count, snap.next), animated && interactive,
                Modifier.weight(1f).padding(horizontal = 4.dp)
                    .then(if (interactive && header != "off") Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClickLabel = Tr.t("Change the top of the player"), onClick = act.onHeader) else Modifier),
            ) else Text(
                if (mode == 1) "Lyrics" else "Queue", color = t.text.copy(alpha = 0.8f),
                modifier = Modifier.weight(1f).padding(horizontal = 4.dp), fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            // the side-rail design keeps these two in its rail
            btn.top.filter { layout != PLayout.Wave && ((it == "lyrics" && btn.lyrics) || (it == "queue" && btn.queue)) }.forEach { id ->
                if (id == "lyrics") button(act.onLyrics) { Glyph(I.Lyrics, "Lyrics", if (mode == 1) t.primary else t.text) }
                else button(act.onQueue) { Glyph(I.QueueMusic, "Queue", if (mode == 2) t.primary else t.text) }
            }
            if (layout == PLayout.Wave && mode != 0) button(if (mode == 1) act.onLyrics else act.onQueue) { Glyph(I.Close, "Close", t.primary) }
            button(act.onMore) { Glyph(I.MoreVert, "More options", t.text) }
        }
    }

    // ------------------------------------------------------------------ shared pieces
    /** The big area in the middle: the design's cover, or the lyrics / queue. */
    @Composable
    private fun Stage(modifier: Modifier, content: @Composable BoxWithConstraintsScope.() -> Unit) {
        Box(modifier.fillMaxWidth().onGloballyPositioned { onArtBounds(if (mode == 0) it.boundsInRoot() else null) }, contentAlignment = Alignment.Center) {
            if (middle != null) Box(Modifier.fillMaxSize().padding(horizontal = 18.dp), contentAlignment = Alignment.Center, content = middle)
            else BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center, content = content)
        }
    }

    @Composable
    private fun FavButton(modifier: Modifier = Modifier) {
        val t = LocalSudo.current
        Box(Modifier.size(48.dp).then(modifier).clip(CircleShape).clickable(onClick = act.onFav), contentAlignment = Alignment.Center) {
            Glyph(if (snap.fav) I.Favorite else I.FavoriteBorder, "Favorite", if (snap.fav) t.primary else t.text)
        }
    }

    @Composable
    private fun AddButton(modifier: Modifier = Modifier) {
        val t = LocalSudo.current
        Box(Modifier.size(48.dp).then(modifier).clip(CircleShape).clickable(onClick = act.onAdd), contentAlignment = Alignment.Center) {
            Glyph(I.Add, "Add to playlist", t.text)
        }
    }

    @Composable
    private fun TitleText(modifier: Modifier, centered: Boolean, accentArtist: Boolean = false, big: Boolean = false) {
        val t = LocalSudo.current
        Column(modifier, horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start) {
            Text(
                snap.title, color = t.text, style = if (big) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(snap.artist, color = if (accentArtist) t.primary else t.text.copy(alpha = 0.62f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }

    /** Title at the start with the title-row buttons after it. */
    @Composable
    private fun TitleRow(button: Modifier = Modifier, big: Boolean = false) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TitleText(Modifier.weight(1f), centered = false, big = big)
            btn.title.forEach { id ->
                if (id == "fav" && btn.fav) FavButton(button)
                if (id == "add" && btn.playlist) AddButton(button)
            }
        }
    }

    @Composable
    private fun Seek(style: String = seekFor(PLayout.Stack, seekStyle)) {
        val dur = snap.duration.coerceAtLeast(1L).toFloat()
        SeekBar(
            style = style, progress = snap.position / dur, onChange = act.onSeek, onDone = act.onSeekDone,
            seed = snap.seed, interactive = interactive, animated = animated,
        )
    }

    @Composable
    private fun AbSlot() {
        val t = LocalSudo.current
        if (btn.ab) { if (abSlot != null) abSlot() else Text("A–B", color = t.text.copy(alpha = 0.7f), fontSize = 12.sp) }
    }

    @Composable
    private fun Times() {
        val t = LocalSudo.current
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(fmt(snap.position), color = t.text.copy(alpha = 0.6f), style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.weight(1f))
            AbSlot()
            Spacer(Modifier.weight(1f))
            Text(fmt(snap.duration), color = t.text.copy(alpha = 0.6f), style = MaterialTheme.typography.labelMedium)
        }
    }

    /** The row of transport buttons in the user's order. [side] and [play] give each design its own buttons. */
    @Composable
    private fun Transport(
        modifier: Modifier = Modifier,
        only: Set<String> = setOf("shuffle", "prev", "play", "next", "repeat"),
        side: Modifier = Modifier, skip: Modifier = side, skipSize: Dp = 34.dp,
        play: @Composable () -> Unit,
    ) {
        val t = LocalSudo.current
        Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            @Composable
            fun button(m: Modifier, onClick: () -> Unit, size: Dp, content: @Composable () -> Unit) =
                Box(Modifier.size(size).then(m).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) { content() }
            btn.transport.filter { it in only }.forEach { id ->
                when (id) {
                    "shuffle" -> if (btn.shuffle) button(side, act.onShuffle, 48.dp) { Glyph(I.Shuffle, "Shuffle", if (snap.shuffle) t.primary else t.text.copy(alpha = 0.65f), 22.dp) }
                    "prev" -> if (btn.prev) button(skip, act.onPrev, 56.dp) { Glyph(I.SkipPrevious, "Previous", t.text, skipSize) }
                    "play" -> play()
                    "next" -> if (btn.next) button(skip, act.onNext, 56.dp) { Glyph(I.SkipNext, "Next", t.text, skipSize) }
                    "repeat" -> if (btn.repeat) button(side, act.onRepeat, 48.dp) {
                        Glyph(
                            if (snap.repeat == Player.REPEAT_MODE_ONE) I.RepeatOne else I.Repeat, "Repeat",
                            if (snap.repeat == Player.REPEAT_MODE_OFF) t.text.copy(alpha = 0.65f) else t.primary, 22.dp,
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun Play(size: Dp, modifier: Modifier, tint: Color, icon: Dp = size * 0.52f) {
        Box(Modifier.size(size).then(modifier).clip(CircleShape).clickable(onClick = act.onPlay), contentAlignment = Alignment.Center) {
            Glyph(if (snap.playing) I.Pause else I.PlayArrow, if (snap.playing) "Pause" else "Play", tint, icon)
        }
    }

    /** The filled, glowing play button. */
    @Composable
    private fun GlowPlay(size: Dp = 74.dp) {
        val t = LocalSudo.current
        Box(Modifier.halo(t.primary.copy(alpha = 0.38f), 0.2f)) {
            Play(size, Modifier.clip(CircleShape).background(Brush.linearGradient(listOf(lerp(t.primary, Color.White, 0.16f), t.primary))), onColor(t.primary))
        }
    }

    private fun onColor(c: Color) = if (0.299f * c.red + 0.587f * c.green + 0.114f * c.blue > 0.6f) Color(0xE6000000) else Color.White

    /** Speed, equalizer and sleep timer. */
    @Composable
    private fun Chips(modifier: Modifier = Modifier) {
        if (btn.anyChip) Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically, content = extras)
    }

    // ------------------------------------------------------------------ the designs
    @Composable
    fun Body(column: ColumnScope) = with(column) {
        val t = LocalSudo.current
        when (layoutOf(pt, t)) {
            PLayout.Stack -> StackDesign(this)
            PLayout.Neu -> NeuDesign(this)
            PLayout.Ring -> RingDesign(this)
            PLayout.Orbit -> OrbitDesign(this)
            PLayout.Frost -> FrostDesign(this)
            PLayout.Eclipse -> EclipseDesign(this)
            PLayout.Wave -> WaveDesign(this)
            PLayout.Tall -> TallDesign(this)
            PLayout.Cinema -> CinemaDesign(this)
            PLayout.Edge -> EdgeDesign(this)
            PLayout.Block -> BlockDesign(this)
            PLayout.Quiet -> QuietDesign(this)
        }
    }

    @Composable
    private fun StackDesign(c: ColumnScope) = with(c) {
        Stage(Modifier.weight(1f).padding(horizontal = 24.dp)) {
            val side = minOf(this.maxWidth, this.maxHeight)
            if (pt.bg != PBg.FullBleed) Cover(art, Modifier.size(side).shadow(20.dp, RoundedCornerShape(26.dp)).clip(RoundedCornerShape(26.dp)))
        }
        Column(Modifier.padding(horizontal = 24.dp)) {
            Spacer(Modifier.height(16.dp))
            TitleRow()
            Seek(seekFor(PLayout.Stack, seekStyle))
            Times()
            Transport(Modifier.padding(vertical = 10.dp)) { GlowPlay() }
            Chips(Modifier.padding(bottom = 8.dp))
        }
    }

    @Composable
    private fun NeuDesign(c: ColumnScope) = with(c) {
        val t = LocalSudo.current
        val page = t.page()
        val round = Modifier.raised(CircleShape, page, t.dark, 5.dp)
        Stage(Modifier.weight(1f).padding(horizontal = 30.dp)) {
            val side = minOf(maxWidth, maxHeight - 18.dp)
            Box(Modifier.size(side).raised(RoundedCornerShape(38.dp), page, t.dark, 11.dp).padding(10.dp)) {
                Cover(art, Modifier.fillMaxSize().clip(RoundedCornerShape(30.dp)))
            }
        }
        Column(Modifier.padding(horizontal = 28.dp)) {
            Spacer(Modifier.height(14.dp))
            TitleRow(Modifier.padding(start = 4.dp).raised(CircleShape, page, t.dark, 4.dp))
            Spacer(Modifier.height(8.dp))
            Seek(seekFor(PLayout.Neu, seekStyle))
            Times()
            Transport(Modifier.padding(vertical = 14.dp), side = round, skipSize = 28.dp) {
                Play(78.dp, Modifier.raised(CircleShape, page, t.dark, 8.dp), t.primary, 36.dp)
            }
            if (btn.anyChip) Chips(Modifier.padding(bottom = 12.dp).raised(RoundedCornerShape(26.dp), page, t.dark, 6.dp).padding(vertical = 8.dp))
        }
    }

    @Composable
    private fun RingDesign(c: ColumnScope) = with(c) {
        val t = LocalSudo.current
        Stage(Modifier.weight(1f).padding(horizontal = 20.dp)) {
            RingCover(art, minOf(maxWidth, maxHeight), progress, from = -90f, sweep = 360f, ticks = false)
        }
        Column(Modifier.padding(horizontal = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(10.dp))
            TitleText(Modifier.fillMaxWidth(), centered = true, big = true)
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(t.text.copy(alpha = 0.09f)).padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (btn.playlist) AddButton(Modifier.padding(horizontal = 6.dp))
                if (btn.fav) FavButton(Modifier.padding(horizontal = 6.dp))
                if (btn.queue) Box(Modifier.padding(horizontal = 6.dp).size(48.dp).clip(CircleShape).clickable(onClick = act.onQueue), contentAlignment = Alignment.Center) {
                    Glyph(I.QueueMusic, "Queue", t.primary)
                }
            }
            Spacer(Modifier.height(10.dp))
            Seek(seekFor(PLayout.Ring, seekStyle))
            Times()
            Transport(Modifier.padding(vertical = 8.dp)) { GlowPlay() }
            Chips(Modifier.padding(bottom = 8.dp))
        }
    }

    @Composable
    private fun OrbitDesign(c: ColumnScope) = with(c) {
        val t = LocalSudo.current
        Stage(Modifier.weight(1f).padding(horizontal = 18.dp)) {
            val side = minOf(maxWidth, maxHeight)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                RingCover(art, side, progress, from = 135f, sweep = 270f, ticks = true)
            }
        }
        Column(Modifier.padding(horizontal = 26.dp)) {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TitleText(Modifier.weight(1f), centered = false, big = true)
                if (btn.fav) FavButton()
            }
            Seek(seekFor(PLayout.Orbit, seekStyle))
            Times()
            val soft = Modifier.background(t.text.copy(alpha = 0.06f), CircleShape).border(1.dp, t.text.copy(alpha = 0.10f), CircleShape)
            Transport(Modifier.padding(vertical = 8.dp), side = soft, skipSize = 28.dp) {
                Box(Modifier.halo(t.primary.copy(alpha = 0.32f), 0.2f)) {
                    Play(76.dp, Modifier.background(lerp(t.bgBottom, t.primary, 0.16f), CircleShape).border(1.6.dp, Brush.linearGradient(listOf(t.primary, t.secondary)), CircleShape), t.text)
                }
            }
            if (btn.playlist || btn.lyrics) Row(
                Modifier.fillMaxWidth().padding(bottom = 8.dp).height(50.dp).clip(RoundedCornerShape(18.dp))
                    .background(t.text.copy(alpha = 0.06f)).border(1.dp, t.text.copy(alpha = 0.08f), RoundedCornerShape(18.dp)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (btn.playlist) LabelButton(I.PlaylistAdd, "Add to playlist", Modifier.weight(1f), act.onAdd)
                if (btn.playlist && btn.lyrics) Box(Modifier.width(1.dp).fillMaxHeight(0.55f).background(t.text.copy(alpha = 0.14f)))
                if (btn.lyrics) LabelButton(I.Lyrics, "Lyrics", Modifier.weight(1f), act.onLyrics)
            }
            Chips(Modifier.padding(bottom = 8.dp))
        }
    }

    @Composable
    private fun LabelButton(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
        val t = LocalSudo.current
        Row(modifier.fillMaxHeight().clickable(onClick = onClick), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Glyph(icon, null, t.text.copy(alpha = 0.85f), 20.dp)
            Spacer(Modifier.width(8.dp))
            Text(label, color = t.text.copy(alpha = 0.85f), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }

    @Composable
    private fun FrostDesign(c: ColumnScope) = with(c) {
        val t = LocalSudo.current
        Stage(Modifier.weight(1f).padding(horizontal = 30.dp)) {
            val side = minOf(this.maxWidth, this.maxHeight)
            Cover(art, Modifier.size(side).shadow(26.dp, RoundedCornerShape(30.dp)).clip(RoundedCornerShape(30.dp)).border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(30.dp)))
        }
        Column(Modifier.padding(horizontal = 28.dp)) {
            Spacer(Modifier.height(18.dp))
            TitleRow(Modifier.padding(start = 6.dp).glass(CircleShape, t.dark), big = true)
            Spacer(Modifier.height(6.dp))
            Seek(seekFor(PLayout.Frost, seekStyle))
            Times()
            Transport(Modifier.padding(vertical = 10.dp)) {
                Box(Modifier.halo(Color.White.copy(alpha = if (t.dark) 0.22f else 0.5f), 0.18f)) {
                    Play(74.dp, Modifier.background(Color.White, CircleShape), if (t.dark) lerp(t.bgTop, t.primary, 0.35f) else t.primary)
                }
            }
            if (btn.anyChip) Chips(Modifier.padding(bottom = 12.dp).glass(RoundedCornerShape(24.dp), t.dark).padding(vertical = 8.dp))
        }
    }

    @Composable
    private fun EclipseDesign(c: ColumnScope) = with(c) {
        val t = LocalSudo.current
        val page = lerp(t.bgTop, t.bgBottom, 0.6f)
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (btn.fav) FavButton() else Spacer(Modifier.size(48.dp))
            TitleText(Modifier.weight(1f).padding(horizontal = 6.dp), centered = true, big = true)
            if (btn.playlist) AddButton() else Spacer(Modifier.size(48.dp))
        }
        Stage(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            EclipseDisc(art, minOf(maxWidth, maxHeight), snap.playing, animated)
        }
        Column(Modifier.padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(fmt(snap.position), color = t.text.copy(alpha = 0.7f), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(end = 10.dp))
                Box(Modifier.weight(1f)) { Seek(seekFor(PLayout.Eclipse, seekStyle)) }
                Text(fmt(snap.duration), color = t.text.copy(alpha = 0.7f), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 10.dp))
            }
            AbSlot()
            val knob = Modifier.raised(CircleShape, page, t.dark, 5.dp)
            Transport(Modifier.padding(vertical = 14.dp), side = Modifier, skip = knob, skipSize = 26.dp) {
                Box(Modifier.raised(CircleShape, page, t.dark, 8.dp).padding(7.dp)) {
                    Play(68.dp, Modifier.raised(CircleShape, page, t.dark, 3.dp).border(1.dp, t.primary.copy(alpha = 0.5f), CircleShape), t.primary)
                }
            }
            Chips(Modifier.padding(bottom = 8.dp))
        }
    }

    @Composable
    private fun WaveDesign(c: ColumnScope) = with(c) {
        val t = LocalSudo.current
        Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(fmt(snap.position), color = t.text.copy(alpha = 0.75f), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(end = 12.dp))
            Box(Modifier.weight(1f)) { Seek(seekFor(PLayout.Wave, seekStyle)) }
            Text(fmt(snap.duration), color = t.text.copy(alpha = 0.75f), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 12.dp))
        }
        Box(Modifier.align(Alignment.CenterHorizontally)) { AbSlot() }
        Transport(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            skip = Modifier.background(t.text.copy(alpha = 0.08f), CircleShape), skipSize = 28.dp,
        ) {
            Box(Modifier.halo(t.text.copy(alpha = 0.20f), 0.35f)) { Play(84.dp, Modifier.background(t.text.copy(alpha = 0.13f), CircleShape), t.text) }
        }
        TitleText(Modifier.fillMaxWidth().padding(horizontal = 26.dp, vertical = 6.dp), centered = false, big = true)
        Row(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp, bottom = 8.dp)) {
            Stage(Modifier.weight(1f).fillMaxHeight()) {
                // the cover sits against the leading edge of the screen
                val side = minOf(maxWidth, maxHeight)
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                    Cover(art, Modifier.size(side).shadow(24.dp).clip(RoundedCornerShape(topEnd = 18.dp, bottomEnd = 18.dp)))
                }
            }
            Column(Modifier.fillMaxHeight().width(66.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceEvenly) {
                if (btn.fav) FavButton()
                if (btn.playlist) AddButton()
                if (btn.lyrics) RailButton(I.Lyrics, "Lyrics", mode == 1, act.onLyrics)
                if (btn.queue) RailButton(I.QueueMusic, "Queue", mode == 2, act.onQueue)
            }
        }
        Chips(Modifier.padding(horizontal = 18.dp, vertical = 6.dp))
    }

    @Composable
    private fun RailButton(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
        val t = LocalSudo.current
        IconButton(onClick) { Glyph(icon, label, if (on) t.primary else t.text) }
    }

    @Composable
    private fun TallDesign(c: ColumnScope) = with(c) {
        val t = LocalSudo.current
        Stage(Modifier.weight(1f).padding(horizontal = 20.dp)) {
            val shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 52.dp, bottomEnd = 52.dp)
            Box(Modifier.fillMaxSize().shadow(24.dp, shape).clip(shape)) {
                Cover(art, Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.85f))))
                Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 16.dp, vertical = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    CompositionLocalProviderWhite {
                        if (btn.playlist) AddButton() else Spacer(Modifier.size(48.dp))
                        TitleText(Modifier.weight(1f), centered = true, big = true)
                        if (btn.fav) FavButton() else Spacer(Modifier.size(48.dp))
                    }
                }
            }
        }
        Column(Modifier.padding(horizontal = 28.dp)) {
            Spacer(Modifier.height(14.dp))
            Seek(seekFor(PLayout.Tall, seekStyle))
            Times()
            Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                // the groove the three main buttons sit in
                Box(Modifier.fillMaxWidth(0.66f).height(58.dp).clip(RoundedCornerShape(50)).background(t.text.copy(alpha = 0.07f)).border(1.dp, t.text.copy(alpha = 0.08f), RoundedCornerShape(50)))
                Transport(skipSize = 28.dp) { GlowPlay(76.dp) }
            }
            Chips(Modifier.padding(bottom = 8.dp))
        }
    }

    @Composable
    private fun CompositionLocalProviderWhite(content: @Composable () -> Unit) {
        val t = LocalSudo.current
        // words laid over the picture stay light whatever the theme
        val over = t.copy(text = Color.White, primary = if (t.dark) t.primary else lerp(t.primary, Color.White, 0.55f))
        androidx.compose.runtime.CompositionLocalProvider(LocalSudo provides over, content = content)
    }

    @Composable
    private fun CinemaDesign(c: ColumnScope) = with(c) {
        val t = LocalSudo.current
        Stage(Modifier.weight(1f)) { CinemaCover(art, this.maxWidth, this.maxHeight) }
        Column(Modifier.padding(horizontal = 30.dp)) {
            Spacer(Modifier.height(20.dp))
            TitleRow(big = true)
            Spacer(Modifier.height(8.dp))
            Seek(seekFor(PLayout.Cinema, seekStyle))
            Times()
            val ring = Modifier.background(t.text.copy(alpha = 0.05f), CircleShape).border(1.dp, t.text.copy(alpha = 0.22f), CircleShape)
            Transport(Modifier.padding(vertical = 12.dp), side = Modifier, skip = ring, skipSize = 26.dp) {
                Box(Modifier.halo(t.text.copy(alpha = 0.25f), 0.22f)) { Play(78.dp, Modifier.background(t.text, CircleShape), t.bgBottom) }
            }
            Chips(Modifier.padding(bottom = 10.dp))
        }
    }

    @Composable
    private fun EdgeDesign(c: ColumnScope) = with(c) {
        Stage(Modifier.weight(1f)) {
            val h = minOf(maxHeight, maxWidth * 1.12f)
            // the picture melts into the page instead of stopping at a hard line
            Cover(art, Modifier.fillMaxWidth().height(h).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
                drawContent()
                drawRect(Brush.verticalGradient(0.72f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
            })
        }
        Column(Modifier.padding(horizontal = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(10.dp))
            Seek(seekFor(PLayout.Edge, seekStyle))
            Times()
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (btn.playlist) AddButton() else Spacer(Modifier.size(48.dp))
                TitleText(Modifier.weight(1f), centered = true, accentArtist = true, big = true)
                if (btn.fav) FavButton() else Spacer(Modifier.size(48.dp))
            }
            val t = LocalSudo.current
            Transport(Modifier.padding(vertical = 14.dp), skipSize = 38.dp) { Play(72.dp, Modifier, t.primary, 60.dp) }
            Chips(Modifier.padding(bottom = 8.dp))
        }
    }

    @Composable
    private fun BlockDesign(c: ColumnScope) = with(c) {
        val t = LocalSudo.current
        val frame = CutCornerShape(topStart = 26.dp, topEnd = 26.dp, bottomStart = 8.dp, bottomEnd = 8.dp)
        Stage(Modifier.weight(1f).padding(horizontal = 30.dp)) {
            val side = minOf(maxWidth, maxHeight - 6.dp)
            Column(
                Modifier.size(side, minOf(maxHeight, side * 1.12f)).clip(frame).background(t.surface.copy(alpha = 0.92f)).border(1.dp, t.primary.copy(alpha = 0.5f), frame).padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.fillMaxWidth(0.4f).height(5.dp).background(t.primary))
                Spacer(Modifier.height(8.dp))
                Cover(art, Modifier.weight(1f).fillMaxWidth().clip(CutCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp)))
            }
        }
        Column(Modifier.padding(horizontal = 24.dp)) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (btn.playlist) AddButton(Modifier.background(t.surface, CutCornerShape(topStart = 14.dp)))
                TitleText(Modifier.weight(1f).padding(horizontal = 6.dp).clip(BlockShape).background(t.surface).border(1.dp, t.primary.copy(alpha = 0.35f), BlockShape).padding(vertical = 8.dp, horizontal = 12.dp), centered = true)
                if (btn.fav) FavButton(Modifier.background(t.surface, CutCornerShape(topEnd = 14.dp)))
            }
            Spacer(Modifier.height(6.dp))
            Seek(seekFor(PLayout.Block, seekStyle))
            Times()
            Transport(Modifier.padding(vertical = 8.dp).clip(BlockShape).background(t.surface.copy(alpha = 0.9f)), skipSize = 30.dp) {
                Box(
                    Modifier.size(width = 82.dp, height = 70.dp).clip(BlockShape).background(t.primary).clickable(onClick = act.onPlay),
                    contentAlignment = Alignment.Center,
                ) { Glyph(if (snap.playing) I.Pause else I.PlayArrow, if (snap.playing) "Pause" else "Play", onColor(t.primary), 40.dp) }
            }
            Chips(Modifier.padding(bottom = 8.dp))
        }
    }

    @Composable
    private fun QuietDesign(c: ColumnScope) = with(c) {
        val t = LocalSudo.current
        Stage(Modifier.weight(1f).padding(horizontal = 34.dp)) {
            val side = minOf(this.maxWidth, this.maxHeight)
            Cover(art, Modifier.size(side).shadow(14.dp, RoundedCornerShape(14.dp)).clip(RoundedCornerShape(14.dp)))
        }
        Column(Modifier.padding(horizontal = 34.dp)) {
            Spacer(Modifier.height(18.dp))
            TitleRow()
            Spacer(Modifier.height(8.dp))
            Seek(seekFor(PLayout.Quiet, seekStyle))
            Times()
            Transport(Modifier.padding(vertical = 22.dp), skipSize = 40.dp) { Play(68.dp, Modifier, t.text, 56.dp) }
            Chips(Modifier.padding(bottom = 10.dp))
        }
    }
}
