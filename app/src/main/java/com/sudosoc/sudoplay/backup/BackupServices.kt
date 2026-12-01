package com.sudosoc.sudoplay.backup

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.sudosoc.sudoplay.MainActivity
import com.sudosoc.sudoplay.ui.Logos
import com.sudosoc.sudoplay.ui.Tr

private const val CHANNEL = "backup"
private const val PROGRESS_ID = 1003
private const val RESULT_ID = 1004

private fun words(ctx: Context) {
    Tr.ar = Tr.isArabic(ctx.getSharedPreferences("sudoplay", Context.MODE_PRIVATE).getString("lang", "auto") ?: "auto")
}

private fun open(ctx: Context) = PendingIntent.getActivity(
    ctx, RESULT_ID, Intent(ctx, MainActivity::class.java).setAction(MainActivity.ACTION_OPEN_BACKUP).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
)

private fun base(ctx: Context): NotificationCompat.Builder {
    words(ctx)
    (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
        .createNotificationChannel(NotificationChannel(CHANNEL, Tr.t("Backup"), NotificationManager.IMPORTANCE_LOW))
    return NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(Logos.smallIcon(ctx)).setContentIntent(open(ctx))
}

private fun tell(ctx: Context, title: String, text: String) {
    if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
    runCatching {
        val n = base(ctx)
        NotificationManagerCompat.from(ctx).notify(RESULT_ID, n.setContentTitle(Tr.t(title)).setContentText(Tr.t(text)).setAutoCancel(true).build())
    }
}

private fun report(ctx: Context, result: Result<Outcome>, quietWhenFine: Boolean) {
    result.onSuccess { o ->
        when (o) {
            is Outcome.Done -> if (!quietWhenFine) tell(ctx, "Backup done", "${o.report.uploaded} uploaded, ${o.report.removed} removed")
            is Outcome.Ask -> tell(ctx, "Backup is waiting for you", "Open it to decide what to do")
        }
    }.onFailure { if (it.cause !is Cancelled) tell(ctx, "Backup didn't finish", it.message.orEmpty()) }
}

/** A backup or restore the user started: keeps going with a progress notification when the app is closed. */
class BackupService : Service() {
    private var working = false

    override fun onBind(intent: Intent?): IBinder? = null

    private fun progressNotification(restoring: Boolean, p: Progress?) = base(this)
        .setContentTitle(Tr.t(if (restoring) "Restoring your backup" else "Backing up"))
        .setContentText(
            if (p == null) Tr.t("Starting…") else Tr.t(if (p.reading) "Comparing files" else if (restoring) "Downloading" else "Uploading") + "  ${p.done + 1}/${maxOf(p.count, p.done + 1)}",
        )
        .setProgress(1000, fraction(p), p == null)
        .setOngoing(true).setOnlyAlertOnce(true)
        .addAction(0, Tr.t("Stop"), PendingIntent.getService(this, 1, Intent(this, BackupService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        .build()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) { BackupRunner.stop(); if (!working) stopSelf(); return START_NOT_STICKY }
        val restoring = intent?.action == RESTORE
        words(this)
        runCatching {
            ServiceCompat.startForeground(this, PROGRESS_ID, progressNotification(restoring, null),
                if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0)
        }.onFailure { stopSelf(); return START_NOT_STICKY }
        if (intent == null || working) { if (!working) stopSelf(); return START_NOT_STICKY }
        working = true
        val lock = (getSystemService(Context.POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "sudoplay:backup")
        lock.acquire(6 * 60 * 60 * 1000L)
        Thread {
            var shown = 0L
            val show = { p: Progress ->
                val now = System.currentTimeMillis()
                if (now - shown > 600) {
                    shown = now
                    runCatching { (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(PROGRESS_ID, progressNotification(restoring, p)) }
                }
                Unit
            }
            try {
                if (restoring) {
                    BackupRunner.restore(this, intent.getBooleanExtra(SONGS, true), intent.getBooleanExtra(SETTINGS, true), show)
                        ?.onSuccess { tell(this, "Restore done", if (it.failed == 0) "${it.written} files brought back" else "${it.written} files brought back, ${it.failed} failed") }
                        ?.onFailure { if (it.cause !is Cancelled) tell(this, "Restore didn't finish", it.message.orEmpty()) }
                } else {
                    val missing = Missing.entries.getOrElse(intent.getIntExtra(MISSING, 0)) { Missing.Ask }
                    BackupRunner.backup(this, missing, intent.getBooleanExtra(TAKE_OVER, false), onProgress = show)?.let { report(this, it, quietWhenFine = false) }
                }
            } finally {
                if (lock.isHeld) lock.release()
                working = false
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }.start()
        return START_NOT_STICKY
    }

    /** Android allows this kind of service some hours a day; stop cleanly when it says so. */
    override fun onTimeout(startId: Int, fgsType: Int) { BackupRunner.stop(); stopSelf() }

    companion object {
        private const val BACKUP = "backup"
        private const val RESTORE = "restore"
        private const val STOP = "stop"
        private const val MISSING = "missing"
        private const val TAKE_OVER = "take_over"
        private const val SONGS = "songs"
        private const val SETTINGS = "settings"

        internal fun fraction(p: Progress?): Int = when {
            p == null -> 0
            p.reading || p.totalBytes <= 0 -> if (p.count == 0) 0 else (p.done * 1000L / p.count).toInt()
            else -> (p.bytes * 1000 / p.totalBytes).toInt()
        }.coerceIn(0, 1000)

        fun backup(ctx: Context, missing: Missing = Missing.Ask, takeOver: Boolean = false) =
            ContextCompat.startForegroundService(ctx, Intent(ctx, BackupService::class.java).setAction(BACKUP).putExtra(MISSING, missing.ordinal).putExtra(TAKE_OVER, takeOver))

        fun restore(ctx: Context, songs: Boolean, settings: Boolean) =
            ContextCompat.startForegroundService(ctx, Intent(ctx, BackupService::class.java).setAction(RESTORE).putExtra(SONGS, songs).putExtra(SETTINGS, settings))
    }
}

/** The automatic backup. Android runs a job for about ten minutes; a long one continues in a following job. */
class BackupJobService : JobService() {
    @Volatile private var stopped = false

    override fun onStartJob(params: JobParameters): Boolean {
        val config = BackupConfig(this)
        // the one-off run (“when on Wi-Fi”, or the rest of a long one) goes ahead even with automatic backup off
        if (config.where.value.isEmpty() || (config.every.value == 0 && params.jobId != BackupSchedule.MORE)) return false
        stopped = false
        val started = System.currentTimeMillis()
        var outOfTime = false
        Thread {
            val result = BackupRunner.backup(this, alsoStop = {
                if (System.currentTimeMillis() - started > 9 * 60 * 1000L) outOfTime = true
                stopped || outOfTime
            })
            if (result != null && !stopped) {
                if (outOfTime && result.exceptionOrNull()?.cause is Cancelled) BackupSchedule.carryOn(this)
                else report(this, result, quietWhenFine = true)
            }
            if (!stopped) jobFinished(params, false)
        }.start()
        return true
    }

    // Wi-Fi went away or Android needs the room: try again later
    override fun onStopJob(params: JobParameters): Boolean { stopped = true; return true }
}

object BackupSchedule {
    private const val PERIODIC = 4201
    const val MORE = 4202
    private const val DAY = 24 * 60 * 60 * 1000L

    private fun job(ctx: Context, id: Int, config: BackupConfig) = JobInfo.Builder(id, ComponentName(ctx, BackupJobService::class.java))
        // a folder on the phone needs no network
        .apply { if (config.where.value == "drive") setRequiredNetworkType(if (config.wifiOnly.value) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY) }
        .setRequiresBatteryNotLow(true)

    /** Call after any change of the choices, and when the app starts. */
    fun apply(ctx: Context) {
        runCatching {
            val config = BackupConfig(ctx)
            val scheduler = ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
            if (config.where.value.isEmpty()) { scheduler.cancel(PERIODIC); scheduler.cancel(MORE); return }
            if (config.every.value == 0) { scheduler.cancel(PERIODIC); return }
            val wanted = job(ctx, PERIODIC, config).setPeriodic(config.every.value * DAY).setPersisted(true).build()
            val now = scheduler.getPendingJob(PERIODIC)
            // scheduling the same thing again would restart its waiting time
            if (now != null && now.intervalMillis == wanted.intervalMillis && now.networkType == wanted.networkType) return
            scheduler.schedule(wanted)
        }
    }

    fun carryOn(ctx: Context) {
        runCatching {
            val config = BackupConfig(ctx)
            (ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler)
                .schedule(job(ctx, MORE, config).setMinimumLatency(60_000).setPersisted(true).build())
        }
    }
}
