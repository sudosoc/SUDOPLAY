package com.sudosoc.sudoplay.ui

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.sp
import com.sudosoc.sudoplay.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sudosoc.sudoplay.PlayerViewModel
import com.sudosoc.sudoplay.data.FAV_ID
import com.sudosoc.sudoplay.data.Smart
import com.sudosoc.sudoplay.data.Song

sealed interface Detail {
    data class Album(val id: Long, val name: String) : Detail
    data class Artist(val name: String) : Detail
    data class Pl(val id: String) : Detail
    data class Folder(val path: String) : Detail
    data class SmartList(val kind: Smart) : Detail

    /** A plain string for keeping the open page when the phone is turned. */
    fun encode(): String = when (this) {
        is Album -> "album\u0001$id\u0001$name"
        is Artist -> "artist\u0001$name"
        is Pl -> "pl\u0001$id"
        is Folder -> "folder\u0001$path"
        is SmartList -> "smart\u0001${kind.name}"
    }

    companion object {
        fun decode(s: String): Detail? {
            val p = s.split('\u0001')
            val a = p.getOrNull(1) ?: return null
            return when (p[0]) {
                "album" -> a.toLongOrNull()?.let { Album(it, p.getOrElse(2) { "" }) }
                "artist" -> Artist(a)
                "pl" -> Pl(a)
                "folder" -> Folder(a)
                "smart" -> Smart.entries.firstOrNull { it.name == a }?.let { SmartList(it) }
                else -> null
            }
        }
    }
}

/** Library sections, in the order of the chips. */
const val LIB_PLAYLISTS = 4
const val LIB_VOICE = 5

/** One tab for everything on the phone. */
@Composable
fun LibraryTab(vm: PlayerViewModel, onOpen: (Detail) -> Unit) {
    val section = vm.settings.libSection.value.coerceIn(0, LIB_VOICE).let { if (it == LIB_VOICE && vm.voice.isEmpty()) 0 else it }
    val holder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    Column(Modifier.fillMaxSize()) {
        val t = LocalSudo.current
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Library", color = t.text, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                val minutes = remember(vm.songs) { vm.songs.sumOf { it.durationMs } / 60_000 }
                Text("${vm.songs.size} songs • ${if (minutes >= 120) "${minutes / 60} h" else "$minutes min"}", color = t.text.copy(alpha = 0.6f), style = MaterialTheme.typography.bodySmall)
            }
            IconButton({ vm.showSearch = true }) { Icon(I.Search, Tr.t("Search all"), tint = t.text.copy(alpha = 0.8f)) }
        }
        LibrarySections(
            (listOf("Songs" to I.MusicNote, "Albums" to I.PhotoLibrary, "Artists" to I.Person, "Folders" to I.Folder, "Playlists" to I.QueueMusic) +
                (if (vm.voice.isNotEmpty()) listOf("Voice" to I.Mic) else emptyList())),
            section,
        ) { i -> if (section != i) { vm.sel.clear(); vm.settings.libSection.set(i); vm.haptics.tick() } }
        holder.SaveableStateProvider(section) {
            when (section) {
                0 -> SongsTab(vm, titled = false)
                1 -> AlbumsTab(vm, titled = false, onOpen = onOpen)
                2 -> ArtistList(vm, onOpen)
                3 -> FolderList(vm, onOpen)
                LIB_VOICE -> VoiceList(vm)
                else -> PlaylistsTab(vm, titled = false, onOpen = onOpen)
            }
        }
    }
}

