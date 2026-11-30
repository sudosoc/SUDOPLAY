package com.sudosoc.sudoplay.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sudosoc.sudoplay.*
import com.sudosoc.sudoplay.backup.*
import com.sudosoc.sudoplay.data.Storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun day(time: Long): String = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(time))

private fun folderLabel(uri: String): String = runCatching { DocumentsContract.getTreeDocumentId(Uri.parse(uri)).replace("primary:", "").ifEmpty { "/" } }.getOrDefault("")

internal fun restartApp(ctx: Context) {
    ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)?.component?.let { ctx.startActivity(Intent.makeRestartActivityTask(it)) }
    Runtime.getRuntime().exit(0)
}

/** Shown over everything once a restore has replaced the settings: what is on screen is out of date. */
@Composable
fun RestoredDialog() {
    val result = BackupRunner.state.restored ?: return
    val ctx = LocalContext.current
    AlertDialog(
        onDismissRequest = {}, title = { Text("Restore done") },
        text = {
            Text(
                if (Tr.ar) "رجع ${result.written} ملف، و${result.present} كانوا موجودين" + (if (result.failed > 0) "، وفشل ${result.failed}" else "") + ". التطبيق هيفتح من جديد."
                else "${result.written} files brought back, ${result.present} were already here" + (if (result.failed > 0) ", ${result.failed} failed" else "") + ". The app will start again.",
            )
        },
        confirmButton = { TextButton({ restartApp(ctx) }) { Text("Restart") } },
    )
}

