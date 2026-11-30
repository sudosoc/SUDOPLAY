package com.sudosoc.sudoplay.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sudosoc.sudoplay.PlayerViewModel
import com.sudosoc.sudoplay.play
import com.sudosoc.sudoplay.data.Song

/** What one search of the whole app found. */
class Found(
    val songs: List<Song>, val artists: List<Pair<String, Int>>, val albums: List<Pair<Long, String>>,
    val playlists: List<Pair<String, String>>, val settings: List<Pair<String, String>>,
) {
    val isEmpty get() = songs.isEmpty() && artists.isEmpty() && albums.isEmpty() && playlists.isEmpty() && settings.isEmpty()
}

/** Every word typed has to be somewhere in the text (Arabic letters that look alike count as the same). */
fun searchAll(query: String, songs: List<Song>, playlists: List<Pair<String, String>>): Found {
    val words = foldForSearch(query).split(' ').filter { it.isNotBlank() }
    if (words.isEmpty()) return Found(emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
    fun hit(text: String): Boolean { val f = foldForSearch(text); return words.all { f.contains(it) } }
    // titles that start with what was typed come first
    val found = songs.filter { hit(it.title + " " + it.artist + " " + it.album) }
        .sortedBy { val f = foldForSearch(it.title); if (f.startsWith(words.first())) 0 else if (hit(it.title)) 1 else 2 }
    return Found(
        found,
        songs.groupBy { it.artist }.filterKeys { hit(artistLabel(it)) }.map { it.key to it.value.size }.sortedByDescending { it.second }.take(5),
        songs.groupBy { it.albumId }.mapValues { it.value.first().album }.filterValues { hit(it) }.map { it.key to it.value }.take(5),
        playlists.filter { hit(it.second) }.take(6),
        SETTINGS_INDEX.filter { (title, keys, _) -> hit("$title $keys ${Tr.t(title)}") }.map { it.first to it.third }.take(6),
    )
}

/** One search box for songs, artists, albums, playlists and settings, with a way out to the online sources. */
@Composable
fun SearchScreen(vm: PlayerViewModel) {
    val t = LocalSudo.current
    val ctx = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var allSongs by rememberSaveable { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (query.isEmpty()) runCatching { focus.requestFocus() } }
    fun close() { vm.sel.clear(); vm.showSearch = false }
    BackHandler { if (vm.sel.active) vm.sel.clear() else close() }
    val lists = vm.store.items.map { it.id to it.name }
    val found = remember(query, vm.songs, lists, Tr.ar) { searchAll(query, vm.songs, lists) }
    val shown = if (allSongs) found.songs else found.songs.take(6)
    // nothing is sent anywhere until this is pressed
    fun online() { val q = query.trim(); if (q.isNotEmpty()) { close(); vm.onlineQuery = q; vm.wantTab = 5 } }

    Column(Modifier.fillMaxSize().background(t.bgTop).clickable(remember { MutableInteractionSource() }, null) {}.systemBarsPadding().imePadding()) {
        Row(Modifier.padding(top = 8.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ close() }) { Icon(I.ArrowBack, Tr.t("Close"), tint = t.text) }
            OutlinedTextField(
                query, { query = it; allSongs = false }, singleLine = true, placeholder = { Text("Songs, artists, playlists, settings") },
                trailingIcon = { if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(I.Close, null, tint = t.text.copy(alpha = 0.6f)) } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { if (found.isEmpty) online() else defaultKeyboardAction(ImeAction.Done) }),
                modifier = Modifier.weight(1f).focusRequester(focus),
            )
        }
        LazyColumn(Modifier.weight(1f)) {
            if (query.isNotBlank()) item("online") { Hit(I.Explore, "Search online", "“${query.trim()}”") { online() } }
            if (shown.isNotEmpty()) {
                item("h_songs") { SectionLabel("Songs") }
                items(shown, key = { "s" + it.id }) { s -> SongRow(s, vm, onClick = { vm.play(found.songs, found.songs.indexOf(s)); close() }, pool = found.songs) }
                if (!allSongs && found.songs.size > shown.size) item("more") { TextButton({ allSongs = true }, Modifier.padding(horizontal = 12.dp)) { Text("Show all ${found.songs.size} songs") } }
            }
            if (found.playlists.isNotEmpty()) {
                item("h_lists") { SectionLabel("Playlists") }
                items(found.playlists, key = { "p" + it.first }) { (id, name) -> Hit(I.QueueMusic, name, null) { close(); vm.wantDetail = Detail.Pl(id) } }
            }
            if (found.artists.isNotEmpty()) {
                item("h_artists") { SectionLabel("Artists") }
                items(found.artists, key = { "a" + it.first }) { (name, count) -> Hit(I.Person, artistLabel(name), "$count songs") { close(); vm.wantDetail = Detail.Artist(name) } }
            }
            if (found.albums.isNotEmpty()) {
                item("h_albums") { SectionLabel("Albums") }
                items(found.albums, key = { "b" + it.first }) { (id, name) -> Hit(I.Album, name, null) { close(); vm.wantDetail = Detail.Album(id, name) } }
            }
            if (found.settings.isNotEmpty()) {
                item("h_settings") { SectionLabel("Settings") }
                items(found.settings, key = { "c" + it.second + it.first }) { (title, page) ->
                    Hit(I.Settings, title, null) {
                        close()
                        when (page) { "tools" -> vm.showTools = true; "report" -> reportProblem(ctx); else -> { vm.wantSettings = page; vm.wantTab = 4 } }
                    }
                }
            }
            if (query.isNotBlank() && found.isEmpty) item("none") { EmptyState("Nothing on your phone matches “${query.trim()}”") }
        }
        SelectionBar(vm)
    }
}

@Composable
private fun Hit(icon: ImageVector, title: String, sub: String?, onClick: () -> Unit) {
    val t = LocalSudo.current
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = t.primary)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = t.text, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub != null) Text(sub, color = t.text.copy(alpha = 0.6f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
