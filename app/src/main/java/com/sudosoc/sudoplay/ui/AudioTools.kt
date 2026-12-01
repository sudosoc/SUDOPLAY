package com.sudosoc.sudoplay.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sudosoc.sudoplay.*
import com.sudosoc.sudoplay.data.Song

/** Everything that makes or changes audio files, in one place. */
@Composable
fun AudioToolsBody(vm: PlayerViewModel, onDuplicates: () -> Unit) {
    val toEditor = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.editFile(uri, false) }
    val toTone = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.editFile(uri, true) }
    val kinds = arrayOf("audio/*", "video/*", "application/ogg")
    ToolRow(I.ContentCut, "Edit a file", "Cut, speed, effects and more, on any audio file on your phone") { toEditor.launch(kinds) }
    ToolRow(I.Movie, "Sound from a video", "Pick a video and save its sound as music") { toEditor.launch(arrayOf("video/*")) }
    ToolRow(I.Notifications, "Make a ringtone", "From a song or a video") { toTone.launch(kinds) }
    ToolRow(I.QueueMusic, "Join songs", "Several songs into one file, with an optional crossfade") { vm.openJoiner() }
    ToolRow(I.DeleteSweep, "Duplicate finder", "The same song saved more than once", onDuplicates)
    HintLine("To edit a song from your library, open its ⋮ menu and choose “Audio editor”.")
}

@Composable
private fun ToolRow(icon: ImageVector, title: String, sub: String, onClick: () -> Unit) {
    val t = LocalSudo.current
    RowCard(onClick) {
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(t.primary.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) { Icon(icon, null, tint = t.primary) }
        Spacer(Modifier.width(14.dp))
        TitleSub(title, sub, Modifier.weight(1f))
        Icon(I.ChevronRight, null, tint = t.text.copy(alpha = 0.5f))
    }
}

/** The tools as a full screen over the app. */
@Composable
fun ToolsScreen(vm: PlayerViewModel) {
    val t = LocalSudo.current
    var duplicates by rememberSaveable { mutableStateOf(false) }
    fun back() { if (duplicates) duplicates = false else vm.showTools = false }
    BackHandler { back() }
    Column(Modifier.fillMaxSize().background(t.bgTop).clickable(remember { MutableInteractionSource() }, null) {}.systemBarsPadding()) {
        SubHeader(if (duplicates) "Duplicate finder" else "Audio tools", { back() })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            if (duplicates) DuplicatesBody(vm) else AudioToolsBody(vm) { duplicates = true }
        }
    }
}

/** Full screen: choose songs, put them in order, make one file. */
@Composable
fun JoinScreen(vm: PlayerViewModel, job: JoinJob) {
    val t = LocalSudo.current
    val ctx = LocalContext.current
    var picking by rememberSaveable { mutableStateOf(job.songs.isEmpty()) }
    var naming by rememberSaveable { mutableStateOf(false) }
    BackHandler { if (picking && job.songs.isNotEmpty()) picking = false else vm.closeJoiner() }
    Column(Modifier.fillMaxSize().background(t.bgTop).clickable(remember { MutableInteractionSource() }, null) {}.systemBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ vm.closeJoiner() }) { Icon(I.Close, Tr.t("Close"), tint = t.text) }
            Text("Join songs", color = t.text, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
            Button({ naming = true }, enabled = job.songs.size >= 2, colors = ButtonDefaults.buttonColors(containerColor = t.primary, contentColor = t.onAccent)) { Text("Save") }
            Spacer(Modifier.width(6.dp))
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("Add songs", I.Add, filled = job.songs.size < 2) { picking = true }
            listOf(0L to "No crossfade", 2_000L to "2 s", 5_000L to "5 s", 10_000L to "10 s").forEach { (ms, label) ->
                FilterChip(job.crossfadeMs == ms, { job.crossfadeMs = ms }, { Text(label) })
            }
        }
        if (job.songs.isEmpty()) EmptyState("Add at least two songs")
        else Text("${job.songs.size} songs • ${fmt(job.songs.sumOf { it.durationMs } - job.crossfadeMs * (job.songs.size - 1).coerceAtLeast(0))}", color = t.text.copy(alpha = 0.6f), fontSize = 12.sp, modifier = Modifier.padding(horizontal = 18.dp))
        var order by remember(job.songs) { mutableStateOf(job.songs) }
        val state = rememberLazyListState()
        val reorder = rememberDragReorder(
            state, 0,
            move = { from, to -> if (from in order.indices && to in order.indices) order = order.toMutableList().also { it.add(to, it.removeAt(from)) } },
            drop = { job.songs = order },
        )
        LazyColumn(Modifier.weight(1f), state = state) {
            itemsIndexed(order, key = { _, s -> s.id }) { i, s ->
                Row(
                    Modifier.fillMaxWidth().dragged(reorder, s.id).background(if (reorder.key == s.id) t.bgTop else androidx.compose.ui.graphics.Color.Transparent).holdToDrag(reorder, s.id).padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DragHandle(reorder, s.id)
                    Text("${i + 1}", color = t.primary, fontWeight = FontWeight.Bold, modifier = Modifier.width(24.dp))
                    Artwork(s, Modifier.size(44.dp), 96, 10.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.title, color = t.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(fmt(s.durationMs), color = t.text.copy(alpha = 0.55f), fontSize = 12.sp)
                    }
                    IconButton({ job.songs = job.songs - s }) { Icon(I.Close, Tr.t("Remove"), tint = t.text.copy(alpha = 0.7f)) }
                }
            }
        }
    }
    if (picking) SongPickerDialog(vm, "Add songs", job.songs.map { it.id }.toSet(), onClose = { picking = false }) { picked -> job.songs = job.songs + picked; picking = false }
    if (naming) {
        val start = if (Tr.ar) "أغاني مدمجة" else "Joined songs"
        var name by rememberSaveable { mutableStateOf(start) }
        var wav by rememberSaveable { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { naming = false }, title = { Text("Save") },
            text = {
                Column {
                    OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }, modifier = Modifier.fillMaxWidth())
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(!wav, { wav = false }, { Text("M4A") }); FilterChip(wav, { wav = true }, { Text("WAV") })
                    }
                }
            },
            confirmButton = { TextButton({ naming = false; vm.saveJoin(name, wav) { toastText(ctx, it, true) } }, enabled = name.isNotBlank()) { Text("Save") } },
            dismissButton = { TextButton({ naming = false }) { Text("Cancel") } },
        )
    }
    job.progress?.let { p ->
        AlertDialog(
            onDismissRequest = {}, title = { Text("Making the file…") },
            text = { Column { LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth()); Spacer(Modifier.height(8.dp)); Text("${(p * 100).toInt()}%") } },
            confirmButton = { TextButton({ vm.cancelJoin() }) { Text("Cancel") } },
        )
    }
}

/** Shown after a new file is made: send it, listen to it, or carry on. */
@Composable
fun MadeFileDialog(vm: PlayerViewModel, file: MadeFile) {
    val ctx = LocalContext.current
    AlertDialog(
        onDismissRequest = { vm.madeFile = null }, title = { Text(file.message) },
        text = { androidx.compose.material3.Text(file.name) },
        confirmButton = {
            Row {
                TextButton({ shareSong(ctx, Song(file.id, file.name.substringBeforeLast('.'), "", "", -1, 0, file.uri, 0, 0)); vm.madeFile = null }) { Text("Share") }
                TextButton({ vm.playMade(file); vm.madeFile = null }) { Text("Play") }
            }
        },
        dismissButton = { TextButton({ vm.madeFile = null }) { Text("Done") } },
    )
}
