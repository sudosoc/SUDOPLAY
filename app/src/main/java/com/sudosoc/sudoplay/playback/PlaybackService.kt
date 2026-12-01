@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.sudosoc.sudoplay.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.common.util.BitmapLoader
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.LibraryResult
import androidx.media3.common.MediaItem
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.SettableFuture
import androidx.media3.session.SessionCommand
import androidx.media3.session.CommandButton
import com.sudosoc.sudoplay.R
import com.sudosoc.sudoplay.data.PlaylistStore
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.sudosoc.sudoplay.data.FxState
import java.util.concurrent.Callable
import kotlin.math.pow
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class PlaybackService : MediaLibraryService() {
    private var session: MediaLibrarySession? = null
    private val car by lazy { CarLibrary(applicationContext) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Library reads happen off the main thread. */
    private fun <T> background(block: suspend () -> T): ListenableFuture<T> {
        val out = SettableFuture.create<T>()
        scope.launch { try { out.set(block()) } catch (e: Throwable) { out.setException(e) } }
        return out
    }
    private val handler = Handler(Looper.getMainLooper())
    private var fading = false
    private var fadeStart = 0L
    private var fadeLen = 15_000L
    private var sleepMul = 1f
    private lateinit var crossfade: Crossfader
    private val tailProcessor = FxProcessor(analyse = false)
    private var xfSecs = 0
    private var rgOn = true
    private val sleepRunnable = Runnable {
        session?.player?.pause()
        fading = false
        sleepMul = 1f
        applyVolume()
    }
    private val fadeStep = object : Runnable {
        override fun run() {
            if (!fading) return
            val f = ((System.currentTimeMillis() - fadeStart).toFloat() / fadeLen).coerceIn(0f, 1f)
            sleepMul = 1f - f
            applyVolume()
            if (f < 1f) handler.postDelayed(this, 200)
        }
    }
    private fun baseVolume(): Float = lastFx?.let { if (it.enabled && it.preOn) 10f.pow(it.preamp / 200f).coerceIn(0f, 1f) else 1f } ?: 1f
    private fun applyVolume() {
        val v = baseVolume() * sleepMul
        exo.volume = (v * crossfade.mainMul).coerceIn(0f, 1f)
        crossfade.tailPlayer?.volume = (v * crossfade.tailMul).coerceIn(0f, 1f)
    }
    private fun gainFor(id: String): Float = if (rgOn) 10f.pow((FxBus.gains[id] ?: 0f) / 20f) else 1f

    /** Runs while playing: the crossfade and the per-song loudness gain. */
    private fun kick() { handler.removeCallbacks(tick); handler.post(tick) }
    private val tick = object : Runnable {
        override fun run() {
            val p = exo
            val id = p.currentMediaItem?.mediaId
            FxBus.targetGain = if (id != null) gainFor(id) else 1f
            val before = crossfade.mainMul
            crossfade.tick(xfSecs * 1000L)
            if (crossfade.mixing || before != crossfade.mainMul) applyVolume()
            if (p.isPlaying || crossfade.mixing) {
                if (System.currentTimeMillis() - savedAt > 5_000) saveQueue()
                handler.removeCallbacks(this)       // a song change during this pass may already have queued one
                handler.postDelayed(this, if (crossfade.mixing) 50 else 120)
            }
        }
    }
    private fun stopCrossfade() { crossfade.cancel(); applyVolume() }
    private var savedAt = 0L
    private fun saveQueue() {
        savedAt = System.currentTimeMillis()
        QueueStore.save(getSharedPreferences("sudoplay", MODE_PRIVATE), exo)
    }
    private fun startFade() { fading = true; fadeStart = System.currentTimeMillis(); handler.post(fadeStep) }
    private fun cancelSleep() {
        handler.removeCallbacks(sleepRunnable); handler.removeCallbacks(fadeStep); handler.removeCallbacks(startFadeRunnable)
        if (fading) { fading = false; sleepMul = 1f; applyVolume() }
    }
    private val startFadeRunnable = Runnable { startFade() }

    // audio effects live here so they survive the activity being closed
    private var eq: Equalizer? = null
    private var bass: BassBoost? = null
    private var virt: Virtualizer? = null
    private var loud: LoudnessEnhancer? = null
    private var lastFx: FxState? = null
    private lateinit var exo: ExoPlayer
    private val fxProcessor = FxProcessor()

    override fun onCreate() {
        super.onCreate()
        val player = newPlayer(fxProcessor, handleFocus = true)
        exo = player
        crossfade = Crossfader(player, { newPlayer(tailProcessor, handleFocus = false).also { it.audioSessionId = player.audioSessionId } }, ::gainFor, { tailProcessor.fixedGain = it })
        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                crossfade.tailPlayer?.audioSessionId = audioSessionId
                attachEffects(audioSessionId)
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                handler.removeCallbacks(tick)
                if (isPlaying) kick() else applyVolume()
            }
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) { kick(); updateButtons() }
            // a skip, a seek, a pause or a new queue ends a running crossfade (its own move to the next song is ignored)
            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) = stopCrossfade()
            override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) { if (playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE) stopCrossfade() }
            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) { if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED && !crossfade.mixing) stopCrossfade() }
            override fun onEvents(player: Player, events: Player.Events) {
                if (events.containsAny(Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED, Player.EVENT_PLAY_WHEN_READY_CHANGED)) updateButtons()
                if (events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_POSITION_DISCONTINUITY)) saveQueue()
                if (events.containsAny(Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_MEDIA_METADATA_CHANGED)) {
                    com.sudosoc.sudoplay.widget.WidgetUpdater.publish(applicationContext, player)
                }
            }
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (!playWhenReady) stopCrossfade()
                // the "end of song" sleep timer is one-shot
                if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) exo.pauseAtEndOfMediaItems = false
            }
        })
        attachEffects(player.audioSessionId)
        // the service owns the saved sound: it is applied even when playback starts from a widget or headset, with the app closed
        getSharedPreferences("sudoplay", MODE_PRIVATE).let { p ->
            applyFx(FxState.load(p))
            exo.skipSilenceEnabled = p.getBoolean("p_skip_silence", false)
            xfSecs = p.getInt("p_xfade", 0)
            rgOn = p.getBoolean("p_rg", true)
        }
        val open = Intent(this, com.sudosoc.sudoplay.MainActivity::class.java)
            .setAction(com.sudosoc.sudoplay.MainActivity.ACTION_OPEN_PLAYER)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val tap = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        session = MediaLibrarySession.Builder(this, player, Callback())
            .setSessionActivity(tap)
            .setBitmapLoader(SudoBitmapLoader(this))
            .build()
        playlists.onChange = { handler.post { updateButtons() } }
        updateButtons()
        // the status bar shows the chosen logo (without this, the player library's own default picture)
        notifications.setSmallIcon(com.sudosoc.sudoplay.ui.Logos.smallIcon(this))
        setMediaNotificationProvider(notifications)
        getSharedPreferences("sudoplay", MODE_PRIVATE).registerOnSharedPreferenceChangeListener(logoWatch)
    }

    private val notifications by lazy { androidx.media3.session.DefaultMediaNotificationProvider(this) }
    private val logoWatch = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "app_logo") notifications.setSmallIcon(com.sudosoc.sudoplay.ui.Logos.smallIcon(this))
        if (key == NotifButton.KEY_FIRST || key == NotifButton.KEY_SECOND) handler.post { updateButtons() }
    }

    // ---- the favorite button on the notification, the lock screen and in the car ----
    private val playlists by lazy { PlaylistStore.shared(applicationContext) }
    private var shownButtons: List<Pair<String, Int>>? = null

    /** The song playing now, when it is one that can be a favorite from here (a file in the library). */
    private fun favoriteTarget(): Long? = exo.currentMediaItem?.mediaId?.toLongOrNull()?.takeIf { it >= 0 }

    /** The chosen extra buttons, each drawn the way things stand now. */
    private fun updateButtons() {
        val s = session ?: return
        val prefs = getSharedPreferences("sudoplay", MODE_PRIVATE)
        fun words(text: String) = com.sudosoc.sudoplay.ui.Tr.t(text)
        val shown = NotifButton.chosen(prefs.getString(NotifButton.KEY_FIRST, null), prefs.getString(NotifButton.KEY_SECOND, null)).mapNotNull { b ->
            val (name, icon) = when (b) {
                NotifButton.Favorite -> {
                    val id = favoriteTarget() ?: return@mapNotNull null
                    if (playlists.isFav(id)) "Remove from favorites" to R.drawable.ic_n_fav else "Add to favorites" to R.drawable.ic_n_fav_border
                }
                NotifButton.Shuffle -> "Shuffle" to if (exo.shuffleModeEnabled) R.drawable.ic_n_shuffle_on else R.drawable.ic_n_shuffle
                NotifButton.Repeat -> "Repeat" to when (exo.repeatMode) { Player.REPEAT_MODE_ONE -> R.drawable.ic_n_repeat_one; Player.REPEAT_MODE_ALL -> R.drawable.ic_n_repeat_on; else -> R.drawable.ic_n_repeat }
                NotifButton.Sleep -> "Stop after this song" to if (exo.pauseAtEndOfMediaItems) R.drawable.ic_n_sleep_on else R.drawable.ic_n_sleep
                else -> b.label to b.icon
            }
            Triple(b.command, words(name), icon)
        }
        val state = shown.map { it.first to it.third }
        if (state == shownButtons) return
        shownButtons = state
        s.setCustomLayout(ImmutableList.copyOf(shown.map { (command, name, icon) ->
            CommandButton.Builder().setDisplayName(name).setIconResId(icon).setSessionCommand(SessionCommand(command, Bundle.EMPTY)).build()
        }))
    }

    /** True when [action] was one of the notification's buttons. */
    private fun pressed(action: String): Boolean {
        when (NotifButton.entries.firstOrNull { it != NotifButton.None && it.command == action } ?: return false) {
            NotifButton.Favorite -> favoriteTarget()?.let { playlists.toggleFav(it) }
            NotifButton.Shuffle -> exo.shuffleModeEnabled = !exo.shuffleModeEnabled
            NotifButton.Repeat -> exo.repeatMode = when (exo.repeatMode) { Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL; Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE; else -> Player.REPEAT_MODE_OFF }
            NotifButton.Back -> exo.seekTo((exo.currentPosition - 10_000).coerceAtLeast(0))
            NotifButton.Forward -> exo.seekTo((exo.currentPosition + 10_000).coerceAtMost(exo.duration.takeIf { it > 0 } ?: Long.MAX_VALUE))
            NotifButton.Sleep -> exo.pauseAtEndOfMediaItems = !exo.pauseAtEndOfMediaItems
            NotifButton.None -> {}
        }
        updateButtons()
        return true
    }

    private fun newPlayer(processor: FxProcessor, handleFocus: Boolean): ExoPlayer {
        val renderers = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
                DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessors(arrayOf<AudioProcessor>(processor))
                    .build()
        }
        return ExoPlayer.Builder(this, renderers)
            // streams survive a Wi-Fi ⇄ mobile-data switch: retry a failed load up to 8 times with growing pauses (default is 3)
            .setMediaSourceFactory(androidx.media3.exoplayer.source.DefaultMediaSourceFactory(StreamCache.factory(this) { getSharedPreferences("sudoplay", MODE_PRIVATE).getInt("stream_cache_mb", 512) })
                .setLoadErrorHandlingPolicy(androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy(8)))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                handleFocus,
            )
            .setHandleAudioBecomingNoisy(handleFocus)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
    }

    private fun attachEffects(sessionId: Int) {
        releaseEffects()
        if (sessionId == C.AUDIO_SESSION_ID_UNSET) return
        eq = runCatching { Equalizer(0, sessionId) }.getOrNull()
        bass = runCatching { BassBoost(0, sessionId) }.getOrNull()
        virt = runCatching { Virtualizer(0, sessionId) }.getOrNull()
        loud = runCatching { LoudnessEnhancer(sessionId) }.getOrNull()
        lastFx?.let { applyFx(it) }
    }

    private fun releaseEffects() {
        runCatching { eq?.release() }; runCatching { bass?.release() }
        runCatching { virt?.release() }; runCatching { loud?.release() }
        eq = null; bass = null; virt = null; loud = null
    }

    private fun applyFx(st: FxState) {
        lastFx = st
        val on = st.enabled
        eq?.let { e ->
            runCatching {
                e.enabled = on && st.devOn
                for (i in 0 until minOf(st.levels.size, e.numberOfBands.toInt())) e.setBandLevel(i.toShort(), st.levels[i].toShort())
            }
        }
        bass?.let { runCatching { if (it.strengthSupported) it.setStrength(st.bass.toShort()); it.enabled = on && st.bassOn && st.bass > 0 } }
        virt?.let {
            runCatching {
                if (st.virtOn) it.forceVirtualizationMode(when (st.virtMode) { 1 -> Virtualizer.VIRTUALIZATION_MODE_BINAURAL; 2 -> Virtualizer.VIRTUALIZATION_MODE_TRANSAURAL; else -> Virtualizer.VIRTUALIZATION_MODE_AUTO })
                if (it.strengthSupported) it.setStrength(st.virt.toShort())
                it.enabled = on && st.virtOn && st.virt > 0
            }
        }
        loud?.let { runCatching { it.setTargetGain(st.loud); it.enabled = on && st.loudOn && st.loud > 0 } }
        // preamp: attenuate before the effects so boosted EQ doesn't clip
        applyVolume()
        FxBus.set(st)
    }

    private fun buttonCommands() = NotifButton.entries.filter { it != NotifButton.None }.map { SessionCommand(it.command, Bundle.EMPTY) }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        getSharedPreferences("sudoplay", MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(logoWatch)
        cancelSleep()
        releaseEffects()
        playlists.onChange = null
        scope.cancel()
        crossfade.release()
        session?.run { player.release(); release() }
        session = null
        super.onDestroy()
    }

    private inner class Callback : MediaLibrarySession.Callback {
        private fun <T : Any> denied(): ListenableFuture<LibraryResult<T>> =
            Futures.immediateFuture(LibraryResult.ofError(androidx.media3.session.SessionError.ERROR_PERMISSION_DENIED))
        private fun allowed(c: MediaSession.ControllerInfo) = CarLibrary.trusted(c.packageName, packageName) || session?.isAutoCompanionController(c) == true ||
            session?.isAutomotiveController(c) == true

        override fun onGetLibraryRoot(s: MediaLibrarySession, c: MediaSession.ControllerInfo, params: LibraryParams?): ListenableFuture<LibraryResult<MediaItem>> =
            if (!allowed(c)) denied() else Futures.immediateFuture(LibraryResult.ofItem(car.root(), params))

        override fun onGetChildren(s: MediaLibrarySession, c: MediaSession.ControllerInfo, parentId: String, page: Int, pageSize: Int, params: LibraryParams?): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
            if (!allowed(c)) denied() else background {
                val all = car.children(parentId)
                val from = (page.toLong() * pageSize).coerceAtMost(all.size.toLong()).toInt()
                LibraryResult.ofItemList(ImmutableList.copyOf(all.subList(from, (from.toLong() + pageSize).coerceAtMost(all.size.toLong()).toInt())), params)
            }

        override fun onGetItem(s: MediaLibrarySession, c: MediaSession.ControllerInfo, mediaId: String): ListenableFuture<LibraryResult<MediaItem>> =
            if (!allowed(c)) denied() else background {
                car.item(mediaId)?.let { LibraryResult.ofItem(it, null) } ?: LibraryResult.ofError(androidx.media3.session.SessionError.ERROR_BAD_VALUE)
            }

        override fun onSetMediaItems(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            // the app sends complete items; the car and voice commands send only a name or a place in the tree
            if (controller.packageName == packageName || mediaItems.all { it.localConfiguration != null })
                return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
            if (!allowed(controller)) return Futures.immediateFailedFuture(SecurityException("not allowed"))
            return background {
                val first = mediaItems.firstOrNull()
                val query = first?.requestMetadata?.searchQuery
                val expanded = if (mediaItems.size == 1 && query == null) car.expand(first!!.mediaId) else null
                when {
                    expanded != null -> MediaSession.MediaItemsWithStartPosition(expanded.first, expanded.second, startPositionMs)
                    query != null -> MediaSession.MediaItemsWithStartPosition(car.search(query).ifEmpty { car.search("") }, 0, C.TIME_UNSET)
                    else -> MediaSession.MediaItemsWithStartPosition(mediaItems.mapNotNull { car.expand(it.mediaId)?.let { (l, i) -> l[i] } }, startIndex, startPositionMs)
                }
            }
        }

        override fun onAddMediaItems(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>): ListenableFuture<MutableList<MediaItem>> {
            if (mediaItems.all { it.localConfiguration != null }) return Futures.immediateFuture(mediaItems)
            if (!allowed(controller)) return Futures.immediateFailedFuture(SecurityException("not allowed"))
            return background { mediaItems.mapNotNull { m -> m.takeIf { it.localConfiguration != null } ?: car.expand(m.mediaId)?.let { (l, i) -> l[i] } }.toMutableList() }
        }

        /** Play pressed on a headset or in the car after the app was closed: carry on with the last queue. */
        override fun onPlaybackResumption(mediaSession: MediaSession, controller: MediaSession.ControllerInfo): ListenableFuture<MediaSession.MediaItemsWithStartPosition> =
            background {
                val (items, index, position) = car.savedQueue() ?: throw UnsupportedOperationException("nothing to resume")
                MediaSession.MediaItemsWithStartPosition(items, index, position)
            }

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            // headsets, the car and the system may control playback; the sound engine and timers are for this app only
            if (controller.packageName != packageName) {
                val base = super.onConnect(session, controller)
                if (!base.isAccepted) return base
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(base.availableSessionCommands.buildUpon().apply { buttonCommands().forEach { add(it) } }.build())
                    .setAvailablePlayerCommands(base.availablePlayerCommands)
                    .build()
            }
            val cmds = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                .apply { buttonCommands().forEach { add(it) } }
                .add(SessionCommand(CMD_SLEEP, Bundle.EMPTY))
                .add(SessionCommand(CMD_EQ_INFO, Bundle.EMPTY))
                .add(SessionCommand(CMD_EQ_SET, Bundle.EMPTY))
                .add(SessionCommand(CMD_MISC, Bundle.EMPTY))
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(cmds)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            // the extra buttons are on the system's notification and in the car; everything else is for this app only
            if ((controller.packageName == packageName || allowed(controller) || session.isMediaNotificationController(controller)) && pressed(customCommand.customAction))
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            if (controller.packageName != packageName) return Futures.immediateFuture(SessionResult(androidx.media3.session.SessionError.ERROR_PERMISSION_DENIED))
            when (customCommand.customAction) {
                CMD_SLEEP -> {
                    val minutes = args.getInt(KEY_MIN, 0)
                    cancelSleep()
                    exo.pauseAtEndOfMediaItems = minutes < 0   // -1 = stop when this song ends
                    if (minutes > 0) {
                        val total = minutes * 60_000L
                        handler.postDelayed(sleepRunnable, total)
                        if (args.getBoolean(KEY_FADE, false)) {
                            fadeLen = minOf(15_000L, total / 2)
                            handler.postDelayed(startFadeRunnable, total - fadeLen)
                        }
                    }
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                CMD_EQ_INFO -> {
                    val out = Bundle()
                    val e = eq
                    if (e == null) out.putInt(KEY_BANDS, 0) else {
                        val n = e.numberOfBands.toInt()
                        val r = e.bandLevelRange
                        out.putInt(KEY_BANDS, n)
                        out.putInt(KEY_MINLVL, r[0].toInt())
                        out.putInt(KEY_MAXLVL, r[1].toInt())
                        out.putIntArray(KEY_FREQS, IntArray(n) { e.getCenterFreq(it.toShort()) / 1000 })
                    }
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS, out))
                }
                CMD_MISC -> {
                    exo.skipSilenceEnabled = args.getBoolean(KEY_SKIP, false)
                    xfSecs = args.getInt(KEY_XFADE, 0)
                    rgOn = args.getBoolean(KEY_RG, true)
                    kick()
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                CMD_EQ_SET -> {
                    applyFx(FxState.fromJson(args.getString(KEY_FX)))
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
            }
            return super.onCustomCommand(session, controller, customCommand, args)
        }
    }

    companion object {
        const val CMD_SLEEP = "sudoplay.sleep"
        const val CMD_EQ_INFO = "sudoplay.eq.info"
        const val CMD_EQ_SET = "sudoplay.eq.set"
        const val CMD_MISC = "sudoplay.misc"
        const val CMD_FAV = "sudoplay.favorite"
        const val KEY_XFADE = "xfade"
        const val KEY_RG = "rg"
        const val KEY_SKIP = "skip"
        const val KEY_FADE = "fade"
        const val KEY_MIN = "minutes"
        const val KEY_FX = "fx"
        const val KEY_BANDS = "bands"
        const val KEY_MINLVL = "min"
        const val KEY_MAXLVL = "max"
        const val KEY_FREQS = "freqs"
    }
}

