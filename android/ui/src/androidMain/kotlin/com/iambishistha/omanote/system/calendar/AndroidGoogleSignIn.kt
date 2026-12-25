package com.iambishistha.omanote.system.calendar

import android.accounts.Account
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import com.iambishistha.omanote.data.calendar.CalendarTrouble
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Google's permission sheet, through Play services, which keeps the sign-in and renews it. Google knows
 * the app by its package and signing key, so no id is in the code. [address]: the connected account.
 */
class AndroidGoogleSignIn(private val context: Context, private val address: suspend () -> String?) : CalendarSignIn {
    override val available = true

    /** Shows Google's sheet; set by the activity while it's there, which hands its result to [answered]. */
    var show: ((IntentSender) -> Unit)? = null
    private var waiting: CompletableDeferred<Intent?>? = null
    private var last: String? = null

    fun answered(result: Intent?) { waiting?.complete(result) }

    private val client get() = Identity.getAuthorizationClient(context)

    override suspend fun signIn(): SignInResult {
        val show = show ?: return SignInResult.FAILED
        // Always asks which account: after disconnecting, someone may want another.
        val request = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(CALENDAR_SCOPE))).setPrompt(AuthorizationRequest.Prompt.SELECT_ACCOUNT).build()
        return try {
            var result = client.authorize(request).await()
            if (result.hasResolution()) {
                val answer = CompletableDeferred<Intent?>().also { waiting = it }
                show(result.pendingIntent!!.intentSender)
                result = client.getAuthorizationResultFromIntent(answer.await() ?: return SignInResult.CANCELLED)
            }
            last = result.accessToken
            if (allowed(result)) SignInResult.DONE else SignInResult.NOT_ALLOWED
        } catch (e: ApiException) {
            if (e.statusCode == CommonStatusCodes.CANCELED) SignInResult.CANCELLED else SignInResult.FAILED
        } finally { waiting = null }
    }

    private fun allowed(result: AuthorizationResult) = result.accessToken != null && CALENDAR_SCOPE in result.grantedScopes

    override suspend fun token(renew: Boolean): String {
        val stale = last
        try {
            if (renew && stale != null) client.clearToken(ClearTokenRequest.builder().setToken(stale).build()).await()
            val account = address()
            // Straight after signing in, before the account is known: the token just given.
            if (account == null && !renew && stale != null) return stale
            val request = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(CALENDAR_SCOPE))).apply { account?.let { setAccount(Account(it, "com.google")) } }.build()
            val result = client.authorize(request).await()
            if (result.hasResolution() || !allowed(result)) throw CalendarTrouble.SignInNeeded()
            return result.accessToken!!.also { last = it }
        } catch (e: ApiException) {
            // No network, or Play services is busy or updating: it's worth trying again later.
            throw if (e.statusCode == CommonStatusCodes.SIGN_IN_REQUIRED || e.statusCode == CommonStatusCodes.INVALID_ACCOUNT) CalendarTrouble.SignInNeeded() else CalendarTrouble.Offline()
        }
    }

    /** Only here: taking the permission back at Google would sign out the person's other devices too. */
    override suspend fun forget() {
        val token = last ?: return
        last = null
        runCatching { client.clearToken(ClearTokenRequest.builder().setToken(token).build()).await() }
    }
}

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnCompleteListener { t ->
        if (t.isCanceled) cont.cancel() else t.exception?.let { cont.resumeWithException(it) } ?: cont.resume(t.result)
    }
}
