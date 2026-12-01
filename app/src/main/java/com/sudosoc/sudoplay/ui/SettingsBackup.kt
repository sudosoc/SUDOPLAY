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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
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
internal fun AutoBackupSection(vm: PlayerViewModel, onSaveFile: () -> Unit, onOpenFile: () -> Unit) {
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
    @Suppress("UNUSED_EXPRESSION") tick
    var dataAsk by remember { mutableStateOf(false) }
    var undoAsk by remember { mutableStateOf(false) }
    fun backUpNow() {
        val metered = (ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager).isActiveNetworkMetered
        if (where == "drive" && config.wifiOnly.value && metered) dataAsk = true else BackupService.backup(ctx)
    }
    val size by produceState<Long?>(null, where, config.songs.value, config.voice.value, config.settingsPart.value, config.libraryPart.value, config.pictures.value, config.lyrics.value, vm.rawSongs, vm.voice) {
        value = if (where.isEmpty()) null else withContext(Dispatchers.IO) { runCatching { PhoneData.items(ctx, config).sumOf { it.size } }.getOrNull() }
    }

    // ---- how things stand, and the one big button ----
    key(tick) { StatusCard(config, size, onBackUp = ::backUpNow, onRestore = ::openRestore, answer = { missing, takeOver -> config.question = null; tick++; BackupService.backup(ctx, missing, takeOver) }) }

    // ---- where ----
    SectionLabel("Where to keep the copy")
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PlaceTile(
            if (where == "drive") I.CloudDone else I.CloudUpload, "Google Drive",
            when { connecting -> "Connecting…"; where == "drive" -> config.account.value.ifEmpty { "Connected" }; else -> "Safe even if the phone is lost" },
            where == "drive", Modifier.weight(1f).fillMaxHeight(),
        ) { if (!state.running && !connecting) connectDrive() }
        PlaceTile(
            I.Folder, "A folder", if (where == "folder") folderLabel(config.folder.value) else "Phone, memory card or USB",
            where == "folder", Modifier.weight(1f).fillMaxHeight(),
        ) { if (!state.running) runCatching { folderPicker.launch(null) }.onFailure { problem = "This phone can't pick a folder" } }
    }
    problem?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) }

    if (where.isNotEmpty() && !state.running) {
        // ---- what ----
        SectionLabel("What to back up")
        Panel {
            PartRow(I.Tune, "Settings & sound", "Themes, equalizer and every option", config.settingsPart.value) { config.settingsPart.set(it) }
            PartRow(I.Collections, "Playlists, favourites & history", "Including play counts and bookmarks", config.libraryPart.value) { config.libraryPart.set(it) }
            PartRow(I.Palette, "Pictures", "Covers and playlist pictures", config.pictures.value) { config.pictures.set(it) }
            PartRow(I.Lyrics, "Lyrics", "Saved with SUDOPLAY", config.lyrics.value) { config.lyrics.set(it) }
            PartRow(I.Mic, "Voice notes & recordings", null, config.voice.value) { config.voice.set(it) }
            PartLabel(I.LibraryMusic, "Songs", Modifier.padding(top = 10.dp))
            Segments(listOf(2 to "All", 1 to "My downloads", 0 to "None"), config.songs.value) { config.songs.set(it) }
        }
        HintLine("What you switch off stops being updated; the copy already in the backup is left there.")

        // ---- when ----
        SectionLabel("Automatic backup")
        Panel {
            PartLabel(I.History, "How often")
            Segments(listOf(0 to "Off", 1 to "Daily", 7 to "Weekly", 30 to "Monthly"), config.every.value) { config.every.set(it); changed() }
            if (where == "drive") {
                PartLabel(I.CloudUpload, "Which internet", Modifier.padding(top = 10.dp))
                Segments(listOf(true to "Wi-Fi only", false to "Wi-Fi or mobile data"), config.wifiOnly.value) { config.wifiOnly.set(it); changed() }
                Text(
                    if (config.wifiOnly.value) "Nothing is taken from your data package." else "Songs can use a lot of your data package.",
                    color = t.text.copy(alpha = 0.55f), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }

    // ---- bringing back, files, leaving ----
    SectionLabel("Restore and more")
    Panel {
        if (where.isNotEmpty()) ActionRow(I.CloudDownload, "Restore from this backup", if (looking) "Looking…" else "Brings back missing songs and your things") { if (!looking && !state.running) openRestore() }
        ActionRow(I.Download, "Save to one file", "Settings and playlists, without songs", onSaveFile)
        ActionRow(I.RestartAlt, "Restore from a file", "The app restarts afterwards", onOpenFile)
        val before = remember(state.running) { java.io.File(ctx.filesDir, "before-restore.json").takeIf { it.isFile } }
        if (before != null && !state.running) ActionRow(I.History, "Undo the last restore", day(before.lastModified())) { undoAsk = true }
        if (where.isNotEmpty() && !state.running) ActionRow(I.Close, "Disconnect this backup place", "What is already backed up stays where it is") { config.where.set(""); config.forgetHistory(); changed() }
    }

    if (dataAsk) AlertDialog(
        onDismissRequest = { dataAsk = false }, title = { Text("You are on mobile data") },
        text = { Text("You chose Wi-Fi only. Back up now using your data package anyway?") },
        confirmButton = { TextButton({ dataAsk = false; BackupService.backup(ctx) }) { Text("Use data") } },
        dismissButton = { TextButton({ dataAsk = false; BackupSchedule.carryOn(ctx); toastText(ctx, "It will start when you are on Wi-Fi") }) { Text("Wait for Wi-Fi") } },
    )
    restoreFrom?.let { found -> RestoreDialog(vm, found) { restoreFrom = null } }
    if (undoAsk) AlertDialog(
        onDismissRequest = { undoAsk = false }, title = { Text("Undo the last restore") },
        text = { Text("Settings, playlists and play counts go back to how they were just before it. Songs that were brought back stay. The app starts again.") },
        confirmButton = {
            TextButton({
                undoAsk = false
                val copy = java.io.File(ctx.filesDir, "before-restore.json")
                if (runCatching { vm.restoreJson(copy.readText()) }.getOrDefault(false)) { copy.delete(); restartApp(ctx) }
                else problem = "The saved copy could not be read"
            }) { Text("Undo") }
        },
        dismissButton = { TextButton({ undoAsk = false }) { Text("Cancel") } },
    )
}

@Composable
private fun StatusCard(config: BackupConfig, size: Long?, onBackUp: () -> Unit, onRestore: () -> Unit, answer: (Missing, Boolean) -> Unit) {
    val t = LocalSudo.current
    val state = BackupRunner.state
    val p = state.progress
    val setUp = config.where.value.isNotEmpty()
    val question = config.question
    val error = config.lastError
    val done = setUp && config.lastTime != 0L && error.isEmpty() && question == null
    val shape = RoundedCornerShape(24.dp)
    val tint = if (error.isNotEmpty() || question != null) t.secondary else t.primary
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).clip(shape)
            .background(Brush.linearGradient(listOf(tint.copy(alpha = 0.24f), t.secondary.copy(alpha = 0.10f))))
            .border(1.dp, tint.copy(alpha = 0.4f), shape).padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(52.dp).clip(CircleShape).background(Brush.linearGradient(listOf(t.primary, t.secondary))), contentAlignment = Alignment.Center) {
                Icon(if (done) I.CloudDone else I.CloudUpload, null, tint = t.onAccent, modifier = Modifier.size(28.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    when {
                        state.running -> when { p == null -> "Starting…"; p.reading -> "Comparing files"; state.restoring -> "Downloading"; else -> "Uploading" }
                        !setUp -> "Nothing is backed up yet"
                        question != null -> "Your decision is needed"
                        error.isNotEmpty() -> "The last backup did not finish"
                        config.lastTime == 0L -> "Ready for the first backup"
                        else -> "Backed up"
                    },
                    color = t.text, fontWeight = FontWeight.Bold, fontSize = 18.sp,
                )
                val sub = when {
                    state.running -> null
                    !setUp -> Tr.t("Choose where to keep the copy below")
                    config.lastTime != 0L -> day(config.lastTime)
                    else -> null
                }
                if (sub != null) androidx.compose.material3.Text(sub, color = t.text.copy(alpha = 0.65f), style = MaterialTheme.typography.bodySmall)
            }
        }
        if (state.running) {
            Spacer(Modifier.height(14.dp))
            if (p == null) LinearProgressIndicator(Modifier.fillMaxWidth(), color = t.primary)
            else {
                LinearProgressIndicator({ BackupService.fraction(p) / 1000f }, Modifier.fillMaxWidth(), color = t.primary)
                androidx.compose.material3.Text(
                    "${minOf(p.done + 1, maxOf(p.count, 1))}/${maxOf(p.count, 1)}" + (if (p.reading) "" else " • ${Storage.label(p.bytes)} / ${Storage.label(p.totalBytes)}") + "\n${p.name}",
                    color = t.text.copy(alpha = 0.62f), style = MaterialTheme.typography.bodySmall, maxLines = 2, modifier = Modifier.padding(top = 8.dp),
                )
            }
            TextButton({ BackupRunner.stop() }, Modifier.align(Alignment.End)) { Text("Stop", color = t.primary) }
            return@Column
        }
        if (!setUp) return@Column
        config.lastReport?.takeIf { config.lastTime != 0L }?.let { r ->
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Figure("${r.uploaded}", "sent", Modifier.weight(1f))
                Figure("${r.unchanged}", "unchanged", Modifier.weight(1f))
                Figure("${r.removed}", "removed", Modifier.weight(1f))
            }
            if (r.skipped > 0) Text(if (Tr.ar) "اتخطى ${r.skipped}" else "${r.skipped} skipped", color = t.text.copy(alpha = 0.6f), fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        }
        if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 10.dp))
        if (question != null) QuestionCard(question, onRestore, answer)
        else {
            Spacer(Modifier.height(14.dp))
            val can = !config.nothingChosen
            Box(
                Modifier.fillMaxWidth().height(48.dp).clip(CircleShape)
                    .background(Brush.horizontalGradient(listOf(t.primary.copy(alpha = if (can) 1f else 0.35f), t.secondary.copy(alpha = if (can) 1f else 0.35f))))
                    .clickable(enabled = can, onClick = onBackUp),
                contentAlignment = Alignment.Center,
            ) { Text(if (can) "Back up now" else "Choose something to back up", color = t.onAccent, fontWeight = FontWeight.Bold) }
            size?.let {
                Text((if (Tr.ar) "المختار على الموبايل: " else "Chosen on this phone: ") + Storage.label(it), color = t.text.copy(alpha = 0.55f), fontSize = 12.sp,
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        }
    }
}

