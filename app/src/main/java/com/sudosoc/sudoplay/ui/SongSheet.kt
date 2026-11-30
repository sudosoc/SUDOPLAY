package com.sudosoc.sudoplay.ui

import com.sudosoc.sudoplay.*
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.sudosoc.sudoplay.PlayerViewModel
import com.sudosoc.sudoplay.data.Song

fun toastText(ctx: Context, msg: String, long: Boolean = false) =
    Toast.makeText(ctx, Tr.t(msg), if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()

/** Everything you can do with one song, as a bottom sheet. [extra] adds screen-specific rows (e.g. remove from this playlist). */
@Composable
fun SongSheet(vm: PlayerViewModel, song: Song, onSelect: () -> Unit, onDismiss: () -> Unit, forPlayer: Boolean = false, extra: (@Composable ColumnScope.(close: () -> Unit) -> Unit)? = null) {
    val ctx = LocalContext.current
    val fav = vm.store.isFav(song.id)
    val external = com.sudosoc.sudoplay.data.ExternalIds.matches(song.id)
    SudoSheet(
        onDismiss, title = song.title, subtitle = artistLabel(song.artist),
        header = { Artwork(song, Modifier.size(52.dp), 128, 12.dp) },
    ) { close ->
        var more by remember { mutableStateOf(false) }
        val phoneFile = !song.online && !external
        // the things done every day, side by side
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
            if (!forPlayer) {
                QuickAction(I.SkipNext, "Play next", true) { vm.playNext(song); toastText(ctx, "Plays next"); close() }
                QuickAction(I.QueueMusic, "Queue", true) { vm.addToQueue(song); toastText(ctx, "Added to queue"); close() }
            }
            if (!external) {
                QuickAction(if (fav) I.Favorite else I.FavoriteBorder, "Favorite", true) {
                    vm.store.toggleFav(song.id); toastText(ctx, if (fav) "Removed from favorites" else "Added to favorites"); close()
                }
                QuickAction(I.PlaylistAdd, "Playlist", true) { close(); vm.playlistTarget = song }
            }
            if (phoneFile) QuickAction(I.Share, "Share", true) { shareSong(ctx, song); close() }
        }
        if (song.online) SheetAction(I.Download, "Download") { vm.downloadSongs(listOf(song)); close() }
        if (phoneFile) SheetAction(I.ContentCut, "Audio editor") { close(); vm.openEditor(song, false) }
        extra?.invoke(this, close)
        val rest = !forPlayer || phoneFile
        if (rest && !more) SheetAction(I.MoreVert, "More…") { more = true }
        if (more) {
            if (!forPlayer) SheetAction(I.SelectAll, "Select") { close(); onSelect() }
            if (phoneFile) {
                SheetAction(I.Notifications, "Set as ringtone…") { close(); vm.openEditor(song, true) }
                SheetAction(I.Info, "Song info") { close(); vm.infoSong = song }
                SheetAction(I.Edit, "Edit details…") { close(); vm.editSong = song }
                SheetAction(I.Movie, "Make video clip") { close(); vm.clipSong = song }
                SheetAction(I.Search, "Find online") { vm.findOnline(song); close() }
                SheetAction(I.Delete, "Delete from phone", danger = true) { close(); vm.deleteAsk = listOf(song) }
            }
        }
    }
}

/** Pick a playlist (or make one) for one or many songs. */
@Composable
fun PlaylistPickerSheet(vm: PlayerViewModel, songs: List<Song>, onDone: () -> Unit) {
    val ctx = LocalContext.current
    var creating by remember { mutableStateOf(false) }
    fun addTo(pid: String) {
        var name = ""; var added = 0
        songs.forEach { s -> val (n, already) = vm.addToPlaylist(pid, s); name = n; if (!already) added++ }
        toastText(ctx, when {
            songs.size == 1 && added == 0 -> "Already in “$name”"
            songs.size == 1 -> "Added to “$name”"
            added == 0 -> "All of them are already in “$name”"
            else -> "Added $added to “$name”"
        })
    }
    if (creating) {
        NameDialog("New playlist", onDismiss = { creating = false }) { n -> addTo(vm.store.create(n).id); creating = false; onDone() }
        return
    }
    SudoSheet(onDone, title = if (songs.size == 1) "Add to playlist" else "Add ${songs.size} songs to playlist") { close ->
        SheetAction(I.Add, "New playlist…") { creating = true }
        vm.store.items.toList().forEach { p ->
            val has = songs.size == 1 && songs[0].id in p.songIds
            SheetAction(if (p.id == com.sudosoc.sudoplay.data.FAV_ID) I.Favorite else I.QueueMusic, "${p.name}  •  ${p.songIds.size}", selected = has) { addTo(p.id); close() }
        }
    }
}

/** Menu for a whole album / artist / folder / queue: play it, queue it, put all of it in a playlist. */
@Composable
fun GroupSheet(vm: PlayerViewModel, title: String, subtitle: String, songs: List<Song>, pin: Detail? = null, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var picker by remember { mutableStateOf(false) }
    if (picker) { PlaylistPickerSheet(vm, songs) { picker = false; onDismiss() }; return }
    SudoSheet(
        onDismiss, title = title, subtitle = subtitle,
        header = { Artwork(songs.firstOrNull(), Modifier.size(52.dp), 128, 12.dp) },
    ) { close ->
        SheetAction(I.PlayArrow, "Play", enabled = songs.isNotEmpty()) { close(); vm.playList(songs, 0) }
        SheetAction(I.Shuffle, "Shuffle", enabled = songs.isNotEmpty()) { close(); vm.playList(songs, 0, true) }
        SheetAction(I.SkipNext, "Play next", enabled = songs.isNotEmpty()) { vm.playNextAll(songs); toastText(ctx, "Plays next"); close() }
        SheetAction(I.QueueMusic, "Add to queue", enabled = songs.isNotEmpty()) { vm.addToQueueAll(songs); toastText(ctx, "Added to queue"); close() }
        SheetAction(I.PlaylistAdd, "Add to playlist…", enabled = songs.isNotEmpty()) { picker = true }
        if (songs.any { it.online }) SheetAction(I.Download, "Download") { vm.downloadSongs(songs); close() }
        if (pin != null) {
            val pinned = Pins.isPinned(vm.settings, pin)
            SheetAction(I.PushPin, if (pinned) "Unpin from Home" else "Pin to Home") { Pins.toggle(vm.settings, pin); close() }
        }
    }
}
