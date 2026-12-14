package com.offline.reminder.backup

import android.accounts.Account
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.identity.RevokeAccessRequest
import com.google.android.gms.common.api.Scope

object GoogleDriveAuthorization {
    const val DRIVE_SCOPE = "https://www.googleapis.com/auth/drive.appdata"
    const val EMAIL_SCOPE = "https://www.googleapis.com/auth/userinfo.email"
    private const val OPENID_SCOPE = "openid"

    private val scopes = listOf(Scope(DRIVE_SCOPE), Scope(EMAIL_SCOPE), Scope(OPENID_SCOPE))

    fun authorize(
        activity: Activity,
        launcher: ActivityResultLauncher<IntentSenderRequest>,
        onToken: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(scopes)
            .build()
        Identity.getAuthorizationClient(activity)
            .authorize(request)
            .addOnSuccessListener { result -> handleResult(result, launcher, onToken, onError) }
            .addOnFailureListener { failure ->
                onError(failure.message ?: "Google account authorization failed.")
            }
    }

    fun completeAuthorization(
        context: Context,
        intent: Intent?,
        onToken: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        try {
            val result = Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(intent)
            val token = result.accessToken
            if (token.isNullOrBlank()) onError("Google did not return an access token.")
            else onToken(token)
        } catch (failure: Exception) {
            onError(failure.message ?: "Google account authorization was not completed.")
        }
    }

    fun revoke(context: Context, email: String, onComplete: (Result<Unit>) -> Unit) {
        val request = RevokeAccessRequest.builder()
            .setAccount(Account(email, "com.google"))
            .setScopes(scopes)
            .build()
        Identity.getAuthorizationClient(context)
            .revokeAccess(request)
            .addOnSuccessListener { onComplete(Result.success(Unit)) }
            .addOnFailureListener { failure ->
                onComplete(Result.failure(failure))
            }
    }

    private fun handleResult(
        result: AuthorizationResult,
        launcher: ActivityResultLauncher<IntentSenderRequest>,
        onToken: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        if (result.hasResolution()) {
            val pendingIntent = result.pendingIntent
            if (pendingIntent == null) {
                onError("Google requires authorization but did not provide an account-selection flow.")
            } else {
                try {
                    launcher.launch(IntentSenderRequest.Builder(pendingIntent.intentSender).build())
                } catch (failure: Exception) {
                    onError(failure.message ?: "Could not open Google account authorization.")
                }
            }
        } else {
            val token = result.accessToken
            if (token.isNullOrBlank()) onError("Google did not return an access token.")
            else onToken(token)
        }
    }
}

fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
