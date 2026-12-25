package com.maek0s.saveideas.supabase

import com.maek0s.saveideas.application.sync.SessionExpired
import com.maek0s.saveideas.application.sync.SignInFailed
import com.maek0s.saveideas.application.sync.SyncAccount
import com.maek0s.saveideas.application.sync.SyncUser
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URLEncoder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put

/** A real answer takes a few thousand bytes. */
private const val ANSWER_LIMIT = 65_536L

/** A token that expires sooner is renewed before using it. */
private const val RENEWAL_MARGIN = 60_000L
private const val SIGN_IN_LIMIT = 10 * 60_000L

private val TOKEN = Regex("[!-~]+")

/** Text encrypted by the platform. [read] returns null when there is none or it cannot be decrypted. */
interface SessionVault {
    suspend fun read(): String?
    suspend fun write(text: String)
    suspend fun clear()
}

/**
 * Opens an address in the browser and returns the code that comes back to the `redirectTo` given to it, or throws
 * [SignInFailed]. When the code may arrive after the system closed the app, [SupabaseSession.finishSignIn] takes
 * it instead.
 */
fun interface GoogleBrowser {
    suspend fun authorize(address: (redirectTo: String) -> String): String
}

// The classes with secrets are not data classes, whose toString would show them.

@Serializable
internal class SessionTokens(val access: String, val refresh: String, val expiresAt: Long)

/** The time between entering with an account and leaving it, whatever tokens it has meanwhile. */
internal class SignedIn(val user: SyncUser, @Volatile var tokens: SessionTokens) {
    var renewal: Deferred<SessionTokens>? = null
}

@Serializable
internal class PendingSignIn(val verifier: String, val startedAt: Long) {
    /** The code arrived; another one does not count. */
    @Transient
    var codeReceived = false

    /** The [SupabaseSession.signIn] of this process that waits for the browser; null after a restart. */
    @Transient
    var caller: Job? = null
}

@Serializable
private class VaultContents(
    val userId: String? = null,
    val email: String = "",
    val tokens: SessionTokens? = null,
    val pending: PendingSignIn? = null,
)

