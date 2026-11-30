package com.sudosoc.sudoplay.backup

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Google's permission screen for the app's own Drive folder. No password or secret is kept in the app: Google
 * recognises it by its package name and signing key, registered once in a Google Cloud project.
 */
object DriveAuth {
    private const val SCOPE = "https://www.googleapis.com/auth/drive.appdata"

    fun available(ctx: Context): Boolean = runCatching { GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(ctx) == ConnectionResult.SUCCESS }.getOrDefault(false)

    private fun request() = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(SCOPE))).build()

    /** The user has to see Google's screen: from the settings page this opens it, in the background it cannot. */
    class NeedsUser(val screen: PendingIntent) : IOException("Open SUDOPLAY and connect Google Drive again")

    /** A current access token, without showing anything. Call off the main thread. */
    fun token(ctx: Context, previous: String? = null): String {
        val client = Identity.getAuthorizationClient(ctx.applicationContext)
        try {
            if (previous != null) runCatching { Tasks.await(client.clearToken(ClearTokenRequest.builder().setToken(previous).build()), 30, TimeUnit.SECONDS) }
            val result: AuthorizationResult = Tasks.await(client.authorize(request()), 60, TimeUnit.SECONDS)
            if (result.hasResolution()) throw NeedsUser(result.pendingIntent!!)
            return result.accessToken ?: throw IOException("Google gave no permission")
        } catch (e: IOException) { throw e } catch (e: Exception) { throw IOException(explain(e), e) }
    }

    /** For the answer of Google's screen. */
    fun accept(ctx: Context, data: Intent?): String =
        Identity.getAuthorizationClient(ctx.applicationContext).getAuthorizationResultFromIntent(data).accessToken ?: throw IOException("Google gave no permission")

    fun explain(e: Throwable): String {
        val api = generateSequence(e) { it.cause }.filterIsInstance<ApiException>().firstOrNull()
        return when (api?.statusCode) {
            // developer error: the package name / signing key pair is not registered (see the README)
            10 -> "Google Drive is not switched on for this version of the app yet"
            7 -> "No internet connection"
            16, 12501 -> "Sign-in was cancelled"
            null -> e.message ?: "Google sign-in failed"
            else -> "Google sign-in failed (${api.statusCode})"
        }
    }
}
