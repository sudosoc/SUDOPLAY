package com.sudosoc.sudoplay

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.lifecycle.viewModelScope
import com.sudosoc.sudoplay.data.Updates
import com.sudosoc.sudoplay.ui.APP_VERSION
import com.sudosoc.sudoplay.ui.Tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Where the new version is on its way in. */
sealed class UpdateStage {
    data object Offer : UpdateStage()
    class Downloading(val fraction: Float) : UpdateStage()
    class Ready(val file: File) : UpdateStage()
    class Failed(val why: String) : UpdateStage()
}

private const val CHECK_EVERY = 6 * 60 * 60 * 1000L
private const val REMIND_AFTER = 24 * 60 * 60 * 1000L

/** [asked] = the user pressed "Check now": answer even when there is nothing new, and ignore "Later" and "Skip". */
fun PlayerViewModel.checkForUpdate(asked: Boolean = false) {
    val now = System.currentTimeMillis()
    if (!asked && (!settings.updateCheck.value || offline || now - prefs.getLong("update_at", 0) in 0 until CHECK_EVERY)) return
    if (!asked) prefs.edit().putLong("update_at", now).apply()
    viewModelScope.launch {
        val result = withContext(Dispatchers.IO) { runCatching { Updates.latest() } }
        // a failed look does not count: try again the next time the app is opened
        if (result.isFailure && !asked) prefs.edit().remove("update_at").apply()
        val newer = result.getOrNull()?.takeIf { Updates.isNewer(it.version, APP_VERSION) }
        if (newer != null && (asked || wantsToHear(newer.version))) {
            if (update?.version != newer.version) updateStage = UpdateStage.Offer
            update = newer
        } else if (asked) Toast.makeText(ctx, Tr.t(if (result.isFailure) "Could not check right now" else "You have the latest version"), Toast.LENGTH_SHORT).show()
    }
}

/** Not skipped, and not put off until later. */
internal fun PlayerViewModel.wantsToHear(version: String, now: Long = System.currentTimeMillis()): Boolean =
    prefs.getString("update_dismissed", null) != version &&
        !(prefs.getString("update_later", null) == version && now < prefs.getLong("update_later_until", 0))

private fun PlayerViewModel.closeUpdate() { updateJob?.cancel(); updateJob = null; update = null; updateStage = UpdateStage.Offer }

fun PlayerViewModel.remindUpdateLater() {
    update?.let { prefs.edit().putString("update_later", it.version).putLong("update_later_until", System.currentTimeMillis() + REMIND_AFTER).apply() }
    closeUpdate()
}

fun PlayerViewModel.skipUpdate() {
    update?.let { prefs.edit().putString("update_dismissed", it.version).apply() }
    closeUpdate()
}

fun PlayerViewModel.downloadUpdate() {
    val release = update ?: return
    if (updateJob?.isActive == true) return
    updateStage = UpdateStage.Downloading(0f)
    updateJob = viewModelScope.launch {
        val outcome = withContext(Dispatchers.IO) {
            runCatching {
                val file = Updates.download(ctx, release, { isActive }) { updateStage = UpdateStage.Downloading(it) }
                Updates.refuse(ctx, file)?.let { why -> file.delete(); UpdateStage.Failed(why) } ?: UpdateStage.Ready(file)
            }.getOrElse { UpdateStage.Failed("Download failed. Check the connection and try again") }
        }
        updateStage = outcome
        if (outcome is UpdateStage.Ready) installUpdate()
    }
}

/** Opens Android's own installer. The first time, Android wants "install unknown apps" switched on for SUDOPLAY. */
fun PlayerViewModel.installUpdate() {
    val file = (updateStage as? UpdateStage.Ready)?.file ?: return
    if (!file.exists()) { updateStage = UpdateStage.Offer; return }
    runCatching {
        if (Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()) {
            Toast.makeText(ctx, Tr.t("Allow SUDOPLAY to install updates, then come back and press Install"), Toast.LENGTH_LONG).show()
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } else {
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.updates", file)
            ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }.onFailure { updateStage = UpdateStage.Failed("Could not open the installer") }
}
