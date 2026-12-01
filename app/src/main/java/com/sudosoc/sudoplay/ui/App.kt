package com.sudosoc.sudoplay.ui

import com.sudosoc.sudoplay.*
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sudosoc.sudoplay.PlayerViewModel

private data class Tab(val index: Int, val label: String, val icon: ImageVector)

@Composable
private fun tabsList(vm: PlayerViewModel): List<Tab> {
    val st = vm.settings
    return buildList {
        if (st.navHome.value) add(Tab(7, "Home", I.Home))
        if (st.navLibrary.value) add(Tab(8, "Library", I.LibraryMusic))
        if (st.navSongs.value) add(Tab(0, "Songs", I.MusicNote))
        if (st.navAlbums.value) add(Tab(1, "Albums", I.Album))
        if (st.navBrowse.value) add(Tab(2, "Browse", I.Folder))
        if (st.navPlaylists.value) add(Tab(3, "Playlists", I.LibraryMusic))
        if (st.navOnline.value) add(Tab(5, "Online", I.Explore))
        if (st.navDownloads.value) add(Tab(6, "Downloads", I.Download))
        add(Tab(4, "Settings", I.Settings))
    }
}

/** Position of the Now Playing sheet: 0 = hidden, 1 = fully open. Follows the finger while dragging, springs when released. */
@Stable
class SheetState(private val scope: CoroutineScope, initial: Float = 0f) {
    var frac by mutableFloatStateOf(initial); private set
    var heightPx = 1f
    private var job: Job? = null
    private var from = 0f

    val isOpen: Boolean get() = frac > 0.001f

    fun dragStart() { job?.cancel(); from = frac }
    /** [dyDown] is how far the finger moved down since the last event (negative = up). */
    fun dragBy(dyDown: Float) { frac = (frac - dyDown / heightPx).coerceIn(0f, 1f) }

    fun settle(vyDown: Float) {
        val target = if (from > 0.5f) { if (vyDown > 1400f || frac < 0.78f) 0f else 1f } else { if (vyDown < -900f || frac > 0.25f) 1f else 0f }
        animateTo(target, vyDown)
    }

    fun animateTo(target: Float, vyDown: Float = 0f) {
        job?.cancel()
        job = scope.launch {
            animate(frac, target, -vyDown / heightPx, spring(dampingRatio = 0.9f, stiffness = 380f)) { v, _ -> frac = v.coerceIn(0f, 1f) }
        }
    }

    fun open() = animateTo(1f)
    fun close() = animateTo(0f)
}

