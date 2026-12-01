package com.sudosoc.sudoplay.backup

import android.content.Context
import com.sudosoc.sudoplay.data.IntSetting
import com.sudosoc.sudoplay.data.BoolSetting
import com.sudosoc.sudoplay.data.StringSetting
import java.util.UUID

/** Backup choices. Kept apart from the app's settings, so restoring a backup never changes them. */
class BackupConfig(ctx: Context) {
    private val prefs = ctx.applicationContext.getSharedPreferences("backup", Context.MODE_PRIVATE)

    /** "" = not set up, "drive", "folder" */
    val where = StringSetting(prefs, "where", "")
    val folder = StringSetting(prefs, "folder", "")
    val account = StringSetting(prefs, "account", "")
    /** which songs go in: 0 none, 1 the ones SUDOPLAY downloaded, 2 all */
    val songs = IntSetting(prefs, "songs", 2)
    val voice = BoolSetting(prefs, "voice", true)
    val settingsPart = BoolSetting(prefs, "inc_settings", true)
    val libraryPart = BoolSetting(prefs, "inc_library", true)
    val pictures = BoolSetting(prefs, "inc_pictures", true)
    val lyrics = BoolSetting(prefs, "inc_lyrics", true)
    val nothingChosen get() = songs.value == 0 && !voice.value && !settingsPart.value && !libraryPart.value && !pictures.value && !lyrics.value
    /** days between automatic backups; 0 = only when asked */
    val every = IntSetting(prefs, "every", 7)
    val wifiOnly = BoolSetting(prefs, "wifi_only", true)

    val device: String get() = prefs.getString("device", null) ?: UUID.randomUUID().toString().also { prefs.edit().putString("device", it).apply() }
    /** the phone whose backup was restored here */
    var restoredFrom: String?
        get() = prefs.getString("restored_from", null)
        set(v) { prefs.edit().putString("restored_from", v).apply() }
    var lastTime: Long
        get() = prefs.getLong("last", 0)
        set(v) { prefs.edit().putLong("last", v).apply() }
    var lastReport: Report?
        get() = prefs.getString("report", null)?.split(',')?.mapNotNull { it.toLongOrNull() }?.takeIf { it.size == 7 }
            ?.let { Report(it[0].toInt(), it[1], it[2].toInt(), it[3].toInt(), it[4].toInt(), it[5].toInt(), it[6]) }
        set(r) { prefs.edit().putString("report", r?.let { "${it.uploaded},${it.uploadedBytes},${it.unchanged},${it.removed},${it.skipped},${it.total},${it.totalBytes}" }).apply() }
    var lastError: String
        get() = prefs.getString("error", "").orEmpty()
        set(v) { prefs.edit().putString("error", v).apply() }
    var question: Question?
        get() = prefs.getString("question", null)?.split('\u0001')?.takeIf { it.size == 4 }
            ?.let { Question(it[0].ifEmpty { null }, it[1] == "1", it[2].toIntOrNull() ?: 0, it[3].toIntOrNull() ?: 0) }
        set(q) { prefs.edit().putString("question", q?.let { listOf(it.otherDevice.orEmpty(), if (it.damaged) "1" else "0", it.missing.toString(), it.before.toString()).joinToString("\u0001") }).apply() }

    /** What was backed up belongs to the old place; after choosing another one, start its history afresh. */
    fun forgetHistory() { lastTime = 0; lastReport = null; lastError = ""; question = null }
}
