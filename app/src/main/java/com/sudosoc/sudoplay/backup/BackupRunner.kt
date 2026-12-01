package com.sudosoc.sudoplay.backup

import android.content.Context
import android.net.Uri
import com.sudosoc.sudoplay.data.Backup
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/** Runs one backup or restore at a time and says how it is going. */
object BackupRunner {
    data class State(
        val running: Boolean = false,
        val restoring: Boolean = false,
        val progress: Progress? = null,
        /** Set when a restore has put the settings back: the app has to start again. */
        val restored: BackupEngine.Restored? = null,
    )

    var state by mutableStateOf(State()); private set
    private val busy = AtomicBoolean(false)
    @Volatile private var stopAsked = false

    /** Replaced by the tests. */
    internal var targetFor: (Context, BackupConfig) -> BackupTarget = { ctx, config -> makeTarget(ctx, config) }

    private fun makeTarget(ctx: Context, config: BackupConfig): BackupTarget = when (config.where.value) {
        "drive" -> {
            var last: String? = null
            // a token works for about an hour; asking Google each time hands out the current one
            DriveTarget({ fresh -> if (!fresh && last != null && System.currentTimeMillis() - lastAt < 5 * 60_000) last!! else DriveAuth.token(ctx, if (fresh) last else null).also { last = it; lastAt = System.currentTimeMillis() } })
        }
        "folder" -> TreeTarget(ctx.applicationContext, Uri.parse(config.folder.value))
        else -> throw IOException("Choose where to keep the backup first")
    }
    @Volatile private var lastAt = 0L

    fun stop() { stopAsked = true }

    private fun friendly(e: Throwable): String = when {
        e is java.net.UnknownHostException || e is java.net.ConnectException || e is java.net.SocketTimeoutException -> "No internet connection"
        e is DriveAuth.NeedsUser || e is DriveException || e is Cancelled -> e.message!!
        e is SecurityException -> "The backup folder is not available"
        else -> e.message ?: "Something went wrong"
    }

    /** Returns null when another run is going on. Call off the main thread. */
    fun backup(ctx: Context, missing: Missing = Missing.Ask, takeOver: Boolean = false, alsoStop: () -> Boolean = { false }, onProgress: (Progress) -> Unit = {}): Result<Outcome>? {
        if (!busy.compareAndSet(false, true)) return null
        val app = ctx.applicationContext
        val config = BackupConfig(app)
        stopAsked = false
        state = State(running = true)
        return try {
            val outcome = BackupEngine.backup(
                targetFor(app, config), PhoneData.items(app, config), config.device, PhoneData.deviceName(),
                HashCache(File(app.filesDir, "backup_hashes.json")), missing, takeOver,
                progress = { p -> state = State(running = true, progress = p); onProgress(p) }, stop = { stopAsked || alsoStop() }, restoredFrom = config.restoredFrom,
                leftOut = { PhoneData.leftOut(it, config) },
            )
            config.lastError = ""
            when (outcome) {
                is Outcome.Done -> { config.lastTime = System.currentTimeMillis(); config.lastReport = outcome.report; config.question = null }
                is Outcome.Ask -> config.question = outcome.question
            }
            Result.success(outcome)
        } catch (e: Throwable) {
            if (e !is Cancelled) config.lastError = friendly(e)
            Result.failure(IOException(friendly(e), e))
        } finally {
            state = State()
            busy.set(false)
        }
    }

    /** [songs] / [settings]: which parts to bring back. */
    fun restore(ctx: Context, songs: Boolean, settings: Boolean, onProgress: (Progress) -> Unit = {}): Result<BackupEngine.Restored>? {
        if (!busy.compareAndSet(false, true)) return null
        val app = ctx.applicationContext
        val config = BackupConfig(app)
        stopAsked = false
        state = State(running = true, restoring = true)
        var finished: BackupEngine.Restored? = null
        return try {
            val target = targetFor(app, config)
            val manifest = BackupEngine.look(target) ?: throw IOException("There is no backup there yet")
            val wanted = manifest.entries.filter { if (Kind.isAudio(it.kind)) songs else settings }
                // pictures and lyrics first, the settings last
                .sortedBy { if (it.kind == Kind.SETTINGS) 2 else if (it.kind == Kind.APP) 0 else 1 }
            val sink = PhoneData.PhoneSink(app)
            val result = BackupEngine.restore(
                target, wanted, sink, File(app.cacheDir, "restore"),
                progress = { p -> state = State(running = true, restoring = true, progress = p); onProgress(p) }, stop = { stopAsked },
            )
            if (settings && wanted.any { it.kind == Kind.SETTINGS } && !sink.applySettings()) {
                if (Backup.replaced) finished = result      // part of it went in: the app still has to start again
                throw IOException("The settings in the backup could not be read")
            }
            config.lastError = ""
            config.restoredFrom = manifest.device
            config.question = null
            finished = result
            Result.success(result)
        } catch (e: Throwable) {
            if (e !is Cancelled) config.lastError = friendly(e)
            Result.failure(IOException(friendly(e), e))
        } finally {
            state = State(restored = finished.takeIf { settings })
            busy.set(false)
        }
    }

    fun clearRestored() { if (!busy.get()) { state = State(); Backup.replaced = false } }
}
