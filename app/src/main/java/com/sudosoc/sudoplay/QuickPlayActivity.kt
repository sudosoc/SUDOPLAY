@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.sudosoc.sudoplay

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.AndroidViewModel
import androidx.activity.viewModels
import com.sudosoc.sudoplay.data.AppSettings
import com.sudosoc.sudoplay.playback.QuickAudio
import com.sudosoc.sudoplay.ui.QuickPlayCard
import com.sudosoc.sudoplay.ui.SudoPlayTheme
import com.sudosoc.sudoplay.ui.Tr
import com.sudosoc.sudoplay.ui.toastText

/** What the small window shows. The sound itself belongs to [QuickAudio], so it can go on after the window is gone. */
class QuickPlayModel(app: android.app.Application) : AndroidViewModel(app) {
    private val ctx: Context get() = getApplication()
    val uri get() = QuickAudio.uri
    val song get() = QuickAudio.song
    val fileName get() = QuickAudio.fileName
    val art get() = QuickAudio.art
    val peaks get() = QuickAudio.peaks
    val playing get() = QuickAudio.playing
    val position get() = QuickAudio.position
    val duration get() = QuickAudio.duration
    val speed get() = QuickAudio.speed
    val skipSilence get() = QuickAudio.skipSilence
    val failed get() = QuickAudio.failed
    val saved get() = QuickAudio.saved
    val saving get() = QuickAudio.saving
    /** Short clips jump in smaller steps. */
    val stepMs get() = if (duration in 1..60_000) 5_000L else 10_000L

    fun open(source: Uri) = QuickAudio.open(ctx, source)
    fun toggle() = QuickAudio.toggle()
    fun seekTo(ms: Long) = QuickAudio.seekTo(ms)
    fun skip(ms: Long) = seekTo(position + ms)
    fun nextSpeed() = QuickAudio.nextSpeed(ctx)
    fun toggleSkipSilence() = QuickAudio.toggleSkipSilence(ctx)
    fun pause() = QuickAudio.pause()
    fun keep(done: (String) -> Unit) = QuickAudio.keep(ctx, done)
    fun stop() = QuickAudio.stop(ctx)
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
        // "Open with" gives the address as data, "Share" as an attached stream
        @Suppress("DEPRECATION")
        val sent = if (intent?.action == Intent.ACTION_SEND) intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM) else intent?.data
        val source = sent?.takeIf { it.scheme == "content" || it.scheme == "file" }
        // recreated, or opened from the notification: the file is already there
        val resumed = (savedInstanceState != null || intent?.action == ACTION_RESUME) && model.uri != null
        if (!resumed) { if (source != null) model.open(source) else { finish(); return } }
        val settings = AppSettings(getSharedPreferences("sudoplay", MODE_PRIVATE))
        setContent {
            Tr.ar = Tr.isArabic(settings.language.value)
            SudoPlayTheme(settings.theme.value, fontKey = settings.fontFamily.value, fontScalePct = settings.fontScale.value, textHex = settings.textColor.value, accentHex = settings.accentColor.value) {
                QuickPlayCard(
                    model, onClose = { model.stop(); finish() }, onHide = { finish() },
                    onOpenApp = { hand(Intent.ACTION_VIEW) }, onEdit = { hand(ACTION_EDIT) }, onRingtone = { hand(ACTION_TONE) },
                    onShare = { share() }, onKeep = { model.keep { toastText(this, it, true) } },
                )
            }
        }
    }

    override fun onStart() { super.onStart(); QuickAudio.windowShown() }
    override fun onStop() { super.onStop(); QuickAudio.windowHidden(this) }

    override fun onDestroy() {
        super.onDestroy()
        // closing a paused file ends it; a playing one carries on behind its notification
        if (isFinishing && !QuickAudio.active && QuickAudio.windows == 0) model.stop()
    }

    /** Passes the file (and the right to read it) to the full app. */
    private fun hand(action: String) {
        val source = model.uri ?: return
        model.pause()
        val intent = Intent(this, MainActivity::class.java).setAction(action).setData(source)
            .putExtra(EXTRA_POSITION, model.position)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (runCatching { startActivity(intent) }.isSuccess) { model.stop(); finish() } else toastText(this, "Couldn't open this file")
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
        const val ACTION_RESUME = "com.sudosoc.sudoplay.QUICK_RESUME"
    }
}