@Composable
private fun Figure(number: String, label: String, modifier: Modifier) {
    val t = LocalSudo.current
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(t.text.copy(alpha = 0.07f)).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        androidx.compose.material3.Text(number, color = t.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Text(label, color = t.text.copy(alpha = 0.6f), fontSize = 11.sp)
    }
}

@Composable
private fun PlaceTile(icon: ImageVector, title: String, sub: String, chosen: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val t = LocalSudo.current
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier.sudoPanel(shape).border(if (chosen) 2.dp else 0.dp, if (chosen) t.primary else Color.Transparent, shape).clickable(onClick = onClick).padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = t.primary, modifier = Modifier.size(28.dp))
            Spacer(Modifier.weight(1f))
            if (chosen) Icon(I.CheckCircle, "Chosen", tint = t.primary, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text(title, color = t.text, fontWeight = FontWeight.Bold)
        Text(sub, color = t.text.copy(alpha = 0.6f), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).sudoPanel().padding(horizontal = 14.dp, vertical = 10.dp), content = content)
}

@Composable
private fun PartLabel(icon: ImageVector, title: String, modifier: Modifier = Modifier) {
    val t = LocalSudo.current
    Row(modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = t.primary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Text(title, color = t.text, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun PartRow(icon: ImageVector, title: String, sub: String?, on: Boolean, set: (Boolean) -> Unit) {
    val t = LocalSudo.current
    Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = set).padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = if (on) t.primary else t.text.copy(alpha = 0.4f), modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        TitleSub(title, sub, Modifier.weight(1f))
        Switch(on, null, colors = SwitchDefaults.colors(checkedTrackColor = t.primary, checkedThumbColor = t.onAccent))
    }
}

/** One choice out of a few, all in sight. */
@Composable
private fun <T> Segments(options: List<Pair<T, String>>, chosen: T, set: (T) -> Unit) {
    val t = LocalSudo.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(t.text.copy(alpha = 0.07f)).padding(4.dp).height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { (value, label) ->
            val on = value == chosen
            Box(
                Modifier.weight(1f).fillMaxHeight().heightIn(min = 38.dp).clip(RoundedCornerShape(11.dp)).background(if (on) t.primary else Color.Transparent)
                    .selectable(on, role = Role.RadioButton) { set(value) }.padding(horizontal = 6.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) { Text(label, color = if (on) t.onAccent else t.text.copy(alpha = 0.8f), fontSize = 13.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, textAlign = TextAlign.Center) }
        }
    }
}

@Composable
private fun ActionRow(icon: ImageVector, title: String, sub: String, onClick: () -> Unit) {
    val t = LocalSudo.current
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = t.primary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        TitleSub(title, sub, Modifier.weight(1f))
        Icon(I.ChevronRight, null, tint = t.text.copy(alpha = 0.4f))
    }
}

