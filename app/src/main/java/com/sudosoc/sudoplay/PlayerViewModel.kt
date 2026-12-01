package com.sudosoc.sudoplay

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.database.ContentObserver
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.os.bundleOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import com.sudosoc.sudoplay.data.AppSettings
import com.sudosoc.sudoplay.data.CoverStore
import com.sudosoc.sudoplay.data.EqPresets
import com.sudosoc.sudoplay.data.FxScene
import com.sudosoc.sudoplay.data.FxScenes
import com.sudosoc.sudoplay.data.FxSection
import com.sudosoc.sudoplay.data.FxSections
import com.sudosoc.sudoplay.data.FxState
import com.sudosoc.sudoplay.data.Haptics
import com.sudosoc.sudoplay.data.Lyrics
import com.sudosoc.sudoplay.data.LyricsFetcher
import com.sudosoc.sudoplay.data.LyricsLoader
import com.sudosoc.sudoplay.data.MusicRepository
import com.sudosoc.sudoplay.data.PlaylistStore
import com.sudosoc.sudoplay.data.Smart
import com.sudosoc.sudoplay.data.Song
import com.sudosoc.sudoplay.playback.Analyzer
import com.sudosoc.sudoplay.playback.FxBus
import com.sudosoc.sudoplay.playback.PlaybackService
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import com.sudosoc.sudoplay.data.OnlineRef
import com.sudosoc.sudoplay.data.SavedQueueItem
import com.sudosoc.sudoplay.playback.QueueItems
import com.sudosoc.sudoplay.playback.QueueStore
import kotlinx.coroutines.withContext
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.random.Random

internal const val DENIED = "Android did not allow renaming this file"

class PlayerViewModel(app: Application) : AndroidViewModel(app) {
    internal val ctx: Context = app.applicationContext
    internal val repo = MusicRepository(ctx)
    internal val prefs = ctx.getSharedPreferences("sudoplay", Context.MODE_PRIVATE)
    val store = PlaylistStore.shared(ctx)
    /** Online songs that live in playlists, and which of them are now also on the phone. */
    val olib = com.sudosoc.sudoplay.data.OnlineLibrary.shared(ctx)

    // ---- settings / theme ----
    val settings = AppSettings(prefs)
    val themeId: String get() = settings.theme.value
    val haptics = Haptics(ctx) { settings.hapticLevel.value }

    // ---- library ----
    /** Everything MediaStore returned (before hidden folders are applied). */
    var rawSongs by mutableStateOf<List<Song>>(emptyList()); internal set
    var songs by mutableStateOf<List<Song>>(emptyList()); internal set
    /** Voice notes and recordings: kept out of the music, shown in their own section. */
    var voice by mutableStateOf<List<Song>>(emptyList()); internal set
    internal var rawVoice: List<Song> = emptyList()
    internal var voiceIds: Set<Long> = emptySet()
    var loading by mutableStateOf(false); internal set
    internal var byId: Map<Long, Song> = emptyMap()
    internal var refreshJob: Job? = null
    internal var restored = false
    internal var abSong = -1L
    internal var mixSeed = System.currentTimeMillis()
    fun newMix() { mixSeed = System.nanoTime(); mixTick++ }
    var mixTick by mutableIntStateOf(0); internal set

    // ---- playback state ----
    var current by mutableStateOf<Song?>(null); internal set
    var isPlaying by mutableStateOf(false); internal set
    var position by mutableLongStateOf(0L); internal set
    var duration by mutableLongStateOf(0L); internal set
    var shuffle by mutableStateOf(false); internal set
    var repeatMode by mutableIntStateOf(Player.REPEAT_MODE_OFF); internal set
    var speed by mutableFloatStateOf(1f); internal set
    var queue by mutableStateOf<List<Song>>(emptyList()); internal set
    var queueIndex by mutableIntStateOf(0); internal set
    var sleepEndsAt by mutableLongStateOf(0L); internal set
    var sleepEndOfSong by mutableStateOf(false); internal set
    internal var sleepSongId = -1L

