package com.sudosoc.sudoplay.data

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.TelephonyManager

/**
 * Setting a tone. For one particular SIM there is a public Android call only from Android 17 (API 37);
 * on older phones that choice lives in the phone's own sound settings, so we open them.
 */
object Ringtones {
    enum class Type(val value: Int) { Ringtone(RingtoneManager.TYPE_RINGTONE), Notification(RingtoneManager.TYPE_NOTIFICATION), Alarm(RingtoneManager.TYPE_ALARM) }

    class Line(val label: String, val handle: PhoneAccountHandle)

    const val PER_SIM_API = 37

    fun simSlots(ctx: Context): Int {
        val tm = ctx.getSystemService(TelephonyManager::class.java) ?: return 0
        if (!ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) return 0
        @Suppress("DEPRECATION")
        return runCatching { if (Build.VERSION.SDK_INT >= 30) tm.activeModemCount else tm.phoneCount }.getOrDefault(1)
    }

    fun canWrite(ctx: Context) = Settings.System.canWrite(ctx)

    fun writeSettingsIntent(ctx: Context) = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + ctx.packageName))

    fun soundSettingsIntent() = Intent(Settings.ACTION_SOUND_SETTINGS)

    fun setDefault(ctx: Context, type: Type, uri: Uri): Boolean =
        runCatching { RingtoneManager.setActualDefaultRingtoneUri(ctx, type.value, uri) }.isSuccess

    /** The SIM lines Android knows about; needs the phone permission, empty without it. */
    @SuppressLint("MissingPermission")
    fun lines(ctx: Context): List<Line> = runCatching {
        val tm = ctx.getSystemService(TelecomManager::class.java)!!
        tm.callCapablePhoneAccounts.mapIndexed { i, h ->
            val name = runCatching { tm.getPhoneAccount(h)?.label?.toString() }.getOrNull()
            Line("SIM ${i + 1}" + (name?.takeIf { it.isNotBlank() }?.let { " • $it" } ?: ""), h)
        }
    }.getOrDefault(emptyList())

    /** Android 17+: the ringtone of one line. The method is looked up by name because the app is built against an older SDK. */
    fun setForLine(ctx: Context, uri: Uri, line: Line): Boolean {
        if (Build.VERSION.SDK_INT < PER_SIM_API) return false
        return runCatching {
            RingtoneManager::class.java.getMethod("setRingtoneUri", Context::class.java, Uri::class.java, PhoneAccountHandle::class.java)
                .invoke(null, ctx, uri, line.handle)
        }.isSuccess
    }
}
