@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.sudosoc.sudoplay

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.activity.viewModels
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.sudosoc.sudoplay.data.AppSettings
import com.sudosoc.sudoplay.data.AudioFiles
import com.sudosoc.sudoplay.data.Song
import com.sudosoc.sudoplay.playback.ArtLoader
import com.sudosoc.sudoplay.ui.QuickPlayCard
import com.sudosoc.sudoplay.ui.SudoPlayTheme
import com.sudosoc.sudoplay.ui.Tr
import com.sudosoc.sudoplay.ui.toastText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** The file being listened to in the small window, and its own player. Survives turning the phone. */
class QuickPlayModel(app: android.app.Application) : AndroidViewModel(app) {
    private val ctx: Context get() = getApplication()
    var uri: Uri? = null; private set
    var song by mutableStateOf<Song?>(null); private set
    var fileName by mutableStateOf<String?>(null); private set
    var art by mutableStateOf<Bitmap?>(null); private set
    var playing by mutableStateOf(false); private set
    var position by mutableLongStateOf(0L); private set
    var duration by mutableLongStateOf(0L); private set
    var speed by mutableFloatStateOf(1f); private set
    var failed by mutableStateOf(false); private set
    var saved by mutableStateOf(false); private set
    var saving by mutableStateOf(false); private set

    private var player: ExoPlayer? = null

    fun open(source: Uri) {
        if (source == uri) return
        uri = source; song = null; art = null; failed = false; saved = false; position = 0; duration = 0; fileName = null
        val p = player ?: newPlayer().also { player = it }
        p.setMediaItem(MediaItem.fromUri(source))
        p.prepare(); p.play()
        viewModelScope.launch {
            val read = withContext(Dispatchers.IO) { readExternal(ctx, source) }
            if (uri != source) return@launch
            if (read == null) { failed = true; return@launch }
            song = read.first; fileName = read.second
            art = withContext(Dispatchers.IO) { runCatching { ArtLoader.load(ctx, source, 256) }.getOrNull() }
        }
    }

    private fun newPlayer() = ExoPlayer.Builder(ctx)
        // taking the audio focus pauses whatever else was playing, SUDOPLAY included
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
        .setHandleAudioBecomingNoisy(true).build().also { p ->
            p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true).build()
            p.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
                override fun onPlayerError(error: PlaybackException) { failed = true }
            })
            viewModelScope.launch {
                while (true) {
                    if (player === p) { position = p.currentPosition.coerceAtLeast(0); duration = p.duration.takeIf { it > 0 } ?: song?.durationMs ?: 0 }
                    delay(200)
                }
            }
        }

    fun toggle() {
        val p = player ?: return
        if (p.isPlaying) p.pause() else {
            if (p.playbackState == Player.STATE_ENDED) p.seekTo(0)
            p.play()
        }
    }
    fun seekTo(ms: Long) { player?.let { it.seekTo(ms.coerceIn(0, maxOf(duration, 0))); position = it.currentPosition } }
    fun skip(ms: Long) = seekTo(position + ms)
    fun nextSpeed() {
        speed = SPEEDS[(SPEEDS.indexOf(speed) + 1) % SPEEDS.size]
        player?.setPlaybackSpeed(speed)
    }
    fun pause() { player?.pause() }

    /** Copies the file into Music/SUDOPLAY so it stays in the library after the chat or the download is gone. */
    fun keep(done: (String) -> Unit) {
        val source = uri ?: return
        val s = song ?: return
        if (saving || saved) return
        saving = true
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val ext = fileName?.substringAfterLast('.', "")?.lowercase()?.takeIf { it.length in 2..5 } ?: "m4a"
                val temp = File(ctx.cacheDir, "keep-${System.nanoTime()}.$ext")
                runCatching {
                    ctx.contentResolver.openInputStream(source)!!.use { i -> temp.outputStream().use { i.copyTo(it) } }
                    AudioFiles.publish(ctx, temp, fileName?.substringBeforeLast('.') ?: s.title, ext, AudioFiles.Kind.Music, "Music/SUDOPLAY", s.title,
                        s.artist.takeUnless { it == "Unknown artist" }.orEmpty(), s.album)
                }.also { temp.delete() }
            }
            saving = false
            saved = result.isSuccess
            done(if (result.isSuccess) "Saved to Music/SUDOPLAY" else "Could not save the file")
        }
    }

    override fun onCleared() { player?.release(); player = null }

    companion object { val SPEEDS = listOf(1f, 1.25f, 1.5f, 2f, 0.75f) }
}

/**
 * "Open with SUDOPLAY" from a chat or a file manager: a small player over the app you are in,
 * which stays open underneath. Closing it takes you straight back.
 */
class QuickPlayActivity : ComponentActivity() {
    private val model: QuickPlayModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.sudosoc.sudoplay.data.CrashLog.install(this)
        enableEdgeToEdge()
        val source = intent?.data?.takeIf { it.scheme == "content" || it.scheme == "file" }
        if (source == null) { finish(); return }
        model.open(source)
        val settings = AppSettings(getSharedPreferences("sudoplay", MODE_PRIVATE))
        setContent {
            Tr.ar = Tr.isArabic(settings.language.value)
            SudoPlayTheme(settings.theme.value, fontKey = settings.fontFamily.value, fontScalePct = settings.fontScale.value, textHex = settings.textColor.value, accentHex = settings.accentColor.value) {
                QuickPlayCard(
                    model, onClose = { finish() },
                    onOpenApp = { hand(Intent.ACTION_VIEW) }, onEdit = { hand(ACTION_EDIT) }, onRingtone = { hand(ACTION_TONE) },
                    onShare = { share() }, onKeep = { model.keep { toastText(this, it, true) } },
                )
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // no notification belongs to this window, so it does not keep playing out of sight
        if (!isChangingConfigurations) model.pause()
    }

    /** Passes the file (and the right to read it) to the full app. */
    private fun hand(action: String) {
        val source = model.uri ?: return
        model.pause()
        val intent = Intent(this, MainActivity::class.java).setAction(action).setData(source)
            .putExtra(EXTRA_POSITION, model.position)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (runCatching { startActivity(intent) }.isSuccess) finish() else toastText(this, "Couldn't open this file")
    }

    private fun share() {
        val source = model.uri ?: return
        if (source.scheme != "content") { toastText(this, "This file cannot be shared from here"); return }
        val send = Intent(Intent.ACTION_SEND).setType(contentResolver.getType(source) ?: "audio/*").putExtra(Intent.EXTRA_STREAM, source)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = android.content.ClipData.newRawUri(null, source)
        runCatching { startActivity(Intent.createChooser(send, null)) }
    }

    companion object {
        const val ACTION_EDIT = "com.sudosoc.sudoplay.EDIT_FILE"
        const val ACTION_TONE = "com.sudosoc.sudoplay.TONE_FROM_FILE"
        const val EXTRA_POSITION = "position"
    }
}