/** The Google account in Supabase. [user] stays when its session expires: only [signOut] removes it. */
class SupabaseSession internal constructor(
    private val http: SupabaseHttp,
    private val vault: SessionVault,
    private val browser: GoogleBrowser,
    private val now: () -> Long,
) : SyncAccount {
    constructor(
        configuration: SupabaseConfiguration,
        vault: SessionVault,
        browser: GoogleBrowser,
        now: () -> Long,
    ) : this(SupabaseHttp(configuration), vault, browser, now)

    /** Held to change what follows and the vault, never while the browser or the server answer. */
    private val lock = Mutex()
    private var loaded = false

    @Volatile
    private var current: SignedIn? = null
    private var pending: PendingSignIn? = null

    private val currentUser = MutableStateFlow<SyncUser?>(null)
    override val user: StateFlow<SyncUser?> = currentUser.asStateFlow()

    /**
     * For what outlives whoever asked: an abandoned renewal would lose the only refresh token that is still valid,
     * and signing out does not wait for the server.
     */
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Reads the stored session; until then nobody is signed in. */
    suspend fun load() = change { }

    // Entering

    /**
     * Leaves the earlier session as it was unless it ends well. If it is cancelled while it waits for the browser,
     * [finishSignIn] still can end it; once it has the code, it ends even if it is cancelled.
     */
    override suspend fun signIn() {
        val signIn = PendingSignIn(newVerifier(), now())
        signIn.caller = currentCoroutineContext()[Job]
        change {
            pending = signIn
            store()
        }
        val code = try {
            browser.authorize { redirectTo -> addressFor(redirectTo, signIn.verifier) }
        } catch (error: Exception) {
            currentCoroutineContext().ensureActive()
            change {
                if (pending === signIn) {
                    pending = null
                    store()
                }
            }
            throw error
        }
        // A code works only once: leaving now would lose the sign-in.
        withContext(NonCancellable) {
            if (receiveCode(signIn) == null) throw IOException("The sign-in is no longer valid")
            enter(signIn, code)
        }
    }

    /**
     * Ends with [code] a sign-in that began before the system closed the app. False, ignoring the code, when
     * there is none. While [signIn] runs, the code must come from its browser.
     */
    override suspend fun finishSignIn(code: String): Boolean = withContext(NonCancellable) {
        enter(receiveCode() ?: return@withContext false, code)
        true
    }

    /** Null when no sign-in waits for a code, or not [expected]. */
    private suspend fun receiveCode(expected: PendingSignIn? = null): PendingSignIn? = change {
        val signIn = pending
        if (signIn == null || signIn.codeReceived || !signIn.isRecent()) return@change null
        val belongsToOther = if (expected == null) signIn.caller?.isActive == true else signIn !== expected
        if (belongsToOther) return@change null
        signIn.codeReceived = true
        store()
        signIn
    }

    private fun PendingSignIn.isRecent() = now() - startedAt in 0..SIGN_IN_LIMIT

    private suspend fun enter(signIn: PendingSignIn, code: String) {
        val answer = http.post(
            "/auth/v1/token?grant_type=pkce",
            buildJsonObject {
                put("auth_code", code)
                put("code_verifier", signIn.verifier)
            }.toString(),
            ANSWER_LIMIT,
        )
        if (answer.status != HttpURLConnection.HTTP_OK) {
            throw IOException("Supabase answered the sign-in with status ${answer.status}")
        }
        val signedIn = readAnswer(answer.text) { SignedIn(it.user(), it.tokens()) }
        change {
            if (pending !== signIn) throw IOException("The sign-in is no longer valid")
            pending = null
            store(signedIn)
            current = signedIn
            currentUser.value = signedIn.user
        }
    }

    private fun addressFor(redirectTo: String, verifier: String): String {
        val query = listOf(
            "provider" to "google",
            "redirect_to" to redirectTo,
            "code_challenge" to challengeOf(verifier),
            "code_challenge_method" to "s256",
            "prompt" to "select_account",
        ).joinToString("&") { (name, value) -> "$name=${URLEncoder.encode(value, "UTF-8")}" }
        return "${http.url}/auth/v1/authorize?$query"
    }

    // Using it

    /**
     * Renews the token when it expires in less than a minute, only once for all the callers. Throws [SessionExpired]
     * when the user must sign in again and [IOException] when it could not be renewed now.
     */
    suspend fun accessToken(): String = accessToken(pinned())

    /** What a request must keep from beginning to end, so that it never uses the token of another account. */
    internal fun pinned(): SignedIn = current ?: throw SessionExpired()

    internal fun checkCurrent(signedIn: SignedIn) {
        if (current !== signedIn) throw IOException("The account changed")
    }

    /** A token of [signedIn] other than [rejected], which the server no longer accepts. */
    internal suspend fun accessToken(signedIn: SignedIn, rejected: String? = null): String {
        val renewal = lock.withLock {
            checkCurrent(signedIn)
            val tokens = signedIn.tokens
            if (tokens.access != rejected && tokens.areFresh()) return tokens.access
            signedIn.renewal?.takeIf { it.isActive }
                ?: background.async { renew(signedIn) }.also { signedIn.renewal = it }
        }
        return renewal.await().access
    }

    private fun SessionTokens.areFresh() = expiresAt - now() >= RENEWAL_MARGIN

    private suspend fun renew(signedIn: SignedIn): SessionTokens {
        val renewed = try {
            requestRenewal(signedIn)
        } catch (expired: SessionExpired) {
            checkCurrent(signedIn)
            throw expired
        }
        change {
            // The earlier refresh token is spent: this one must be safe before anything else.
            if (current === signedIn) store(SignedIn(signedIn.user, renewed))
            // Also when it was closed meanwhile: the server still has to be told, with this token.
            signedIn.tokens = renewed
            checkCurrent(signedIn)
        }
        return renewed
    }

    private suspend fun requestRenewal(signedIn: SignedIn): SessionTokens {
        val answer = http.post(
            "/auth/v1/token?grant_type=refresh_token",
            buildJsonObject { put("refresh_token", signedIn.tokens.refresh) }.toString(),
            ANSWER_LIMIT,
        )
        when (answer.status) {
            HttpURLConnection.HTTP_OK -> Unit
            400, 401, 403 -> throw SessionExpired()
            else -> throw IOException("Supabase answered the renewal with status ${answer.status}")
        }
        return readAnswer(answer.text) {
            require(it.user().id == signedIn.user.id)
            it.tokens()
        }
    }

    // Leaving

    /**
     * Closes the session here without waiting for the server, which is told apart. Throws [IOException] if it could
     * not be deleted.
     */
    override suspend fun signOut() {
        var deleted = true
        val closed = change {
            val closed = current
            pending = null
            current = null
            currentUser.value = null
            try {
                vault.clear()
            } catch (_: Exception) {
                deleted = false
            }
            closed
        }
        if (closed != null) background.launch { closeInServer(closed) }
        if (!deleted) throw IOException("The stored session could not be deleted")
    }

    private suspend fun closeInServer(closed: SignedIn) {
        // It may have spent the refresh token already.
        closed.renewal?.join()
        try {
            val tokens = closed.tokens.takeIf { it.areFresh() } ?: requestRenewal(closed)
            http.post("/auth/v1/logout?scope=local", "{}", ANSWER_LIMIT, tokens.access)
        } catch (_: Exception) {
            // The session stays open in the server, but this device no longer has its tokens.
        }
    }

    // Storing it

    /** Runs [action] with the vault already read, one at a time and to the end. */
    private suspend fun <T> change(action: suspend () -> T): T = withContext(NonCancellable) {
        lock.withLock {
            if (!loaded) {
                restore()
                loaded = true
            }
            action()
        }
    }

    private suspend fun restore() {
        val contents = try {
            vault.read()?.let { Json.decodeFromString<VaultContents>(it) }
        } catch (_: Exception) {
            null
        } catch (_: StackOverflowError) {
            null
        } ?: return
        pending = contents.pending?.takeIf { it.isRecent() }
        if (contents.userId != null && contents.tokens != null) {
            val signedIn = SignedIn(SyncUser(contents.userId, contents.email), contents.tokens)
            current = signedIn
            currentUser.value = signedIn.user
        }
    }

    /** Writes [signedIn] and the sign-in that waits for its code. If it fails, both go on in memory. */
    private suspend fun store(signedIn: SignedIn? = current) {
        val waiting = pending?.takeIf { !it.codeReceived }
        try {
            if (signedIn == null && waiting == null) {
                vault.clear()
            } else {
                vault.write(
                    Json.encodeToString(
                        VaultContents(signedIn?.user?.id, signedIn?.user?.email.orEmpty(), signedIn?.tokens, waiting),
                    ),
                )
            }
        } catch (_: Exception) {
            // Only the next start will notice.
        }
    }

    // Reading the answers

    private fun JsonObject.user(): SyncUser {
        val user = getValue("user").jsonObject
        val email = user["email"]?.takeIf { it != JsonNull }?.let { user.text("email") }
        return SyncUser(user.text("id").also { require(it.isNotBlank()) }, email.orEmpty())
    }

    private fun JsonObject.tokens(): SessionTokens {
        val seconds = (getValue("expires_in") as JsonPrimitive).long
        require(seconds in 1..Int.MAX_VALUE)
        return SessionTokens(token("access_token"), token("refresh_token"), now() + seconds * 1_000)
    }

    private fun JsonObject.token(name: String) = text(name).also { require(TOKEN.matches(it)) }
}
