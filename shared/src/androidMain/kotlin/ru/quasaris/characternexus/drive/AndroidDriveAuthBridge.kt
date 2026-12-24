package ru.quasaris.characternexus.drive

import android.app.Activity
import android.app.PendingIntent
import androidx.activity.result.ActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import kotlinx.coroutines.suspendCancellableCoroutine
import java.lang.ref.WeakReference
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object AndroidDriveAuthBridge {
    private var activityRef: WeakReference<Activity>? = null
    private var launcher: ActivityResultLauncher<IntentSenderRequest>? = null
    private var pendingContinuation: Continuation<AuthorizationResult>? = null

    fun attach(activity: Activity, resultLauncher: ActivityResultLauncher<IntentSenderRequest>) {
        activityRef = WeakReference(activity)
        launcher = resultLauncher
    }

    fun detach(activity: Activity) {
        if (activityRef?.get() === activity) {
            activityRef = null
            launcher = null
            pendingContinuation?.resumeWithException(IllegalStateException("Activity закрыта во время входа"))
            pendingContinuation = null
        }
    }

    fun currentActivity(): Activity? = activityRef?.get()

    suspend fun launchResolution(pendingIntent: PendingIntent): AuthorizationResult {
        return suspendCancellableCoroutine { continuation ->
            pendingContinuation = continuation
            continuation.invokeOnCancellation { pendingContinuation = null }
            try {
                val currentLauncher = launcher ?: throw IllegalStateException("Окно активности не готово")
                currentLauncher.launch(IntentSenderRequest.Builder(pendingIntent.intentSender).build())
            } catch (t: Throwable) {
                pendingContinuation = null
                continuation.resumeWithException(t)
            }
        }
    }

    fun handleActivityResult(result: ActivityResult) {
        val continuation = pendingContinuation ?: return
        pendingContinuation = null
        val activity = currentActivity()
        if (activity == null) {
            continuation.resumeWithException(IllegalStateException("Окно активности недоступно"))
            return
        }
        try {
            val data = result.data
            if (data == null || result.resultCode != Activity.RESULT_OK) {
                continuation.resumeWithException(IllegalStateException("Авторизация отменена пользователем"))
                return
            }
            val authResult = Identity.getAuthorizationClient(activity).getAuthorizationResultFromIntent(data)
            continuation.resume(authResult)
        } catch (t: Throwable) {
            continuation.resumeWithException(t)
        }
    }
}