@Composable
internal fun AutoBackupSection(vm: PlayerViewModel) {
    val t = LocalSudo.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val config = remember { BackupConfig(ctx) }
    val state = BackupRunner.state
    // results are written by the service: read them again whenever a run starts or ends
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(state.running) { tick++ }
    var connecting by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var restoreFrom by remember { mutableStateOf<Manifest?>(null) }
    var looking by remember { mutableStateOf(false) }

    fun changed() { BackupSchedule.apply(ctx); tick++ }
    fun use(where: String) {
        if (config.where.value != where) config.forgetHistory()
        config.where.set(where); problem = null; changed()
    }
    /** Like a messaging app: once connected, the first backup starts by itself. */
    fun firstBackup() {
        if (config.lastTime != 0L) return
        val metered = (ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager).isActiveNetworkMetered
        if (config.where.value == "drive" && config.wifiOnly.value && metered) {
            BackupSchedule.carryOn(ctx)
            toastText(ctx, "The first backup starts when you are on Wi-Fi")
        } else BackupService.backup(ctx)
    }
    fun driveReady(token: String) {
        scope.launch {
            val checked = withContext(Dispatchers.IO) {
                runCatching {
                    val drive = DriveTarget({ token })
                    drive.list()   // proves the backup can really be reached before saying “connected”
                    runCatching { drive.account().first }.getOrDefault("")
                }
            }
            checked.onSuccess { use("drive"); config.account.set(it); firstBackup() }.onFailure { problem = it.message }
            connecting = false
        }
    }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        runCatching { DriveAuth.accept(ctx, r.data) }.onSuccess(::driveReady).onFailure { problem = DriveAuth.explain(it); connecting = false }
    }
    fun connectDrive() {
        if (!DriveAuth.available(ctx)) { problem = "This phone has no Google Play services, so it can't use Google Drive. A folder still works."; return }
        connecting = true; problem = null
        scope.launch {
            val token = withContext(Dispatchers.IO) { runCatching { DriveAuth.token(ctx) } }
            token.onSuccess(::driveReady).onFailure { e ->
                if (e is DriveAuth.NeedsUser) runCatching { consent.launch(IntentSenderRequest.Builder(e.screen.intentSender).build()) }.onFailure { problem = it.message; connecting = false }
                else { problem = e.message; connecting = false }
            }
        }
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
            if (config.folder.value != uri.toString()) config.forgetHistory()
            config.folder.set(uri.toString()); use("folder"); firstBackup()
        }
    }
    fun openRestore() {
        looking = true; problem = null
        scope.launch {
            val found = withContext(Dispatchers.IO) { runCatching { BackupEngine.look(BackupRunner.targetFor(ctx.applicationContext, config)) } }
            looking = false
            found.onSuccess { if (it == null) problem = "There is no backup there yet" else restoreFrom = it }
                .onFailure { problem = it.message ?: "Something went wrong" }
        }
    }

    val where = config.where.value
    SectionLabel("Automatic backup")
    HintLine("Only what changed is sent each time, and what you delete from the phone is deleted from the backup too.")
    RowCard(onClick = { if (!state.running && !connecting) connectDrive() }) {
        Icon(if (where == "drive") I.CloudDone else I.CloudUpload, null, tint = t.primary)
        Spacer(Modifier.width(12.dp))
        TitleSub("Google Drive", when {
            connecting -> "Connecting…"
            where == "drive" -> config.account.value.ifEmpty { "Connected" }
            else -> "Choose your Gmail and allow it. Backups then happen by themselves"
        }, Modifier.weight(1f))
        if (where == "drive") Icon(I.Check, null, tint = t.primary)
    }
    RowCard(onClick = { if (!state.running) runCatching { folderPicker.launch(null) }.onFailure { problem = "This phone can't pick a folder" } }) {
        Icon(I.Folder, null, tint = t.primary)
        Spacer(Modifier.width(12.dp))
        TitleSub("A folder", if (where == "folder") folderLabel(config.folder.value) else "On this phone, a memory card or a USB drive", Modifier.weight(1f))
        if (where == "folder") Icon(I.Check, null, tint = t.primary)
    }
    problem?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) }
    if (where.isEmpty()) return

    // ---- what and when ----
    SectionLabel("What goes in")
    HintLine("Settings, equalizer, playlists, favourites, play counts, pictures and lyrics are always included.")
    ChoiceRow("Songs", null, listOf(2 to "All songs", 1 to "My downloads", 0 to "None"), config.songs.value) { config.songs.set(it) }
    SwitchRow("Voice notes & recordings", null, config.voice.value) { config.voice.set(it) }
    val size by produceState<Long?>(null, config.songs.value, config.voice.value, vm.rawSongs, vm.voice) {
        value = withContext(Dispatchers.IO) { runCatching { PhoneData.items(ctx, config).sumOf { it.size } }.getOrNull() }
    }
    size?.let { HintLine((if (Tr.ar) "الحجم على الموبايل: " else "Size on this phone: ") + Storage.label(it)) }
    SectionLabel("When")
    ChoiceRow("Back up automatically", null, listOf(0 to "Off", 1 to "Daily", 7 to "Weekly", 30 to "Monthly"), config.every.value) { config.every.set(it); changed() }
    if (where == "drive") SwitchRow("Back up on Wi-Fi only", "Automatic backups wait for Wi-Fi", config.wifiOnly.value) { config.wifiOnly.set(it); changed() }

    // ---- now ----
    SectionLabel("Now")
    @Suppress("UNUSED_EXPRESSION") tick
    val p = state.progress
    if (state.running) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
            Text(
                when { p == null -> "Starting…"; p.reading -> "Comparing files"; state.restoring -> "Downloading"; else -> "Uploading" },
                color = t.text, fontWeight = FontWeight.SemiBold,
            )
            if (p != null) androidx.compose.material3.Text(
                "${minOf(p.done + 1, maxOf(p.count, 1))}/${maxOf(p.count, 1)}" + (if (p.reading) "" else " • ${Storage.label(p.bytes)} / ${Storage.label(p.totalBytes)}") + "\n${p.name}",
                color = t.text.copy(alpha = 0.62f), style = MaterialTheme.typography.bodySmall, maxLines = 2,
            )
            Spacer(Modifier.height(8.dp))
            if (p == null) LinearProgressIndicator(Modifier.fillMaxWidth(), color = t.primary)
            else LinearProgressIndicator({ BackupService.fraction(p) / 1000f }, Modifier.fillMaxWidth(), color = t.primary)
            TextButton({ BackupRunner.stop() }) { Text("Stop", color = t.primary) }
        }
        return
    }
    key(tick) {
        val question = config.question
        if (question != null) QuestionCard(question, onRestore = ::openRestore) { missing, takeOver -> config.question = null; tick++; BackupService.backup(ctx, missing, takeOver) }
        val report = config.lastReport
        val last = when {
            config.lastTime == 0L -> "Not backed up yet"
            report == null -> day(config.lastTime)
            Tr.ar -> "آخر مرة ${day(config.lastTime)} • اترفع ${report.uploaded} (${Storage.label(report.uploadedBytes)}) • من غير تغيير ${report.unchanged} • اتمسح ${report.removed}" + (if (report.skipped > 0) " • اتخطى ${report.skipped}" else "")
            else -> "Last: ${day(config.lastTime)} • ${report.uploaded} sent (${Storage.label(report.uploadedBytes)}) • ${report.unchanged} unchanged • ${report.removed} removed" + (if (report.skipped > 0) " • ${report.skipped} skipped" else "")
        }
        RowCard(onClick = { BackupService.backup(ctx) }) {
            Icon(I.CloudUpload, null, tint = t.primary)
            Spacer(Modifier.width(12.dp))
            TitleSub("Back up now", last, Modifier.weight(1f))
        }
        if (config.lastError.isNotEmpty()) Text(config.lastError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp))
    }
    RowCard(onClick = { if (!looking) openRestore() }) {
        Icon(I.CloudDownload, null, tint = t.primary)
        Spacer(Modifier.width(12.dp))
        TitleSub("Restore from this backup", if (looking) "Looking…" else "Brings back songs that are missing, and your settings", Modifier.weight(1f))
    }
    RowCard(onClick = { config.where.set(""); config.forgetHistory(); changed() }) {
        Icon(I.Close, null, tint = t.primary)
        Spacer(Modifier.width(12.dp))
        TitleSub("Stop automatic backup", "What is already backed up stays where it is", Modifier.weight(1f))
    }
    restoreFrom?.let { found -> RestoreDialog(vm, found) { restoreFrom = null } }
}

