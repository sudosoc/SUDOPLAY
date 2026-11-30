package com.sudosoc.sudoplay.ui

import com.sudosoc.sudoplay.*
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.sudosoc.sudoplay.PlayerViewModel
import com.sudosoc.sudoplay.data.Song

/** "Delete from phone" and "Edit details", asked for from any screen. */
@Composable
fun SongDialogs(vm: PlayerViewModel) {
    val ctx = LocalContext.current
    vm.deleteAsk?.let { del ->
        AlertDialog(
            onDismissRequest = { vm.deleteAsk = null },
            title = { Text(if (del.size == 1) "Delete this song?" else "Delete ${del.size} songs?") },
            text = { Text("The files are removed from your phone and from your playlists. This cannot be undone.") },
            confirmButton = {
                TextButton({
                    vm.deleteAsk = null
                    vm.deleteDownloads(del) { n ->
                        Toast.makeText(ctx, Tr.t(if (n == del.size) "Deleted $n" else "Deleted $n of ${del.size}"), Toast.LENGTH_LONG).show()
                        vm.sel.drop(del.map { it.id }.toSet())
                    }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton({ vm.deleteAsk = null }) { Text("Cancel") } },
        )
    }
    vm.editSong?.let { song ->
        var title by remember(song.id) { mutableStateOf(song.title) }
        var artist by remember(song.id) { mutableStateOf(song.artist.takeUnless { it.equals("<unknown>", true) || it == "Unknown artist" }.orEmpty()) }
        var album by remember(song.id) { mutableStateOf(song.album.takeUnless { it == "Unknown album" }.orEmpty()) }
        // downloads usually lack a picture, so the search starts ticked for them only
        var lookUp by remember(song.id) { mutableStateOf(vm.isDownloadedSong(song)) }
        AlertDialog(
            onDismissRequest = { vm.editSong = null }, title = { Text("Edit details") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(title, { title = it }, singleLine = true, label = { Text("Title") })
                    OutlinedTextField(artist, { artist = it }, singleLine = true, label = { Text("Artist") })
                    OutlinedTextField(album, { album = it }, singleLine = true, label = { Text("Album") })
                    Row(Modifier.fillMaxWidth().clickable { lookUp = !lookUp }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(lookUp, { lookUp = it })
                        Text("Also look up the cover and lyrics online", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton({
                    vm.editSong = null
                    vm.editDetails(song, title.trim().ifBlank { song.title }, artist.trim(), album.trim(), lookUp) {
                        Toast.makeText(ctx, Tr.t(it), Toast.LENGTH_LONG).show()
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton({ vm.editSong = null }) { Text("Cancel") } },
        )
    }
    vm.update?.let { release ->
        AlertDialog(
            onDismissRequest = { vm.dismissUpdate() },
            title = { Text("SUDOPLAY ${release.version} is available") },
            text = { Text("Download the new version, then open the file to install it over this one.") },
            confirmButton = {
                TextButton({
                    vm.dismissUpdate()
                    runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(release.apkUrl))) }
                }) { Text("Download") }
            },
            dismissButton = { TextButton({ vm.dismissUpdate() }) { Text("Later") } },
        )
    }
}
