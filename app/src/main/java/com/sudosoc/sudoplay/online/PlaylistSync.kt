package com.sudosoc.sudoplay.online

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.sudosoc.sudoplay.MainActivity
import com.sudosoc.sudoplay.R
import com.sudosoc.sudoplay.data.MusicRepository
import com.sudosoc.sudoplay.data.OnlineEntry
import com.sudosoc.sudoplay.data.OnlineLibrary
import com.sudosoc.sudoplay.data.PlaylistStore
import com.sudosoc.sudoplay.data.Sub
import com.sudosoc.sudoplay.data.SubStore
import com.sudosoc.sudoplay.ui.Tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** The stored form of one imported song; the id stays the same every time the source is read again. */
fun entryOf(t: ImpTrack): OnlineEntry {
    val key = if (t.url.isNotBlank()) t.url else "search:" + (t.artist + "|" + t.title).lowercase().replace(Regex("\\s+"), " ").trim()
    return OnlineEntry(Online.idFor(key), t.kind?.name ?: "Link", t.title, t.artist, t.thumb, t.durationSec, t.url)
}

/**
 * Keeps imported playlists up to date: reads the source again, adds the songs that appeared since last time
 * and (if asked) downloads them. It never removes anything, and never brings back a song the user removed.
 */
object PlaylistSync {
    class Result(val name: String, val playlistId: String, val added: Int, val error: String? = null)

    /** Reads a source; replaced in tests. */
    internal var read: suspend (String) -> ImpList = { PlaylistImport.fromLink(it) }
    private val lock = Mutex()
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private const val STALE = 6 * 60 * 60 * 1000L
    private const val JOB_PERIODIC = 4101
    private const val JOB_WIFI = 4102

    /** Which of the source's songs are new to this playlist. */
    internal fun newOnes(fetched: List<Long>, known: Set<Long>, present: Set<Long>): List<Long> = fetched.distinct().filter { it !in known && it !in present }

    /** Starts following [url]. [known] = what is already accounted for (everything, right after an import; nothing when linking an old playlist). */
    fun link(ctx: Context, playlistId: String, url: String, known: Set<Long> = emptySet(), download: Boolean = true, follow: Boolean = true, waiting: Set<Long> = emptySet()) {
        SubStore.shared(ctx).put(Sub(playlistId, url.trim(), on = follow, download = download, known = known, todo = waiting, checked = if (known.isEmpty()) 0 else System.currentTimeMillis()))
        schedule(ctx)
        // songs asked for right away; this goes on after the window that asked is closed
        if (waiting.isNotEmpty()) background.launch { runCatching { lock.withLock { download(ctx.applicationContext, playlistId) } } }
    }

    fun update(ctx: Context, sub: Sub) { SubStore.shared(ctx).put(sub); schedule(ctx) }
    fun unlink(ctx: Context, playlistId: String) { SubStore.shared(ctx).remove(playlistId); schedule(ctx) }

    /** One playlist: read the source, add what is new, queue the downloads. */
    suspend fun check(ctx: Context, playlistId: String): Result? = lock.withLock {
        AppCore.init(ctx)
        val subs = SubStore.shared(ctx)
        val store = PlaylistStore.shared(ctx)
        val olib = OnlineLibrary.shared(ctx)
        val sub = subs.get(playlistId) ?: return@withLock null
        val playlist = store.get(playlistId) ?: run { subs.remove(playlistId); return@withLock null }
        val list = try {
            withContext(Dispatchers.IO) { read(sub.url) }.also { if (it.tracks.isEmpty()) throw java.io.IOException("No songs found in that") }
        } catch (e: CancellationException) { throw e } catch (e: Throwable) {
            val msg = Friendly.of(e)
            subs.get(playlistId)?.let { subs.put(it.copy(checked = System.currentTimeMillis(), error = msg)) }
            return@withLock Result(playlist.name, playlistId, 0, msg)
        }
        val entries = list.tracks.map(::entryOf).distinctBy { it.id }
        val added = withContext(Dispatchers.Main) {
            val now = store.get(playlistId) ?: return@withContext null
            val current = subs.get(playlistId) ?: return@withContext null
            // a song saved as a file counts as present under its online id too
            val inList = now.songIds.toSet()
            val present = inList + entries.mapNotNull { e -> e.id.takeIf { olib.localFor(it)?.let { local -> local in inList } == true } }
            val fresh = newOnes(entries.map { it.id }, current.known, present).toSet()
            // never overwrite an entry: a name-only song may already have been found and given a link
            olib.putAll(entries.filter { it.id in fresh && olib.get(it.id) == null })
            if (fresh.isNotEmpty()) store.addSongs(playlistId, entries.map { it.id }.filter { it in fresh })
            val songs = store.get(playlistId)?.songIds?.toSet().orEmpty()
            val todo = (current.todo + if (current.download) fresh else emptySet()).filter { it in songs }.toSet()
            subs.put(current.copy(known = current.known + entries.map { it.id }, todo = todo, checked = System.currentTimeMillis(), lastNew = fresh.size, error = ""))
            fresh.size
        } ?: return@withLock null
        download(ctx, playlistId)
        Result(playlist.name, playlistId, added)
    }

