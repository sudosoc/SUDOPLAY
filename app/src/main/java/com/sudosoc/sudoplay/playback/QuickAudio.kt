@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.sudosoc.sudoplay.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.sudosoc.sudoplay.QuickPlayActivity
import com.sudosoc.sudoplay.R
import com.sudosoc.sudoplay.data.AudioFiles
import com.sudosoc.sudoplay.data.Song
import com.sudosoc.sudoplay.readExternal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The file heard through the small "open with" window, with a player of its own. It belongs to the process, not to the window:
 * closing the window with a tap outside leaves it playing, with a notification that brings the window back.
 */
object QuickAudio {
    var uri by mutableStateOf<Uri?>(null); private set
    var song by mutableStateOf<Song?>(null); private set
    var fileName by mutableStateOf<String?>(null); private set
    var art by mutableStateOf<Bitmap?>(null); private set
    /** The picture of the sound, filled in while the file is read; null for very long files. */
    var peaks by mutableStateOf<IntArray?>(null); private set
    var playing by mutableStateOf(false); private set
    var position by mutableLongStateOf(0L); private set
    var duration by mutableLongStateOf(0L); private set
    var speed by mutableFloatStateOf(1f); private set
    var skipSilence by mutableStateOf(false); private set
    var failed by mutableStateOf(false); private set
    var saved by mutableStateOf(false); private set
    var saving by mutableStateOf(false); private set

    var player: ExoPlayer? = null; private set
    private var scope: CoroutineScope? = null
    private var reading: Job? = null
    private var idle: Job? = null
    /** How many small windows are on the screen. */
    var windows = 0; private set
    /** Playing, or about to. */
    val active get() = player?.let { it.playWhenReady && it.playbackState != Player.STATE_ENDED && it.playerError == null } == true

    /** Longer than this, drawing the sound would take longer than it is worth. */
    private const val WAVE_LIMIT = 20 * 60 * 1000L
    private const val IDLE_LIMIT = 10 * 60 * 1000L
    val SPEEDS = listOf(1f, 1.25f, 1.5f, 2f, 0.75f)

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("sudoplay", Context.MODE_PRIVATE)

    fun open(context: Context, source: Uri) {
        val ctx = context.applicationContext
        if (source == uri && player != null) { keepAlive(ctx, source); return }
        val p = player ?: create(ctx)
        reading?.cancel()
        uri = source; song = null; art = null; peaks = null; failed = false; saved = false; saving = false; position = 0; duration = 0; fileName = null
        p.setMediaItem(MediaItem.fromUri(source))
        p.prepare(); p.play()
        keepAlive(ctx, source)
        reading = scope!!.launch {
            val read = withContext(Dispatchers.IO) { readExternal(ctx, source) }
            if (uri != source) return@launch
            if (read == null) { failed = true; return@launch }
            val (s, name) = read
            song = s; fileName = name
            art = withContext(Dispatchers.IO) { runCatching { ArtLoader.load(ctx, source, 256) }.getOrNull() }
            // the notification shows the same name as the window
            player?.takeIf { it.mediaItemCount == 1 }?.let {
                it.replaceMediaItem(0, MediaItem.Builder().setUri(source).setMediaMetadata(
                    MediaMetadata.Builder().setTitle(s.title).setArtist(s.artist.takeUnless { a -> a == "Unknown artist" } ?: "SUDOPLAY").build()).build())
            }
            val length = s.durationMs
            if (length in 1..WAVE_LIMIT) withContext(Dispatchers.IO) {
                runCatching {
                    WaveDetail.read(ctx, source, length, { !isActive }) { picture, _ -> if (uri == source) peaks = picture }
                }
            }
        }
    }

