package com.sudosoc.sudoplay

import com.sudosoc.sudoplay.PlayerViewModel.*
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.database.ContentObserver
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.os.bundleOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import com.sudosoc.sudoplay.data.AppSettings
import com.sudosoc.sudoplay.data.CoverStore
import com.sudosoc.sudoplay.data.EqPresets
import com.sudosoc.sudoplay.data.FxScene
import com.sudosoc.sudoplay.data.FxScenes
import com.sudosoc.sudoplay.data.FxSection
import com.sudosoc.sudoplay.data.FxSections
import com.sudosoc.sudoplay.data.FxState
import com.sudosoc.sudoplay.data.Haptics
import com.sudosoc.sudoplay.data.Lyrics
import com.sudosoc.sudoplay.data.LyricsFetcher
import com.sudosoc.sudoplay.data.LyricsLoader
import com.sudosoc.sudoplay.data.MusicRepository
import com.sudosoc.sudoplay.data.PlaylistStore
import com.sudosoc.sudoplay.data.Smart
import com.sudosoc.sudoplay.data.Song
import com.sudosoc.sudoplay.playback.Analyzer
import com.sudosoc.sudoplay.playback.FxBus
import com.sudosoc.sudoplay.playback.PlaybackService
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import com.sudosoc.sudoplay.data.OnlineRef
import com.sudosoc.sudoplay.data.SavedQueueItem
import com.sudosoc.sudoplay.playback.QueueItems
import com.sudosoc.sudoplay.playback.QueueStore
import kotlinx.coroutines.withContext
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.random.Random

// The sound studio and playback options. (Part of [PlayerViewModel].)
internal fun PlayerViewModel.currentOutput(): Pair<String, String> {
    val devs = audioMgr.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
    val order = listOf(
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, 26 /* BLE headset */, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE,
    )
    for (t in order) devs.firstOrNull { it.type == t }?.let { d ->
        val name = d.productName?.toString()?.takeIf { it.isNotBlank() } ?: when (t) { AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth"; AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> "USB audio"; else -> "Headphones" }
        return "${t}_$name" to name
    }
    return "speaker" to "Phone speaker"
}

internal fun PlayerViewModel.routeChanged(added: Boolean) {
    val (key, name) = currentOutput()
    if (key == outputKey) return
    outputKey = key; outputName = name
    if (settings.deviceEq.value) prefs.getString("dfx_$key", null)?.let { fx = FxState.fromJson(it); sendFx(); prefs.edit().putString("fx", fx.toJson()).apply() }
    val c = controller
    if (added && key != "speaker" && settings.resumeOnConnect.value && c != null && !c.isPlaying && c.mediaItemCount > 0) c.play()
}

fun PlayerViewModel.abCycle() {
    when {
        abA == null -> abA = position
        abB == null -> if (position > (abA ?: 0L) + 500) abB = position else abA = null
        else -> { abA = null; abB = null }
    }
    haptics.click()
}

internal fun PlayerViewModel.updateShake() {
    val want = settings.shake.value && isPlaying
    if (want == shakeOn) return
    shakeOn = want
    if (want) sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sensors.registerListener(shakeListener, it, SensorManager.SENSOR_DELAY_UI) }
    else sensors.unregisterListener(shakeListener)
}

// ---- sound engine ----
internal fun PlayerViewModel.loadEqInfo() {
    val c = controller ?: return
    val f = c.sendCustomCommand(SessionCommand(PlaybackService.CMD_EQ_INFO, Bundle.EMPTY), Bundle.EMPTY)
    f.addListener({
        runCatching { f.get().extras }.getOrNull()?.let { b ->
            eqBands = b.getInt(PlaybackService.KEY_BANDS)
            if (eqBands > 0) {
                eqMin = b.getInt(PlaybackService.KEY_MINLVL)
                eqMax = b.getInt(PlaybackService.KEY_MAXLVL)
                eqFreqs = b.getIntArray(PlaybackService.KEY_FREQS)?.toList() ?: emptyList()
                if (fx.levels.size != eqBands) fx = fx.copy(levels = List(eqBands) { 0 })
            }
            sendFx()
        }
    }, MoreExecutors.directExecutor())
}

internal fun PlayerViewModel.sendFx() {
    controller?.sendCustomCommand(
        SessionCommand(PlaybackService.CMD_EQ_SET, Bundle.EMPTY),
        bundleOf(PlaybackService.KEY_FX to fx.toJson()),
    )
}

/** Update the sound settings live. Pass save = false while dragging and call [fxSave] when the finger lifts. */
fun PlayerViewModel.fxEdit(save: Boolean = true, f: (FxState) -> FxState) {
    fx = f(fx)
    sendFx()
    if (save) fxSave()
}

