package com.sudosoc.sudoplay.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.sudosoc.sudoplay.PlayerViewModel
import com.sudosoc.sudoplay.checkPlaylist
import com.sudosoc.sudoplay.data.Sub
import com.sudosoc.sudoplay.data.SubStore
import com.sudosoc.sudoplay.online.Online
import com.sudosoc.sudoplay.online.PlaylistImport
import com.sudosoc.sudoplay.online.PlaylistSync
import kotlinx.coroutines.launch

/** "Is this a link new songs can be read from?" */
private fun followable(link: String) = Online.isLink(link) && (PlaylistImport.isPlaylistLink(link) || link.contains("list=") || link.substringBefore('?').let { it.endsWith(".m3u", true) || it.endsWith(".m3u8", true) })

/** Everything about "this playlist follows a link", for one playlist. */
@Composable
fun SyncSheet(vm: PlayerViewModel, playlistId: String, onClose: () -> Unit) {
    val t = LocalSudo.current
    val ctx = LocalContext.current
    val subs = remember { SubStore.shared(ctx) }
    val sub = subs.get(playlistId)
    var editing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    fun checkNow() {
        if (busy) return
        busy = true
        vm.checkPlaylist(playlistId) { busy = false }
    }
    SudoSheet(onClose, title = "Keep up to date", subtitle = vm.store.get(playlistId)?.name) { _ ->
        if (sub == null) {
            Text(
                "Link this playlist to where it came from (YouTube, SoundCloud, Spotify, Deezer, Audius). New songs added there appear here by themselves. Nothing is ever removed.",
                color = t.text.copy(alpha = 0.75f), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
            SheetAction(I.Add, "Add the playlist link") { editing = true }
        } else {
            Text(
                statusOf(sub), color = if (sub.error.isNotBlank()) MaterialTheme.colorScheme.error else t.text.copy(alpha = 0.75f),
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
            Text(sub.url, color = t.text.copy(alpha = 0.5f), style = MaterialTheme.typography.labelSmall, maxLines = 2, modifier = Modifier.padding(horizontal = 20.dp))
            if (sub.url.contains("spotify.com")) Text(
                "Spotify shows only about the first 100 songs of a playlist.",
                color = t.secondary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
            Column(Modifier.padding(horizontal = 4.dp)) {
                SwitchRow("Check for new songs", "About twice a day, and when you open the app", sub.on) { PlaylistSync.update(ctx, sub.copy(on = it)) }
                SwitchRow("Download new songs", "Follows “Download only on Wi-Fi” in Settings", sub.download) {
                    PlaylistSync.update(ctx, sub.copy(download = it, todo = if (it) sub.todo else emptySet()))
                }
            }
            SheetAction(I.Refresh, if (busy) "Checking…" else "Check now", enabled = !busy) { checkNow() }
            SheetAction(I.Edit, "Change the link") { editing = true }
            SheetAction(I.Delete, "Stop following", danger = true) { PlaylistSync.unlink(ctx, playlistId) }
        }
    }
    if (editing) NameDialog("Playlist link", onDismiss = { editing = false }, confirm = "Save", initial = sub?.url.orEmpty()) { link ->
        if (!followable(link.trim())) toastText(ctx, "Paste the link of a whole playlist")
        else {
            editing = false
            // a new source: its songs are compared with what is already in the playlist
            PlaylistSync.link(ctx, playlistId, link.trim(), download = sub?.download ?: true)
            checkNow()
        }
    }
}

private fun statusOf(s: Sub): String {
    if (s.error.isNotBlank()) return s.error
    if (s.checked == 0L) return "Not checked yet"
    val minutes = (System.currentTimeMillis() - s.checked) / 60_000
    val ago = when { minutes < 2 -> "Checked just now"; minutes < 60 -> "Checked $minutes minutes ago"; minutes < 48 * 60 -> "Checked ${minutes / 60} hours ago"; else -> "Checked ${minutes / 1440} days ago" }
    // each part is translated on its own
    return listOfNotNull(ago, "${s.lastNew} new".takeIf { s.lastNew > 0 }, "${s.todo.size} waiting to download".takeIf { s.todo.isNotEmpty() })
        .joinToString(" • ") { Tr.t(it) }
}
