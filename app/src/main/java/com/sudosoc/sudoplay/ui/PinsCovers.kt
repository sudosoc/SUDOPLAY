package com.sudosoc.sudoplay.ui

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sudosoc.sudoplay.*
import com.sudosoc.sudoplay.data.AppSettings
import com.sudosoc.sudoplay.data.FAV_ID
import com.sudosoc.sudoplay.data.PlaylistCovers
import com.sudosoc.sudoplay.data.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

// ---------------- pinned to Home ----------------
/** Playlists, artists, albums and folders the user keeps at the top of Home. */
object Pins {
    private fun encode(d: Detail): JSONObject? = when (d) {
        is Detail.Pl -> JSONObject().put("t", "pl").put("id", d.id)
        is Detail.Artist -> JSONObject().put("t", "ar").put("id", d.name)
        is Detail.Album -> JSONObject().put("t", "al").put("id", d.id).put("n", d.name)
        is Detail.Folder -> JSONObject().put("t", "fo").put("id", d.path)
        is Detail.SmartList -> null
    }

    private fun decode(o: JSONObject): Detail? = when (o.optString("t")) {
        "pl" -> Detail.Pl(o.optString("id"))
        "ar" -> Detail.Artist(o.optString("id"))
        "al" -> Detail.Album(o.optLong("id"), o.optString("n"))
        "fo" -> Detail.Folder(o.optString("id"))
        else -> null
    }