@Composable
private fun QuestionCard(q: Question, onRestore: () -> Unit, answer: (Missing, Boolean) -> Unit) {
    val t = LocalSudo.current
    val text = when {
        q.damaged -> "The backup's list is damaged. Starting it again keeps nothing that is only in the old one."
        q.otherDevice != null -> if (Tr.ar) "النسخة دي اتعملت من ${q.otherDevice}. لو عملت باك اب من هنا هتبقى زي الموبايل ده. لو ده موبايل جديد استرجعها الأول." else "This backup was made by ${q.otherDevice}. Backing up from here makes it match this phone. On a new phone, restore it first."
        else -> if (Tr.ar) "${q.missing} من ${q.before} ملف في النسخة مبقوش موجودين على الموبايل. أمسحهم من النسخة؟" else "${q.missing} of ${q.before} files in the backup are no longer on this phone. Delete them from the backup?"
    }
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text("Your decision is needed", color = t.primary, fontWeight = FontWeight.Bold)
        androidx.compose.material3.Text(Tr.t(text), color = t.text, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            when {
                q.damaged -> PillButton("Start again", I.Refresh) { answer(Missing.Ask, true) }
                q.otherDevice != null -> { PillButton("Restore it first", I.CloudDownload, filled = true, onClick = onRestore); PillButton("Replace it", I.CloudUpload) { answer(Missing.Ask, true) } }
                // a new phone already answered "replace": the same answer goes with this one
                else -> { PillButton("Keep them", I.Check, filled = true) { answer(Missing.Keep, true) }; PillButton("Delete them", I.Delete) { answer(Missing.Delete, true) } }
            }
        }
    }
}

@Composable
private fun RestoreDialog(vm: PlayerViewModel, m: Manifest, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val t = LocalSudo.current
    val audio = m.entries.filter { Kind.isAudio(it.kind) }
    var songs by remember { mutableStateOf(audio.isNotEmpty()) }
    var settings by remember { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("Restore from this backup") },
        text = {
            Column {
                androidx.compose.material3.Text("${m.deviceName}\n${day(m.time)}\n" + Tr.t("${audio.size} songs") + " • " + Storage.label(audio.sumOf { it.size }))
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(songs, { songs = it }, enabled = audio.isNotEmpty()); Text("Songs and recordings that are missing here") }
                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(settings, { settings = it }); Text("Settings, playlists and play counts") }
                if (settings) Text("Replaces the ones here. A safety copy of how things are now is kept first.", style = MaterialTheme.typography.bodySmall, color = t.secondary)
            }
        },
        confirmButton = {
            TextButton({
                onDismiss()
                if (settings) runCatching { java.io.File(ctx.filesDir, "before-restore.json").writeText(vm.backupJson()) }
                if (android.os.Build.VERSION.SDK_INT < 29 && ctx.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED && songs)
                    toastText(ctx, "Allow SUDOPLAY to save files first")
                else BackupService.restore(ctx, songs, settings)
            }, enabled = songs || settings) { Text("Restore") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}
