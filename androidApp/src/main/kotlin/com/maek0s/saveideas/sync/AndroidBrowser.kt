package com.maek0s.saveideas.sync

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.maek0s.saveideas.application.runUnattended
import com.maek0s.saveideas.application.sync.SignInFailed
import com.maek0s.saveideas.supabase.AuthAnswer
import com.maek0s.saveideas.supabase.GoogleBrowser
import com.maek0s.saveideas.supabase.authAnswerIn
import com.maek0s.saveideas.supabase.awaitCode
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private const val SIGN_IN_LIMIT = 10 * 60_000L
private const val CALLBACK = "saveideas://auth-callback"

/** The only form of the link that is read; the part after # is never used. */
private val CALLBACK_LINK = Regex("""^${Regex.escape(CALLBACK)}/?\?([^#]*)(#.*)?$""")

/** Opens the browser with [open], which comes back through [AuthCallback]. */
internal class AndroidBrowser(private val open: (address: String) -> Unit) : GoogleBrowser {
    private val waiting = AtomicReference<CompletableDeferred<AuthAnswer>?>()

    /** Cancels an earlier call that still waits: whoever begins again has abandoned it. */
    override suspend fun authorize(address: (redirectTo: String) -> String): String {
        val answer = CompletableDeferred<AuthAnswer>()
        waiting.getAndSet(answer)?.cancel()
        try {
            open(address(CALLBACK))
            return answer.awaitCode(SIGN_IN_LIMIT)
        } finally {
            waiting.compareAndSet(answer, null)
        }
    }

    /** False when nobody waits for [answer]. */
    fun receive(answer: AuthAnswer): Boolean = waiting.getAndSet(null)?.complete(answer) == true
}

/** Takes the link to the sign-in that waits for it or, when the system cut it off, to [finishSignIn]. */
internal class AuthCallback(
    private val browser: AndroidBrowser,
    /** Must outlive the screens. */
    private val scope: CoroutineScope,
    private val finishSignIn: suspend (code: String) -> Unit,
) {
    /** Any app can send a [link]: false, doing nothing, when it is not an answer to a sign-in. */
    fun receive(link: String?): Boolean {
        val query = CALLBACK_LINK.matchEntire(link.orEmpty())?.groupValues?.get(1) ?: return false
        val answer = authAnswerIn(query) ?: return false
        if (!browser.receive(answer) && answer is AuthAnswer.Code) {
            scope.launch { runUnattended { finishSignIn(answer.value) } }
        }
        return true
    }
}

/** Throws [SignInFailed] when no app can show [address]. */
internal fun Context.openBrowser(address: String) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(address))
        .addCategory(Intent.CATEGORY_BROWSABLE)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        throw SignInFailed("No hay ningún navegador para entrar con Google.")
    }
}
