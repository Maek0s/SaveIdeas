package com.maek0s.saveideas.supabase

import com.maek0s.saveideas.application.sync.SignInFailed
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** One value of the characters that need no encoding in an address; the codes of Supabase are shorter. */
private val CODE = Regex("[A-Za-z0-9._~-]{1,512}")

/** What the browser brings back after asking for access. */
sealed interface AuthAnswer {
    /** Not a data class, whose toString would show the code. */
    class Code(val value: String) : AuthAnswer

    data object Refused : AuthAnswer
}

/** Reads the [query] of the address the browser came back to; null when it is not a clear answer. */
fun authAnswerIn(query: String): AuthAnswer? {
    val parameters = query.split('&').groupBy({ it.substringBefore('=') }, { it.substringAfter('=', "") })
    val codes = parameters["code"].orEmpty()
    val errors = parameters["error"].orEmpty()
    return when {
        codes.isEmpty() && errors.any(String::isNotEmpty) -> AuthAnswer.Refused
        errors.isEmpty() && codes.size == 1 && CODE.matches(codes.single()) -> AuthAnswer.Code(codes.single())
        else -> null
    }
}

/**
 * The code that arrives in the next [limitMillis]; throws [SignInFailed] when there is none. Afterwards no answer is
 * accepted, and one accepted at the last moment is returned even to a cancelled caller: nobody else will have it.
 */
suspend fun CompletableDeferred<AuthAnswer>.awaitCode(limitMillis: Long): String {
    var cancelled: CancellationException? = null
    try {
        withTimeoutOrNull(limitMillis) { join() }
    } catch (error: CancellationException) {
        cancelled = error
    }
    val unanswered = completeExceptionally(SignInFailed("El acceso ha caducado. Vuelve a intentarlo."))
    if (unanswered && cancelled != null) throw cancelled
    // Already complete, so this does not suspend.
    return when (val answer = await()) {
        is AuthAnswer.Code -> answer.value
        AuthAnswer.Refused -> throw SignInFailed("Google no ha autorizado el acceso.")
    }
}