    /** Queues the songs still waiting. What cannot start now (mobile data with "Wi-Fi only", no source) stays on the list. */
    private suspend fun download(ctx: Context, playlistId: String) {
        val subs = SubStore.shared(ctx)
        val olib = OnlineLibrary.shared(ctx)
        val sub = subs.get(playlistId) ?: return
        if (!sub.download || sub.todo.isEmpty()) return
        if (DownloadCenter.blockedByWifiOnly(quiet = true)) { scheduleWifi(ctx); return }
        val phone = withContext(Dispatchers.IO) { runCatching { LibraryMatch(MusicRepository(ctx).loadSongs(1)) }.getOrNull() }
        for (id in sub.todo) {
            val e = olib.get(id)
            val done = when {
                e == null || olib.localFor(id) != null -> true
                else -> {
                    val onPhone = phone?.find(e.title, e.artist, e.durationSec)
                    if (onPhone != null) { withContext(Dispatchers.Main) { olib.mapLocal(id, onPhone.id) }; true }
                    else queue(e, id)
                }
            }
            if (done) withContext(Dispatchers.Main) { subs.get(playlistId)?.let { subs.put(it.copy(todo = it.todo - id)) } }
        }
    }

    /** True once the download is in the queue (which survives the app being closed). */
    private suspend fun queue(e: OnlineEntry, id: Long): Boolean = try {
        val kind = runCatching { OnlineKind.valueOf(e.kind) }.getOrDefault(OnlineKind.Link)
        val item = if (!e.needsSearch) OnlineItem(kind, e.title, e.artist, e.thumb, e.durationSec, e.url)
        else Online.findFor(e.title, e.artist, e.durationSec)
        val option = item?.let { DownloadCenter.best(it) }
        if (item == null || option == null) false
        else withContext(Dispatchers.Main) {
            if (!DownloadCenter.isBusyWith(DownloadCenter.keysOf(item, id))) DownloadCenter.enqueue(e.title, e.artist, option, null, item, listOf(id))
            true
        }
    } catch (x: CancellationException) { throw x } catch (x: Throwable) { false }

    /** Every followed playlist that is due (or all of them when [force]). [announce] = tell about new songs with a notification. */
    suspend fun runDue(ctx: Context, force: Boolean = false, announce: Boolean = true): List<Result> {
        val subs = SubStore.shared(ctx)
        val wanted = subs.all().filter { it.on || it.todo.isNotEmpty() }
        if (wanted.isEmpty() || !connected(ctx)) return emptyList()
        AppCore.init(ctx)
        val out = ArrayList<Result>()
        for (s in wanted) {
            if (s.on && (force || System.currentTimeMillis() - s.checked >= STALE)) check(ctx, s.playlistId)?.let { out += it }
            else if (s.todo.isNotEmpty()) lock.withLock { download(ctx, s.playlistId) }
        }
        if (announce) out.filter { it.added > 0 }.forEach { notifyNew(ctx, it) }
        return out
    }

    private fun connected(ctx: Context): Boolean = runCatching {
        (ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).activeNetwork != null
    }.getOrDefault(true)

    private fun notifyNew(ctx: Context, r: Result) {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
        runCatching {
            Tr.ar = Tr.isArabic(ctx.getSharedPreferences("sudoplay", Context.MODE_PRIVATE).getString("lang", "auto") ?: "auto")
            val manager = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(NotificationChannel("sync", Tr.t("New songs in playlists"), NotificationManager.IMPORTANCE_DEFAULT))
            val open = Intent(ctx, MainActivity::class.java).setAction(MainActivity.ACTION_OPEN_PLAYLIST).putExtra(MainActivity.EXTRA_PLAYLIST, r.playlistId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val n = NotificationCompat.Builder(ctx, "sync")
                .setSmallIcon(com.sudosoc.sudoplay.ui.Logos.smallIcon(ctx))
                .setContentTitle(r.name)
                .setContentText(Tr.t(if (r.added == 1) "1 new song" else "${r.added} new songs"))
                .setContentIntent(PendingIntent.getActivity(ctx, r.playlistId.hashCode(), open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                .setAutoCancel(true).build()
            NotificationManagerCompat.from(ctx).notify(r.playlistId.hashCode(), n)
        }
    }

    // ---------------- running while the app is closed ----------------
    /** A check about twice a day while at least one playlist is followed; Android picks the exact moment. */
    fun schedule(ctx: Context) {
        runCatching {
            val scheduler = ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
            if (SubStore.shared(ctx).all().none { it.on || it.todo.isNotEmpty() }) { scheduler.cancel(JOB_PERIODIC); scheduler.cancel(JOB_WIFI); return }
            // scheduling again would restart the 12 hours every time the app is opened
            if (scheduler.getPendingJob(JOB_PERIODIC) != null) return
            scheduler.schedule(JobInfo.Builder(JOB_PERIODIC, ComponentName(ctx, SyncJobService::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(12 * 60 * 60 * 1000L)
                .setPersisted(true).build())
        }
    }

    private fun scheduleWifi(ctx: Context) {
        runCatching {
            val scheduler = ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
            if (scheduler.getPendingJob(JOB_WIFI) != null) return
            scheduler.schedule(JobInfo.Builder(JOB_WIFI, ComponentName(ctx, SyncJobService::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED).build())
        }
    }
}

class SyncJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        work = scope.launch {
            // a job may run for about ten minutes; downloads still going then stay queued and resume next time
            withTimeoutOrNull(9 * 60 * 1000L) {
                runCatching { PlaylistSync.runDue(applicationContext, force = true) }
                while (DownloadCenter.activeCount > 0) delay(2000)
            }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean { work?.cancel(); return false }
}
