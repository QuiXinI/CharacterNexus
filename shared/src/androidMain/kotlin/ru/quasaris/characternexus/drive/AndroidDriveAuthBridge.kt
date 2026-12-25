package ru.quasaris.characternexus.drive

import android.app.Activity
import android.app.PendingIntent
import androidx.activity.result.ActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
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
            pendingContinuation?.resumeWithException(IllegalStateException("Окно приложения закрыто во время входа"))
            pendingContinuation = null
        }
    }

    fun currentActivity(): Activity? = activityRef?.get()

    suspend fun launchResolution(pendingIntent: PendingIntent): AuthorizationResult {
        return suspendCancellableCoroutine { continuation ->
            pendingContinuation?.let { old ->
                old.resumeWithException(IllegalStateException("Начат новый запрос авторизации"))
            }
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
            continuation.resumeWithException(IllegalStateException("Окно приложения недоступно после возврата из Google"))
            return
        }
        val data = result.data
        if (data == null) {
            continuation.resumeWithException(
                IllegalStateException("Google не вернул данные авторизации (resultCode=${result.resultCode}). Попробуйте ещё раз.")
            )
            return
        }
        try {
            val authResult = Identity.getAuthorizationClient(activity).getAuthorizationResultFromIntent(data)
            continuation.resume(authResult)
        } catch (t: Throwable) {
            continuation.resumeWithException(IllegalStateException(describeAndroidAuthError(t), t))
        }
    }
}

internal fun describeAndroidAuthError(t: Throwable): String {
    if (t is ApiException) {
        val hint = when (t.statusCode) {
            10 -> "Приложение не авторизовано в Google Cloud: проверьте имя пакета и отпечаток SHA-1 сертификата Android OAuth-клиента (ошибка 10)."
            7 -> "Нет сети при обращении к Google (код 7)."
            8 -> "Внутренняя ошибка Google Play services (код 8). Повторите попытку."
            16 -> "Операция отменена системой или приложением (код 16)."
            12501 -> "Выбор аккаунта отменён пользователем (код 12501)."
            12500 -> "Ошибка входа Google (код 12500). Проверьте аккаунт и версию Google Play services."
            12502 -> "Доступ к запрошенному ресурсу не предоставлен Google (код 12502)."
            else -> "Ошибка авторизации Google (код ${t.statusCode})."
        }
        return "$hint ${t.message.orEmpty()}".trim()
    }
    return t.message?.takeIf { it.isNotBlank() } ?: "Не удалось выполнить вход в Google: ${t.javaClass.simpleName}"
}
