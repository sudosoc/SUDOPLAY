package com.sudosoc.sudoplay

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import com.sudosoc.sudoplay.ui.SudoApp

class MainActivity : ComponentActivity() {
    private val vm: PlayerViewModel by viewModels()

    private val audioPerm: String
        get() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE

    private fun hasAudio() = ContextCompat.checkSelfPermission(this, audioPerm) == PackageManager.PERMISSION_GRANTED

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(i: android.content.Intent?) {
        when (i?.action) {
            ACTION_OPEN_PLAYER -> vm.requestPlayer()
            ACTION_SEARCH_ONLINE -> i.getStringExtra(EXTRA_QUERY)?.let { vm.onlineQuery = it; vm.wantTab = 5 }
            ACTION_PREVIEW_LINK -> i.getStringExtra(EXTRA_QUERY)?.let { vm.openPreview("", null, it) }
            ACTION_OPEN_BACKUP -> { vm.wantSettings = "backup"; vm.wantTab = 4 }
            ACTION_OPEN_PLAYLIST -> i.getStringExtra(EXTRA_PLAYLIST)?.let { vm.wantPlaylist = it }
            "com.sudosoc.sudoplay.SHUFFLE_ALL" -> { vm.requestPlayer(); vm.whenReady { vm.shuffleAll() } }
            "com.sudosoc.sudoplay.RESUME" -> { vm.requestPlayer(); vm.whenReady { vm.resumeNow() } }
            "com.sudosoc.sudoplay.CAR" -> vm.carMode = true
            // handed over by the small "open with" player
            android.content.Intent.ACTION_VIEW -> fileOf(i)?.let { uri -> val at = i.getLongExtra(QuickPlayActivity.EXTRA_POSITION, 0); vm.whenConnected { vm.playExternal(uri, at) } }
            QuickPlayActivity.ACTION_EDIT -> fileOf(i)?.let { uri -> vm.whenConnected { vm.editFile(uri, false) } }
            QuickPlayActivity.ACTION_TONE -> fileOf(i)?.let { uri -> vm.whenConnected { vm.editFile(uri, true) } }
            // "play … on SUDOPLAY" from the assistant
            android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH -> {
                val query = i.getStringExtra(android.app.SearchManager.QUERY).orEmpty()
                vm.requestPlayer(); vm.whenReady { vm.playSearch(query) }
            }
        }
    }

    private fun fileOf(i: android.content.Intent) = i.data?.takeIf { it.scheme == "content" || it.scheme == "file" }

    private fun openAppSettings() {
        startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", packageName, null)))
    }

    companion object {
        const val ACTION_OPEN_PLAYER = "com.sudosoc.sudoplay.OPEN_PLAYER"
        const val ACTION_OPEN_PLAYLIST = "com.sudosoc.sudoplay.OPEN_PLAYLIST"
        const val EXTRA_PLAYLIST = "playlist"
        const val ACTION_OPEN_BACKUP = "com.sudosoc.sudoplay.OPEN_BACKUP"
        const val ACTION_SEARCH_ONLINE = "com.sudosoc.sudoplay.SEARCH_ONLINE"
        const val ACTION_PREVIEW_LINK = "com.sudosoc.sudoplay.PREVIEW_LINK"
        const val EXTRA_QUERY = "query"
    }

    override fun onResume() {
        super.onResume()
        // the app can stay in memory for days: look again when it comes back to the front (a few times a day at most)
        vm.checkForUpdate()
    }

    override fun onStop() {
        super.onStop()
        // after an update the entries of the chosen logo are switched on; done while leaving, so nothing changes in front of you
        if (!isChangingConfigurations) com.sudosoc.sudoplay.ui.Logos.applyLauncher(this, com.sudosoc.sudoplay.ui.Logos.chosen(this))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.sudosoc.sudoplay.data.CrashLog.install(this)
        com.sudosoc.sudoplay.data.NetState.start(this)
        com.sudosoc.sudoplay.data.TagWriter.recover(this)
        com.sudosoc.sudoplay.backup.BackupSchedule.apply(this)
        com.sudosoc.sudoplay.ui.AppShortcuts.publish(this, com.sudosoc.sudoplay.ui.Logos.chosen(this))
        enableEdgeToEdge()
        // a screen rotation or a return from the recent apps list must not repeat "shuffle all" and the like
        if (savedInstanceState == null && intent.flags and android.content.Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) handleIntent(intent)
        setContent {
            var granted by remember { mutableStateOf(hasAudio()) }
            var asked by remember { mutableStateOf(false) }
            val perms = remember {
                buildList {
                    add(audioPerm)
                    if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                    // Android 8 / 9 need this to save downloads into the shared Music folder
                    if (Build.VERSION.SDK_INT < 29) add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                }.toTypedArray()
            }
            val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
                granted = hasAudio()
                // also after a refusal: the (empty) scan lets the saved online queue come back
                vm.refreshLibrary()
                // "Grant access" was pressed but Android no longer shows the question: open the app's settings page
                if (!granted && asked && !shouldShowRequestPermissionRationale(audioPerm)) openAppSettings()
            }
            // coming back from the settings page with the permission switched on
            androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
                if (!granted && hasAudio()) { granted = true; vm.refreshLibrary() }
                onPauseOrDispose { }
            }
            LaunchedEffect(Unit) {
                if (granted) vm.refreshLibrary() else launcher.launch(perms)
                if (granted && Build.VERSION.SDK_INT < 29 && ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) launcher.launch(perms)
            }
            SudoApp(vm, granted) { asked = true; launcher.launch(perms) }
        }
    }
}