    fun parse(saved: String): List<Detail> = runCatching {
        val a = JSONArray(saved.ifBlank { "[]" })
        (0 until a.length()).mapNotNull { decode(a.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    fun isPinned(s: AppSettings, d: Detail) = d in parse(s.pins.value)

    /** Returns true when [d] is pinned afterwards. A new pin goes first. */
    fun toggle(s: AppSettings, d: Detail): Boolean {
        val now = parse(s.pins.value)
        val next = if (d in now) now - d else listOf(d) + now
        s.pins.set(JSONArray(next.mapNotNull { encode(it) }).toString())
        return d in next
    }
}

private fun pinName(vm: PlayerViewModel, d: Detail): String = when (d) {
    is Detail.Pl -> vm.store.get(d.id)?.name.orEmpty()
    is Detail.Artist -> artistLabel(d.name)
    is Detail.Album -> d.name
    is Detail.Folder -> d.path.substringAfterLast('/').ifEmpty { d.path }
    is Detail.SmartList -> d.kind.title
}

/** The songs behind a pin; empty when it is gone (it is then left out of Home, but not forgotten). */
fun pinSongs(vm: PlayerViewModel, d: Detail): List<Song> = when (d) {
    is Detail.Pl -> vm.playlistSongs(d.id)
    is Detail.Artist -> vm.songs.filter { it.artist == d.name }
    // another phone numbers its albums differently: the name still finds it
    is Detail.Album -> vm.songs.filter { it.albumId == d.id }.ifEmpty { vm.songs.filter { it.album == d.name } }
    is Detail.Folder -> vm.songs.filter { it.folder == d.path }
    is Detail.SmartList -> vm.smart(d.kind)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PinnedRow(vm: PlayerViewModel) {
    val t = LocalSudo.current
    val saved = vm.settings.pins.value
    vm.olib.version
    val pins = Pins.parse(saved).filter { d -> if (d is Detail.Pl) vm.store.get(d.id) != null else pinSongs(vm, d).isNotEmpty() }
    if (pins.isEmpty()) return
    var menu by remember { mutableStateOf<Detail?>(null) }
    Column {
        Text("Pinned", color = t.text, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(start = 18.dp, top = 14.dp, bottom = 6.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(pins, key = { it.toString() }) { d ->
                Column(Modifier.width(104.dp).combinedClickable(onClick = { vm.wantDetail = if (d is Detail.Album) pinSongs(vm, d).firstOrNull()?.let { Detail.Album(it.albumId, d.name) } ?: d else d }, onLongClick = { vm.haptics.click(); menu = d }), horizontalAlignment = Alignment.CenterHorizontally) {
                    when (d) {
                        is Detail.Pl -> vm.store.get(d.id)?.let { PlaylistArt(vm, it.id, it.songIds, Modifier.size(104.dp), 18.dp) }
                        else -> {
                            val first = remember(d, vm.songs) { pinSongs(vm, d).firstOrNull() }
                            Artwork(first, Modifier.size(104.dp), 256, 18.dp, if (d is Detail.Artist) CircleShape else null)
                        }
                    }
                    androidx.compose.material3.Text(
                        if (d is Detail.Pl && d.id == FAV_ID) Tr.t("Favorites") else pinName(vm, d),
                        color = t.text, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
    }
    menu?.let { d ->
        SudoSheet({ menu = null }, title = pinName(vm, d)) { close ->
            SheetAction(I.PlayArrow, "Play") { close(); vm.playList(pinSongs(vm, d), 0) }
            SheetAction(I.Shuffle, "Shuffle") { close(); vm.playList(pinSongs(vm, d), 0, true) }
            SheetAction(I.PushPin, "Unpin from Home") { close(); Pins.toggle(vm.settings, d) }
        }
    }
}

// ---------------- playlist pictures ----------------
/** The chosen picture, else four of the songs' covers as a grid, else the first one. */
@Composable
fun PlaylistArt(vm: PlayerViewModel, id: String, songIds: List<Long>, modifier: Modifier, corner: Dp) {
    val t = LocalSudo.current
    val ctx = LocalContext.current
    val version = PlaylistCovers.version
    val own by produceState<android.graphics.Bitmap?>(null, id, version) {
        value = withContext(Dispatchers.IO) { PlaylistCovers.file(ctx, id).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) } }
    }
    val covers = remember(songIds, vm.songs, vm.olib.version) {
        // one song of each album, so the four squares differ
        songIds.asSequence().mapNotNull { vm.entrySong(it) }.distinctBy { if (it.albumId >= 0) "a${it.albumId}" else "s${it.id}" }.take(4).toList()
    }
    val shape = RoundedCornerShape(corner)
    when {
        own != null -> ArtImage(own, modifier, corner)
        id == FAV_ID -> Box(modifier.clip(shape).background(Brush.linearGradient(listOf(t.primary, t.secondary))), contentAlignment = Alignment.Center) {
            Icon(I.Favorite, null, tint = t.onAccent, modifier = Modifier.fillMaxSize(0.45f))
        }
        covers.size == 4 -> Column(modifier.clip(shape)) {
            for (row in 0..1) Row(Modifier.weight(1f)) { for (col in 0..1) Artwork(covers[row * 2 + col], Modifier.weight(1f).fillMaxHeight(), 96, 0.dp) }
        }
        else -> Artwork(covers.firstOrNull(), modifier, 256, corner)
    }
}

/** Returns a function that lets the user pick a picture for a playlist. */
@Composable
fun rememberCoverPicker(): (String) -> Unit {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var target by rememberSaveable { mutableStateOf<String?>(null) }
    fun use(uri: Uri?) {
        val id = target; target = null
        if (uri == null || id == null) return
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    ctx.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
                    var sample = 1
                    while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 600) sample *= 2
                    val picture = ctx.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
                    PlaylistCovers.save(ctx, id, picture!!)
                }.isSuccess
            }
            if (!ok) toastText(ctx, "Couldn't use this picture")
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { use(it) }
    return { id -> target = id; runCatching { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }.onFailure { toastText(ctx, "Couldn't use this picture") } }
}

// ---------------- order inside a playlist ----------------
enum class PlSort(val title: String) { Mine("My order"), Title("Title"), Artist("Artist"), Newest("Newest added"), Longest("Longest") }

fun plSort(s: AppSettings, id: String): PlSort = runCatching { PlSort.valueOf(JSONObject(s.playlistSorts.value.ifBlank { "{}" }).getString(id)) }.getOrDefault(PlSort.Mine)

fun setPlSort(s: AppSettings, id: String, sort: PlSort) {
    val o = runCatching { JSONObject(s.playlistSorts.value.ifBlank { "{}" }) }.getOrDefault(JSONObject())
    if (sort == PlSort.Mine) o.remove(id) else o.put(id, sort.name)
    s.playlistSorts.set(o.toString())
}

/** [songs] come in the playlist's own order, which is the order they were added unless the user dragged them. */
fun sortPlaylist(songs: List<Song>, sort: PlSort): List<Song> = when (sort) {
    PlSort.Mine -> songs
    PlSort.Title -> songs.sortedBy { foldForSearch(it.title) }
    PlSort.Artist -> songs.sortedWith(compareBy<Song>({ foldForSearch(it.artist) }, { foldForSearch(it.title) }))
    PlSort.Newest -> songs.asReversed()
    PlSort.Longest -> songs.sortedByDescending { it.durationMs }
}