/** The library's parts side by side in one glass bar; the open one is lit. */
@Composable
private fun LibrarySections(items: List<Pair<String, ImageVector>>, selected: Int, onPick: (Int) -> Unit) {
    val t = LocalSudo.current
    Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp).fillMaxWidth().sudoPanel(RoundedCornerShape(22.dp)).padding(5.dp)) {
        items.forEachIndexed { i, (name, icon) ->
            val on = selected == i
            val shape = RoundedCornerShape(18.dp)
            val tint = if (on) t.onAccent else t.text.copy(alpha = 0.7f)
            Column(
                Modifier.weight(1f).clip(shape)
                    .then(if (on) Modifier.background(Brush.verticalGradient(listOf(androidx.compose.ui.graphics.lerp(t.primary, Color.White, 0.12f), t.primary))) else Modifier)
                    .clickable { onPick(i) }.padding(vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
                Spacer(Modifier.height(2.dp))
                Text(name, color = tint, fontSize = 10.5.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Voice notes and recordings, newest first, with the day each one arrived. */
@Composable
private fun VoiceList(vm: PlayerViewModel) {
    val t = LocalSudo.current
    var query by rememberSaveable { mutableStateOf("") }
    var longest by rememberSaveable { mutableStateOf(false) }
    val list = remember(vm.voice, query, longest) {
        searched(vm.voice, query) { it.title + " " + it.folder }.let { l -> if (longest) l.sortedByDescending { it.durationMs } else l }
    }
    Column(Modifier.fillMaxSize()) {
        SearchField(query, "Search recordings") { query = it }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            PillButton(if (longest) "Longest" else "Newest", I.SwapVert) { longest = !longest }
            Spacer(Modifier.weight(1f))
            Text("${list.size}", color = t.text.copy(alpha = 0.6f))
        }
        HintCard(vm.settings, Hints.VOICE, "Voice notes and recordings stay here, out of your music and shuffle. You can switch this off in Settings, Library.")
        if (list.isEmpty()) EmptyState("Nothing matches “$query”", "Clear search") { query = "" }
        else {
            val state = rememberLazyListState()
            val day = remember { java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM) }
            LazyColumn(Modifier.fillMaxSize(), state = state) {
                itemsIndexed(list, key = { _, s -> s.id }) { i, s ->
                    val line = remember(s) { day.format(java.util.Date(s.dateAdded * 1000)) + " • " + s.folder.substringAfterLast('/') }
                    SongRow(s, vm, onClick = { vm.play(list, i) }, pool = list, subtitle = line)
                }
            }
        }
    }
}

/** Rows whose name matches what was typed. */
private fun <T> searched(list: List<T>, query: String, name: (T) -> String): List<T> {
    val q = foldForSearch(query.trim())
    return if (q.isBlank()) list else list.filter { foldForSearch(name(it)).contains(q) }
}

@Composable
fun ScreenTitle(text: String) {
    val t = LocalSudo.current
    Text(text, color = t.text, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 18.dp, top = 14.dp, bottom = 6.dp))
}

@Composable
fun PillButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, filled: Boolean = false, onClick: () -> Unit) {
    val t = LocalSudo.current
    val shape = RoundedCornerShape(50)
    val base = Modifier.clip(shape)
    val m = if (filled) base.background(Brush.linearGradient(listOf(t.primary, t.secondary))) else base.sudoPanel(shape)
    val fg = if (filled) t.onAccent else t.text
    Row(m.clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = fg, fontWeight = FontWeight.Medium)
    }
}

// ---------------- Songs ----------------
@Composable
fun SongsTab(vm: PlayerViewModel, titled: Boolean = true) {
    val t = LocalSudo.current
    var query by rememberSaveable { mutableStateOf("") }
    val sort = vm.settings.songSort.value
    var sortMenu by remember { mutableStateOf(false) }
    val sortNames = listOf("Title", "Artist", "Recently added", "Most played", "Longest")
    val list = remember(vm.songs, query, sort) {
        val q = foldForSearch(query)
        val f = if (q.isBlank()) vm.songs else vm.songs.filter {
            foldForSearch(it.title).contains(q) || foldForSearch(it.artist).contains(q) || foldForSearch(it.album).contains(q)
        }
        when (sort) {
            1 -> f.sortedWith(compareBy({ it.artist.lowercase() }, { it.title.lowercase() }))
            2 -> f.sortedByDescending { it.dateAdded }
            3 -> f.sortedByDescending { vm.plays[it.id] ?: 0 }
            4 -> f.sortedByDescending { it.durationMs }
            else -> f.sortedBy { it.title.lowercase() }
        }
    }
    Column(Modifier.fillMaxSize()) {
        if (titled) ScreenTitle("Songs")
        SearchField(query) { query = it }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            PillButton("Shuffle", I.Shuffle, filled = true) { vm.shufflePlay(list) }
            PillButton(sortNames[sort], I.SwapVert) { sortMenu = true }
            if (sortMenu) SudoSheet({ sortMenu = false }, title = "Sort by") { close ->
                sortNames.forEachIndexed { i, n -> SheetAction(I.SwapVert, n, selected = sort == i) { vm.settings.songSort.set(i); close() } }
            }
            Spacer(Modifier.weight(1f))
            Text("${list.size}", color = t.text.copy(alpha = 0.6f))
        }
        if (list.isNotEmpty()) HintCard(vm.settings, Hints.LISTS, "Swipe a song sideways for quick actions. Touch and hold to select several.")
        if (vm.loading && vm.songs.isEmpty()) SkeletonList()
        else if (list.isEmpty()) {
            if (query.isBlank()) EmptyState("Nothing found on this phone yet. Add some music, then rescan.", "Rescan library") { vm.refreshLibrary() }
            else EmptyState("Nothing matches “$query”", "Clear search") { query = "" }
        }
        else Box(Modifier.fillMaxSize()) {
            val state = rememberLazyListState()
            LazyColumn(Modifier.fillMaxSize(), state = state) {
                itemsIndexed(list, key = { _, s -> s.id }) { i, s -> SongRow(s, vm, onClick = { vm.play(list, i) }, pool = list) }
            }
            JumpToPlaying(state, remember(list, vm.current?.id) { list.indexOfFirst { it.id == vm.current?.id } })
            // letters only make sense when the list is in name order
            FastScroller(state, list.size, when (sort) { 0 -> { i -> indexLetter(list.getOrNull(i)?.title.orEmpty()) }; 1 -> { i -> indexLetter(list.getOrNull(i)?.artist.orEmpty()) }; else -> null })
        }
    }
}