@Composable
private fun QuestionCard(q: Question, onRestore: () -> Unit, answer: (Missing, Boolean) -> Unit) {
    val t = LocalSudo.current
    val text = when {
        q.damaged -> "The backup's list is damaged. Starting it again keeps nothing that is only in the old one."
        q.otherDevice != null -> if (Tr.ar) "النسخة دي اتعملت من ${q.otherDevice}. لو عملت باك اب من هنا هتبقى زي الموبايل ده. لو ده موبايل جديد استرجعها الأول." else "This backup was made by ${q.otherDevice}. Backing up from here makes it match this phone. On a new phone, restore it first."
        else -> if (Tr.ar) "${q.missing} من ${q.before} ملف في النسخة مبقوش موجودين على الموبايل. أمسحهم من النسخة؟" else "${q.missing} of ${q.before} files in the backup are no longer on this phone. Delete them from the backup?"
    }
    Column(Modifier.padding(top = 12.dp)) {
        androidx.compose.material3.Text(Tr.t(text), color = t.text, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(8.dp))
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
    fun start() {
        onDismiss()
        if (settings) runCatching { java.io.File(ctx.filesDir, "before-restore.json").writeText(vm.backupJson()) }
        BackupService.restore(ctx, songs, settings)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) start() else toastText(ctx, "Allow SUDOPLAY to save files first")
    }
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
                val write = android.Manifest.permission.WRITE_EXTERNAL_STORAGE
                if (android.os.Build.VERSION.SDK_INT < 29 && songs && ctx.checkSelfPermission(write) != android.content.pm.PackageManager.PERMISSION_GRANTED) permission.launch(write)
                else start()
            }, enabled = songs || settings) { Text("Restore") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}