/** Lets the media notification / lock screen show artwork straight from the audio file. */
class SudoBitmapLoader(private val ctx: Context) : BitmapLoader {
    private val exec = MoreExecutors.listeningDecorator(Executors.newFixedThreadPool(2))

    override fun supportsMimeType(mimeType: String) = true

    /** The chosen design, read for every picture so a change shows from the next song. */
    private fun dressed(art: Bitmap?): Bitmap {
        val style = ctx.getSharedPreferences("sudoplay", Context.MODE_PRIVATE).getString(NotifArt.KEY, NotifArt.DEFAULT) ?: NotifArt.DEFAULT
        // should drawing ever fail, the plain cover is still shown
        // a song without a picture wears the theme's artwork
        val picture = art ?: runCatching {
            val theme = com.sudosoc.sudoplay.ui.Themes.byId(ctx.getSharedPreferences("sudoplay", Context.MODE_PRIVATE).getString("theme", "amoled") ?: "amoled")
            if (theme.art == 0) null else BitmapFactory.decodeResource(ctx.resources, theme.art, BitmapFactory.Options().apply { inScaled = false; inSampleSize = 2 })
        }.getOrNull()
        return runCatching { NotifArt.render(style, picture) }.getOrNull() ?: picture ?: error("no artwork")
    }

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> =
        exec.submit(Callable<Bitmap> { dressed(BitmapFactory.decodeByteArray(data, 0, data.size)) })

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> =
        exec.submit(Callable<Bitmap> { dressed(ArtLoader.load(ctx, uri, 512)) })
}