@Composable
fun SudoApp(vm: PlayerViewModel, granted: Boolean, onRequest: () -> Unit) {
    val iconStyle = runCatching { IconStyle.valueOf(vm.settings.iconStyle.value) }.getOrDefault(IconStyle.Rounded)
    Tr.ar = Tr.isArabic(vm.settings.language.value)
    CompositionLocalProvider(
        LocalIconStyle provides iconStyle,
        androidx.compose.ui.platform.LocalLayoutDirection provides if (Tr.ar) androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr,
    ) {
    val coverArt by rememberArt(vm.current, 64)
    SudoPlayTheme(
        vm.themeId, cover = if (vm.settings.coverColors.value) coverArt else null,
        fontKey = vm.settings.fontFamily.value, fontScalePct = vm.settings.fontScale.value,
        textHex = vm.settings.textColor.value, accentHex = vm.settings.accentColor.value,
    ) {
        var tab by rememberSaveable { mutableIntStateOf(vm.settings.lastTab.value.takeIf { it >= 0 } ?: if (vm.settings.navHome.value) 7 else 8) }
        LaunchedEffect(tab) { vm.settings.lastTab.set(tab) }
        // the open album / playlist stays open when the phone is turned
        var detail by rememberSaveable(stateSaver = androidx.compose.runtime.saveable.Saver<Detail?, String>(save = { it?.encode().orEmpty() }, restore = { Detail.decode(it) })) { mutableStateOf<Detail?>(null) }
        LaunchedEffect(tab, detail, vm.preview != null) { vm.sel.clear() }
        RestoredDialog()
        LaunchedEffect(vm.wantDetail) { vm.wantDetail?.let { vm.closePreview(); detail = it; vm.wantDetail = null } }
        LaunchedEffect(vm.wantPlaylist) {
            val id = vm.wantPlaylist ?: return@LaunchedEffect
            vm.wantPlaylist = null
            if (vm.store.get(id) != null) { vm.closePreview(); detail = Detail.Pl(id) }
        }
        LaunchedEffect(vm.wantTab) { vm.wantTab?.let { w -> if (w == 5) vm.settings.navOnline.set(true); if (w == 6) vm.settings.navDownloads.set(true); tab = w; detail = null; vm.wantTab = null } }
        val scope = rememberCoroutineScope()
        // so does the open player
        var playerWasOpen by rememberSaveable { mutableStateOf(false) }
        val sheet = remember { SheetState(scope, if (playerWasOpen) 1f else 0f) }
        LaunchedEffect(sheet) { androidx.compose.runtime.snapshotFlow { sheet.frac > 0.5f }.collect { playerWasOpen = it } }
        val cfg = androidx.compose.ui.platform.LocalConfiguration.current
        LaunchedEffect(Unit) {
            if (!vm.carChecked) {
                vm.carChecked = true
                val start = vm.settings.carStart.value
                val bigLandscape = cfg.smallestScreenWidthDp >= 560 && cfg.screenWidthDp > cfg.screenHeightDp
                val carUi = (cfg.uiMode and android.content.res.Configuration.UI_MODE_TYPE_MASK) == android.content.res.Configuration.UI_MODE_TYPE_CAR
                if (start == "always" || (start == "auto" && (bigLandscape || carUi))) vm.carMode = true
            }
        }

        val screens = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
        val systemAsk = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartIntentSenderForResult()) {
            vm.systemRequestResult(it.resultCode == android.app.Activity.RESULT_OK)
        }
        LaunchedEffect(vm.systemRequest) {
            vm.systemRequest?.let { r -> vm.systemRequestShown(); systemAsk.launch(androidx.activity.result.IntentSenderRequest.Builder(r.sender).build()) }
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            sheet.heightPx = with(LocalDensity.current) { maxHeight.toPx() }

            SudoBackground {
                val tabs = tabsList(vm)
                val cur = if (tabs.any { it.index == tab }) tab else tabs.first().index
                val pos = vm.settings.navPos.value
                val nav: @Composable () -> Unit = {
                    NavBar(tabs, cur, vertical = pos == "left" || pos == "right") {
                        // tapping the open Settings tab again goes back to its first page
                        if (it == cur && it == 4) vm.settingsHome = true
                        tab = it; detail = null; vm.closePreview(); vm.haptics.tick()
                    }
                }
                val body: @Composable ColumnScope.() -> Unit = {
                    if (vm.offline) OfflineBanner()
                    Box(Modifier.weight(1f)) {
                        val shown = if (!granted && cur != 4 && cur != 5) -2 else if (vm.preview != null) -3 else if (detail != null) -1 else cur
                        androidx.compose.animation.Crossfade(shown, animationSpec = androidx.compose.animation.core.tween(160), label = "tab") { key ->
                            // each screen keeps its scroll position and typed text while you visit another one
                            screens.SaveableStateProvider(if (key == -1) "detail:$detail" else "screen:$key") {
                            // the screens that show what is on the phone can be pulled down to read it again
                            val refreshable = key == -1 || key in listOf(0, 1, 2, 3, 6, 7, 8)
                            val page: @Composable () -> Unit = { when (key) {
                                -2 -> PermissionGate(onRequest)
                                -3 -> vm.preview?.let { PlaylistPreviewScreen(vm, it) }
                                -1 -> detail?.let { d -> DetailScreen(vm, d) { detail = null } }
                                0 -> SongsTab(vm)
                                1 -> AlbumsTab(vm) { detail = it }
                                2 -> BrowseTab(vm) { detail = it }
                                3 -> PlaylistsTab(vm) { detail = it }
                                8 -> LibraryTab(vm) { detail = it }
                                5 -> OnlineTab(vm)
                                6 -> DownloadsTab(vm)
                                7 -> HomeTab(vm, onTab = { want ->
                                    // playlists live inside the library unless they have their own tab
                                    if (want == 3 && !vm.settings.navPlaylists.value && vm.settings.navLibrary.value) { vm.settings.libSection.set(LIB_PLAYLISTS); tab = 8 } else tab = want
                                    detail = null; vm.closePreview()
                                })
                                else -> SettingsTab(vm)
                            } }
                            if (refreshable) RefreshBox(vm, (detail as? Detail.Pl)?.id.takeIf { key == -1 }) { page() } else page()
                            }
                        }
                    }
                    UndoHost(vm.undo)
                    if (vm.onlineBusy != null) LoadingBar { vm.cancelOnline() }
                    SelectionBar(vm)
                    if (vm.current != null) MiniPlayer(vm, sheet)
                }
                when (pos) {
                    "top" -> Column(Modifier.fillMaxSize().systemBarsPadding()) { nav(); body() }
                    "left" -> Row(Modifier.fillMaxSize().systemBarsPadding()) { nav(); Column(Modifier.weight(1f).fillMaxHeight(), content = body) }
                    "right" -> Row(Modifier.fillMaxSize().systemBarsPadding()) { Column(Modifier.weight(1f).fillMaxHeight(), content = body); nav() }
                    else -> Column(Modifier.fillMaxSize().systemBarsPadding()) { body(); nav() }
                }
                LaunchedEffect(vm.wantPlayer, vm.current) {
                    if (vm.wantPlayer && vm.current != null) { sheet.open(); vm.playerOpened() }
                }
                // Later-registered BackHandlers win, so Now Playing is declared last.
                // back from any tab returns to the first one instead of leaving the app
                BackHandler(enabled = cur != tabs.first().index) { tab = tabs.first().index }
                BackHandler(enabled = detail != null) { detail = null }
                BackHandler(enabled = vm.preview != null) { vm.closePreview() }
                BackHandler(enabled = vm.sel.active) { vm.sel.clear() }

                if (sheet.isOpen) {
                    Box(Modifier.fillMaxSize().graphicsLayer { alpha = sheet.frac * 0.55f }.background(Color.Black))
                    Box(Modifier.fillMaxSize().graphicsLayer { translationY = (1f - sheet.frac) * size.height }) {
                        CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) { NowPlayingScreen(vm, sheet) }
                    }
                }
                BackHandler(enabled = sheet.isOpen) { sheet.close() }
                CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
                    if (vm.carMode) CarScreen(vm) { vm.carMode = false }
                    if (vm.openStudio) EqStudio(vm) { vm.openStudio = false }
                }
                // first launch → welcome; after an update → what's new
                if (!vm.settings.onboarded.value) Onboarding(vm) { vm.settings.onboarded.set(true); vm.settings.lastSeenVersion.set(APP_VERSION) }
                else if (vm.settings.lastSeenVersion.value != APP_VERSION) WhatsNew(APP_VERSION) { vm.settings.lastSeenVersion.set(APP_VERSION) }
                vm.dlRequest?.let { (items, name) -> DownloadDialog(vm, items, name) { vm.dlRequest = null } }
                vm.infoSong?.let { SongInfoDialog(vm, it) { vm.infoSong = null } }
                SongDialogs(vm)
                // not on top of the welcome pages or "what's new"
                if (vm.settings.onboarded.value && vm.settings.lastSeenVersion.value == APP_VERSION) UpdateDialog(vm)
                vm.clipSong?.let { ClipScreen(vm, it) { vm.clipSong = null } }
                if (vm.showSearch) SearchScreen(vm)
                if (vm.showTools) ToolsScreen(vm)
                vm.joiner?.let { j -> key(j) { JoinScreen(vm, j) } }
                vm.editor?.let { e -> key(e) { AudioEditor(vm, e) } }
                vm.madeFile?.let { MadeFileDialog(vm, it) }
            }
            vm.playlistTarget?.let { PlaylistPickerSheet(vm, listOf(it)) { vm.playlistTarget = null } }
        }
    }
    }
}

