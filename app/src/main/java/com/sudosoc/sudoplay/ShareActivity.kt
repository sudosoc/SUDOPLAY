@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.sudosoc.sudoplay

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.sudosoc.sudoplay.data.AppSettings
import com.sudosoc.sudoplay.data.OnlineEntry
import com.sudosoc.sudoplay.data.OnlineLibrary
import com.sudosoc.sudoplay.data.OnlineRef
import com.sudosoc.sudoplay.data.PlaylistStore
import com.sudosoc.sudoplay.data.SavedQueueItem
import com.sudosoc.sudoplay.data.Song
import com.sudosoc.sudoplay.online.AppCore
import com.sudosoc.sudoplay.online.DlOption
import com.sudosoc.sudoplay.online.DownloadCenter
import com.sudosoc.sudoplay.online.Friendly
import com.sudosoc.sudoplay.online.ImpList
import com.sudosoc.sudoplay.online.Online
import com.sudosoc.sudoplay.online.OnlineItem
import com.sudosoc.sudoplay.online.PlaylistImport
import com.sudosoc.sudoplay.online.PlaylistSync
import com.sudosoc.sudoplay.online.ShareText
import com.sudosoc.sudoplay.online.Shared
import com.sudosoc.sudoplay.online.entryOf
import com.sudosoc.sudoplay.playback.PlaybackService
import com.sudosoc.sudoplay.playback.QueueItems
import com.sudosoc.sudoplay.playback.QueueStore
import com.sudosoc.sudoplay.ui.ShareCard
import com.sudosoc.sudoplay.ui.SudoPlayTheme
import com.sudosoc.sudoplay.ui.Tr
import com.sudosoc.sudoplay.ui.toastText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** What the share window shows and does. Survives turning the phone. */
class ShareModel(app: android.app.Application) : AndroidViewModel(app) {
    private val ctx: Context get() = getApplication()
    var shared by mutableStateOf(Shared(null, null, "")); private set
    /** The single song / the playlist behind the link, once read. */
    var item by mutableStateOf<OnlineItem?>(null); private set
    var list by mutableStateOf<ImpList?>(null); private set
    /** Looking at the playlist rather than the one video that was shared out of it. */
    var wholeList by mutableStateOf(false); private set
    var loading by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    /** What is being prepared right now ("play", "queue", "quality"). */
    var busy by mutableStateOf<String?>(null); private set
    var note by mutableStateOf<String?>(null); private set
    /** true once the shared song is the one in the player. */
    var started by mutableStateOf(false); private set
    var playing by mutableStateOf(false); private set
    var qualities by mutableStateOf<List<DlOption>?>(null)
    /** The playlist made from the shared list, once added. */
    var added by mutableStateOf<String?>(null); private set

    private var raw: String? = null
    private var reading: Job? = null
    private var action: Job? = null
    private var resolved: Song? = null
    private var future: ListenableFuture<MediaController>? = null

    fun open(text: String) {
        if (text == raw) return
        raw = text
        AppCore.init(ctx)
        action?.cancel(); busy = null
        shared = ShareText.parse(text)
        item = null; list = null; resolved = null; started = false; added = null; qualities = null; note = null
        wholeList = shared.single == null && shared.playlist != null
        read()
        if (shared.isEmpty && raw.orEmpty().contains("spotify.com")) nameFromSpotify(raw.orEmpty())
    }

    /** Spotify shares a bare link for one song: ask it for the name, which can then be searched. */
    private fun nameFromSpotify(text: String) {
        val link = Regex("""https://open\.spotify\.com/[A-Za-z0-9/_-]+""").find(text)?.value ?: return
        loading = true
        reading = viewModelScope.launch {
            val name = withContext(Dispatchers.IO) {
                runCatching { org.json.JSONObject(Online.getJson("https://open.spotify.com/oembed?url=" + android.net.Uri.encode(link))).optString("title") }.getOrNull()
            }
            if (!name.isNullOrBlank()) shared = Shared(null, null, name) else error = "Spotify did not give the song's name — search for it by name"
            loading = false
        }
    }

    fun showWholeList(on: Boolean) { if (wholeList != on) { wholeList = on; qualities = null; note = null; read() } }

    fun read() {
        reading?.cancel(); error = null
        val link = (if (wholeList) shared.playlist else shared.single) ?: run { loading = false; return }
        if (if (wholeList) list != null else item != null) { loading = false; return }
        loading = true
        reading = viewModelScope.launch {
            try {
                if (wholeList) list = PlaylistImport.fromLink(link).also { if (it.tracks.isEmpty()) throw java.io.IOException("No songs found in that") }
                else item = Online.fromLink(link)
            } catch (e: CancellationException) { throw e } catch (e: Throwable) { error = Friendly.of(e) }
            loading = false
        }
    }

