package com.sudosoc.sudoplay.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sudosoc.sudoplay.PlayerViewModel
import com.sudosoc.sudoplay.data.Song
import com.sudosoc.sudoplay.data.Storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The files the app itself made: downloads and saved edits. Songs the user put on the phone are never listed here. */
private fun ownFiles(vm: PlayerViewModel): List<Song> = vm.rawSongs.filter { it.folder.contains("SUDOPLAY", true) }

private class Sizes(val replay: Long, val temp: Long, val lyrics: Long, val analysis: Long, val files: Map<Long, Long>)

@Composable
private fun rememberSizes(vm: PlayerViewModel, round: Int): Sizes? {
    val ctx = LocalContext.current
    val files = ownFiles(vm)
    var sizes by remember { mutableStateOf<Sizes?>(null) }
    LaunchedEffect(round, files) {
        sizes = withContext(Dispatchers.IO) {
            Sizes(Storage.replayBytes(ctx), Storage.temporaryBytes(ctx), Storage.lyricsBytes(ctx), Storage.analysisBytes(ctx),
                files.associate { it.id to runCatching { java.io.File(it.path).length() }.getOrDefault(0L) })
        }
    }
    return sizes
}

@Composable
internal fun StoragePage(vm: PlayerViewModel, onOpen: (String) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var round by remember { mutableIntStateOf(0) }
    val s = rememberSizes(vm, round)
    fun clear(what: () -> Unit) { scope.launch { withContext(Dispatchers.IO) { runCatching(what) }; round++; toastText(ctx, "Cleared") } }
    fun size(b: Long?) = if (b == null) "…" else Storage.label(b)
    val files = ownFiles(vm)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        SubHeader("Storage", onBack)
        SectionLabel("Downloads")
        NavRow(I.Download, "Manage downloads", "${files.size} files • ${size(s?.files?.values?.sum())} • choose exactly what to delete") { onOpen("storage_downloads") }
        SectionLabel("Cache")
        HintLine("Clearing the cache never touches your downloads or your songs.")
        ClearRow(I.History, "Replay cache", "Streamed songs kept for replaying", size(s?.replay), (s?.replay ?: 0) > 0) { clear { Storage.clearReplay(ctx) } }
        ClearRow(I.DeleteSweep, "Temporary files", "Left over from editing and video clips", size(s?.temp), (s?.temp ?: 0) > 0) { clear { Storage.clearTemporary(ctx) } }
        val both = (s?.replay ?: 0) + (s?.temp ?: 0)
        Button({ clear { Storage.clearReplay(ctx); Storage.clearTemporary(ctx) } }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), enabled = both > 0) {
            Text(if (both > 0) "Clear all cache (${Storage.label(both)})" else "The cache is empty")
        }
        SectionLabel("Other saved data")
        ClearRow(I.Lyrics, "Downloaded lyrics", "Fetched again when a song needs them", size(s?.lyrics), (s?.lyrics ?: 0) > 0) { clear { Storage.clearLyrics(ctx) } }
        ClearRow(I.Equalizer, "Loudness analysis", "Measured again while you listen", size(s?.analysis), (s?.analysis ?: 0) > 0) { clear { Storage.clearAnalysis(ctx) } }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun ClearRow(icon: ImageVector, title: String, sub: String, size: String, enabled: Boolean, onClear: () -> Unit) {
    val t = LocalSudo.current
    RowCard {
        Icon(icon, null, tint = t.primary)
        Spacer(Modifier.width(12.dp))
        TitleSub(title, sub, Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.End) {
            Text(size, color = t.text, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
            TextButton(onClear, enabled = enabled) { Text("Clear") }
        }
    }
}

/** Every file the app saved, with its size; only what is ticked gets deleted, after one confirmation. */
@Composable
internal fun StorageDownloadsPage(vm: PlayerViewModel, onBack: () -> Unit) {
    val t = LocalSudo.current
    val s = rememberSizes(vm, 0)
    var bySize by rememberSaveable { mutableStateOf(true) }
    var ticked by remember { mutableStateOf(emptySet<Long>()) }
    val files = ownFiles(vm)
    val list = remember(files, bySize, s) { if (bySize) files.sortedByDescending { s?.files?.get(it.id) ?: 0 } else files.sortedByDescending { it.dateAdded } }
    // forget ticks of files that are gone
    val chosen = list.filter { it.id in ticked }
    val bytes = chosen.sumOf { s?.files?.get(it.id) ?: 0 }
    Column(Modifier.fillMaxSize()) {
        SubHeader("Manage downloads", onBack)
        HintLine("Downloads and saved edits in the SUDOPLAY folder.")
        if (list.isEmpty()) EmptyState("Nothing saved by the app yet")
        else {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                PillButton(if (chosen.size == list.size) "Clear selection" else "Select all", I.SelectAll) { ticked = if (chosen.size == list.size) emptySet() else list.map { it.id }.toSet() }
                PillButton(if (bySize) "Largest first" else "Newest first", I.SwapVert) { bySize = !bySize }
            }
            LazyColumn(Modifier.weight(1f)) {
                items(list, key = { it.id }) { song ->
                    val on = song.id in ticked
                    Row(
                        Modifier.fillMaxWidth().clickable { ticked = if (on) ticked - song.id else ticked + song.id }.padding(start = 8.dp, end = 18.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(on, { ticked = if (on) ticked - song.id else ticked + song.id })
                        Column(Modifier.weight(1f)) {
                            Text(song.title, color = t.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(artistLabel(song.artist), color = t.text.copy(alpha = 0.55f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(s?.files?.get(song.id)?.let { Storage.label(it) } ?: "…", color = t.text.copy(alpha = 0.7f), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            Button(
                { vm.deleteAsk = chosen }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), enabled = chosen.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
            ) { Text(if (chosen.isEmpty()) "Tick what you want to delete" else "Delete ${chosen.size} (${Storage.label(bytes)})") }
        }
    }
}