    private fun create(ctx: Context): ExoPlayer {
        val own = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also { scope = it }
        val p = ExoPlayer.Builder(ctx)
            // taking the audio focus pauses whatever else was playing, SUDOPLAY included
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true).setWakeMode(C.WAKE_MODE_LOCAL).build()
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true).build()
        speed = prefs(ctx).getFloat("quick_speed", 1f).takeIf { it in SPEEDS } ?: 1f
        skipSilence = prefs(ctx).getBoolean("quick_skip_silence", false)
        p.setPlaybackSpeed(speed); p.skipSilenceEnabled = skipSilence
        p.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying; watchIdle(ctx) }
            override fun onPlayerError(error: PlaybackException) { failed = true }
            override fun onPlaybackStateChanged(state: Int) {
                // finished with nobody looking: nothing is left to do
                if (state == Player.STATE_ENDED && windows == 0) stop(ctx)
            }
        })
        player = p
        own.launch {
            while (isActive) {
                player?.let { position = it.currentPosition.coerceAtLeast(0); duration = it.duration.takeIf { d -> d > 0 } ?: song?.durationMs ?: 0 }
                delay(200)
            }
        }
        return p
    }

    /** The service holds the notification, and the right to read the file for as long as it plays. */
    private fun keepAlive(ctx: Context, source: Uri) {
        val intent = Intent(ctx, QuickPlayService::class.java)
        val granted = source.scheme == "content" && runCatching {
            ctx.startService(Intent(intent).setData(source).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }.isSuccess
        if (!granted) runCatching { ctx.startService(intent) }
    }

    fun windowShown() { windows++; idle?.cancel() }
    fun windowHidden(ctx: Context) { windows = (windows - 1).coerceAtLeast(0); watchIdle(ctx.applicationContext) }

    /** A paused file nobody looks at is let go after a while. */
    private fun watchIdle(ctx: Context) {
        idle?.cancel()
        if (windows == 0 && player != null && !playing) idle = scope?.launch { delay(IDLE_LIMIT); stop(ctx) }
    }

    fun toggle() {
        val p = player ?: return
        if (p.isPlaying) p.pause() else {
            if (p.playbackState == Player.STATE_ENDED) p.seekTo(0)
            p.play()
        }
    }
    fun seekTo(ms: Long) { player?.let { it.seekTo(ms.coerceIn(0, maxOf(duration, 0))); position = it.currentPosition } }
    fun nextSpeed(ctx: Context) {
        speed = SPEEDS[(SPEEDS.indexOf(speed) + 1) % SPEEDS.size]
        player?.setPlaybackSpeed(speed)
        prefs(ctx).edit().putFloat("quick_speed", speed).apply()
    }
    fun toggleSkipSilence(ctx: Context) {
        skipSilence = !skipSilence
        player?.skipSilenceEnabled = skipSilence
        prefs(ctx).edit().putBoolean("quick_skip_silence", skipSilence).apply()
    }
    fun pause() { player?.pause() }

    /** Copies the file into Music/SUDOPLAY so it stays in the library after the chat or the download is gone. */
    fun keep(context: Context, done: (String) -> Unit) {
        val ctx = context.applicationContext
        val source = uri ?: return
        val s = song ?: return
        val name = fileName
        if (saving || saved) return
        saving = true
        scope?.launch {
            val result = withContext(Dispatchers.IO) {
                val ext = name?.substringAfterLast('.', "")?.lowercase()?.takeIf { it.length in 2..5 } ?: "m4a"
                val temp = File(ctx.cacheDir, "keep-${System.nanoTime()}.$ext")
                runCatching {
                    ctx.contentResolver.openInputStream(source)!!.use { i -> temp.outputStream().use { i.copyTo(it) } }
                    AudioFiles.publish(ctx, temp, name?.substringBeforeLast('.') ?: s.title, ext, AudioFiles.Kind.Music, "Music/SUDOPLAY", s.title,
                        s.artist.takeUnless { it == "Unknown artist" }.orEmpty(), s.album)
                }.also { temp.delete() }
            }
            saving = false
            saved = result.isSuccess
            done(if (result.isSuccess) "Saved to Music/SUDOPLAY" else "Could not save the file")
        }
    }

    /** Silence, no notification, everything released. */
    fun stop(context: Context) {
        val p = player ?: run { uri = null; return }
        player = null
        scope?.cancel(); scope = null; reading = null; idle = null
        QuickPlayService.running?.shutdown()
        p.release()
        uri = null; song = null; art = null; peaks = null; playing = false; position = 0; duration = 0
        runCatching { context.applicationContext.stopService(Intent(context, QuickPlayService::class.java)) }
    }
}

/** Shows the notification (and keeps the process) while the small player has something to play. Not visible to other apps. */
class QuickPlayService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        running = this
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).setNotificationId(1002).setChannelId("quick").setChannelName(R.string.quick_channel).build()
                .also { it.setSmallIcon(com.sudosoc.sudoplay.ui.Logos.smallIcon(this)) }
        )
        val p = QuickAudio.player ?: run { stopSelf(); return }
        val back = PendingIntent.getActivity(this, 1002, Intent(this, QuickPlayActivity::class.java).setAction(QuickPlayActivity.ACTION_RESUME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        session = MediaSession.Builder(this, p).setId("quick").setSessionActivity(back).build().also { addSession(it) }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        return START_NOT_STICKY
    }

    fun shutdown() {
        session?.let { runCatching { removeSession(it) }; it.release() }
        session = null
        stopSelf()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (session?.player?.playWhenReady != true) QuickAudio.stop(this)
    }

    override fun onDestroy() {
        session?.release(); session = null
        if (running === this) running = null
        super.onDestroy()
    }

    companion object {
        @Volatile var running: QuickPlayService? = null; private set
    }
}