    // ---- analysis (loudness gain + real waveform) ----
    var wave by mutableStateOf<FloatArray?>(null); internal set
    internal var waveFor = -1L
    internal val analysisLock = Mutex()
    internal val analysing = HashSet<Long>()
    internal fun analyzeSong(s: Song, forCurrent: Boolean) {
        if (s.online) return
        if (!analysing.add(s.id)) return
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { analysisLock.withLock { Analyzer.analyze(ctx, s.id, s.uri, s.durationMs) } }
            analysing.remove(s.id)
            if (r == null) return@launch
            FxBus.gains[s.id.toString()] = r.gainDb
            if (forCurrent && current?.id == s.id) wave = r.peaks.takeIf { it.isNotEmpty() }
        }
    }

    // ---- lyrics ----
    var lyrics by mutableStateOf<Lyrics?>(null); internal set
    internal var lyricsFor = -1L
    var lyricsBusy by mutableStateOf(false); internal set

    /** The user asked for it (button in the lyrics view): look the current song up online right now. */
    fun findLyricsOnline() {
        val cur = current ?: return
        if (lyricsBusy) return
        lyricsBusy = true
        viewModelScope.launch {
            val l = withContext(Dispatchers.IO) { runCatching { LyricsFetcher.fetch(ctx, cur, force = true) }.getOrNull() }
            lyricsBusy = false
            if (l != null && lyricsFor == cur.id) lyrics = l
        }
    }

    // ---- play stats (drive the smart lists) ----
    var plays by mutableStateOf(parsePlays(prefs.getString("plays", "") ?: "")); internal set
    var recent by mutableStateOf(
        (prefs.getString("recent", "") ?: "").split(",").mapNotNull { it.toLongOrNull() }
    ); internal set
    internal var lastCounted = -1L

    // ---- sound engine ----
    var fx by mutableStateOf(FxState.load(prefs)); internal set
    var userScenes by mutableStateOf(FxScenes.loadUser(prefs)); internal set
    var eqBands by mutableIntStateOf(0); internal set
    var eqMin by mutableIntStateOf(-1500); internal set
    var eqMax by mutableIntStateOf(1500); internal set
    var eqFreqs by mutableStateOf<List<Int>>(emptyList()); internal set

    // ---- car mode (full-screen landscape UI for the head unit) ----
    var carMode by mutableStateOf(false)
    var carChecked = false

    // ---- video clip maker ----
    var clipSong by mutableStateOf<Song?>(null)

    // ---- open-player request (notification tap) ----
    var wantPlayer by mutableStateOf(false); internal set
    fun requestPlayer() { wantPlayer = true; viewModelScope.launch { delay(4000); wantPlayer = false } }
    fun playerOpened() { wantPlayer = false }

    internal val readyActions = mutableListOf<() -> Unit>()
    /** Runs now if the library + player are ready, otherwise right after they are. */
    fun whenReady(a: () -> Unit) { if (controller != null && songs.isNotEmpty()) a() else readyActions += a }
    internal fun flushReady() { if (controller != null && songs.isNotEmpty() && readyActions.isNotEmpty()) { val l = readyActions.toList(); readyActions.clear(); l.forEach { it() } } }
    fun appContext() = ctx
    private val connectedActions = mutableListOf<() -> Unit>()
    /** Like [whenReady] but without waiting for a library: for a file handed over by another app. */
    fun whenConnected(a: () -> Unit) { if (controller != null) a() else connectedActions += a }
    private fun flushConnected() { val l = connectedActions.toList(); connectedActions.clear(); l.forEach { it() } }
    // ---- online (YouTube / SoundCloud / radio / links) ----
    init {
        // streaming quality: "Auto" streams the best on Wi-Fi and a lighter file on mobile data; "Data saver" always a small one
        com.sudosoc.sudoplay.online.Online.capKbps = {
            when (settings.streamQuality.value) {
                1 -> 0
                2 -> 70
                else -> if ((ctx.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager).isActiveNetworkMetered) 128 else 0
            }
        }
    }

    init {
        com.sudosoc.sudoplay.online.AppCore.init(ctx)
        // with the library loaded, more files are recognised as "already on the phone"
        com.sudosoc.sudoplay.online.DownloadCenter.alreadySaved = { item, extra -> localMatch(item, extra)?.id }
        com.sudosoc.sudoplay.online.AppCore.libraryChanged = { refreshLibrary() }
        store.onAdd = { sid -> rememberOnline(sid) }
        com.sudosoc.sudoplay.data.Updates.tidy(ctx, com.sudosoc.sudoplay.ui.APP_VERSION)
        checkForUpdate()
        // followed playlists: look for new songs a little after opening, when it has been a while
        viewModelScope.launch {
            delay(6000)
            com.sudosoc.sudoplay.online.PlaylistSync.schedule(ctx)
            com.sudosoc.sudoplay.online.PlaylistSync.runDue(ctx)
        }
    }

    // ---- "is this song already on the phone?" — same file, or the same title + artist (+ length) in the library ----
    internal var matchSrc: List<Song>? = null
    internal var matchIndex: com.sudosoc.sudoplay.online.LibraryMatch? = null
    /** Where a resolved online song came from when it was played from a "name only" entry. */
    internal val stubOf = HashMap<Long, Long>()
    internal var mixJob: Job? = null
    /** Play a list that may contain online songs: the first one starts as soon as it resolves, the rest are queued behind it in order. */
    /** True when the user turned Offline mode on, or the phone simply has no internet: online-only songs cannot play. */
    val offline: Boolean get() = settings.offlineMode.value || !com.sudosoc.sudoplay.data.NetState.online

    /**
     * Fixes a downloaded file that has a wrong or empty name: writes the new title/artist into the file's library entry,
     * then looks up its cover (Deezer) and lyrics (lrclib) by that name.
     */
    var editSong by mutableStateOf<Song?>(null)
    var deleteAsk by mutableStateOf<List<Song>?>(null)
    /** A question Android has to ask the user (delete / change a file this install did not create). The screen shows it. */
    class SystemRequest(val sender: android.content.IntentSender, val done: (Boolean) -> Unit)
    var systemRequest by mutableStateOf<SystemRequest?>(null); internal set
    internal var pendingSystem: ((Boolean) -> Unit)? = null
    // ---- playlist import ----
    var importBusy by mutableStateOf<String?>(null); internal set
    // ---- playlist preview (Discover): open a public playlist without adding anything ----
    class PlaylistPreview(title: String, val thumb: String?, val url: String) {
        var title by mutableStateOf(title)
        var loading by mutableStateOf(true)
        var error by mutableStateOf<String?>(null)
        var tracks by mutableStateOf<List<com.sudosoc.sudoplay.online.ImpTrack>>(emptyList())
        var added by mutableStateOf(false)
    }
    var preview by mutableStateOf<PlaylistPreview?>(null); internal set
    val onlineSongs = HashMap<Long, Song>()
    var onlineBusy by mutableStateOf<String?>(null); internal set
    var onlineError by mutableStateOf<String?>(null)
    var onlineNote by mutableStateOf<String?>(null)
    /** What each online song was found as (so a failed YouTube stream can be retried elsewhere, and so it can be downloaded). */
    val onlineOrigin = HashMap<Long, com.sudosoc.sudoplay.online.OnlineItem>()
    /** Download dialog request, shown on top of everything: (items, group name for a new playlist). */
    var openStudio by mutableStateOf(false)
    var dlRequest by mutableStateOf<Pair<List<com.sudosoc.sudoplay.online.OnlineItem>, String>?>(null)
    /** "Find this song online": the Online tab picks this up, searches it, and clears it. */
    var onlineQuery by mutableStateOf<String?>(null)
    val search = com.sudosoc.sudoplay.ui.OnlineSearchState()
    var wantTab by mutableStateOf<Int?>(null)
    /** Asked from outside (a notification, the share window): show this playlist. */
    var wantPlaylist by mutableStateOf<String?>(null)
    /** The search over the whole app, and where one of its results leads. */
    var showSearch by mutableStateOf(false)
    internal var wantDetail by mutableStateOf<com.sudosoc.sudoplay.ui.Detail?>(null)
    var wantSettings by mutableStateOf<String?>(null)
    internal val favPrefs get() = (prefs.getString("fav_sheikhs", "") ?: "").split("\n").filter { it.contains('\t') }
    var favSheikhs by mutableStateOf(favPrefs.map { it.substringBefore('\t') to it.substringAfter('\t') })
    internal var playJob: Job? = null
    var infoSong by mutableStateOf<Song?>(null)

    // ---- audio editor / ringtone maker ----
    var editor by mutableStateOf<AudioEdit?>(null); internal set
    var joiner by mutableStateOf<JoinJob?>(null); internal set
    var madeFile by mutableStateOf<MadeFile?>(null)
    var showTools by mutableStateOf(false)
    var settingsHome by mutableStateOf(false)

    // ---- new version ----
    var update by mutableStateOf<com.sudosoc.sudoplay.data.Updates.Release?>(null); internal set
    var updateStage by mutableStateOf<UpdateStage>(UpdateStage.Offer); internal set
    internal var updateJob: kotlinx.coroutines.Job? = null
    // ---- bookmarks (a note + a timestamp, on any song) ----
    class Bookmark(val ms: Long, val note: String)
    var bookmarks by mutableStateOf(loadBookmarks()); internal set
    // ---- listening clock (plays per hour of the day) ----
    var hourCounts by mutableStateOf(
        (prefs.getString("hours", "") ?: "").split(",").mapNotNull { it.toIntOrNull() }.let { if (it.size == 24) it else List(24) { 0 } }
    ); internal set

    // ---- smart output: remember a sound profile per headphones / speaker ----
    internal val audioMgr = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    var outputName by mutableStateOf("Phone speaker"); internal set
    internal var outputKey = "speaker"
    internal val deviceCb = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = routeChanged(true)
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = routeChanged(false)
    }

    // ---- A-B loop ----
    var abA by mutableStateOf<Long?>(null); internal set
    var abB by mutableStateOf<Long?>(null); internal set
    // ---- shake to skip ----
    internal val sensors = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    internal var shakeOn = false
    internal var lastShake = 0L
    internal val shakeListener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            val g = sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2]) / 9.81f
            val now = System.currentTimeMillis()
            if (g > 2.7f && now - lastShake > 1000) { lastShake = now; haptics.heavy(); next() }
        }
        override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    }
    // ---- UI helpers ----
    var playlistTarget by mutableStateOf<Song?>(null)

    internal var controller: MediaController? = null

    internal val mediaObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            refreshJob?.cancel()
            refreshJob = viewModelScope.launch { delay(1500); refreshLibrary() }
        }
    }

    /** Songs whose link was already re-fetched and have not played since: one retry each, then give up on them. */
    internal val refreshedAt = HashMap<Long, Long>()
    internal var errorStreak = 0

    internal val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = sync()
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) errorStreak = 0
        }
        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            val cur = current ?: return
            if (!cur.online) { brokenFile(cur); return }
            val origin = onlineOrigin[cur.id]
            val now = android.os.SystemClock.elapsedRealtime()
            // at most one new link per song per minute, so a source that keeps failing cannot loop
            val mayRefresh = origin != null && !offline && refreshedAt[cur.id].let { it == null || now - it > 60_000 }
            if (mayRefresh) { refreshedAt[cur.id] = now; refreshLink(cur, origin!!, error) } else giveUp(cur, error)
        }
    }

    init {
        val token = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
        val future = MediaController.Builder(ctx, token).buildAsync()
        future.addListener({
            runCatching { future.get() }.getOrNull()?.let {
                controller = it; flushReady()
                // online items can be muxed video files; we only ever want their sound
                it.trackSelectionParameters = it.trackSelectionParameters.buildUpon().setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_VIDEO, true).build()
                it.addListener(listener)
                if (it.mediaItemCount > 0) restored = true
                sync()
                loadEqInfo()
                tryRestore()
                applyMisc()
                changePitch(settings.pitchSemi.value)
                flushConnected()
            }
        }, MoreExecutors.directExecutor())

        viewModelScope.launch {
            var tick = 0
            while (isActive) {
                delay(if (abB != null) 150 else 400)
                controller?.let { if (it.isPlaying) position = it.currentPosition }
                abB?.let { b -> abA?.let { a -> if (position >= b) seekTo(a) } }
                updateShake()
                if (sleepEndsAt != 0L && System.currentTimeMillis() > sleepEndsAt) sleepEndsAt = 0L
                if (++tick % 10 == 0) saveLecture()
            }
        }

        currentOutput().let { outputKey = it.first; outputName = it.second }
        audioMgr.registerAudioDeviceCallback(deviceCb, Handler(Looper.getMainLooper()))

        // pick up new / deleted music without a manual refresh
        ctx.contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, mediaObserver)
    }


    fun refreshLibrary() {
        viewModelScope.launch {
            loading = true
            val minDur = settings.minDurationSec.value
            val separate = settings.separateVoice.value
            val audio = withContext(Dispatchers.IO) { runCatching { repo.loadAudio(minDur, separate) }.getOrDefault(com.sudosoc.sudoplay.data.MusicRepository.Audio(emptyList(), emptyList())) }
            val list = audio.songs
            rawVoice = audio.voice
            rawSongs = list
            CoverStore.registerSongs(list + audio.voice)
            applyLibraryFilters()
            reconcileIds()
            loading = false
            libraryLoaded = true
            sync()
            tryRestore()
        }
    }

    // ---- the queue left from last time (the playback service saves it) ----
    internal var libraryLoaded = false
    internal val hasLibraryAccess: Boolean
        get() = androidx.core.content.ContextCompat.checkSelfPermission(ctx,
            if (android.os.Build.VERSION.SDK_INT >= 33) android.Manifest.permission.READ_MEDIA_AUDIO else android.Manifest.permission.READ_EXTERNAL_STORAGE,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED

    // ---- Android renumbers files (new phone, moved file): keep playlists, counts and bookmarks pointing at the right songs ----
    internal val songIndex = com.sudosoc.sudoplay.data.SongIndex(ctx)

    internal fun sync() {
        val c = controller ?: return
        isPlaying = c.isPlaying
        shuffle = c.shuffleModeEnabled
        repeatMode = c.repeatMode
        speed = c.playbackParameters.speed
        queue = (0 until c.mediaItemCount).mapNotNull { songOf(c.getMediaItemAt(it)) }
        queueIndex = c.currentMediaItemIndex
        current = c.currentMediaItem?.let { songOf(it) }
        duration = c.duration.takeIf { it > 0 } ?: current?.durationMs ?: 0L
        position = c.currentPosition

        val cur = current
        if (sleepEndOfSong && cur?.id != sleepSongId) sleepEndOfSong = false
        if (cur?.id != abSong) { abSong = cur?.id ?: -1L; abA = null; abB = null }
        if (cur != null && cur.id != waveFor) {
            waveFor = cur.id
            wave = Analyzer.cached(ctx, cur.id)?.peaks?.takeIf { it.isNotEmpty() }
            analyzeSong(cur, true)
        }
        queue.getOrNull(queueIndex + 1)?.let { n -> if (FxBus.gains[n.id.toString()] == null) analyzeSong(n, false) }
        if (cur != null && cur.id != lyricsFor) {
            lyricsFor = cur.id
            lyrics = null
            viewModelScope.launch {
                val l = withContext(Dispatchers.IO) {
                    runCatching { LyricsLoader.load(ctx, cur) ?: if (settings.autoLyrics.value && cur.id !in voiceIds) LyricsFetcher.fetch(ctx, cur) else null }.getOrNull()
                }
                if (lyricsFor == cur.id) lyrics = l
            }
        }
        if (cur != null && isPlaying && cur.id != lastCounted && settings.countPlays.value && cur.id !in voiceIds && !com.sudosoc.sudoplay.data.Backup.replaced) {
            lastCounted = cur.id
            plays = plays + (cur.id to ((plays[cur.id] ?: 0) + 1))
            recent = (listOf(cur.id) + recent.filter { it != cur.id }).take(50)
            val hr = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
            hourCounts = hourCounts.toMutableList().also { it[hr] = it[hr] + 1 }
            prefs.edit().putString("hours", hourCounts.joinToString(",")).apply()
            prefs.edit()
                .putString("plays", plays.entries.joinToString(",") { "${it.key}:${it.value}" })
                .putString("recent", recent.joinToString(","))
                .apply()
        }
    }

    // ---- presets saved per section (reverb presets live with reverb, echo with echo, …) ----
    var sectionPresets by mutableStateOf(FxSection.entries.associateWith { FxSections.loadUser(prefs, it) }); internal set
    // ---- several songs at once (multi-select) ----
    val sel = com.sudosoc.sudoplay.ui.SelectionState()
    val undo = com.sudosoc.sudoplay.ui.UndoState()

    override fun onCleared() {
        ctx.contentResolver.unregisterContentObserver(mediaObserver)
        runCatching { audioMgr.unregisterAudioDeviceCallback(deviceCb) }
        controller?.removeListener(listener)
        controller?.release()
        super.onCleared()
    }
}

internal fun parsePlays(raw: String): Map<Long, Int> =
    raw.split(",").mapNotNull {
        val p = it.split(":")
        val id = p.getOrNull(0)?.toLongOrNull()
        val n = p.getOrNull(1)?.toIntOrNull()
        if (id != null && n != null) id to n else null
    }.toMap()