fun PlayerViewModel.fxSave() {
    prefs.edit().putString("fx", fx.toJson()).apply()
    if (settings.deviceEq.value) prefs.edit().putString("dfx_$outputKey", fx.toJson()).apply()
}

fun PlayerViewModel.toggleFx() { fxEdit { it.copy(enabled = !it.enabled) }; haptics.click() }

fun PlayerViewModel.setEqLevel(i: Int, v: Int) = fxEdit(save = false) { st ->
    st.copy(devOn = true, levels = st.levels.toMutableList().also { if (i in it.indices) it[i] = v }, preset = "")
}

fun PlayerViewModel.applyCurve(name: String) {
    if (eqBands == 0) return
    fxEdit { it.copy(enabled = true, devOn = true, levels = EqPresets.levels(name, eqBands, eqMax), preset = name) }
}

fun PlayerViewModel.applyScene(scene: FxScene) = fxEdit { FxScenes.apply(scene, eqBands.coerceAtLeast(5), eqMax) }

fun PlayerViewModel.applyUserScene(name: String, st: FxState) = fxEdit {
    st.copy(enabled = true, levels = if (st.levels.size == eqBands) st.levels else it.levels, preset = name)
}

fun PlayerViewModel.resetFx() = fxEdit { FxState(enabled = it.enabled, levels = List(eqBands) { 0 }) }

fun PlayerViewModel.saveScene(name: String) {
    val n = name.trim().ifEmpty { return }
    userScenes = userScenes.filter { it.first != n } + (n to fx.copy(preset = n))
    FxScenes.saveUser(prefs, userScenes)
}

fun PlayerViewModel.applySection(section: FxSection, from: FxState) = fxEdit { section.take(from, it) }

fun PlayerViewModel.toggleSection(section: FxSection, on: Boolean) = fxEdit { section.switch(it, on) }

/** Saves the section's current values under [name]; an existing preset with that name is overwritten. */
fun PlayerViewModel.saveSectionPreset(section: FxSection, name: String) {
    val n = name.trim().ifEmpty { return }
    val list = sectionPresets[section].orEmpty().filter { it.first != n } + (n to fx)
    sectionPresets = sectionPresets + (section to list)
    FxSections.saveUser(prefs, section, list)
}

fun PlayerViewModel.deleteSectionPreset(section: FxSection, name: String) {
    val list = sectionPresets[section].orEmpty().filter { it.first != name }
    sectionPresets = sectionPresets + (section to list)
    FxSections.saveUser(prefs, section, list)
}

fun PlayerViewModel.deleteScene(name: String) {
    userScenes = userScenes.filter { it.first != name }
    FxScenes.saveUser(prefs, userScenes)
}

/** Extend a running sleep timer by [extra] minutes. */
fun PlayerViewModel.extendSleep(extra: Int) {
    val remainMin = ((sleepEndsAt - System.currentTimeMillis()).coerceAtLeast(0) + 59_999) / 60_000
    setSleep((remainMin + extra).toInt())
}

/** minutes > 0: pause after that long; 0: cancel; -1: pause when the current song ends. */
fun PlayerViewModel.setSleep(minutes: Int) {
    val c = controller ?: return
    c.sendCustomCommand(
        SessionCommand(PlaybackService.CMD_SLEEP, Bundle.EMPTY),
        bundleOf(PlaybackService.KEY_MIN to minutes, PlaybackService.KEY_FADE to settings.sleepFade.value),
    )
    sleepEndsAt = if (minutes > 0) System.currentTimeMillis() + minutes * 60_000L else 0L
    sleepEndOfSong = minutes < 0
    sleepSongId = current?.id ?: -1L
    if (minutes > 0) settings.lastSleepMin.set(minutes)
}

fun PlayerViewModel.applyMisc() {
    controller?.sendCustomCommand(
        SessionCommand(PlaybackService.CMD_MISC, Bundle.EMPTY),
        bundleOf(
            PlaybackService.KEY_SKIP to settings.skipSilence.value,
            PlaybackService.KEY_XFADE to settings.crossfade.value,
            PlaybackService.KEY_RG to settings.replayGain.value,
        ),
    )
}

fun PlayerViewModel.changePitch(semi: Int) {
    settings.pitchSemi.set(semi)
    val c = controller ?: return
    c.playbackParameters = PlaybackParameters(c.playbackParameters.speed, 2.0.pow(semi / 12.0).toFloat())
}

fun PlayerViewModel.changeSpeedTo(s: Float) {
    controller?.setPlaybackSpeed(s)
    if (s != 1f) settings.lastSpeedPct.set((s * 100).toInt())
}