@Composable
private fun NavBar(tabs: List<Tab>, selected: Int, vertical: Boolean, onSelect: (Int) -> Unit) {
    val t = LocalSudo.current
    val items: @Composable (Tab) -> Unit = { tb ->
        val on = tb.index == selected
        val pill by androidx.compose.animation.animateColorAsState(if (on) t.primary.copy(alpha = 0.18f) else Color.Transparent, androidx.compose.animation.core.tween(220), label = "pill")
        Column(
            Modifier.clip(RoundedCornerShape(16.dp)).background(pill).clickable { onSelect(tb.index) }.padding(horizontal = if (tabs.size >= 8) 3.dp else if (tabs.size >= 6) 6.dp else 12.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(tb.icon, tb.label, tint = if (on) t.primary else t.text.copy(alpha = 0.6f))
            // many tabs → only the selected one is named, so the label stays readable
            if (tabs.size <= 6 || on) Text(
                tb.label, color = if (on) t.primary else t.text.copy(alpha = 0.6f), fontSize = if (tabs.size >= 6) 10.sp else 11.sp,
                fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Clip,
            )
        }
    }
    if (vertical) {
        Column(
            Modifier.padding(horizontal = 6.dp, vertical = 8.dp).fillMaxHeight().sudoPanel(RoundedCornerShape(26.dp)).padding(horizontal = 4.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.SpaceEvenly, horizontalAlignment = Alignment.CenterHorizontally,
        ) { tabs.forEach { items(it) } }
    } else {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 8.dp).fillMaxWidth().sudoPanel(RoundedCornerShape(26.dp)).padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceAround,
        ) { tabs.forEach { items(it) } }
    }
}

/** Shown while a song is being fetched, so the wait is visible from every screen and can be stopped. */
@Composable
private fun LoadingBar(onCancel: () -> Unit) {
    val t = LocalSudo.current
    Row(Modifier.padding(horizontal = 10.dp).fillMaxWidth().sudoPanel(RoundedCornerShape(18.dp)).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.CircularProgressIndicator(Modifier.size(16.dp), color = t.primary, strokeWidth = 2.dp)
        Spacer(Modifier.width(10.dp))
        Text("Loading the song…", color = t.text, fontSize = 13.sp, modifier = Modifier.weight(1f))
        androidx.compose.material3.TextButton(onCancel) { Text("Cancel", color = t.primary) }
    }
}

@Composable
private fun PermissionGate(onRequest: () -> Unit) {
    val t = LocalSudo.current
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(I.LibraryMusic, null, tint = t.primary, modifier = Modifier.size(64.dp))
        Spacer(Modifier.height(16.dp))
        Text("SUDOPLAY needs access to your music", color = t.text, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(16.dp))
        PillButton("Grant access", I.Check, filled = true, onClick = onRequest)
    }
}