    private suspend fun controller(): MediaController {
        val f = future ?: MediaController.Builder(ctx, SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))).buildAsync().also { future = it }
        return suspendCancellableCoroutine { c ->
            f.addListener({ runCatching { f.get() }.onSuccess { if (c.isActive) c.resume(it) }.onFailure { future = null; if (c.isActive) c.resumeWithException(it) } }, MoreExecutors.directExecutor())
        }
    }

    private fun run(name: String, block: suspend () -> Unit) {
        if (busy != null) return
        busy = name; error = null; note = null
        action = viewModelScope.launch {
            try { block() } catch (e: CancellationException) { throw e } catch (e: Throwable) { error = Friendly.of(e) }
            busy = null
        }
    }

    private suspend fun song(of: OnlineItem): Song = resolved ?: Online.resolve(of).also { resolved = it }

    fun playOrPause() {
        val i = item ?: return
        if (started) { viewModelScope.launch { val c = controller(); if (c.isPlaying) c.pause() else { if (c.playbackState == Player.STATE_ENDED) c.seekTo(0); c.play() } }; return }
        run("play") {
            val s = song(i)
            val c = controller()
            c.setMediaItem(QueueItems.of(s, i))
            c.prepare(); c.play()
            started = true; playing = true
            c.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
                override fun onPlayerError(e: androidx.media3.common.PlaybackException) { error = "This link could not be played" }
                override fun onMediaItemTransition(m: androidx.media3.common.MediaItem?, reason: Int) { if (m?.mediaId != s.id.toString()) started = false }
            })
        }
    }

    /** [next] = right after the song playing now, otherwise at the end. */
    fun queue(next: Boolean) {
        val i = item ?: return
        run("queue") {
            val s = song(i)
            val c = controller()
            val media = QueueItems.of(s, i)
            if (c.mediaItemCount == 0) QueueStore.append(ctx.getSharedPreferences("sudoplay", Context.MODE_PRIVATE), SavedQueueItem(s.id, OnlineRef(s, i)), next)
            else c.addMediaItem(if (next) c.currentMediaItemIndex + 1 else c.mediaItemCount, media)
            note = if (next) "Plays after the current song" else "Added to the queue"
        }
    }

    fun download() { val i = item ?: return; DownloadCenter.downloadNow(listOf(i)) }

    fun chooseQuality() {
        val i = item ?: return
        if (DownloadCenter.blockedByWifiOnly()) return
        run("quality") { qualities = DownloadCenter.options(i).ifEmpty { throw java.io.IOException("No downloadable audio found (the source may be blocking this network)") } }
    }

    fun download(option: DlOption) {
        val i = item ?: return
        qualities = null
        DownloadCenter.enqueue(i.title, i.subtitle.substringBefore(" • "), option, null, i)
        note = "Downloading — see Downloads"
    }

    /** Remembers the song and puts it in a playlist ([playlistId] null = a new one with this [name]). */
    fun addTo(playlistId: String?, name: String = "") {
        val i = item ?: return
        val store = PlaylistStore.shared(ctx)
        val olib = OnlineLibrary.shared(ctx)
        val id = Online.idFor(i.url)
        if (olib.get(id) == null) olib.put(OnlineEntry(id, i.kind.name, i.title, i.subtitle, i.thumb, i.durationSec, i.url))
        val p = playlistId?.let { store.get(it) } ?: store.create(name.ifBlank { "New playlist" })
        val local = olib.localFor(id)
        if (local != null && local in p.songIds) { note = "Already in “${p.name}”"; return }
        note = if (id in p.songIds) "Already in “${p.name}”" else "Added to “${p.name}”"
        store.addSong(p.id, id)
    }

    /** The whole shared list as one of the user's playlists. */
    fun addList(follow: Boolean, download: Boolean) {
        val imp = list ?: return
        val link = shared.playlist ?: return
        if (added != null) return
        val store = PlaylistStore.shared(ctx)
        val olib = OnlineLibrary.shared(ctx)
        val entries = imp.tracks.map { entryOf(it) }.distinctBy { it.id }
        olib.putAll(entries.filter { olib.get(it.id) == null })
        val p = store.create(imp.name)
        val ids = entries.map { it.id }
        store.addSongs(p.id, ids)
        if (follow || download) PlaylistSync.link(ctx, p.id, link, ids.toSet(), download = download, follow = follow, waiting = if (download) ids.toSet() else emptySet())
        added = p.id
        note = if (download) "Added to your playlists — downloading" else "Added “${p.name}” to your playlists"
    }

    override fun onCleared() { future?.let { MediaController.releaseFuture(it) }; future = null }
}

/** "Share → SUDOPLAY" from YouTube, a browser or a chat: play, queue, download or keep, without leaving the app you are in. */
class ShareActivity : ComponentActivity() {
    private val model: ShareModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.sudosoc.sudoplay.data.CrashLog.install(this)
        enableEdgeToEdge()
        if (!take(intent)) { finish(); return }
        val settings = AppSettings(getSharedPreferences("sudoplay", MODE_PRIVATE))
        setContent {
            Tr.ar = Tr.isArabic(settings.language.value)
            SudoPlayTheme(settings.theme.value, fontKey = settings.fontFamily.value, fontScalePct = settings.fontScale.value, textHex = settings.textColor.value, accentHex = settings.accentColor.value) {
                ShareCard(
                    model, onClose = { finish() },
                    onOpenPlayer = { open(MainActivity.ACTION_OPEN_PLAYER) },
                    onOpenLink = { open(MainActivity.ACTION_SEARCH_ONLINE, MainActivity.EXTRA_QUERY to it) },
                    onPreviewList = { open(MainActivity.ACTION_PREVIEW_LINK, MainActivity.EXTRA_QUERY to it) },
                    onOpenPlaylist = { open(MainActivity.ACTION_OPEN_PLAYLIST, MainActivity.EXTRA_PLAYLIST to it) },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); take(intent) }

    private fun take(i: Intent?): Boolean {
        if (i?.action != Intent.ACTION_SEND) return false
        val text = listOfNotNull(i.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString(), i.getStringExtra(Intent.EXTRA_SUBJECT))
        val body = text.firstOrNull { it.contains("http", true) } ?: text.firstOrNull { it.isNotBlank() }
        if (body == null) { toastText(this, "There is no link to open"); return false }
        model.open(body.take(4000))
        return true
    }

    private fun open(action: String, extra: Pair<String, String>? = null) {
        val intent = Intent(this, MainActivity::class.java).setAction(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        extra?.let { intent.putExtra(it.first, it.second) }
        if (runCatching { startActivity(intent) }.isSuccess) finish()
    }
}