@Composable
fun SearchField(value: String, hint: String = "Search songs, artists, albums", onChange: (String) -> Unit) {
    val t = LocalSudo.current
    val shape = RoundedCornerShape(50)
    TextField(
        value = value, onValueChange = onChange, singleLine = true,
        placeholder = { Text(hint, color = t.text.copy(alpha = 0.5f), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
        leadingIcon = { Icon(I.Search, null, tint = t.text.copy(alpha = 0.7f)) },
        trailingIcon = { if (value.isNotEmpty()) IconButton({ onChange("") }) { Icon(I.Close, null, tint = t.text.copy(alpha = 0.7f)) } },
        shape = shape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            focusedTextColor = t.text, unfocusedTextColor = t.text, cursorColor = t.primary,
        ),
        modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth().sudoPanel(shape),
    )
}

@Composable
fun EmptyState(text: String, action: String? = null, onAction: () -> Unit = {}) {
    val t = LocalSudo.current
    Column(Modifier.fillMaxWidth().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(text, color = t.text.copy(alpha = 0.6f))
        if (action != null) PillButton(action, I.Close, filled = true, onClick = onAction)
    }
}

/** Search-friendly form of a string: lower-case, no Arabic diacritics/tatweel, and alef/yaa/taa-marbuta variants unified. */
fun foldForSearch(s: String): String {
    val sb = StringBuilder(s.length)
    for (ch in s.lowercase()) {
        when {
            ch in '\u064B'..'\u065F' || ch == '\u0670' || ch == '\u0640' -> {}
            ch == '\u0623' || ch == '\u0625' || ch == '\u0622' || ch == '\u0671' -> sb.append('\u0627')
            ch == '\u0649' -> sb.append('\u064A')
            ch == '\u0629' -> sb.append('\u0647')
            else -> sb.append(ch)
        }
    }
    return sb.toString()
}

// ---------------- Albums ----------------
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AlbumsTab(vm: PlayerViewModel, titled: Boolean = true, onOpen: (Detail) -> Unit) {
    val t = LocalSudo.current
    // by Android's album number, so two albums that only share a name stay apart
    val all = remember(vm.songs) { vm.songs.groupBy { it.albumId }.toList().sortedBy { it.second.first().album.lowercase() } }
    var query by rememberSaveable { mutableStateOf("") }
    val albums = remember(all, query) { searched(all, query) { it.second.first().album + " " + it.second.first().artist } }
    Column(Modifier.fillMaxSize()) {
        if (titled) ScreenTitle("Albums")
        if (all.size > 8) SearchField(query, "Search albums") { query = it }
        if (all.isEmpty()) EmptyState("No albums yet")
        else if (albums.isEmpty()) EmptyState("Nothing matches “$query”", "Clear search") { query = "" }
        LazyVerticalGrid(GridCells.Adaptive(150.dp), contentPadding = PaddingValues(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(albums, key = { it.first }) { (id, songs) ->
                val name = songs.first().album
                var menu by remember { mutableStateOf(false) }
                Column(Modifier.combinedClickable(onClick = { onOpen(Detail.Album(id, name)) }, onLongClick = { vm.haptics.click(); menu = true })) {
                    Box {
                        Artwork(songs.first(), Modifier.fillMaxWidth().aspectRatio(1f), 384, 20.dp)
                        IconButton({ menu = true }, Modifier.align(Alignment.BottomEnd)) {
                            Box(Modifier.size(32.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                                Icon(I.MoreVert, "More options", tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    if (menu) GroupSheet(vm, name, "${songs.first().artist} • ${songs.size}", songs.sortedBy { it.track }, Detail.Album(songs.first().albumId, name)) { menu = false }
                    Text(name, color = t.text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                    Text("${songs.first().artist} • ${songs.size}", color = t.text.copy(alpha = 0.6f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

// ---------------- Artists ----------------
@Composable
fun BrowseTab(vm: PlayerViewModel, onOpen: (Detail) -> Unit) {
    var mode by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        ScreenTitle("Browse")
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("Artists", I.Person, filled = mode == 0) { mode = 0 }
            PillButton("Folders", I.Folder, filled = mode == 1) { mode = 1 }
        }
        if (mode == 0) ArtistList(vm, onOpen) else FolderList(vm, onOpen)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderList(vm: PlayerViewModel, onOpen: (Detail) -> Unit) {
    val t = LocalSudo.current
    val all = remember(vm.songs) { vm.songs.groupBy { it.folder }.toList().sortedBy { it.first.lowercase() } }
    var query by rememberSaveable { mutableStateOf("") }
    val folders = remember(all, query) { searched(all, query) { it.first } }
    if (all.size > 8) SearchField(query, "Search folders") { query = it }
    if (all.isEmpty()) EmptyState("No folders yet")
    else if (folders.isEmpty()) EmptyState("Nothing matches “$query”", "Clear search") { query = "" }
    LazyColumn {
        items(folders, key = { it.first }) { (path, songs) ->
            var menu by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth().combinedClickable(onClick = { onOpen(Detail.Folder(path)) }, onLongClick = { vm.haptics.click(); menu = true }).padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(50.dp).clip(RoundedCornerShape(14.dp)).background(Brush.linearGradient(listOf(t.primary.copy(alpha = 0.8f), t.secondary.copy(alpha = 0.8f)))), contentAlignment = Alignment.Center) {
                    Icon(I.Folder, null, tint = t.onAccent)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(path.substringAfterLast('/').ifEmpty { path }, color = t.text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${songs.size} songs • $path", color = t.text.copy(alpha = 0.55f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton({ menu = true }) { Icon(I.MoreVert, "More options", tint = t.text.copy(alpha = 0.7f)) }
            }
            if (menu) GroupSheet(vm, path.substringAfterLast('/').ifEmpty { path }, "${songs.size} songs", songs.sortedBy { it.title.lowercase() }, Detail.Folder(path)) { menu = false }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ArtistList(vm: PlayerViewModel, onOpen: (Detail) -> Unit) {
    val t = LocalSudo.current
    val all = remember(vm.songs) { vm.songs.groupBy { it.artist }.toList().sortedBy { it.first.lowercase() } }
    var query by rememberSaveable { mutableStateOf("") }
    val artists = remember(all, query) { searched(all, query) { it.first } }
    Column(Modifier.fillMaxSize()) {
        if (all.size > 8) SearchField(query, "Search artists") { query = it }
        if (all.isEmpty()) EmptyState("No artists yet")
        else if (artists.isEmpty()) EmptyState("Nothing matches “$query”", "Clear search") { query = "" }
        LazyColumn {
            items(artists, key = { it.first }) { (name, songs) ->
                var menu by remember { mutableStateOf(false) }
                Row(Modifier.fillMaxWidth().combinedClickable(onClick = { onOpen(Detail.Artist(name)) }, onLongClick = { vm.haptics.click(); menu = true }).padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Artwork(songs.first(), Modifier.size(54.dp), 128, 27.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(artistLabel(name), color = t.text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${songs.size} songs", color = t.text.copy(alpha = 0.6f), style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton({ menu = true }) { Icon(I.MoreVert, "More options", tint = t.text.copy(alpha = 0.7f)) }
                }
                if (menu) GroupSheet(vm, artistLabel(name), "${songs.size} songs", songs.sortedBy { it.title.lowercase() }, Detail.Artist(name)) { menu = false }
            }
        }
    }
}

// ---------------- Playlists ----------------
@Composable
fun PlaylistsTab(vm: PlayerViewModel, titled: Boolean = true, onOpen: (Detail) -> Unit) {
    val t = LocalSudo.current
    var creating by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var importMsg by remember { mutableStateOf<String?>(null) }
    var renaming by remember { mutableStateOf<com.sudosoc.sudoplay.data.Playlist?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    var exporting by rememberSaveable { mutableStateOf<String?>(null) }
    val pickCover = rememberCoverPicker()
    val exporter = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri ->
        val id = exporting; exporting = null
        if (uri != null && id != null) {
            val ok = runCatching { context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(vm.playlistM3u(id).toByteArray()) } }.isSuccess
            toastText(context, if (ok) "Playlist exported" else "Could not export the playlist")
        }
    }
    Column(Modifier.fillMaxSize()) {
        if (titled) ScreenTitle("Playlists")
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("New playlist", I.Add, filled = true) { creating = true }
            PillButton("Import", I.PlaylistAdd) { importing = true }
        }
        vm.importBusy?.let { Text(it, color = t.secondary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp)) }
        importMsg?.let { Text(it, color = t.text.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp)) }
        var query by rememberSaveable { mutableStateOf("") }
        if (vm.store.items.size > 8) SearchField(query, "Search playlists") { query = it }
        val shownLists = searched(vm.store.items.toList(), query) { it.name }
        LazyColumn(Modifier.padding(top = 6.dp)) {
            items(if (query.isBlank()) Smart.entries.toList() else emptyList(), key = { "smart_" + it.name }) { k ->
                val icon = when (k) {
                    Smart.Recent -> I.History
                    Smart.Most -> I.Whatshot
                    Smart.Added -> I.NewReleases
                    Smart.Unplayed -> I.Explore
                    Smart.Mix -> I.AutoAwesome
                }
                Row(Modifier.fillMaxWidth().clickable { onOpen(Detail.SmartList(k)) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(54.dp).clip(RoundedCornerShape(14.dp)).sudoPanel(RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                        Icon(icon, null, tint = t.primary)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(k.title, color = t.text, fontWeight = FontWeight.SemiBold)
                        Text("Smart list", color = t.text.copy(alpha = 0.6f), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            items(shownLists, key = { it.id }) { p ->
                var menu by remember { mutableStateOf(false) }
                Row(Modifier.fillMaxWidth().clickable { onOpen(Detail.Pl(p.id)) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    PlaylistArt(vm, p.id, p.songIds, Modifier.size(54.dp), 14.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, color = t.text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${p.songIds.size} songs", color = t.text.copy(alpha = 0.6f), style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton({ menu = true }) { Icon(I.MoreVert, "Playlist options", tint = t.text.copy(alpha = 0.7f)) }
                    if (menu) SudoSheet({ menu = false }, title = p.name, subtitle = "${p.songIds.size} songs") { close ->
                        SheetAction(I.PlayArrow, "Play", enabled = p.songIds.isNotEmpty()) { close(); vm.playList(vm.playlistSongs(p.id), 0) }
                        SheetAction(I.Shuffle, "Shuffle", enabled = p.songIds.isNotEmpty()) { close(); vm.playList(vm.playlistSongs(p.id), 0, true) }
                        val pinned = Pins.isPinned(vm.settings, Detail.Pl(p.id))
                        SheetAction(I.PushPin, if (pinned) "Unpin from Home" else "Pin to Home") { close(); Pins.toggle(vm.settings, Detail.Pl(p.id)) }
                        SheetAction(I.Image, "Choose a picture") { close(); pickCover(p.id) }
                        if (com.sudosoc.sudoplay.data.PlaylistCovers.file(context, p.id).exists()) SheetAction(I.Refresh, "Use the songs' covers") { close(); com.sudosoc.sudoplay.data.PlaylistCovers.reset(context, p.id) }
                        if (p.id != FAV_ID) SheetAction(I.Edit, "Rename") { close(); renaming = p }
                        SheetAction(I.FileOpen, "Export as .m3u", enabled = p.songIds.isNotEmpty()) { close(); exporting = p.id; exporter.launch(p.name.replace('/', ' ') + ".m3u8") }
                        if (p.id != FAV_ID) SheetAction(I.Delete, "Delete", danger = true) {
                            close()
                            val idx = vm.store.items.indexOfFirst { it.id == p.id }; val snap = p
                            vm.store.delete(p.id)
                            vm.undo.show("Deleted “${p.name}”") { vm.store.restore(snap, idx) }
                        }
                    }
                }
            }
        }
    }
    if (creating) NameDialog("New playlist", onDismiss = { creating = false }) { vm.store.create(it); creating = false }
    renaming?.let { p -> NameDialog("Rename playlist", onDismiss = { renaming = null }, confirm = "Save", initial = p.name) { vm.store.rename(p.id, it); renaming = null } }
    if (importing) ImportPlaylistDialog(vm, onDismiss = { importing = false }) { importMsg = it }
}

/** Import from a link (YouTube, SoundCloud, Spotify, Deezer, Audius), pasted song names, or a .m3u / .csv file. */
@Composable
fun ImportPlaylistDialog(vm: PlayerViewModel, onDismiss: () -> Unit, onResult: (String) -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var text by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var follow by remember { mutableStateOf(true) }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) runCatching {
            val body = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }.orEmpty()
            text = body
            if (name.isBlank()) name = (uri.lastPathSegment ?: "").substringAfterLast('/').substringBeforeLast('.').take(40)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("Import playlist") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Paste a playlist link (YouTube, SoundCloud, Spotify, Deezer, Audius), or a list of songs — one “Artist - Title” per line. " +
                        "Songs stay online until you download them; the whole playlist can be downloaded in one tap.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(text, { text = it }, label = { Text("Link or song list") }, minLines = 3, maxLines = 6, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Playlist name (optional)") }, modifier = Modifier.fillMaxWidth())
                if (com.sudosoc.sudoplay.online.Online.isLink(text.trim())) Row(Modifier.fillMaxWidth().clickable { follow = !follow }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(follow, { follow = it })
                    Text("Add and download new songs automatically", style = MaterialTheme.typography.bodySmall)
                }
                TextButton({ picker.launch("*/*") }) { Icon(I.FileOpen, null); Spacer(Modifier.width(6.dp)); Text("From a file (.m3u, .csv, .txt)") }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (text.isNotBlank()) { vm.importPlaylist(text, name.trim(), follow, onResult); onDismiss() }
            }, enabled = text.isNotBlank()) { Text("Import") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun NameDialog(title: String, onDismiss: () -> Unit, confirm: String = "Create", initial: String = "", onOk: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) },
        text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }) },
        confirmButton = { TextButton({ onOk(name) }, enabled = name.isNotBlank()) { Text(confirm) } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

// ---------------- Detail (album / artist / playlist) ----------------
@Composable
fun DetailScreen(vm: PlayerViewModel, detail: Detail, onBack: () -> Unit) {
    val t = LocalSudo.current
    val (title, unsorted) = when (detail) {
        is Detail.Album -> detail.name to vm.songs.filter { it.albumId == detail.id }.sortedBy { it.track }
        is Detail.Artist -> detail.name to vm.songs.filter { it.artist == detail.name }.sortedBy { it.title.lowercase() }
        is Detail.Folder -> detail.path.substringAfterLast('/').ifEmpty { detail.path } to vm.songs.filter { it.folder == detail.path }.sortedBy { it.title.lowercase() }
        is Detail.SmartList -> detail.kind.title to vm.smart(detail.kind)
        is Detail.Pl -> {
            vm.olib.version
            (vm.store.get(detail.id)?.name ?: "Playlist") to vm.playlistSongs(detail.id)
        }
    }
    val sort = if (detail is Detail.Pl) plSort(vm.settings, detail.id) else PlSort.Mine
    val list = remember(unsorted, sort) { sortPlaylist(unsorted, sort) }
    var sorting by remember { mutableStateOf(false) }
    var covering by remember { mutableStateOf(false) }
    val pickCover = rememberCoverPicker()
    var adding by rememberSaveable { mutableStateOf(false) }
    var syncing by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(top = 6.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(I.ArrowBack, null, tint = t.text) }
            if (detail is Detail.Pl) vm.store.get(detail.id)?.let { p ->
                PlaylistArt(vm, p.id, p.songIds, Modifier.size(46.dp).clickable { covering = true }, 12.dp)
                Spacer(Modifier.width(10.dp))
            }
            Text(title, color = t.text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (detail !is Detail.SmartList) {
                val pinned = Pins.isPinned(vm.settings, detail)
                val ctx = androidx.compose.ui.platform.LocalContext.current
                IconButton({ toastText(ctx, if (Pins.toggle(vm.settings, detail)) "Pinned to Home" else "Removed from Home"); vm.haptics.tick() }) {
                    Icon(I.PushPin, Tr.t(if (pinned) "Unpin from Home" else "Pin to Home"), tint = if (pinned) t.primary else t.text.copy(alpha = 0.45f))
                }
            }
        }
        val isPl = detail is Detail.Pl
        if (detail is Detail.Pl) SelectionActions(vm, listOf(SelAction("Remove from playlist", { I.PlaylistRemove }, danger = true) { removeFromPlaylist(vm, detail.id, it) }))
        val onlineCount = if (isPl) list.count { it.online } else 0
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton("Play", I.PlayArrow, filled = true) { vm.playList(list, 0) }
            PillButton("Shuffle", I.Shuffle) { vm.playList(list, 0, true) }
            if (isPl && list.size > 1) PillButton(if (sort == PlSort.Mine) "Sort" else sort.title, I.Sort, filled = sort != PlSort.Mine) { sorting = true }
            if (isPl) PillButton("Add songs", I.Add) { adding = true }
            if (detail is Detail.Pl && detail.id != FAV_ID) {
                val ctx = androidx.compose.ui.platform.LocalContext.current
                val followed = com.sudosoc.sudoplay.data.SubStore.shared(ctx).get(detail.id)?.on == true
                PillButton(if (followed) "Synced" else "Sync", I.Refresh, filled = followed) { syncing = true }
            }
            if (onlineCount > 0) PillButton("Download $onlineCount", I.Download) { vm.downloadSongs(list) }
        }
        if (isPl && list.isNotEmpty()) Text(
            "${list.size - onlineCount} on your phone • $onlineCount online", color = t.text.copy(alpha = 0.6f),
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 18.dp),
        )
        vm.onlineError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp)) }
        vm.onlineNote?.let { Text(it, color = t.secondary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp)) }
        var query by rememberSaveable { mutableStateOf("") }
        if (list.size > 8) SearchField(query, "Search in this list") { query = it }
        val found = searched(list, query) { it.title + " " + it.artist }
        if (list.isEmpty()) EmptyState(if (isPl) "Nothing here yet. Add songs from anywhere, or import a playlist." else "Nothing here yet")
        else if (found.isEmpty()) EmptyState("Nothing matches “$query”", "Clear search") { query = "" }
        // a playlist can be rearranged when all of it is on screen and nothing is being selected
        val movable = detail is Detail.Pl && sort == PlSort.Mine && query.isBlank() && !vm.sel.active && list.size > 1
        var order by remember(list) { mutableStateOf(list) }
        val state = rememberLazyListState()
        val reorder = rememberDragReorder(
            state, 0,
            move = { from, to -> if (from in order.indices && to in order.indices) order = order.toMutableList().also { it.add(to, it.removeAt(from)) } },
            drop = { if (detail is Detail.Pl) vm.store.get(detail.id)?.let { p -> vm.store.setSongs(p.id, mergeOrder(p.songIds, order.map { it.id })) } },
        )
        val rows = if (movable) order else found
        Box(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), state = state) {
                itemsIndexed(rows, key = { _, s -> s.id }) { _, s ->
                    // rows may be filtered or just moved: play by the song, not by the row number
                    fun playThis() { vm.playList(rows, rows.indexOf(s).coerceAtLeast(0)) }
                    Row(Modifier.dragged(reorder, s.id).then(if (reorder.key == s.id) Modifier.background(t.bgTop) else Modifier), verticalAlignment = Alignment.CenterVertically) {
                        if (movable) DragHandle(reorder, s.id)
                        Box(Modifier.weight(1f)) {
                            SongRow(s, vm, onClick = { playThis() }, badge = isPl, pool = rows, extraMenu = if (detail is Detail.Pl) { close ->
                                SheetAction(I.PlaylistRemove, "Remove from playlist", danger = true) { close(); removeFromPlaylist(vm, detail.id, listOf(s)) }
                            } else null)
                        }
                    }
                }
            }
            JumpToPlaying(state, remember(rows, vm.current?.id) { rows.indexOfFirst { it.id == vm.current?.id } })
            // letters only where the list is in name order
            if (detail !is Detail.Pl) FastScroller(state, rows.size, if (detail is Detail.Artist || detail is Detail.Folder) { i -> indexLetter(rows.getOrNull(i)?.title.orEmpty()) } else null)
        }
    }
    if (sorting && detail is Detail.Pl) SudoSheet({ sorting = false }, title = "Sort this playlist") { close ->
        PlSort.entries.forEach { o -> SheetAction(if (o == sort) I.Check else I.Sort, o.title, selected = o == sort) { setPlSort(vm.settings, detail.id, o); close() } }
        if (sort != PlSort.Mine) HintLine("Choose “My order” to drag songs again.")
    }
    if (covering && detail is Detail.Pl) CoverSheet(detail.id, title, pickCover) { covering = false }
    if (syncing && detail is Detail.Pl) SyncSheet(vm, detail.id) { syncing = false }
    if (adding && detail is Detail.Pl) AddSongsDialog(vm, detail.id) { adding = false }
}

@Composable
private fun CoverSheet(id: String, name: String, pick: (String) -> Unit, onDismiss: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    SudoSheet(onDismiss, title = "Playlist picture", subtitle = name) { close ->
        SheetAction(I.Image, "Choose a picture") { close(); pick(id) }
        if (com.sudosoc.sudoplay.data.PlaylistCovers.file(ctx, id).exists()) SheetAction(I.Refresh, "Use the songs' covers") { close(); com.sudosoc.sudoplay.data.PlaylistCovers.reset(ctx, id) }
    }
}

/** Pick songs from the phone and put them into one playlist, all at once. */
@Composable
fun AddSongsDialog(vm: PlayerViewModel, pid: String, onClose: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    SongPickerDialog(vm, "Add songs", vm.store.get(pid)?.songIds?.toSet().orEmpty(), onClose) { picked ->
        vm.store.addSongs(pid, picked.map { it.id })
        toastText(ctx, "Added ${picked.size} songs"); onClose()
    }
}

/** Tick songs from the phone; [inList] are already there. [onPick] gets them in the order they were ticked. */
@Composable
fun SongPickerDialog(vm: PlayerViewModel, title: String, inList: Set<Long>, onClose: () -> Unit, onPick: (List<Song>) -> Unit) {
    val t = LocalSudo.current
    var query by rememberSaveable { mutableStateOf("") }
    val picked = remember { mutableStateListOf<Long>() }
    val sorted = remember(vm.songs) { vm.songs.sortedBy { it.title.lowercase() } }
    val found = remember(sorted, query) { searched(sorted, query) { it.title + " " + it.artist + " " + it.album } }
    androidx.compose.ui.window.Dialog(onClose, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(t.bgTop)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClose) { Icon(I.Close, Tr.t("Close"), tint = t.text) }
                Text(title, color = t.text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Button({ onPick(picked.mapNotNull { id -> vm.songs.firstOrNull { it.id == id } }) }, enabled = picked.isNotEmpty()) { Text(if (picked.isEmpty()) "Add" else "Add ${picked.size}") }
                Spacer(Modifier.width(6.dp))
            }
            SearchField(query) { query = it }
            TextButton({ found.forEach { if (it.id !in inList && it.id !in picked) picked += it.id } }, Modifier.padding(horizontal = 12.dp)) { Text("Select all") }
            LazyColumn(Modifier.weight(1f)) {
                items(found, key = { it.id }) { s ->
                    val has = s.id in inList
                    val on = has || s.id in picked
                    Row(
                        Modifier.fillMaxWidth().clickable(enabled = !has) { if (s.id in picked) picked.remove(s.id) else picked.add(s.id) }.padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(on, null, enabled = !has)
                        Spacer(Modifier.width(12.dp))
                        Artwork(s, Modifier.size(44.dp), 96, 10.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.title, color = t.text.copy(alpha = if (has) 0.5f else 1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(artistLabel(s.artist), color = t.text.copy(alpha = 0.55f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

/** Removes songs from a playlist and offers to put them back. */
fun removeFromPlaylist(vm: PlayerViewModel, pid: String, songs: List<Song>) {
    val before = vm.store.get(pid)?.songIds ?: return
    songs.forEach { vm.store.removeSong(pid, it.id) }
    vm.sel.clear()
    vm.undo.show(if (songs.size == 1) "Removed from playlist" else "Removed ${songs.size} songs") { vm.store.setSongs(pid, before) }
}
